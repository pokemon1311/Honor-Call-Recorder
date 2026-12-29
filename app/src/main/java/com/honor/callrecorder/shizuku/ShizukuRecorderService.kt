package com.honor.callrecorder.shizuku

import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import com.honor.callrecorder.IRecorderService
import java.io.File

/**
 * Runs inside Shizuku's privileged shell process (uid=2000 / com.android.shell),
 * which holds android.permission.CAPTURE_AUDIO_OUTPUT and
 * android.permission.CAPTURE_VOICE_COMMUNICATION_OUTPUT on Honor MagicOS.
 * This allows native modem/line recording via MediaRecorder.AudioSource.VOICE_CALL.
 */
class ShizukuRecorderService(private val hostContext: Context) : IRecorderService.Stub() {

    companion object {
        private const val TAG = "ShizukuRecSvc"
        private const val SHELL_PACKAGE = "com.android.shell"
    }

    /**
     * Shizuku runs the service with uid 2000 (shell) but hands us a Context whose
     * opPackageName is our app package (com.honor.callrecorder, uid 10392). AppOps
     * then rejects every MediaRecorder call with "Package ... does not belong to
     * uid 2000" because the package is not owned by the shell uid.
     *
     * Attribute the recording to the shell package instead: com.android.shell is
     * owned by uid 2000 (SHELL_UID), so package and uid match again and the
     * CAPTURE_AUDIO_OUTPUT / CAPTURE_VOICE_COMMUNICATION_OUTPUT grants of the
     * shell uid are what gets checked.
     */
    private val shellApplicationInfo: ApplicationInfo = ApplicationInfo().apply {
        packageName = SHELL_PACKAGE
    }

    private val shellAttributionContext: Context by lazy {
        object : ContextWrapper(hostContext) {
            override fun getAttributionSource(): AttributionSource =
                AttributionSource.Builder(Process.myUid())
                    .setPackageName(SHELL_PACKAGE)
                    .setPid(Process.myPid())
                    .build()

            override fun getOpPackageName(): String = SHELL_PACKAGE

            override fun getPackageName(): String = SHELL_PACKAGE

            // MediaRecorder(Context) sends getApplicationInfo().packageName to native
            // as the "client package name for permissions tracking" (setClientName).
            // It must match the shell uid too, otherwise AppOps still rejects the
            // recording with "Package ... does not belong to uid 2000".
            override fun getApplicationInfo(): ApplicationInfo = shellApplicationInfo
        }
    }

    private var recorder: MediaRecorder? = null
    private var recording = false
    private var currentSourceName = ""
    private var internalCapture: InternalCapture? = null

    override fun startRecording(outputPath: String, preferredSource: Int): String {
        synchronized(this) {
            if (recording) {
                stopRecordingInternal()
            }
            val outFile = File(outputPath)
            outFile.parentFile?.mkdirs()

            // Try native modem line (VOICE_CALL = 4) first, then VOICE_COMMUNICATION (7), then VOICE_RECOGNITION (6)
            val sources = listOf(
                MediaRecorder.AudioSource.VOICE_CALL to "VOICE_CALL",
                MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
                MediaRecorder.AudioSource.MIC to "MIC"
            ).let { defaults ->
                if (preferredSource >= 0) {
                    val pref = defaults.find { it.first == preferredSource }
                    if (pref != null) listOf(pref) + defaults.filter { it.first != preferredSource } else defaults
                } else defaults
            }

            var lastErr = "Unknown error"
            val attribution = shellAttributionContext.attributionSource
            Log.i(
                TAG,
                "Recording attribution uid=${attribution.uid} package=${attribution.packageName} " +
                    "pid=${attribution.pid} baseOpPackage=${hostContext.opPackageName}"
            )
            for ((sourceInt, sourceName) in sources) {
                var mr: MediaRecorder? = null
                try {
                    if (outFile.exists()) outFile.delete()
                    mr = MediaRecorder(shellAttributionContext).apply {
                        setAudioSource(sourceInt)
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
                    recording = true
                    currentSourceName = sourceName
                    Log.i(TAG, "Started privileged recording with $sourceName -> $outputPath")
                    return sourceName
                } catch (t: Throwable) {
                    lastErr = "${t.javaClass.simpleName}: ${t.message}"
                    Log.w(TAG, "Source $sourceName failed: $lastErr")
                    try {
                        mr?.reset()
                        mr?.release()
                    } catch (_: Throwable) {
                    }
                }
            }
            recording = false
            currentSourceName = ""
            return "ERROR:$lastErr"
        }
    }

    override fun startInternalCapture(outputPath: String, includeMic: Boolean): String {
        synchronized(this) {
            if (recording) {
                stopRecordingInternal()
            }
            stopInternalLocked()
            val capture = InternalCapture(shellAttributionContext, outputPath, includeMic)
            return try {
                val source = capture.start()
                internalCapture = capture
                currentSourceName = source
                Log.i(TAG, "Started internal capture with $source -> $outputPath")
                source
            } catch (t: Throwable) {
                val err = "${t.javaClass.simpleName}: ${t.message}"
                Log.w(TAG, "Internal capture failed: $err")
                try {
                    capture.stop()
                } catch (_: Throwable) {
                }
                currentSourceName = ""
                "ERROR:$err"
            }
        }
    }

    private fun stopInternalLocked() {
        val capture = internalCapture ?: return
        try {
            capture.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "stopInternal exception: ${t.message}")
        }
        internalCapture = null
    }

    override fun stopRecording(): Boolean {
        synchronized(this) {
            return stopRecordingInternal()
        }
    }

    private fun stopRecordingInternal(): Boolean {
        val hadInternal = internalCapture != null
        stopInternalLocked()
        val mr = recorder ?: run {
            recording = false
            currentSourceName = ""
            return hadInternal
        }
        return try {
            mr.stop()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "stop() exception: ${t.message}")
            false
        } finally {
            try {
                mr.reset()
                mr.release()
            } catch (_: Throwable) {
            }
            recorder = null
            recording = false
            currentSourceName = ""
        }
    }

    override fun isRecording(): Boolean = recording || internalCapture != null

    override fun getActiveSource(): String =
        if (currentSourceName.isNotEmpty()) currentSourceName else internalCapture?.activeSourceName.orEmpty()

    override fun destroy() {
        stopRecording()
        System.exit(0)
    }
}
