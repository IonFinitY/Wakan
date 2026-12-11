/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Psychoacoustic bass ("missing fundamental"): the bass the device cannot play, below [cutoffHz], is
 * heard again through its harmonics, which it can. The low band, mono, is normalized by its peak
 * envelope and fed to Chebyshev polynomials, so a pure tone gives exact 2nd, 3rd and 4th harmonics
 * whose level follows the bass level linearly (no pumping). The harmonics, band-passed from [cutoffHz]
 * to four times it (600 Hz at most), are added at [amount] to every channel; the rest of the sound is
 * untouched.
 */
internal class SoundBassEnhancer(
    sampleRate: Int,
    private val channels: Int,
    cutoffHz: Double,
    private val amount: Double,
) : SoundModule {
    private val cutoff = cutoffHz.coerceIn(MIN_CUTOFF_HZ, MAX_CUTOFF_HZ)

    // The high-pass at a quarter of the cutoff keeps rumble and DC out of the nonlinearity.
    private val lowBand =
        Cascade(
            pass(cutoff / 4, BUTTERWORTH_Q, sampleRate, high = true),
            pass(cutoff, BUTTERWORTH4_Q1, sampleRate, high = false),
            pass(cutoff, BUTTERWORTH4_Q2, sampleRate, high = false),
        )

    // The high-pass removes the DC and envelope products of T2 and T4 and what the device cannot play.
    private val harmonicBand =
        minOf(cutoff * HARMONIC_SPAN, MAX_HARMONIC_HZ).let { top ->
            Cascade(
                pass(cutoff, BUTTERWORTH4_Q1, sampleRate, high = true),
                pass(cutoff, BUTTERWORTH4_Q2, sampleRate, high = true),
                pass(top, BUTTERWORTH4_Q1, sampleRate, high = false),
                pass(top, BUTTERWORTH4_Q2, sampleRate, high = false),
            )
        }

    // Held for one period of the lowest bass let in, so the envelope does not ripple within a cycle.
    private val holdFrames = (sampleRate * maxOf(MIN_HOLD_SECONDS, 4.0 / cutoff)).roundToInt()
    private val release = exp(-1.0 / (sampleRate * RELEASE_SECONDS))
    private var envelope = 0.0
    private var hold = 0

    override fun process(frame: DoubleArray) {
        var mono = 0.0
        for (c in 0 until channels) mono += frame[c]
        val low = lowBand.process(mono / channels)
        val level = abs(low)
        if (level >= envelope) {
            envelope = level
            hold = holdFrames
        } else if (hold > 0) {
            hold--
            // A steady tone's peaks differ by rounding: without this margin the hold runs out now and
            // then, the envelope dips for a cycle and spurious harmonics appear.
            if (level >= envelope * (1.0 - HOLD_MARGIN)) hold = holdFrames
        } else {
            envelope *= release
            if (envelope < SILENCE) envelope = 0.0
        }
        var harmonics = 0.0
        if (envelope >= SILENCE) {
            val x = (low / envelope).coerceIn(-1.0, 1.0)
            val x2 = x * x
            val t2 = 2.0 * x2 - 1.0
            val t3 = x * (4.0 * x2 - 3.0)
            val t4 = 2.0 * t2 * t2 - 1.0
            harmonics = envelope * (SECOND * t2 + THIRD * t3 + FOURTH * t4)
        }
        val added = amount * harmonicBand.process(harmonics)
        for (c in 0 until channels) frame[c] += added
    }

    /** Biquads in series, Direct Form I, with their own state. */
    private class Cascade(
        vararg val stages: SoundBiquad,
    ) {
        // Per biquad: x1, x2, y1, y2.
        private val state = DoubleArray(stages.size * 4)

        fun process(input: Double): Double {
            var x = input
            for (i in stages.indices) {
                val f = stages[i]
                val o = i * 4
                val y = f.b0 * x + f.b1 * state[o] + f.b2 * state[o + 1] - f.a1 * state[o + 2] - f.a2 * state[o + 3]
                state[o + 1] = state[o]
                state[o] = x
                state[o + 3] = state[o + 2]
                state[o + 2] = y
                x = y
            }
            return x
        }
    }

    companion object {
        /** Null when the bass is off: the sound is left untouched. */
        fun of(
            sound: SoundSettings,
            sampleRate: Int,
            channels: Int,
        ): SoundBassEnhancer? {
            if (!sound.bassOn || sound.bass <= 0) return null
            val highPass =
                sound.filters
                    .filter { it.type == SoundFilterType.HIGH_PASS && it.frequency.isFinite() }
                    .maxOfOrNull { it.frequency }
            // A device high-passed at 50 Hz or more cannot play below it; otherwise (earbuds, headphones)
            // the harmonics of the deep bass add punch.
            val cutoff = if (highPass != null && highPass >= MIN_CUTOFF_HZ) highPass else DEFAULT_CUTOFF_HZ
            return SoundBassEnhancer(sampleRate, channels, cutoff, sound.bass.coerceAtMost(100) / 100.0)
        }

        const val DEFAULT_CUTOFF_HZ = 100.0
        const val MIN_CUTOFF_HZ = 50.0

        // Keeps at least one octave between the cutoff and the top of the harmonic band.
        const val MAX_CUTOFF_HZ = 300.0
        const val HARMONIC_SPAN = 4.0
        const val MAX_HARMONIC_HZ = 600.0

        const val SECOND = 1.0
        const val THIRD = 0.6
        const val FOURTH = 0.3

        private const val BUTTERWORTH_Q = 0.7071
        private const val BUTTERWORTH4_Q1 = 0.5412
        private const val BUTTERWORTH4_Q2 = 1.3066
        private const val MIN_HOLD_SECONDS = 0.02
        private const val RELEASE_SECONDS = 0.1
        private const val HOLD_MARGIN = 1e-3
        private const val SILENCE = 1e-9

        /** An RBJ low-pass or high-pass, normalized by a0. */
        private fun pass(
            frequency: Double,
            q: Double,
            sampleRate: Int,
            high: Boolean,
        ): SoundBiquad {
            val w = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w)
            val alpha = sin(w) / (2.0 * q)
            val a0 = 1.0 + alpha
            val edge = if (high) (1.0 + cosW) / 2.0 else (1.0 - cosW) / 2.0
            val middle = if (high) -(1.0 + cosW) else 1.0 - cosW
            return SoundBiquad(edge / a0, middle / a0, edge / a0, -2.0 * cosW / a0, (1.0 - alpha) / a0)
        }
    }
}
