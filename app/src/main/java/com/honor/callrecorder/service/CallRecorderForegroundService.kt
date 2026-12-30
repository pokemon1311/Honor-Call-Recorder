package com.honor.callrecorder.service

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

class CallRecorderForegroundService : Service() {

    companion object {
        private const val TAG = "CallRecFgSvc"
        private const val CHANNEL_ID = "honor_call_recorder_channel"
        private const val NOTIF_ID = 1001

        const val ACTION_CALL_STARTED = "com.honor.callrecorder.ACTION_CALL_STARTED"
        const val ACTION_VOIP_CALL_STARTED = "com.honor.callrecorder.ACTION_VOIP_CALL_STARTED"
        const val ACTION_CALL_ENDED = "com.honor.callrecorder.ACTION_CALL_ENDED"
        const val ACTION_TOGGLE_RECORDING = "com.honor.callrecorder.ACTION_TOGGLE_RECORDING"
        const val ACTION_STOP_RECORDING = "com.honor.callrecorder.ACTION_STOP_RECORDING"
        const val EXTRA_PHONE_NUMBER = "extra_phone_number"
        const val EXTRA_APP_LABEL = "extra_app_label"

        fun startForCall(context: Context, number: String?) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_CALL_STARTED
                putExtra(EXTRA_PHONE_NUMBER, number.orEmpty())
            }
            context.startForegroundService(intent)
        }

        fun startForVoipCall(context: Context, appLabel: String) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_VOIP_CALL_STARTED
                putExtra(EXTRA_APP_LABEL, appLabel)
            }
            context.startForegroundService(intent)
        }

        fun toggleManualRecording(context: Context) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_TOGGLE_RECORDING
            }
            context.startForegroundService(intent)
        }

        fun notifyCallEnded(context: Context) {
            val intent = Intent(context, CallRecorderForegroundService::class.java).apply {
                action = ACTION_CALL_ENDED
            }
            context.startService(intent)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var fallbackRecorder: FallbackMicRecorder
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var overlayDot: View? = null
    private var overlayLabel: TextView? = null

    private var currentOutputFile: File? = null
    private var currentPhoneNumber: String = ""
    private var currentVoipLabel: String = ""
    private var preferredAudioSource: Int = MediaRecorder.AudioSource.VOICE_CALL
    private var internalMode: Boolean = false
    private var internalIncludeMic: Boolean = true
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

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
                return
            } catch (se: SecurityException) {
                // Started from background BroadcastReceiver without TOP/Accessibility exemption:
                // fall back to SPECIAL_USE (recording runs inside Shizuku uid=2000 process anyway).
                Log.w(TAG, "MICROPHONE FGS not eligible from background, using SPECIAL_USE: ${se.message}")
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
                return
            }
        }
        startForeground(NOTIF_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe(buildNotification(getString(R.string.notif_ready)))

        when (intent?.action) {
            ACTION_CALL_STARTED -> {
                val num = intent.getStringExtra(EXTRA_PHONE_NUMBER).orEmpty()
                if (num.isNotBlank()) currentPhoneNumber = num
                currentVoipLabel = ""
                preferredAudioSource = MediaRecorder.AudioSource.VOICE_CALL
                internalMode = false
                RecordingStateHolder.update { it.copy(isInCall = true, activePhoneNumber = currentPhoneNumber) }
                ShizukuBridge.refreshStatus()

                if (RecorderPrefs.isOverlayEnabled(this)) {
                    showOverlay()
                }
                if (RecorderPrefs.isAutoRecordEnabled(this) && !isRecording) {
                    // Brief delay so telephony audio routing settles into IN_CALL mode
                    mainHandler.postDelayed({
                        if (RecordingStateHolder.state.value.isInCall && !isRecording) {
                            startRecordingWhenReady(retriesLeft = 15)
                        }
                    }, 600L)
                }
            }

            ACTION_VOIP_CALL_STARTED -> {
                currentVoipLabel = intent.getStringExtra(EXTRA_APP_LABEL).orEmpty().ifBlank { "VoIP" }
                currentPhoneNumber = ""
                preferredAudioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION
                internalMode = true
                RecordingStateHolder.update { it.copy(isInCall = true, activePhoneNumber = currentVoipLabel) }
                ShizukuBridge.refreshStatus()

                if (RecorderPrefs.isOverlayEnabled(this)) {
                    showOverlay()
                }
                if (RecorderPrefs.isAutoRecordEnabled(this) && !isRecording) {
                    mainHandler.postDelayed({
                        if (RecordingStateHolder.state.value.isInCall && !isRecording) {
                            startRecordingWhenReady(retriesLeft = 15)
                        }
                    }, 500L)
                }
            }

            ACTION_TOGGLE_RECORDING -> {
                internalIncludeMic = intent.getBooleanExtra("extra_include_mic", true)
                if (isRecording) {
                    stopRecordingInternal()
                    if (!RecordingStateHolder.state.value.isInCall) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } else {
                    if (!RecordingStateHolder.state.value.isInCall) {
                        internalMode = true
                    }
                    ShizukuBridge.refreshStatus()
                    startRecordingWhenReady(retriesLeft = 12)
                }
            }

            ACTION_STOP_RECORDING -> {
                stopRecordingInternal()
            }

            ACTION_CALL_ENDED -> {
                stopRecordingInternal()
                hideOverlay()
                currentPhoneNumber = ""
                RecordingStateHolder.update {
                    it.copy(isInCall = false, isRecording = false, activeSource = "", activePhoneNumber = "")
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        return START_NOT_STICKY
    }

    /**
     * On cold process start (when MagicOS killed our idle app in background),
     * Shizuku.bindUserService() takes ~200-800ms to connect. Wait up to 3s for
     * ShizukuRecorderService before starting so we always get native VOICE_CALL audio.
     */
    private fun startRecordingWhenReady(retriesLeft: Int) {
        if (isRecording) return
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

    private fun startRecordingInternal() {
        if (isRecording) return
        val internalLabel = when {
            currentVoipLabel.isNotBlank() -> currentVoipLabel
            currentPhoneNumber.isNotBlank() -> currentPhoneNumber
            else -> null
        }
        var outFile = if (internalMode) {
            RecordingRepository.buildInternalOutputFile(internalLabel)
        } else if (currentVoipLabel.isNotBlank()) {
            RecordingRepository.buildVoipOutputFile(currentVoipLabel)
        } else {
            RecordingRepository.buildOutputFile(this, currentPhoneNumber)
        }
        currentOutputFile = outFile

        var result = ""
        usingShizuku = false

        val shizukuSvc = ShizukuBridge.getService()
        if (internalMode) {
            if (shizukuSvc != null) {
                try {
                    result = shizukuSvc.startInternalCapture(outFile.absolutePath, internalIncludeMic)
                    if (!result.startsWith("ERROR:")) {
                        usingShizuku = true
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Shizuku startInternalCapture failed: ${t.message}")
                    result = "ERROR:${t.message}"
                }
            } else {
                result = "ERROR:Shizuku nije povezan"
            }
            if (!usingShizuku) {
                Log.w(TAG, "Internal capture failed ($result), falling back to call/mic recorder")
                if (outFile.exists() && outFile.length() < 44) outFile.delete()
                outFile = if (currentVoipLabel.isNotBlank()) {
                    RecordingRepository.buildVoipOutputFile(currentVoipLabel)
                } else {
                    RecordingRepository.buildOutputFile(this, currentPhoneNumber)
                }
                currentOutputFile = outFile
            }
        }
        if (shizukuSvc != null) {
            try {
                if (!usingShizuku) {
                    result = shizukuSvc.startRecording(outFile.absolutePath, preferredAudioSource)
                    if (!result.startsWith("ERROR:")) {
                        usingShizuku = true
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Shizuku startRecording failed: ${t.message}")
                result = "ERROR:${t.message}"
            }
        }

        if (!usingShizuku) {
            result = fallbackRecorder.start(outFile.absolutePath)
        }

        if (result.startsWith("ERROR:")) {
            Log.e(TAG, "Recording failed: $result")
            RecordingStateHolder.update { it.copy(isRecording = false, lastError = result) }
            updateNotification(getString(R.string.notif_error, result.removePrefix("ERROR:")))
        } else {
            isRecording = true
            activeSource = result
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

    private fun stopRecordingInternal() {
        if (!isRecording) return
        mainHandler.removeCallbacks(timerRunnable)

        if (usingShizuku) {
            try {
                ShizukuBridge.getService()?.stopRecording()
            } catch (_: Throwable) {
            }
        } else {
            fallbackRecorder.stop()
        }

        isRecording = false
        usingShizuku = false
        activeSource = ""
        recordingStartMs = 0L

        currentOutputFile?.let { file ->
            if (file.exists() && file.length() > 0) {
                RecordingRepository.scanMediaFile(this, file)
            } else {
                file.delete()
            }
        }
        currentOutputFile = null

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

        // Draggable + clickable Honor pill button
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
                        if (isRecording) stopRecordingInternal() else startRecordingWhenReady(10)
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
            Log.w(TAG, "Overlay addView failed: ${t.message}")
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
        stopRecordingInternal()
        hideOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
