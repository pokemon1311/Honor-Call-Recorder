package com.honor.callrecorder

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VoipAppInfo(
    val packageName: String,
    val label: String
)

object SupportedVoipApps {
    val all = listOf(
        VoipAppInfo("com.whatsapp", "WhatsApp"),
        VoipAppInfo("com.viber.voip", "Viber"),
        VoipAppInfo("org.telegram.messenger", "Telegram"),
        VoipAppInfo("com.facebook.orca", "Messenger"),
        VoipAppInfo("com.instagram.android", "Instagram"),
        VoipAppInfo("org.thoughtcrime.securesms", "Signal")
    )

    fun labelFor(packageName: String): String? =
        all.find { it.packageName == packageName }?.label
}

data class RecordingUiState(
    val isInCall: Boolean = false,
    val isRecording: Boolean = false,
    val activeSource: String = "",
    val activePhoneNumber: String = "",
    val recordingStartTimeMs: Long = 0L,
    val lastError: String? = null
)

object RecorderPrefs {
    private const val PREF_NAME = "honor_call_recorder_prefs"
    private const val KEY_AUTO_RECORD = "auto_record_all"
    private const val KEY_SHOW_OVERLAY = "show_in_call_overlay"
    private const val KEY_VOIP_MASTER = "voip_master_enabled"
    private const val KEY_VOIP_PREFIX = "voip_app_"
    private const val KEY_ONBOARDING_DONE = "onboarding_wizard_completed_v1"
    private const val KEY_VOICE_ENHANCE = "voice_enhancement_dsp_enabled"
    private const val KEY_PLAYBACK_CLEAR_VOICE = "playback_clear_voice_eq"
    private const val KEY_PLAYBACK_BOOST_DB = "playback_loudness_boost_db"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun isOnboardingCompleted(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingCompleted(context: Context, completed: Boolean) {
        prefs(context).edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply()
    }

    fun isVoiceEnhancementEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOICE_ENHANCE, true)

    fun setVoiceEnhancementEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOICE_ENHANCE, enabled).apply()
    }

    fun isPlaybackClearVoiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PLAYBACK_CLEAR_VOICE, true)

    fun setPlaybackClearVoiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PLAYBACK_CLEAR_VOICE, enabled).apply()
    }

    fun getPlaybackBoostDb(context: Context): Int =
        prefs(context).getInt(KEY_PLAYBACK_BOOST_DB, 0)

    fun setPlaybackBoostDb(context: Context, boostDb: Int) {
        prefs(context).edit().putInt(KEY_PLAYBACK_BOOST_DB, boostDb).apply()
    }

    fun isAutoRecordEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_RECORD, true)

    fun setAutoRecordEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_RECORD, enabled).apply()
    }

    fun isOverlayEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_OVERLAY, true)

    fun setOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_OVERLAY, enabled).apply()
    }

    fun isVoipMasterEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOIP_MASTER, true)

    fun setVoipMasterEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOIP_MASTER, enabled).apply()
    }

    fun isVoipAppEnabled(context: Context, packageName: String): Boolean =
        prefs(context).getBoolean(KEY_VOIP_PREFIX + packageName, true)

    fun setVoipAppEnabled(context: Context, packageName: String, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOIP_PREFIX + packageName, enabled).apply()
    }
}

object RecordingStateHolder {
    private val _state = MutableStateFlow(RecordingUiState())
    val state: StateFlow<RecordingUiState> = _state.asStateFlow()

    fun update(transform: (RecordingUiState) -> RecordingUiState) {
        _state.value = transform(_state.value)
    }
}

class HonorRecorderApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.honor.callrecorder.shizuku.ShizukuBridge.init(this)
    }
}
