package com.honor.callrecorder.audio

import android.media.MediaRecorder

data class AudioSourceCandidate(
    val sourceInt: Int,
    val name: String
)

object AudioSourceOrder {

    val privilegedDefaultOrder = listOf(
        AudioSourceCandidate(MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL"),
        AudioSourceCandidate(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "VOICE_COMMUNICATION"),
        AudioSourceCandidate(MediaRecorder.AudioSource.VOICE_RECOGNITION, "VOICE_RECOGNITION"),
        AudioSourceCandidate(MediaRecorder.AudioSource.MIC, "MIC")
    )

    val unprivilegedFallbackOrder = listOf(
        AudioSourceCandidate(MediaRecorder.AudioSource.VOICE_RECOGNITION, "VOICE_RECOGNITION"),
        AudioSourceCandidate(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "VOICE_COMMUNICATION"),
        AudioSourceCandidate(MediaRecorder.AudioSource.MIC, "MIC")
    )

    /**
     * Promotes [preferredSource] to the front if it exists in [privilegedDefaultOrder],
     * while preserving deterministic fallback ordering for all remaining sources.
     */
    fun resolvePrivilegedOrder(preferredSource: Int): List<AudioSourceCandidate> {
        if (preferredSource < 0) return privilegedDefaultOrder
        val match = privilegedDefaultOrder.find { it.sourceInt == preferredSource } ?: return privilegedDefaultOrder
        return listOf(match) + privilegedDefaultOrder.filter { it.sourceInt != preferredSource }
    }
}
