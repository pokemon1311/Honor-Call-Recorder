package com.honor.callrecorder.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Fallback recorder when Shizuku is not active.
 * Uses VOICE_RECOGNITION / VOICE_COMMUNICATION / MIC via standard Android API.
 */
class FallbackMicRecorder(private val context: Context) {

    companion object {
        private const val TAG = "FallbackMicRecorder"
    }

    private var recorder: MediaRecorder? = null
    var isRecording: Boolean = false
        private set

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
        val mr = recorder ?: return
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
            isRecording = false
        }
    }
}
