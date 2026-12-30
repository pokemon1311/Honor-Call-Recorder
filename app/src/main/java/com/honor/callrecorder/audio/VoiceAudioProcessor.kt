package com.honor.callrecorder.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin real-time 16-bit PCM voice enhancement & mixing processor:
 * 1. 2nd-order Butterworth High-Pass Filter (~115 Hz) removes low-frequency rumble, DC offset,
 *    wind/handling thumps, and road hum where human speech has no intelligibility energy.
 * 2. Smooth envelope Noise Gate attenuates stationary room/line hiss during speech pauses
 *    without clipping word onsets.
 * 3. Independent Automatic Gain Leveler (AGC) boosts quiet far-end callers (e.g. low earpiece volume)
 *    to a clear conversational level before mixing.
 * 4. Soft-knee saturating mixer combines system (caller) + microphone streams cleanly without
 *    harsh digital clipping when both parties speak simultaneously.
 */
class VoiceAudioProcessor(
    sampleRateHz: Int,
    private val enableEnhancement: Boolean = true,
    targetPeak: Float = 15500f,
    maxGain: Float = 3.4f
) {
    // Biquad 2nd-order Butterworth High-Pass Filter @ 115 Hz
    private val b0: Float
    private val b1: Float
    private val b2: Float
    private val a1: Float
    private val a2: Float

    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    // Smooth RMS/peak follower for AGC + soft noise gate
    private var env = 0f
    private var currentGain = 1.0f
    private val targetLevel = targetPeak.coerceIn(6000f, 24000f)
    private val gainCap = maxGain.coerceIn(1.0f, 6.0f)

    // Gate threshold (~ -46 dBFS) with gentle 0.32x floor (-10 dB) so audio still sounds natural
    private val gateThreshold = 165f
    private var gateGain = 1.0f

    init {
        val sr = sampleRateHz.coerceAtLeast(8000).toDouble()
        val cutoffHz = 115.0
        val w0 = 2.0 * PI * cutoffHz / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / sqrt(2.0) // Butterworth Q = 1/sqrt(2)

        val a0 = 1.0 + alpha
        b0 = (((1.0 + cosW0) / 2.0) / a0).toFloat()
        b1 = ((-(1.0 + cosW0)) / a0).toFloat()
        b2 = (((1.0 + cosW0) / 2.0) / a0).toFloat()
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
    }

    /**
     * Processes a mono 16-bit PCM buffer in place (`count` samples).
     */
    fun processMonoInPlace(samples: ShortArray, count: Int) {
        if (!enableEnhancement || count <= 0) return
        val limit = minOf(count, samples.size)

        for (i in 0 until limit) {
            val x0 = samples[i].toFloat()

            // 1. 115 Hz High-Pass rumble & DC-offset removal
            val hp = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = hp

            // 2. Envelope follower (fast attack ~3ms, smooth release ~80ms)
            val absVal = abs(hp)
            env = if (absVal > env) {
                env + 0.08f * (absVal - env)
            } else {
                env + 0.0015f * (absVal - env)
            }

            // 3. Gentle noise floor reducer during silence
            val desiredGate = if (env < gateThreshold) 0.35f else 1.0f
            gateGain += if (desiredGate > gateGain) {
                0.12f * (desiredGate - gateGain)
            } else {
                0.004f * (desiredGate - gateGain)
            }

            // 4. Adaptive speech leveler (boosts quiet voices, backs off smoothly on peaks)
            if (env > gateThreshold * 1.8f) {
                val desiredGain = (targetLevel / (env + 1f)).coerceIn(0.85f, gainCap)
                val rate = if (desiredGain < currentGain) 0.06f else 0.0025f
                currentGain += rate * (desiredGain - currentGain)
            }

            val out = softLimit(hp * gateGain * currentGain)
            samples[i] = out
        }
    }

    companion object {
        /**
         * Downmixes interleaved stereo PCM (`[L0, R0, L1, R1, ...]`, `stereoShortCount` shorts)
         * into mono PCM (`stereoShortCount / 2` frames) at 1.0x exact speed/pitch.
         */
        fun downmixStereoToMono(stereo: ShortArray, stereoShortCount: Int, monoOut: ShortArray): Int {
            val frames = minOf(stereoShortCount / 2, monoOut.size)
            var src = 0
            for (f in 0 until frames) {
                val l = stereo[src++].toInt()
                val r = stereo[src++].toInt()
                monoOut[f] = ((l + r) shr 1).toShort()
            }
            return frames
        }

        /**
         * Soft-knee saturating limiter above ~78% full-scale (+/- 25,600) so simultaneous voices
         * never produce harsh square-wave digital clipping.
         */
        fun softLimit(sample: Float): Short {
            val knee = 25600f
            val maxOut = 32600f
            val absS = abs(sample)
            if (absS <= knee) {
                return sample.toInt().toShort()
            }
            val sign = if (sample >= 0f) 1f else -1f
            val excess = absS - knee
            val span = maxOut - knee
            val compressed = knee + span * (excess / (excess + span))
            return (sign * compressed).toInt().coerceIn(-32767, 32767).toShort()
        }

        /**
         * Mixes two mono samples (caller + mic) cleanly through the soft-knee limiter.
         */
        fun mixMonoSamples(a: Short, b: Short): Short =
            softLimit(a.toFloat() + b.toFloat())
    }
}
