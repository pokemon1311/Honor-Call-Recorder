package com.honor.callrecorder.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.honor.callrecorder.MainActivity
import com.honor.callrecorder.R
import com.honor.callrecorder.RecorderPrefs
import com.honor.callrecorder.RecordingStateHolder
import com.honor.callrecorder.audio.FallbackMicRecorder
import com.honor.callrecorder.data.RecordingRepository
import com.honor.callrecorder.shizuku.ShizukuBridge
import rikka.shizuku.Shizuku
import java.io.File
import java.util.Locale

sealed interface CallSession {
    data object Idle : CallSession
    data class Gsm(val phoneNumber: String) : CallSession
    data class Voip(val appLabel: String, val callerName: String) : CallSession
    data class Manual(val includeMic: Boolean) : CallSession
}

class CallRecorderForegroundService : Service() {

    companion object {
        private const val TAG = "CallRecFgSvc"
        private const val CHANNEL_ID = "honor_call_recorder_channel"
        private const val NOTIF_ID = 1001

        const val ACTION_CALL_STARTED = "com.honor.callrecorder.ACTION_CALL_STARTED"
        const val ACTION_VOIP_CALL_STARTED = "com.honor.callrecorder.ACTION_VOIP_CALL_STARTED"
        const val ACTION_VOIP_CALLER_UPDATED = "com.honor.callrecorder.ACTION_VOIP_CALLER_UPDATED"
        const val ACTION_CALL_ENDED = "com.honor.callrecorder.ACTION_CALL_ENDED"
        const val ACTION_TOGGLE_RECORDING = "com.honor.callrecorder.ACTION_TOGGLE_RECORDING"
        const val ACTION_STOP_RECORDING = "com.honor.callrecorder.ACTION_STOP_RECORDING"
        const val EXTRA_PHONE_NUMBER = "extra_phone_number"
        const val EXTRA_APP_LABEL = "extra_app_label"
        const val EXTRA_CALLER_NAME = "extra_caller_name"

        private fun startForegroundServiceSafely(context: Context, intent: Intent) {
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                    Log.e(TAG, "FGS start blocked by Android background policy: ${e.message}")
                } else {
                    Log.e(TAG, "Failed to start CallRecorderForegroundService: ${e.javaClass.simpleName}: ${e.message}")
                }
                RecordingStateHolder.update {
                    it.copy(isRecording = false, lastError = "ERROR:${e.javaClass.simpleName}")
                }
            }
        }

        private fun startServiceSafely(context: Context, intent: Intent) {
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "startService ignored (${intent.action}): ${e.javaClass.simpleName}")
            }
        }

        fun startForCall(context: Context, number: String?) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_CALL_STARTED
                putExtra(EXTRA_PHONE_NUMBER, number.orEmpty())
            }
            startForegroundServiceSafely(context, intent)
        }

        fun startForVoipCall(context: Context, appLabel: String, callerName: String = "") {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_VOIP_CALL_STARTED
                putExtra(EXTRA_APP_LABEL, appLabel)
                putExtra(EXTRA_CALLER_NAME, callerName)
            }
            startForegroundServiceSafely(context, intent)
        }

        fun updateVoipCallerName(context: Context, callerName: String) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_VOIP_CALLER_UPDATED
                putExtra(EXTRA_CALLER_NAME, callerName)
            }
            startServiceSafely(context, intent)
        }

        fun toggleManualRecording(context: Context) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_TOGGLE_RECORDING
            }
            startForegroundServiceSafely(context, intent)
        }

        fun notifyCallEnded(context: Context) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_CALL_ENDED
            }
            startServiceSafely(context, intent)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var fallbackRecorder: FallbackMicRecorder
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var overlayDot: View? = null
    private var overlayLabel: TextView? = null

    private var session: CallSession = CallSession.Idle
    private var currentOutputFile: File? = null
    private var usingShizuku: Boolean = false
    private var isRecording: Boolean = false
    private var activeSource: String = ""
    private var recordingStartMs: Long = 0L

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (isRecording) {
                updateOverlayVisuals()
                mainHandler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fallbackRecorder = FallbackMicRecorder(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    private fun startForegroundSafe(notification: Notification): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
                return true
            } catch (se: Exception) {
                Log.w(TAG, "MICROPHONE FGS not eligible from background, trying fallback: ${se.javaClass.simpleName}")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    return try {
                        ServiceCompat.startForeground(
                            this,
                            NOTIF_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        )
                        true
                    } catch (e2: Exception) {
                        Log.e(TAG, "SPECIAL_USE FGS start failed: ${e2.javaClass.simpleName}: ${e2.message}")
                        false
                    }
                }
            }
        }
        return try {
            startForeground(NOTIF_ID, notification)
            true
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundSafe(buildNotification(getString(R.string.notif_ready)))) {
            RecordingStateHolder.update { it.copy(isRecording = false, lastError = "ERROR:FGS_BLOCKED") }
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_CALL_STARTED -> {
                val num = intent.getStringExtra(EXTRA_PHONE_NUMBER).orEmpty()
                val existing = session

                // Ignore duplicate OFFHOOK (e.g. call waiting) when already in a GSM session
                if (existing is CallSession.Gsm && isRecording) {
                    if (existing.phoneNumber.isBlank() && num.isNotBlank()) {
                        session = CallSession.Gsm(num)
                    }
                    return START_NOT_STICKY
                }

                // If a VoIP or Manual session was recording, cleanly finalize it before GSM takes over
                if (isRecording) {
                    stopRecordingInternal(resetSession = true)
                }

                session = CallSession.Gsm(num)
                RecordingStateHolder.update { it.copy(isInCall = true, activePhoneNumber = num) }
                ShizukuBridge.refreshStatus()

                if (RecorderPrefs.isOverlayEnabled(this)) {
                    showOverlay()
                }
                if (RecorderPrefs.isAutoRecordEnabled(this) && !isRecording) {
                    // Faster start (250ms) when Shizuku was pre-warmed on RINGING; 550ms otherwise
                    val delayMs = if (ShizukuBridge.getService() != null) 250L else 550L
                    mainHandler.postDelayed({
                        if (session is CallSession.Gsm && !isRecording) {
                            startRecordingWhenReady(retriesLeft = 15)
                        }
                    }, delayMs)
                }
            }

            ACTION_VOIP_CALL_STARTED -> {
                // Do not let a background VoIP notification clobber an active GSM phone call
                if (session is CallSession.Gsm) {
                    return START_NOT_STICKY
                }
                if (session is CallSession.Voip && isRecording) {
                    return START_NOT_STICKY
                }
                if (isRecording) {
                    stopRecordingInternal(resetSession = true)
                }

                val appLabel = intent.getStringExtra(EXTRA_APP_LABEL).orEmpty().ifBlank { "VoIP" }
                val callerName = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty().trim()
                session = CallSession.Voip(appLabel, callerName)

                val uiLabel = if (callerName.isNotBlank()) "$appLabel • $callerName" else appLabel
                RecordingStateHolder.update { it.copy(isInCall = true, activePhoneNumber = uiLabel) }
                ShizukuBridge.refreshStatus()

                if (RecorderPrefs.isOverlayEnabled(this)) {
                    showOverlay()
                }
                if (RecorderPrefs.isAutoRecordEnabled(this) && !isRecording) {
                    val delayMs = 150L
                    mainHandler.postDelayed({
                        if (session is CallSession.Voip && !isRecording) {
                            startRecordingWhenReady(retriesLeft = 10)
                        }
                    }, delayMs)
                }
            }

            ACTION_VOIP_CALLER_UPDATED -> {
                val updated = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty().trim()
                val cur = session
                if (cur is CallSession.Voip && updated.isNotBlank() && cur.callerName.isBlank()) {
                    session = cur.copy(callerName = updated)
                    RecordingStateHolder.update { it.copy(activePhoneNumber = "${cur.appLabel} • $updated") }
                }
            }

            ACTION_TOGGLE_RECORDING -> {
                val includeMic = intent.getBooleanExtra("extra_include_mic", true)
                if (isRecording) {
                    val wasInCall = session is CallSession.Gsm || session is CallSession.Voip
                    stopRecordingInternal(resetSession = !wasInCall)
                    if (!wasInCall) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } else {
                    if (session is CallSession.Idle) {
                        session = CallSession.Manual(includeMic)
                    }
                    ShizukuBridge.refreshStatus()
                    startRecordingWhenReady(retriesLeft = 12)
                }
            }

            ACTION_STOP_RECORDING -> {
                val wasInCall = session is CallSession.Gsm || session is CallSession.Voip
                stopRecordingInternal(resetSession = !wasInCall)
            }

            ACTION_CALL_ENDED -> {
                mainHandler.removeCallbacksAndMessages(null)
                stopRecordingInternal(resetSession = true)
                hideOverlay()
                RecordingStateHolder.update {
                    it.copy(isInCall = false, isRecording = false, activeSource = "", activePhoneNumber = "")
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        return START_NOT_STICKY
    }

    private fun startRecordingWhenReady(retriesLeft: Int) {
        if (isRecording || session is CallSession.Idle) return
        val shizukuReady = ShizukuBridge.getService() != null
        val shizukuAvailableToConnect = try {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!shizukuReady && shizukuAvailableToConnect && retriesLeft > 0) {
            ShizukuBridge.refreshStatus()
            mainHandler.postDelayed({
                startRecordingWhenReady(retriesLeft - 1)
            }, 200L)
            return
        }
        startRecordingInternal()
    }

    private fun startRecordingInternal(allowRetry: Boolean = true) {
        if (isRecording) return
        val currentSession = session
        if (currentSession is CallSession.Idle) return

        val useInternalCapture = currentSession is CallSession.Voip || currentSession is CallSession.Manual
        val includeMic = when (currentSession) {
            is CallSession.Manual -> currentSession.includeMic
            else -> true
        }
        val enhanceVoice = RecorderPrefs.isVoiceEnhancementEnabled(this)
        val preferredAudioSource = when (currentSession) {
            is CallSession.Gsm -> MediaRecorder.AudioSource.VOICE_CALL
            else -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
        }

        var outFile = buildFileForSession(currentSession, internalWav = useInternalCapture)
        currentOutputFile = outFile

        var result = ""
        usingShizuku = false

        val shizukuSvc = ShizukuBridge.getService()
        if (useInternalCapture) {
            if (shizukuSvc != null) {
                try {
                    result = shizukuSvc.startInternalCaptureWithDsp(outFile.absolutePath, includeMic, enhanceVoice)
                    if (!result.startsWith("ERROR:")) {
                        usingShizuku = true
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Shizuku startInternalCaptureWithDsp failed: ${t.javaClass.simpleName}")
                    result = "ERROR:${t.message}"
                }
            } else {
                result = "ERROR:Shizuku not connected"
            }

            if (!usingShizuku && shizukuSvc != null) {
                // Shizuku is running, but internal AudioPolicy failed -> try privileged MediaRecorder (.m4a)
                cleanupInvalidFile(outFile)
                outFile = buildFileForSession(currentSession, internalWav = false)
                currentOutputFile = outFile
                try {
                    result = shizukuSvc.startRecording(outFile.absolutePath, preferredAudioSource)
                    if (!result.startsWith("ERROR:")) {
                        usingShizuku = true
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Shizuku VoIP MediaRecorder fallback failed: ${t.javaClass.simpleName}")
                    result = "ERROR:${t.message}"
                }
            }
        } else if (shizukuSvc != null) {
            // GSM session with Shizuku -> native modem VOICE_CALL (.m4a)
            try {
                result = shizukuSvc.startRecording(outFile.absolutePath, preferredAudioSource)
                if (!result.startsWith("ERROR:")) {
                    usingShizuku = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Shizuku GSM startRecording failed: ${t.javaClass.simpleName}")
                result = "ERROR:${t.message}"
            }
        }

        // Non-Shizuku fallback path (e.g. Huawei EMUI without Wireless Debugging)
        if (!usingShizuku) {
            if (useInternalCapture) {
                // VoIP / Manual without Shizuku: use resilient AudioRecord PCM -> .wav with DSP
                // so concurrent WhatsApp mic capture never corrupts MPEG4Writer with stop failed -1007!
                if (!outFile.extension.equals("wav", ignoreCase = true)) {
                    cleanupInvalidFile(outFile)
                    outFile = buildFileForSession(currentSession, internalWav = true)
                    currentOutputFile = outFile
                }
                result = fallbackRecorder.startWavPcm(outFile.absolutePath, enhanceVoice)
                if (result.startsWith("ERROR:")) {
                    cleanupInvalidFile(outFile)
                    outFile = buildFileForSession(currentSession, internalWav = false)
                    currentOutputFile = outFile
                    result = fallbackRecorder.start(outFile.absolutePath)
                }
            } else {
                // GSM without Shizuku: prefer .m4a for Honor @ Call Log integration, fallback to .wav PCM
                result = fallbackRecorder.start(outFile.absolutePath)
                if (result.startsWith("ERROR:")) {
                    cleanupInvalidFile(outFile)
                    outFile = File(outFile.parentFile, "${outFile.nameWithoutExtension}.wav")
                    currentOutputFile = outFile
                    result = fallbackRecorder.startWavPcm(outFile.absolutePath, enhanceVoice)
                }
            }
        }

        if (result.startsWith("ERROR:")) {
            Log.e(TAG, "Recording failed: $result")
            cleanupInvalidFile(outFile)
            currentOutputFile = null
            if (allowRetry && (currentSession is CallSession.Gsm || currentSession is CallSession.Voip)) {
                Log.i(TAG, "Scheduling 700ms audio-route retry for active call")
                mainHandler.postDelayed({
                    if (!isRecording && session !is CallSession.Idle) {
                        startRecordingInternal(allowRetry = false)
                    }
                }, 700L)
                return
            }
            if (currentSession is CallSession.Manual) {
                session = CallSession.Idle
            }
            RecordingStateHolder.update { it.copy(isRecording = false, lastError = result) }
            updateOverlayVisuals()
            updateNotification(getString(R.string.notif_error, result.removePrefix("ERROR:")))
        } else {
            isRecording = true
            activeSource = result
            RecordingRepository.recordAudioQuality(this, outFile.name, isHd = usingShizuku)
            recordingStartMs = System.currentTimeMillis()
            RecordingStateHolder.update {
                it.copy(
                    isRecording = true,
                    activeSource = result,
                    recordingStartTimeMs = recordingStartMs,
                    lastError = null
                )
            }
            val label = when {
                result == "VOICE_CALL" -> getString(R.string.notif_recording_modem)
                else -> getString(R.string.notif_recording_source, result)
            }
            updateNotification(label)
            updateOverlayVisuals()
            mainHandler.removeCallbacks(timerRunnable)
            mainHandler.postDelayed(timerRunnable, 1000L)
        }
    }

    private fun buildFileForSession(s: CallSession, internalWav: Boolean): File {
        return when (s) {
            is CallSession.Gsm -> RecordingRepository.buildOutputFile(this, s.phoneNumber)
            is CallSession.Voip -> if (internalWav) {
                RecordingRepository.buildInternalOutputFile(s.appLabel, s.callerName)
            } else {
                RecordingRepository.buildVoipOutputFile(s.appLabel, s.callerName)
            }
            is CallSession.Manual -> if (internalWav) {
                RecordingRepository.buildInternalOutputFile(null)
            } else {
                RecordingRepository.buildOutputFile(this, null)
            }
            is CallSession.Idle -> RecordingRepository.buildOutputFile(this, null)
        }
    }

    private fun cleanupInvalidFile(file: File?) {
        file ?: return
        if (!file.exists()) return
        val minValidBytes = if (file.extension.equals("wav", ignoreCase = true)) 45L else 1L
        if (file.length() < minValidBytes) {
            file.delete()
        }
    }

    private fun stopRecordingInternal(resetSession: Boolean = true) {
        mainHandler.removeCallbacks(timerRunnable)
        if (isRecording) {
            if (usingShizuku) {
                try {
                    ShizukuBridge.getService()?.stopRecording()
                } catch (_: Throwable) {
                }
            } else {
                fallbackRecorder.stop()
            }
        }

        val endedSession = session
        val wasHd = usingShizuku
        isRecording = false
        usingShizuku = false
        activeSource = ""
        recordingStartMs = 0L

        currentOutputFile?.let { file ->
            cleanupInvalidFile(file)
            if (file.exists()) {
                var finalFile = file
                // If caller name arrived slightly after VoIP recording started, rename placeholder stem cleanly
                if (endedSession is CallSession.Voip && endedSession.callerName.isNotBlank()) {
                    val stem = file.nameWithoutExtension
                    if (stem.contains("_Snimak_") || stem.contains("_Poziv_")) {
                        val ts = stem.substringAfterLast('_')
                        val newBase = RecordingRepository.formatVoipBaseName(
                            endedSession.appLabel,
                            endedSession.callerName,
                            ts
                        )
                        val renamed = File(file.parentFile, "$newBase.${file.extension}")
                        if (!renamed.exists() && file.renameTo(renamed)) {
                            finalFile = renamed
                            RecordingRepository.recordAudioQuality(this, finalFile.name, isHd = wasHd)
                        }
                    }
                }
                RecordingRepository.scanMediaFile(this, finalFile)
            }
        }
        currentOutputFile = null

        if (resetSession) {
            session = CallSession.Idle
        }

        RecordingStateHolder.update {
            it.copy(isRecording = false, activeSource = "", recordingStartTimeMs = 0L)
        }
        updateOverlayVisuals()
        updateNotification(getString(R.string.notif_saved))
    }

    private fun showOverlay() {
        if (overlayView != null) return
        if (!Settings.canDrawOverlays(this)) return

        val density = resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val padV = (9 * density).toInt()
        val dotSize = (10 * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24 * density
                setColor(Color.parseColor("#E61C1C1E"))
                setStroke((1 * density).toInt(), Color.parseColor("#33FFFFFF"))
            }
            elevation = 8 * density
        }

        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                marginEnd = (8 * density).toInt()
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF3B30"))
            }
        }

        val label = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            text = getString(R.string.overlay_record)
        }

        container.addView(dot)
        container.addView(label)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (16 * density).toInt()
            y = (180 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (initialTouchX - event.rawX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        try {
                            windowManager?.updateViewLayout(container, params)
                        } catch (_: Throwable) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (isRecording) {
                            val wasInCall = session is CallSession.Gsm || session is CallSession.Voip
                            stopRecordingInternal(resetSession = !wasInCall)
                        } else {
                            if (session is CallSession.Idle) {
                                session = CallSession.Manual(includeMic = true)
                            }
                            startRecordingWhenReady(10)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager?.addView(container, params)
            overlayView = container
            overlayDot = dot
            overlayLabel = label
            updateOverlayVisuals()
        } catch (t: Throwable) {
            Log.w(TAG, "Overlay addView failed: ${t.javaClass.simpleName}")
        }
    }

    private fun updateOverlayVisuals() {
        val label = overlayLabel ?: return
        val dot = overlayDot ?: return
        if (isRecording) {
            val elapsedSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).coerceAtLeast(0L)
            val timeStr = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
            val badge = when {
                activeSource == "VOICE_CALL" -> "HD"
                activeSource.startsWith("INTERNAL") -> "INT"
                else -> "MIC"
            }
            label.text = "$timeStr • $badge"
            (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#FF3B30"))
            dot.alpha = if (elapsedSec % 2L == 0L) 1f else 0.45f
        } else {
            label.text = getString(R.string.overlay_record)
            (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#007DFF"))
            dot.alpha = 1f
        }
    }

    private fun hideOverlay() {
        overlayView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Throwable) {
            }
        }
        overlayView = null
        overlayDot = null
        overlayLabel = null
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setSound(null, null)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_honor)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        stopRecordingInternal(resetSession = true)
        hideOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
