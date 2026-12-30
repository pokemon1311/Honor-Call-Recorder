package com.honor.callrecorder

import com.honor.callrecorder.audio.VoiceAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VoiceAudioProcessorTest {

    @Test
    fun `downmixStereoToMono preserves exact frame count and 1x pitch without half-speed bug`() {
        // 4 stereo frames = 8 interleaved shorts: (1000, 3000), (-2000, -4000), (500, -500), (12000, 12000)
        val stereo = shortArrayOf(1000, 3000, -2000, -4000, 500, -500, 12000, 12000)
        val mono = ShortArray(4)
        val frames = VoiceAudioProcessor.downmixStereoToMono(stereo, stereo.size, mono)

        assertEquals(4, frames)
        assertEquals(2000.toShort(), mono[0])
        assertEquals((-3000).toShort(), mono[1])
        assertEquals(0.toShort(), mono[2])
        assertEquals(12000.toShort(), mono[3])
    }

    @Test
    fun `high-pass filter removes DC offset and low-frequency rumble while boosting quiet speech`() {
        val sr = 48000
        val proc = VoiceAudioProcessor(sampleRateHz = sr, enableEnhancement = true)

        // 1) Pure DC offset (4000) should settle near 0 after high-pass + noise gate
        val dc = ShortArray(4800) { 4000 }
        proc.processMonoInPlace(dc, dc.size)
        val tailAvgDc = dc.takeLast(400).map { abs(it.toInt()) }.average()
        assertTrue("Expected DC offset to be filtered out, got $tailAvgDc", tailAvgDc < 50.0)

        // 2) Quiet 1000 Hz speech-band sine wave (amplitude 2500) should be preserved and boosted cleanly
        val speechProc = VoiceAudioProcessor(sampleRateHz = sr, enableEnhancement = true)
        val quietTone = ShortArray(9600) { i ->
            (2500.0 * sin(2.0 * PI * 1000.0 * i / sr)).toInt().toShort()
        }
        speechProc.processMonoInPlace(quietTone, quietTone.size)
        val peakOut = quietTone.takeLast(2400).maxOf { abs(it.toInt()) }
        assertTrue("Expected quiet 1kHz voice tone to be boosted above 3500, got $peakOut", peakOut > 3500)
        assertTrue("Expected output to remain well below clipping, got $peakOut", peakOut < 32650)
    }

    @Test
    fun `softLimit prevents harsh clipping when two loud speakers talk simultaneously`() {
        val mixed = VoiceAudioProcessor.mixMonoSamples(25000, 25000)
        assertTrue(mixed in 25600..32650)

        val mixedNeg = VoiceAudioProcessor.mixMonoSamples(-28000, -28000)
        assertTrue(mixedNeg in -32650..-25600)
    }
}
