package com.honor.callrecorder.service

import android.accessibilityservice.AccessibilityService
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.honor.callrecorder.RecorderPrefs
import com.honor.callrecorder.SupportedVoipApps

/**
 * Monitors foreground VoIP apps (WhatsApp, Viber, Telegram, Messenger, Instagram, Signal)
 * combined with AudioManager.MODE_IN_COMMUNICATION to automatically detect VoIP calls
 * and start/stop Honor Call Recorder cleanly.
 */
class CallAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CallA11ySvc"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var audioManager: AudioManager? = null
    private var activeVoipAppPkg: String? = null
    private var voipCallActive: Boolean = false
    private var polling = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            val am = audioManager ?: return
            val mode = am.mode
            val pkg = activeVoipAppPkg

            if (mode == AudioManager.MODE_IN_COMMUNICATION) {
                if (!voipCallActive && pkg != null &&
                    RecorderPrefs.isVoipMasterEnabled(this@CallAccessibilityService) &&
                    RecorderPrefs.isVoipAppEnabled(this@CallAccessibilityService, pkg)
                ) {
                    voipCallActive = true
                    val label = SupportedVoipApps.labelFor(pkg) ?: "VoIP"
                    Log.i(TAG, "VoIP call started in $label ($pkg)")
                    CallRecorderForegroundService.startForVoipCall(this@CallAccessibilityService, label)
                }
                handler.postDelayed(this, 1200L)
            } else {
                if (voipCallActive) {
                    voipCallActive = false
                    Log.i(TAG, "VoIP call ended (audio mode=$mode)")
                    CallRecorderForegroundService.notifyCallEnded(this@CallAccessibilityService)
                }
                polling = false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (SupportedVoipApps.labelFor(pkg) != null) {
            activeVoipAppPkg = pkg
            if (!polling && RecorderPrefs.isVoipMasterEnabled(this) && RecorderPrefs.isVoipAppEnabled(this, pkg)) {
                polling = true
                handler.removeCallbacks(pollRunnable)
                handler.postDelayed(pollRunnable, 600L)
            }
        }
    }

    override fun onInterrupt() {
        handler.removeCallbacks(pollRunnable)
        polling = false
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        polling = false
        super.onDestroy()
    }
}
