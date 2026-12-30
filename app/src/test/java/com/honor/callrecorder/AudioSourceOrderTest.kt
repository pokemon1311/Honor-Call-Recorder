package com.honor.callrecorder

import android.media.MediaRecorder
import com.honor.callrecorder.audio.AudioSourceOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioSourceOrderTest {

    @Test
    fun `default privileged order prioritizes VOICE_CALL modem audio first`() {
        val order = AudioSourceOrder.resolvePrivilegedOrder(-1)
        assertEquals(
            listOf("VOICE_CALL", "VOICE_COMMUNICATION", "VOICE_RECOGNITION", "MIC"),
            order.map { it.name }
        )
    }

    @Test
    fun `preferredSource promotes VOICE_COMMUNICATION for VoIP while keeping VOICE_CALL next`() {
        val order = AudioSourceOrder.resolvePrivilegedOrder(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        assertEquals(
            listOf("VOICE_COMMUNICATION", "VOICE_CALL", "VOICE_RECOGNITION", "MIC"),
            order.map { it.name }
        )
    }

    @Test
    fun `unknown preferredSource preserves default order without duplicates`() {
        val order = AudioSourceOrder.resolvePrivilegedOrder(9999)
        assertEquals(4, order.size)
        assertEquals("VOICE_CALL", order.first().name)
    }
}
