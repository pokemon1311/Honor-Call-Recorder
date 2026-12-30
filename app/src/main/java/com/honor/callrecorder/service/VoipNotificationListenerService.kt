package com.honor.callrecorder.service

import android.app.Notification
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.honor.callrecorder.RecorderPrefs
import com.honor.callrecorder.SupportedVoipApps

/**
 * Detects active VoIP calls (WhatsApp, Viber, Telegram, Messenger, Instagram, Signal)
 * WITHOUT AccessibilityService — so banking apps never flag or block the app.
 * Includes a 45-second hard polling timeout if MODE_IN_COMMUNICATION is never entered,
 * and omits all caller names / notification contents from logcat to protect user privacy.
 */
class VoipNotificationListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "VoipNotifListener"
        private const val MAX_WAIT_FOR_COMMUNICATION_MS = 45_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var audioManager: AudioManager? = null
    private var activeCallKey: String? = null
    private var activeAppPkg: String? = null
    private var activeAppLabel: String? = null
    private var activeCallerName: String = ""
    private var callStartedSent: Boolean = false
    private var pollStartedElapsedMs: Long = 0L

    private val modePollRunnable = object : Runnable {
        override fun run() {
            val am = audioManager ?: return
            val appLabel = activeAppLabel ?: return

            if (am.mode == AudioManager.MODE_IN_COMMUNICATION) {
                if (!callStartedSent) {
                    callStartedSent = true
                    Log.i(TAG, "VoIP call connected ($appLabel)")
                    CallRecorderForegroundService.startForVoipCall(
                        this@VoipNotificationListenerService,
                        appLabel,
                        activeCallerName
                    )
                }
                handler.postDelayed(this, 1000L)
            } else if (!callStartedSent && activeCallKey != null) {
                val waitedMs = SystemClock.elapsedRealtime() - pollStartedElapsedMs
                if (waitedMs >= MAX_WAIT_FOR_COMMUNICATION_MS) {
                    Log.i(TAG, "VoIP notification did not enter communication mode within 45s; stopping poll")
                    resetTrackingState()
                } else {
                    handler.postDelayed(this, 1200L)
                }
            } else if (callStartedSent) {
                endActiveCall()
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        Log.i(TAG, "Notification listener connected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val appLabel = SupportedVoipApps.labelFor(pkg) ?: return
        if (!RecorderPrefs.isVoipMasterEnabled(this) || !RecorderPrefs.isVoipAppEnabled(this, pkg)) return

        val notif = sbn.notification ?: return
        if (!isCallNotification(notif, sbn.isOngoing)) return

        val callerName = extractCallerName(notif, appLabel)

        if (activeCallKey == sbn.key) {
            if (callerName.isNotBlank() && activeCallerName != callerName) {
                activeCallerName = callerName
                if (callStartedSent) {
                    CallRecorderForegroundService.updateVoipCallerName(this, callerName)
                }
            }
            return
        }

        Log.d(TAG, "Call notification detected for $pkg")
        activeCallKey = sbn.key
        activeAppPkg = pkg
        activeAppLabel = appLabel
        activeCallerName = callerName
        callStartedSent = false
        pollStartedElapsedMs = SystemClock.elapsedRealtime()

        if (audioManager == null) {
            audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        }
        handler.removeCallbacks(modePollRunnable)
        handler.postDelayed(modePollRunnable, 350L)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.key == activeCallKey) {
            Log.d(TAG, "Call notification cleared")
            activeCallKey = null
            handler.removeCallbacks(modePollRunnable)
            if (callStartedSent) {
                endActiveCall()
            } else {
                resetTrackingState()
            }
        }
    }

    private fun endActiveCall() {
        handler.removeCallbacks(modePollRunnable)
        if (callStartedSent) {
            CallRecorderForegroundService.notifyCallEnded(this)
        }
        resetTrackingState()
    }

    private fun resetTrackingState() {
        handler.removeCallbacks(modePollRunnable)
        callStartedSent = false
        activeCallKey = null
        activeAppPkg = null
        activeAppLabel = null
        activeCallerName = ""
        pollStartedElapsedMs = 0L
    }

    private fun isCallNotification(notif: Notification, isOngoing: Boolean): Boolean {
        if (notif.category == Notification.CATEGORY_CALL) return true
        if (isOngoing && notif.fullScreenIntent != null) return true
        val template = notif.extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.contains("CallStyle", ignoreCase = true)) return true
        return false
    }

    private fun extractCallerName(notif: Notification, appLabel: String): String {
        val extras = notif.extras ?: return ""
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        val ignoreWords = setOf(
            appLabel.lowercase(),
            "ongoing call", "voice call", "video call", "incoming call",
            "calling", "calling…", "ringing", "whatsapp call", "viber call",
            "poziv u toku", "dolazni poziv", "odlazni poziv", "glasovni poziv",
            "video poziv", "eingehender anruf", "laufender anruf"
        )

        for (c in listOf(title, text, subText)) {
            val cleaned = c.replace(Regex("[\\\\/:*?\"<>|@_]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.length >= 2 && cleaned.lowercase() !in ignoreWords &&
                !cleaned.lowercase().contains("calling") &&
                !cleaned.lowercase().contains("ongoing") &&
                !cleaned.lowercase().contains("poziv u toku")
            ) {
                return cleaned.take(40)
            }
        }
        return ""
    }

    override fun onDestroy() {
        resetTrackingState()
        super.onDestroy()
    }
}
