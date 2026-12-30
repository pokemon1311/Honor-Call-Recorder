package com.honor.callrecorder.shizuku

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.IBinder
import android.os.Process
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.lang.reflect.InvocationTargetException

/**
 * Captures every internal sound the device plays (all app media, VoIP calls, notifications, ...)
 * using AudioPlaybackCapture (MediaProjection) with the shell uid 2000 privileges, optionally
 * mixed with the microphone so that the local speaker's voice is included too.
 *
 * Runs inside Shizuku's privileged shell process (uid=2000 / com.android.shell) which has
 * android.permission.CAPTURE_AUDIO_OUTPUT, CAPTURE_VOICE_COMMUNICATION_OUTPUT and
 * MANAGE_MEDIA_PROJECTION granted.
 */
class InternalCapture(
    private val context: Context,
    private val outputPath: String,
    private val includeMic: Boolean
) {
    companion object {
        private const val TAG = "ShizukuRecSvc"
        private const val SHELL_PACKAGE = "com.android.shell"

        private val CAPTURE_USAGES = intArrayOf(
            AudioAttributes.USAGE_UNKNOWN,
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_VOICE_COMMUNICATION,
            AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
            AudioAttributes.USAGE_ALARM,
            AudioAttributes.USAGE_NOTIFICATION,
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED,
            AudioAttributes.USAGE_NOTIFICATION_EVENT,
            11, // AudioAttributes.USAGE_ACCESSIBILITY (hidden from SDK)
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
            AudioAttributes.USAGE_GAME,
            AudioAttributes.USAGE_ASSISTANT
        )
    }

    private data class FormatAttempt(val rate: Int, val channelMask: Int, val channels: Int)

    private val formatAttempts = listOf(
        FormatAttempt(48000, AudioFormat.CHANNEL_IN_STEREO, 2),
        FormatAttempt(48000, AudioFormat.CHANNEL_IN_MONO, 1),
        FormatAttempt(16000, AudioFormat.CHANNEL_IN_MONO, 1)
    )

    private var projection: MediaProjection? = null
    @Volatile private var audioPolicy: Any? = null
    private var sysRecord: AudioRecord? = null
    private var micRecord: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var wavFile: RandomAccessFile? = null
    @Volatile private var running = false

    private var sampleRate = 48000
    private var channels = 2
    private var bufferBytes = 0

    var activeSourceName: String = ""
        private set

    @Synchronized
    fun start(): String {
        if (running) {
            stop()
        }
        val proj = createProjection()
            ?: throw IllegalStateException("Cannot create MediaProjection (hidden API or permission denied)")
        projection = proj

        val configBuilder = AudioPlaybackCaptureConfiguration.Builder(proj)
            .excludeUid(Process.myUid())
        for (usage in CAPTURE_USAGES) {
            try {
                configBuilder.addMatchingUsage(usage)
            } catch (t: Throwable) {
                Log.w(TAG, "usage $usage rejected: ${t.message}")
            }
        }
        val captureConfig = configBuilder.build()

        var lastErr = "No supported capture format"
        for (att in formatAttempts) {
            var sys: AudioRecord? = null
            var mic: AudioRecord? = null
            try {
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(att.rate)
                    .setChannelMask(att.channelMask)
                    .build()
                var minBuf = AudioRecord.getMinBufferSize(
                    att.rate,
                    att.channelMask,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) minBuf = att.rate * att.channels * 2 / 5
                val bufBytes = maxOf(minBuf * 2, att.rate * att.channels * 2 / 10)

                // AudioRecord.Builder.buildAudioPlaybackCaptureRecord() internally calls
                // AudioPolicy.createAudioRecordSink(AudioMix) which constructs the AudioRecord
                // with a fresh Builder (no Context) => attribution falls back to
                // AttributionSource.myAttributionSource() => app package with uid 2000,
                // which AudioFlinger rejects ("invalid attr ..."). Instead build the policy and
                // the sink ourselves, passing our shell-attributed Context to the builder.
                sys = buildInternalRecord(context, captureConfig, format, bufBytes)
                if (sys.state != AudioRecord.STATE_INITIALIZED) {
                    lastErr = "AudioPlaybackCapture init failed (${att.rate}/${att.channels})"
                    sys.release()
                    sys = null
                    continue
                }

                if (includeMic) {
                    try {
                        val m = AudioRecord.Builder()
                            .setAudioFormat(format)
                            .setContext(context)
                            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                            .setBufferSizeInBytes(bufBytes)
                            .build()
                        if (m.state == AudioRecord.STATE_INITIALIZED) {
                            mic = m
                        } else {
                            m.release()
                            Log.w(TAG, "Mic AudioRecord not initialized, capturing internal audio only")
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Mic AudioRecord failed: ${t?.javaClass?.simpleName}: ${t?.message}")
                    }
                }

                sys.startRecording()
                if (sys.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("AudioRecord startRecording failed: state=${sys.recordingState}")
                }
                val micRec = mic
                if (micRec != null) {
                    try {
                        micRec.startRecording()
                        if (micRec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                            Log.w(TAG, "Mic AudioRecord not recording, internal audio only")
                            micRec.release()
                            mic = null
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Mic startRecording failed: ${t.message}")
                        try { micRec.release() } catch (_: Throwable) {}
                        mic = null
                    }
                }

                sampleRate = att.rate
                channels = att.channels
                bufferBytes = bufBytes
                sysRecord = sys
                micRecord = mic
                initWavFile()
                running = true
                activeSourceName = if (mic != null) "INTERNAL+MIC" else "INTERNAL"
                thread = Thread({ captureLoop() }, "InternalCaptureLoop").apply { start() }
                Log.i(
                    TAG,
                    "Started internal capture ${att.rate}Hz x${att.channels} mic=${mic != null}"
                )
                return activeSourceName
            } catch (t: Throwable) {
                lastErr = "${t?.javaClass?.simpleName}: ${t?.message}"
                Log.w(TAG, "Internal capture attempt ${att.rate}/${att.channels} failed: $lastErr")
                try { sys?.release() } catch (_: Throwable) {}
                try { mic?.release() } catch (_: Throwable) {}
                sysRecord = null
                micRecord = null
            }
        }

        cleanup()
        throw IllegalStateException(lastErr)
    }

    @Synchronized
    fun stop() {
        if (!running && thread == null && wavFile == null && sysRecord == null && micRecord == null) {
            return
        }
        running = false
        try { sysRecord?.stop() } catch (_: Throwable) {}
        try { micRecord?.stop() } catch (_: Throwable) {}
        try { thread?.join(2000) } catch (_: Throwable) {}
        thread = null
        cleanup()
        activeSourceName = ""
        val outFile = File(outputPath)
        if (outFile.exists() && outFile.length() <= 44L) {
            outFile.delete()
        }
        Log.i(TAG, "Internal capture stopped")
    }

    private fun cleanup() {
        try { sysRecord?.release() } catch (_: Throwable) {}
        try { micRecord?.release() } catch (_: Throwable) {}
        sysRecord = null
        micRecord = null
        try {
            val p = audioPolicy
            if (p != null) {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    AudioManager::class.java
                        .getMethod(
                            "unregisterAudioPolicy",
                            Class.forName("android.media.audiopolicy.AudioPolicy")
                        )
                        .invoke(am, p)
                }
            }
        } catch (_: Throwable) {}
        audioPolicy = null
        try { projection?.stop() } catch (_: Throwable) {}
        projection = null
        // wavFile is closed by the capture thread; close defensively if it is still open
        try { wavFile?.close() } catch (_: Throwable) {}
        wavFile = null
    }

    private fun createProjection(): MediaProjection? {
        return try {
            val serviceManager = Class.forName("android.os.ServiceManager")
            val binder = serviceManager.getMethod("getService", String::class.java)
                .invoke(null, "media_projection") as? IBinder
            if (binder == null) {
                Log.w(TAG, "media_projection service is null")
                return null
            }
            val stub = Class.forName("android.media.projection.IMediaProjectionManager\$Stub")
            val iface = Class.forName("android.media.projection.IMediaProjectionManager")
            val proxy = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)

            // Android 14+ (API 34+) uses 5-arg createProjection(..., displayId),
            // whereas Android 10–13 (API 29–33) uses 4-arg createProjection(uid, pkg, type, permanentGrant).
            val iProjection = try {
                val create5 = iface.getMethod(
                    "createProjection",
                    Integer.TYPE,
                    String::class.java,
                    Integer.TYPE,
                    java.lang.Boolean.TYPE,
                    Integer.TYPE
                )
                create5.invoke(proxy, Process.myUid(), SHELL_PACKAGE, 0, false, 0)
            } catch (_: NoSuchMethodException) {
                val create4 = iface.getMethod(
                    "createProjection",
                    Integer.TYPE,
                    String::class.java,
                    Integer.TYPE,
                    java.lang.Boolean.TYPE
                )
                create4.invoke(proxy, Process.myUid(), SHELL_PACKAGE, 0, false)
            }

            if (iProjection == null) {
                Log.w(TAG, "createProjection returned null")
                return null
            }
            val token = Class.forName("android.os.IInterface")
                .getMethod("asBinder")
                .invoke(iProjection) as? IBinder
            if (token == null) {
                Log.w(TAG, "projection has no binder")
                return null
            }
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (mpm == null) {
                Log.w(TAG, "MediaProjectionManager is null")
                return null
            }
            val data = Intent()
            Intent::class.java
                .getMethod("putExtra", String::class.java, IBinder::class.java)
                .invoke(data, "android.media.projection.extra.EXTRA_MEDIA_PROJECTION", token)
            mpm.getMediaProjection(-1, data)
        } catch (e: InvocationTargetException) {
            Log.w(TAG, "createProjection target error: ${e.targetException?.javaClass?.simpleName}: ${e.targetException?.message}")
            null
        } catch (e: NoSuchMethodException) {
            Log.w(TAG, "createProjection signature unsupported on this API: ${e.message}")
            null
        } catch (t: Throwable) {
            Log.w(TAG, "createProjection failed: ${t.javaClass.simpleName}: ${t.message}")
            null
        }
    }

    private fun buildInternalRecord(
        ctx: Context,
        captureConfig: AudioPlaybackCaptureConfiguration,
        format: AudioFormat,
        bufBytes: Int
    ): AudioRecord {
        try {
            val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
            val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
            val createAudioMix = AudioPlaybackCaptureConfiguration::class.java
                .getDeclaredMethod("createAudioMix", AudioFormat::class.java)
            createAudioMix.isAccessible = true
            val mix = createAudioMix.invoke(captureConfig, format)
                ?: throw IllegalStateException("createAudioMix returned null")

            val policyBuilderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
            val pb = policyBuilderClass
                .getConstructor(Context::class.java)
                .newInstance(ctx)
            policyBuilderClass
                .getMethod("setMediaProjection", MediaProjection::class.java)
                .invoke(pb, captureConfig.mediaProjection)
            policyBuilderClass
                .getMethod("addMix", mixClass)
                .invoke(pb, mix)
            val policy = policyBuilderClass.getMethod("build").invoke(pb)
                ?: throw IllegalStateException("AudioPolicy build returned null")

            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val rc = AudioManager::class.java
                .getMethod("registerAudioPolicy", policyClass)
                .invoke(am, policy) as Int
            if (rc != 0) {
                throw IllegalStateException("registerAudioPolicy failed: $rc")
            }
            audioPolicy = policy

            // Newer Android builds provide 2-arg createAudioRecordSink(AudioMix, AudioRecord.Builder)
            // for shell Context attribution; older Android 10-12 builds only have 1-arg createAudioRecordSink(AudioMix).
            val sink = try {
                val builder = AudioRecord.Builder()
                    .setContext(ctx)
                    .setBufferSizeInBytes(bufBytes)
                policyClass
                    .getMethod("createAudioRecordSink", mixClass, AudioRecord.Builder::class.java)
                    .invoke(policy, mix, builder)
            } catch (_: NoSuchMethodException) {
                policyClass
                    .getMethod("createAudioRecordSink", mixClass)
                    .invoke(policy, mix)
            }
            return sink as? AudioRecord
                ?: throw IllegalStateException("createAudioRecordSink returned null")
        } catch (e: InvocationTargetException) {
            unregisterPolicyQuietly(ctx)
            val cause = e.targetException ?: e
            throw IllegalStateException("AudioPolicy reflection error: ${cause.javaClass.simpleName}: ${cause.message}", cause)
        } catch (e: NoSuchMethodException) {
            unregisterPolicyQuietly(ctx)
            // Public API fallback on Android 10-12 where attribution is less strict
            return AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufBytes)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()
        } catch (t: Throwable) {
            unregisterPolicyQuietly(ctx)
            throw t
        }
    }

    private fun unregisterPolicyQuietly(ctx: Context) {
        val p = audioPolicy ?: return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                AudioManager::class.java
                    .getMethod("unregisterAudioPolicy", Class.forName("android.media.audiopolicy.AudioPolicy"))
                    .invoke(am, p)
            }
        } catch (_: Throwable) {
        }
        audioPolicy = null
    }

    private fun initWavFile() {
        val file = File(outputPath)
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()
        val raf = RandomAccessFile(file, "rw")
        raf.setLength(0)
        val header = ByteArray(44)
        putAscii(header, 0, "RIFF")
        putIntLE(header, 4, 0)
        putAscii(header, 8, "WAVE")
        putAscii(header, 12, "fmt ")
        putIntLE(header, 16, 16)
        putShortLE(header, 20, 1)
        putShortLE(header, 22, channels)
        putIntLE(header, 24, sampleRate)
        putIntLE(header, 28, sampleRate * channels * 2)
        putShortLE(header, 32, channels * 2)
        putShortLE(header, 34, 16)
        putAscii(header, 36, "data")
        putIntLE(header, 40, 0)
        raf.write(header)
        wavFile = raf
    }

    private fun captureLoop() {
        val sys = sysRecord
        val mic = micRecord
        val raf = wavFile ?: return
        val sysBuf = ShortArray((bufferBytes / 2).coerceAtLeast(1024))
        val micBuf = if (mic != null) ShortArray(sysBuf.size) else null
        val out = ByteArray(sysBuf.size * 2)
        var dataLen = 0L
        val sysCh = channels
        try {
            while (running) {
                val nSys = sys?.read(sysBuf, 0, sysBuf.size) ?: -1
                val nMic = if (mic != null) mic.read(micBuf!!, 0, micBuf.size) else 0
                if (nSys <= 0 && nMic <= 0) {
                    if (!running) break
                    continue
                }
                val sysFrames = if (nSys > 0) nSys / sysCh else 0
                val micFrames = if (nMic > 0) nMic else 0
                val n: Int
                if (mic != null) {
                    n = when {
                        sysFrames > 0 && micFrames > 0 -> minOf(sysFrames, micFrames)
                        sysFrames > 0 -> sysFrames
                        else -> micFrames
                    }
                } else {
                    n = sysFrames
                }
                if (n <= 0) continue
                var b = 0
                for (f in 0 until n) {
                    val micSample = if (mic != null && micBuf != null && f < micFrames) {
                        micBuf[f].toInt()
                    } else {
                        0
                    }
                    for (c in 0 until sysCh) {
                        var s = if (sys != null && f * sysCh + c < nSys) {
                            sysBuf[f * sysCh + c].toInt()
                        } else {
                            0
                        }
                        s += micSample
                        s = s.coerceIn(-32768, 32767)
                        out[b++] = (s and 0xFF).toByte()
                        out[b++] = ((s shr 8) and 0xFF).toByte()
                    }
                }
                raf.write(out, 0, b)
                dataLen += b
            }
        } catch (t: Throwable) {
            if (running) Log.w(TAG, "capture loop failed: ${t?.javaClass?.simpleName}: ${t?.message}")
        } finally {
            try {
                raf.seek(4)
                raf.write(intToBytes((36 + dataLen).toInt()))
                raf.seek(40)
                raf.write(intToBytes(dataLen.toInt()))
            } catch (_: Throwable) {}
            try { raf.close() } catch (_: Throwable) {}
            if (wavFile === raf) wavFile = null
        }
    }

    private fun putAscii(buf: ByteArray, off: Int, s: String) {
        for (i in s.indices) buf[off + i] = s[i].code.toByte()
    }

    private fun putIntLE(buf: ByteArray, off: Int, v: Int) {
        buf[off] = (v and 0xFF).toByte()
        buf[off + 1] = ((v shr 8) and 0xFF).toByte()
        buf[off + 2] = ((v shr 16) and 0xFF).toByte()
        buf[off + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun putShortLE(buf: ByteArray, off: Int, v: Int) {
        buf[off] = (v and 0xFF).toByte()
        buf[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun intToBytes(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )
}
