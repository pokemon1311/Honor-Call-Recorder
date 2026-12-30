package com.honor.callrecorder.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * Fallback recorder when Shizuku is not active.
 * - For GSM calls (.m4a): uses MediaRecorder (AAC) so files keep Honor's exact .m4a @ Call Log format,
 *   with automatic AudioRecord PCM fallback if MediaRecorder fails.
 * - For VoIP calls (.wav) on non-Shizuku devices (e.g. Huawei EMUI without Wireless Debugging):
 *   uses AudioRecord PCM -> .wav directly with hardware NoiseSuppressor + VoiceAudioProcessor DSP!
 *   Unlike MediaRecorder MPEG4Writer (which throws stop failed -1007 and leaves a 0-byte deleted file
 *   when competing with WhatsApp's VOICE_COMMUNICATION stream), AudioRecord writes valid WAV headers
 *   continuously and guarantees the recording is always saved cleanly on disk.
 */
class FallbackMicRecorder(private val context: Context) {

    companion object {
        private const val TAG = "FallbackMicRecorder"
    }

    private var recorder: MediaRecorder? = null
    private var pcmRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var autoGainControl: AutomaticGainControl? = null
    private var pcmThread: Thread? = null
    @Volatile private var pcmRunning: Boolean = false

    var isRecording: Boolean = false
        private set

    /**
     * Resilient PCM WAV recorder for VoIP calls without Shizuku (and fallback if MediaRecorder fails).
     */
    @SuppressLint("MissingPermission")
    fun startWavPcm(outputPath: String, enhanceVoice: Boolean = true): String {
        stop()
        val file = File(outputPath)
        file.parentFile?.mkdirs()

        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
            MediaRecorder.AudioSource.MIC to "MIC",
            MediaRecorder.AudioSource.DEFAULT to "DEFAULT"
        )
        val rates = intArrayOf(16000, 44100)

        var lastError = "AudioRecord unavailable"
        for (rate in rates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufBytes = maxOf(minBuf * 3, rate * 2 / 4)

            for ((src, srcName) in sources) {
                var ar: AudioRecord? = null
                try {
                    ar = AudioRecord(
                        src,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufBytes
                    )
                    if (ar.state != AudioRecord.STATE_INITIALIZED) {
                        ar.release()
                        continue
                    }
                    ar.startRecording()
                    if (ar.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        ar.release()
                        continue
                    }

                    if (enhanceVoice && ar.audioSessionId > 0) {
                        runCatching {
                            if (NoiseSuppressor.isAvailable()) {
                                noiseSuppressor = NoiseSuppressor.create(ar.audioSessionId)?.apply { enabled = true }
                            }
                        }
                        runCatching {
                            if (AutomaticGainControl.isAvailable()) {
                                autoGainControl = AutomaticGainControl.create(ar.audioSessionId)?.apply { enabled = true }
                            }
                        }
                    }

                    if (file.exists()) file.delete()
                    val raf = RandomAccessFile(file, "rw")
                    writeMonoWavHeader(raf, rate, 0L)

                    pcmRecord = ar
                    pcmRunning = true
                    isRecording = true

                    val dsp = VoiceAudioProcessor(
                        sampleRateHz = rate,
                        enableEnhancement = enhanceVoice,
                        targetPeak = 16000f,
                        maxGain = 3.2f
                    )

                    pcmThread = Thread({
                        val shortBuf = ShortArray(rate / 25) // 40ms chunks
                        val byteBuf = ByteArray(shortBuf.size * 2)
                        var totalBytes = 0L
                        var sinceSync = 0L
                        try {
                            while (pcmRunning) {
                                val readShorts = ar.read(shortBuf, 0, shortBuf.size)
                                if (readShorts > 0) {
                                    dsp.processMonoInPlace(shortBuf, readShorts)
                                    var b = 0
                                    for (i in 0 until readShorts) {
                                        val v = shortBuf[i].toInt()
                                        byteBuf[b++] = (v and 0xFF).toByte()
                                        byteBuf[b++] = ((v shr 8) and 0xFF).toByte()
                                    }
                                    raf.write(byteBuf, 0, b)
                                    totalBytes += b
                                    sinceSync += b
                                    if (sinceSync >= rate * 2L) {
                                        syncWavHeaderSizes(raf, totalBytes)
                                        sinceSync = 0L
                                    }
                                } else if (readShorts == 0) {
                                    Thread.sleep(10L)
                                } else {
                                    if (!pcmRunning) break
                                    Thread.sleep(15L)
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "PCM capture loop error: ${t.javaClass.simpleName}")
                        } finally {
                            // Ensure at least a tiny silence frame if call ended immediately so WAV is valid (>44 bytes)
                            if (totalBytes == 0L) {
                                val silence = ByteArray(640)
                                runCatching {
                                    raf.write(silence)
                                    totalBytes = silence.size.toLong()
                                }
                            }
                            syncWavHeaderSizes(raf, totalBytes)
                            runCatching { raf.close() }
                        }
                    }, "FallbackPcmRecorder").apply {
                        priority = Thread.MAX_PRIORITY
                        start()
                    }

                    Log.i(TAG, "Started PCM WAV fallback ($srcName @ ${rate}Hz, dsp=$enhanceVoice)")
                    return srcName
                } catch (t: Throwable) {
                    lastError = "${t.javaClass.simpleName}: ${t.message}"
                    runCatching { ar?.release() }
                }
            }
        }
        return "ERROR:$lastError"
    }

    fun start(outputPath: String): String {
        stop()
        val file = File(outputPath)
        file.parentFile?.mkdirs()

        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
            MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
            MediaRecorder.AudioSource.MIC to "MIC"
        )

        var lastError = "Unknown"
        for ((src, name) in sources) {
            var mr: MediaRecorder? = null
            try {
                if (file.exists()) file.delete()
                mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                mr.apply {
                    setAudioSource(src)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioSamplingRate(44100)
                    setAudioEncodingBitRate(128000)
                    setAudioChannels(1)
                    setOutputFile(outputPath)
                    prepare()
                    start()
                }
                recorder = mr
                isRecording = true
                return name
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message}"
                Log.w(TAG, "Fallback $name failed: $lastError")
                try {
                    mr?.reset()
                    mr?.release()
                } catch (_: Throwable) {
                }
            }
        }
        return "ERROR:$lastError"
    }

    fun stop() {
        if (pcmRunning || pcmRecord != null || pcmThread != null) {
            pcmRunning = false
            runCatching { pcmRecord?.stop() }
            runCatching { pcmThread?.join(1500L) }
            pcmThread = null
            runCatching { noiseSuppressor?.release() }
            noiseSuppressor = null
            runCatching { autoGainControl?.release() }
            autoGainControl = null
            runCatching { pcmRecord?.release() }
            pcmRecord = null
        }

        val mr = recorder
        if (mr != null) {
            try {
                mr.stop()
            } catch (_: Throwable) {
            } finally {
                try {
                    mr.reset()
                    mr.release()
                } catch (_: Throwable) {
                }
                recorder = null
            }
        }
        isRecording = false
    }

    private fun writeMonoWavHeader(raf: RandomAccessFile, sampleRate: Int, dataLen: Long) {
        raf.setLength(0)
        val header = ByteArray(44)
        fun ascii(off: Int, s: String) {
            for (i in s.indices) header[off + i] = s[i].code.toByte()
        }
        fun intLE(off: Int, v: Int) {
            header[off] = (v and 0xFF).toByte()
            header[off + 1] = ((v shr 8) and 0xFF).toByte()
            header[off + 2] = ((v shr 16) and 0xFF).toByte()
            header[off + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun shortLE(off: Int, v: Int) {
            header[off] = (v and 0xFF).toByte()
            header[off + 1] = ((v shr 8) and 0xFF).toByte()
        }
        ascii(0, "RIFF")
        intLE(4, (36L + dataLen).toInt())
        ascii(8, "WAVE")
        ascii(12, "fmt ")
        intLE(16, 16)
        shortLE(20, 1)
        shortLE(22, 1)
        intLE(24, sampleRate)
        intLE(28, sampleRate * 2)
        shortLE(32, 2)
        shortLE(34, 16)
        ascii(36, "data")
        intLE(40, dataLen.toInt())
        raf.write(header)
    }

    private fun syncWavHeaderSizes(raf: RandomAccessFile, dataLen: Long) {
        runCatching {
            val endPos = 44L + dataLen
            raf.seek(4)
            val riffSize = (36L + dataLen).toInt()
            raf.write(
                byteArrayOf(
                    (riffSize and 0xFF).toByte(),
                    ((riffSize shr 8) and 0xFF).toByte(),
                    ((riffSize shr 16) and 0xFF).toByte(),
                    ((riffSize shr 24) and 0xFF).toByte()
                )
            )
            raf.seek(40)
            val dSize = dataLen.toInt()
            raf.write(
                byteArrayOf(
                    (dSize and 0xFF).toByte(),
                    ((dSize shr 8) and 0xFF).toByte(),
                    ((dSize shr 16) and 0xFF).toByte(),
                    ((dSize shr 24) and 0xFF).toByte()
                )
            )
            raf.seek(endPos)
        }
    }
}
