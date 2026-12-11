/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundBassEnhancerTest {
    private val rate = 48_000

    private val phone = SoundSettings(filters = listOf(SoundFilter(SoundFilterType.HIGH_PASS, 150.0)), bass = 80)
    private val headphones = SoundSettings(bass = 80)

    private fun sine(
        frequency: Double,
        amplitude: Double,
    ): DoubleArray = DoubleArray(rate) { amplitude * sin(2 * PI * frequency * it / rate) }

    /** Runs mono [input] through [module] and returns what it added. */
    private fun added(
        module: SoundModule,
        input: DoubleArray,
    ): DoubleArray {
        val frame = DoubleArray(1)
        return DoubleArray(input.size) {
            frame[0] = input[it]
            module.process(frame)
            frame[0] - input[it]
        }
    }

    /** Amplitude in dB at [frequency] over the settled last half second (a whole number of periods). */
    private fun levelDb(
        signal: DoubleArray,
        frequency: Double,
    ): Double {
        val start = signal.size / 2
        var re = 0.0
        var im = 0.0
        for (n in start until signal.size) {
            val w = 2 * PI * frequency * n / rate
            re += signal[n] * cos(w)
            im += signal[n] * sin(w)
        }
        return 20 * log10(2 * sqrt(re * re + im * im) / (signal.size - start) + 1e-300)
    }

    private fun rms(
        signal: DoubleArray,
        from: Int,
    ): Double {
        var sum = 0.0
        for (n in from until signal.size) sum += signal[n] * signal[n]
        return sqrt(sum / (signal.size - from))
    }

    @Test
    fun offIsNotBuilt() {
        assertNull(SoundBassEnhancer.of(phone.copy(bassOn = false), rate, 2))
        assertNull(SoundBassEnhancer.of(phone.copy(bass = 0), rate, 2))
        assertNotNull(SoundBassEnhancer.of(phone, rate, 2))
    }

    @Test
    fun deepBassOnAPhoneComesBackAsHarmonicsItCanPlay() {
        val input = sine(60.0, 0.5)
        val left = DoubleArray(rate)
        val right = DoubleArray(rate)
        val module = SoundBassEnhancer.of(phone, rate, 2)!!
        val frame = DoubleArray(2)
        for (n in 0 until rate) {
            frame[0] = input[n]
            frame[1] = input[n]
            module.process(frame)
            left[n] = frame[0] - input[n]
            right[n] = frame[1] - input[n]
        }
        assertTrue(left.indices.all { left[it] == right[it] }, "every channel gets the same harmonics")
        val third = levelDb(left, 180.0)
        val fourth = levelDb(left, 240.0)
        assertTrue(third > -20.0 && fourth > -25.0, "harmonics at 180 Hz $third dB, 240 Hz $fourth dB")
        for (frequency in listOf(720.0, 780.0, 900.0, 1200.0, 3000.0)) {
            val level = levelDb(left, frequency)
            assertTrue(level < third - 90.0, "$frequency Hz at $level dB")
        }
    }

    @Test
    fun midrangeIsUntouched() {
        // The chain's rule: within ±3 dB at 1 kHz whatever the modules do.
        for (sound in listOf(phone, headphones)) {
            val input = sine(1000.0, 0.5)
            val added = added(SoundBassEnhancer.of(sound, rate, 1)!!, input)
            val output = DoubleArray(rate) { input[it] + added[it] }
            val gainDb = 20 * log10(rms(output, rate / 2) / rms(input, rate / 2))
            assertTrue(abs(gainDb) < 0.05, "1 kHz changed by $gainDb dB")
        }
    }

    @Test
    fun harmonicsFollowTheBassLevelLinearly() {
        val loud = added(SoundBassEnhancer.of(phone, rate, 1)!!, sine(60.0, 0.5))
        val quiet = added(SoundBassEnhancer.of(phone, rate, 1)!!, sine(60.0, 0.05))
        for (frequency in listOf(180.0, 240.0)) {
            assertEquals(-20.0, levelDb(quiet, frequency) - levelDb(loud, frequency), 1.0, "at $frequency Hz")
        }
    }

    @Test
    fun bassAmountSetsTheHarmonicLevel() {
        val input = sine(60.0, 0.5)
        val strong = added(SoundBassEnhancer.of(phone.copy(bass = 80), rate, 1)!!, input)
        val weak = added(SoundBassEnhancer.of(phone.copy(bass = 40), rate, 1)!!, input)
        assertEquals(6.02, levelDb(strong, 180.0) - levelDb(weak, 180.0), 0.2)
    }

    @Test
    fun fullScaleBassNoiseStaysBounded() {
        val random = Random(7)
        val input = DoubleArray(rate * 2)
        var smooth = 0.0
        for (n in input.indices) {
            smooth += 0.03 * (random.nextDouble(-1.0, 1.0) - smooth)
            input[n] = smooth
        }
        val peak = input.maxOf { abs(it) }
        for (n in input.indices) input[n] /= peak
        // A hard bound, not a typical level: the envelope never exceeds the low band's peak, the
        // polynomials sum to at most 1 + 0.6 + 0.3 = 1.9 times it, and each filter can raise a peak at
        // most by the L1 norm of its impulse response (1.52 for the low band, 1.99 for the harmonic
        // band, whatever the cutoff): 1.9 × 1.52 × 1.99 = 5.75. This noise stays well below (about 0.7).
        val bound = 5.8
        for (cutoff in listOf(150.0, 100.0, 55.0)) {
            val amount = 1.0
            val added = added(SoundBassEnhancer(rate, 1, cutoff, amount), input)
            assertTrue(added.all { it.isFinite() }, "finite at $cutoff Hz")
            val largest = added.maxOf { abs(it) }
            assertTrue(largest <= amount * bound, "added peak $largest at $cutoff Hz")
            assertTrue(largest > 10.0.pow(-40.0 / 20), "bass noise does get harmonics at $cutoff Hz")
        }
    }
}
