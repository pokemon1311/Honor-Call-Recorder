package com.honor.callrecorder.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import com.honor.callrecorder.shizuku.ShizukuBridge

class PhoneStateReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "PhoneStateReceiver"
        @Volatile
        private var lastNumber: String? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        if (!incomingNumber.isNullOrBlank()) {
            lastNumber = incomingNumber
        }

        // Never log phone numbers (PII)
        Log.d(TAG, "Phone state changed: $stateStr")
        when (stateStr) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                // Pre-warm Shizuku UserService while phone is ringing so recording starts immediately on answer
                ShizukuBridge.preWarm()
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                CallRecorderForegroundService.startForCall(context, lastNumber)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                lastNumber = null
                CallRecorderForegroundService.notifyCallEnded(context)
            }
        }
    }
}
