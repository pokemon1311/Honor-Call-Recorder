package com.honor.callrecorder.shizuku

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.IBinder
import android.os.Process
import android.util.Log
import com.honor.callrecorder.audio.VoiceAudioProcessor
import java.io.File
import java.io.RandomAccessFile
import java.lang.reflect.InvocationTargetException

/**
 * Captures internal playback audio (VoIP calls, app media) using AudioPlaybackCapture (MediaProjection)
 * inside Shizuku's privileged shell process (uid=2000 / com.android.shell), mixed cleanly in 1-channel
 * MONO with a dedicated mono microphone stream so both voices play at exact 1.0x pitch/speed without
 * dropped buffers or stereo/mono interleaving distortion.
 */
class InternalCapture(
    private val context: Context,
    private val outputPath: String,
    private val includeMic: Boolean,
    private val enhanceVoice: Boolean = true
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
            11, // AudioAttributes.USAGE_ACCESSIBILITY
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
    private var noiseSuppressor: NoiseSuppressor? = null
    private var autoGainControl: AutomaticGainControl? = null
    private var thread: Thread? = null
    @Volatile private var wavFile: RandomAccessFile? = null
    @Volatile private var running = false

    private var sampleRate = 48000
    private var sysChannels = 2
    private var sysBufferBytes = 0
    private var micBufferBytes = 0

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
                val sysFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(att.rate)
                    .setChannelMask(att.channelMask)
                    .build()
                var minSysBuf = AudioRecord.getMinBufferSize(
                    att.rate,
                    att.channelMask,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minSysBuf <= 0) minSysBuf = att.rate * att.channels * 2 / 5
                val sysBufBytes = maxOf(minSysBuf * 3, att.rate * att.channels * 2 / 5)

                sys = buildInternalRecord(context, captureConfig, sysFormat, sysBufBytes)
                if (sys.state != AudioRecord.STATE_INITIALIZED) {
                    lastErr = "AudioPlaybackCapture init failed (${att.rate}/${att.channels})"
                    sys.release()
                    sys = null
                    continue
                }

                // Always open microphone explicitly in 1-channel MONO at the exact same sample rate!
                var micBufBytesLocal = 0
                if (includeMic) {
                    val monoFormat = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(att.rate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                    var minMicBuf = AudioRecord.getMinBufferSize(
                        att.rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (minMicBuf <= 0) minMicBuf = att.rate * 2 / 5
                    micBufBytesLocal = maxOf(minMicBuf * 3, att.rate * 2 / 5)

                    val micSources = intArrayOf(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        MediaRecorder.AudioSource.MIC
                    )
                    for (micSrc in micSources) {
                        try {
                            val candidate = AudioRecord.Builder()
                                .setAudioFormat(monoFormat)
                                .setContext(context)
                                .setAudioSource(micSrc)
                                .setBufferSizeInBytes(micBufBytesLocal)
                                .build()
                            if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                                mic = candidate
                                break
                            } else {
                                candidate.release()
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Mic source $micSrc failed: ${t.javaClass.simpleName}")
                        }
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
                        } else if (enhanceVoice) {
                            attachHardwareAudioEffects(micRec.audioSessionId)
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Mic startRecording failed: ${t.message}")
                        try { micRec.release() } catch (_: Throwable) {}
                        mic = null
                    }
                }

                sampleRate = att.rate
                sysChannels = att.channels
                sysBufferBytes = sysBufBytes
                micBufferBytes = micBufBytesLocal
                sysRecord = sys
                micRecord = mic
                initMonoWavFile()
                running = true
                activeSourceName = if (mic != null) "INTERNAL+MIC" else "INTERNAL"
                thread = Thread({ captureLoop() }, "InternalCaptureLoop").apply {
                    priority = Thread.MAX_PRIORITY
                    start()
                }
                Log.i(
                    TAG,
                    "Started internal mono capture ${att.rate}Hz (sysCh=${att.channels}, mic=${mic != null}, dsp=$enhanceVoice)"
                )
                return activeSourceName
            } catch (t: Throwable) {
                lastErr = "${t.javaClass.simpleName}: ${t.message}"
                Log.w(TAG, "Internal capture attempt ${att.rate}/${att.channels} failed: $lastErr")
                releaseAudioEffects()
                try { sys?.release() } catch (_: Throwable) {}
                try { mic?.release() } catch (_: Throwable) {}
                sysRecord = null
                micRecord = null
            }
        }

        cleanup()
        throw IllegalStateException(lastErr)
    }

    private fun attachHardwareAudioEffects(sessionId: Int) {
        if (sessionId <= 0) return
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Throwable) {
        }
        try {
            if (AutomaticGainControl.isAvailable()) {
                autoGainControl = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseAudioEffects() {
        try { noiseSuppressor?.release() } catch (_: Throwable) {}
        noiseSuppressor = null
        try { autoGainControl?.release() } catch (_: Throwable) {}
        autoGainControl = null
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
        releaseAudioEffects()
        try { sysRecord?.release() } catch (_: Throwable) {}
        try { micRecord?.release() } catch (_: Throwable) {}
        sysRecord = null
        micRecord = null
        unregisterPolicyQuietly(context)
        try { projection?.stop() } catch (_: Throwable) {}
        projection = null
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

            if (iProjection == null) return null
            val token = Class.forName("android.os.IInterface")
                .getMethod("asBinder")
                .invoke(iProjection) as? IBinder ?: return null
            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: return null
            val data = Intent()
            Intent::class.java
                .getMethod("putExtra", String::class.java, IBinder::class.java)
                .invoke(data, "android.media.projection.extra.EXTRA_MEDIA_PROJECTION", token)
            mpm.getMediaProjection(-1, data)
        } catch (e: InvocationTargetException) {
            Log.w(TAG, "createProjection target error: ${e.targetException?.javaClass?.simpleName}")
            null
        } catch (e: NoSuchMethodException) {
            Log.w(TAG, "createProjection signature unsupported: ${e.message}")
            null
        } catch (t: Throwable) {
            Log.w(TAG, "createProjection failed: ${t.javaClass.simpleName}")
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

    private fun initMonoWavFile() {
        val file = File(outputPath)
        file.parentFile?.mkdirs()
        if (file.exists()) file.delete()
        val raf = RandomAccessFile(file, "rw")
        raf.setLength(0)
        val wavChannels = 1
        val header = ByteArray(44)
        putAscii(header, 0, "RIFF")
        putIntLE(header, 4, 36)
        putAscii(header, 8, "WAVE")
        putAscii(header, 12, "fmt ")
        putIntLE(header, 16, 16)
        putShortLE(header, 20, 1) // PCM
        putShortLE(header, 22, wavChannels)
        putIntLE(header, 24, sampleRate)
        putIntLE(header, 28, sampleRate * wavChannels * 2)
        putShortLE(header, 32, wavChannels * 2)
        putShortLE(header, 34, 16)
        putAscii(header, 36, "data")
        putIntLE(header, 40, 0)
        raf.write(header)
        wavFile = raf
    }

    /**
     * Non-blocking dual-FIFO mono mixer:
     * - Reads internal system audio (`sysRecord`, stereo or mono) and downmixes to 1-channel mono frames.
     * - Reads microphone audio (`micRecord`, always 1-channel mono) independently without blocking `sysRecord`.
     * - Applies optional VoiceAudioProcessor (115 Hz rumble cut, noise floor reducer, quiet-caller AGC)
     *   separately to each stream before soft-knee mixing so neither voice ever clips or distorts.
     */
    private fun captureLoop() {
        val sys = sysRecord ?: return
        val mic = micRecord
        val raf = wavFile ?: return

        val chunkFrames = (sampleRate / 50).coerceAtLeast(320) // 20ms frame chunk (960 frames @ 48kHz)
        val sysRawBuf = ShortArray(chunkFrames * sysChannels * 2)
        val sysMonoTmp = ShortArray(chunkFrames * 2)
        val micMonoTmp = ShortArray(chunkFrames * 2)

        // Ring/FIFO buffers holding up to ~400ms of mono frames per stream
        val fifoCap = sampleRate / 2
        val sysFifo = ShortArray(fifoCap)
        var sysCount = 0
        val micFifo = ShortArray(fifoCap)
        var micCount = 0

        val outBytes = ByteArray(fifoCap * 2)
        // Pad threshold: if one stream delivers 0 samples while the other accumulates >60ms, pad silence
        val stallFramesThreshold = (sampleRate * 60) / 1000

        val sysDsp = VoiceAudioProcessor(
            sampleRateHz = sampleRate,
            enableEnhancement = enhanceVoice,
            targetPeak = 16500f,
            maxGain = 3.6f
        )
        val micDsp = VoiceAudioProcessor(
            sampleRateHz = sampleRate,
            enableEnhancement = enhanceVoice,
            targetPeak = 14500f,
            maxGain = 2.4f
        )

        var dataLen = 0L
        var bytesSinceHeaderSync = 0L

        try {
            while (running) {
                var didReadAny = false

                // 1) Non-blocking drain of internal system playback
                val wantSysShorts = ((fifoCap - sysCount) * sysChannels).coerceAtMost(sysRawBuf.size)
                if (wantSysShorts >= sysChannels) {
                    val alignedWant = wantSysShorts - (wantSysShorts % sysChannels)
                    val nSys = sys.read(sysRawBuf, 0, alignedWant, AudioRecord.READ_NON_BLOCKING)
                    if (nSys > 0) {
                        didReadAny = true
                        val gotFrames = if (sysChannels == 2) {
                            VoiceAudioProcessor.downmixStereoToMono(sysRawBuf, nSys, sysMonoTmp)
                        } else {
                            val f = minOf(nSys, sysMonoTmp.size)
                            System.arraycopy(sysRawBuf, 0, sysMonoTmp, 0, f)
                            f
                        }
                        if (gotFrames > 0) {
                            sysDsp.processMonoInPlace(sysMonoTmp, gotFrames)
                            val copyN = minOf(gotFrames, fifoCap - sysCount)
                            System.arraycopy(sysMonoTmp, 0, sysFifo, sysCount, copyN)
                            sysCount += copyN
                        }
                    }
                }

                // 2) Non-blocking drain of 1-channel mono microphone
                if (mic != null) {
                    val wantMic = (fifoCap - micCount).coerceAtMost(micMonoTmp.size)
                    if (wantMic > 0) {
                        val nMic = mic.read(micMonoTmp, 0, wantMic, AudioRecord.READ_NON_BLOCKING)
                        if (nMic > 0) {
                            didReadAny = true
                            micDsp.processMonoInPlace(micMonoTmp, nMic)
                            val copyN = minOf(nMic, fifoCap - micCount)
                            System.arraycopy(micMonoTmp, 0, micFifo, micCount, copyN)
                            micCount += copyN
                        }
                    }
                }

                // 3) Determine how many aligned mono frames are ready to mix and write
                val framesToWrite = if (mic == null) {
                    sysCount
                } else if (sysCount > 0 && micCount > 0) {
                    minOf(sysCount, micCount)
                } else if (micCount >= stallFramesThreshold && sysCount == 0) {
                    // Internal AudioMix paused delivering buffers; keep user's mic stream flowing smoothly
                    micCount - (stallFramesThreshold / 2)
                } else if (sysCount >= stallFramesThreshold && micCount == 0) {
                    // Mic stalled temporarily; keep caller's internal audio flowing smoothly
                    sysCount - (stallFramesThreshold / 2)
                } else {
                    0
                }

                if (framesToWrite > 0) {
                    var b = 0
                    for (i in 0 until framesToWrite) {
                        val sSample = if (i < sysCount) sysFifo[i] else 0
                        val mSample = if (mic != null && i < micCount) micFifo[i] else 0
                        val mixed = if (mic != null) {
                            VoiceAudioProcessor.mixMonoSamples(sSample, mSample)
                        } else {
                            sSample
                        }
                        val v = mixed.toInt()
                        outBytes[b++] = (v and 0xFF).toByte()
                        outBytes[b++] = ((v shr 8) and 0xFF).toByte()
                    }

                    // Shift remaining unconsumed samples in FIFOs
                    if (sysCount > framesToWrite) {
                        System.arraycopy(sysFifo, framesToWrite, sysFifo, 0, sysCount - framesToWrite)
                        sysCount -= framesToWrite
                    } else {
                        sysCount = 0
                    }
                    if (mic != null) {
                        if (micCount > framesToWrite) {
                            System.arraycopy(micFifo, framesToWrite, micFifo, 0, micCount - framesToWrite)
                            micCount -= framesToWrite
                        } else {
                            micCount = 0
                        }
                    }

                    raf.write(outBytes, 0, b)
                    dataLen += b
                    bytesSinceHeaderSync += b

                    // Flush WAV sizes every ~2 seconds so file is always valid even on sudden kill
                    if (bytesSinceHeaderSync >= sampleRate * 4L) {
                        syncWavSizes(raf, dataLen)
                        bytesSinceHeaderSync = 0L
                    }
                } else if (!didReadAny) {
                    Thread.sleep(8L)
                } else {
                    Thread.sleep(4L)
                }
            }

            // Flush any tail samples remaining when call ends
            val tailFrames = maxOf(sysCount, if (mic != null) micCount else 0)
            if (tailFrames > 0) {
                var b = 0
                for (i in 0 until tailFrames) {
                    val sSample = if (i < sysCount) sysFifo[i] else 0
                    val mSample = if (mic != null && i < micCount) micFifo[i] else 0
                    val mixed = VoiceAudioProcessor.mixMonoSamples(sSample, mSample).toInt()
                    outBytes[b++] = (mixed and 0xFF).toByte()
                    outBytes[b++] = ((mixed shr 8) and 0xFF).toByte()
                }
                raf.write(outBytes, 0, b)
                dataLen += b
            }
        } catch (t: Throwable) {
            if (running) Log.w(TAG, "capture loop failed: ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            syncWavSizes(raf, dataLen)
            try { raf.close() } catch (_: Throwable) {}
            if (wavFile === raf) wavFile = null
        }
    }

    private fun syncWavSizes(raf: RandomAccessFile, dataLen: Long) {
        try {
            val endPos = 44L + dataLen
            raf.seek(4)
            raf.write(intToBytes((36L + dataLen).toInt()))
            raf.seek(40)
            raf.write(intToBytes(dataLen.toInt()))
            raf.seek(endPos)
        } catch (_: Throwable) {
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
