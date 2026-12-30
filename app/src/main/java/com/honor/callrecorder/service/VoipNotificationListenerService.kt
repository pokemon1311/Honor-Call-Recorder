package com.honor.callrecorder.service

import android.app.Notification
import android.media.AudioManager
import android.os.Build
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
 * - Uses instant AudioManager.OnModeChangedListener on Android 12+ (0ms delay on Huawei EMUI 12 & MagicOS!)
 *   paired with fast 350ms fallback polling bounded by a 45-second hard timeout.
 * - Debounces brief mode dips (earpiece <-> speaker <-> Bluetooth transitions) so active VoIP recordings
 *   are never cut off prematurely.
 */
class VoipNotificationListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "VoipNotifListener"
        private const val MAX_WAIT_FOR_COMMUNICATION_MS = 45_000L
        private const val END_DEBOUNCE_TICKS = 3
    }

    private val handler = Handler(Looper.getMainLooper())
    private var audioManager: AudioManager? = null
    private var modeListenerRegistered: Boolean = false
    private var activeCallKey: String? = null
    private var activeAppPkg: String? = null
    private var activeAppLabel: String? = null
    private var activeCallerName: String = ""
    private var callStartedSent: Boolean = false
    private var pollStartedElapsedMs: Long = 0L
    private var nonCommTicksWhileActive: Int = 0

    private val modeChangedListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnModeChangedListener { mode ->
            handler.post {
                if (activeCallKey != null && isVoipCommunicationMode(mode)) {
                    nonCommTicksWhileActive = 0
                    triggerVoipStartIfNeeded()
                }
            }
        }
    } else {
        null
    }

    private fun isVoipCommunicationMode(mode: Int): Boolean {
        if (mode == AudioManager.MODE_IN_COMMUNICATION) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            mode == AudioManager.MODE_COMMUNICATION_REDIRECT
        ) {
            return true
        }
        return false
    }

    private fun triggerVoipStartIfNeeded() {
        val appLabel = activeAppLabel ?: return
        if (!callStartedSent) {
            callStartedSent = true
            nonCommTicksWhileActive = 0
            Log.i(TAG, "VoIP call connected ($appLabel)")
            CallRecorderForegroundService.startForVoipCall(
                this@VoipNotificationListenerService,
                appLabel,
                activeCallerName
            )
        }
    }

    private val modePollRunnable = object : Runnable {
        override fun run() {
            val am = audioManager ?: return
            if (activeAppLabel == null) return

            if (isVoipCommunicationMode(am.mode)) {
                nonCommTicksWhileActive = 0
                triggerVoipStartIfNeeded()
                handler.postDelayed(this, 800L)
            } else if (!callStartedSent && activeCallKey != null) {
                val waitedMs = SystemClock.elapsedRealtime() - pollStartedElapsedMs
                if (waitedMs >= MAX_WAIT_FOR_COMMUNICATION_MS) {
                    Log.i(TAG, "VoIP notification did not enter communication mode within 45s; stopping poll")
                    resetTrackingState()
                } else {
                    handler.postDelayed(this, 350L)
                }
            } else if (callStartedSent) {
                // Debounce brief AudioManager mode transitions (e.g. toggling speakerphone on EMUI)
                nonCommTicksWhileActive++
                if (nonCommTicksWhileActive >= END_DEBOUNCE_TICKS) {
                    endActiveCall()
                } else {
                    handler.postDelayed(this, 600L)
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager = am
        registerModeListenerIfSupported(am)
        Log.i(TAG, "Notification listener connected")
    }

    private fun registerModeListenerIfSupported(am: AudioManager) {
        if (modeListenerRegistered) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = modeChangedListener as? AudioManager.OnModeChangedListener ?: return
            runCatching {
                am.addOnModeChangedListener(mainExecutor, listener)
                modeListenerRegistered = true
            }
        }
    }

    private fun unregisterModeListenerIfSupported() {
        if (!modeListenerRegistered) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = audioManager ?: return
            val listener = modeChangedListener as? AudioManager.OnModeChangedListener ?: return
            runCatching {
                am.removeOnModeChangedListener(listener)
            }
        }
        modeListenerRegistered = false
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
            // Also check immediately in case mode switched right as notification updated to "Ongoing call"
            val am = audioManager
            if (!callStartedSent && am != null && isVoipCommunicationMode(am.mode)) {
                triggerVoipStartIfNeeded()
            }
            return
        }

        // If already recording a call from the same VoIP app and it swapped notification IDs (ringing -> ongoing), keep recording!
        if (callStartedSent && activeAppPkg == pkg) {
            activeCallKey = sbn.key
            if (callerName.isNotBlank() && activeCallerName.isBlank()) {
                activeCallerName = callerName
                CallRecorderForegroundService.updateVoipCallerName(this, callerName)
            }
            return
        }

        Log.d(TAG, "Call notification detected for $pkg")
        activeCallKey = sbn.key
        activeAppPkg = pkg
        activeAppLabel = appLabel
        activeCallerName = callerName
        callStartedSent = false
        nonCommTicksWhileActive = 0
        pollStartedElapsedMs = SystemClock.elapsedRealtime()

        val am = audioManager ?: (getSystemService(AUDIO_SERVICE) as AudioManager).also { audioManager = it }
        registerModeListenerIfSupported(am)

        handler.removeCallbacks(modePollRunnable)
        if (isVoipCommunicationMode(am.mode)) {
            triggerVoipStartIfNeeded()
            handler.postDelayed(modePollRunnable, 800L)
        } else {
            handler.postDelayed(modePollRunnable, 200L)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.key == activeCallKey) {
            val am = audioManager
            // Wait 700ms before ending in case WhatsApp is merely replacing its "Calling" notification with "Ongoing call"!
            val removedKey = sbn.key
            handler.postDelayed({
                if (activeCallKey == removedKey) {
                    if (callStartedSent && am != null && isVoipCommunicationMode(am.mode)) {
                        // Call audio is STILL in communication mode -> keep polling until mode exits!
                        handler.removeCallbacks(modePollRunnable)
                        handler.postDelayed(modePollRunnable, 600L)
                    } else if (callStartedSent) {
                        endActiveCall()
                    } else {
                        resetTrackingState()
                    }
                }
            }, 700L)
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
        nonCommTicksWhileActive = 0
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
        unregisterModeListenerIfSupported()
        resetTrackingState()
        super.onDestroy()
    }
}
