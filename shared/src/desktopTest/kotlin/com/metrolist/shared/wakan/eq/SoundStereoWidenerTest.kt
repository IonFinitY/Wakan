/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundStereoWidenerTest {
    private val rate = 48_000

    private fun widener(space: Int): SoundStereoWidener = assertNotNull(SoundStereoWidener.of(SoundSettings(space = space), rate, 2))

    /** Runs interleaved stereo through [widener] in place, frame by frame. */
    private fun run(
        widener: SoundStereoWidener,
        input: DoubleArray,
    ): DoubleArray {
        val out = input.copyOf()
        val frame = DoubleArray(2)
        for (f in 0 until out.size / 2) {
            frame[0] = out[f * 2]
            frame[1] = out[f * 2 + 1]
            widener.process(frame)
            out[f * 2] = frame[0]
            out[f * 2 + 1] = frame[1]
        }
        return out
    }

    /** Gain on the left channel of a side-only sine, from the RMS of its last half second. */
    private fun sideGainDb(
        space: Int,
        frequency: Double,
    ): Double {
        val frames = rate
        val input =
            DoubleArray(frames * 2) { i ->
                val s = 0.25 * sin(2 * PI * frequency * (i / 2) / rate)
                if (i % 2 == 0) s else -s
            }
        val out = run(widener(space), input)
        // Half a second holds a whole number of periods at both 60 Hz and 1 kHz.
        val start = frames / 2
        var inPower = 0.0
        var outPower = 0.0
        for (f in start until frames) {
            inPower += input[f * 2] * input[f * 2]
            outPower += out[f * 2] * out[f * 2]
        }
        return 10.0 * log10(outPower / inPower)
    }

    @Test
    fun absentWhenOffAtZeroOrNotStereo() {
        assertNull(SoundStereoWidener.of(SoundSettings(space = 50, spaceOn = false), rate, 2))
        assertNull(SoundStereoWidener.of(SoundSettings(space = 0), rate, 2))
        assertNull(SoundStereoWidener.of(SoundSettings(space = 50), rate, 1))
        assertNotNull(SoundStereoWidener.of(SoundSettings(space = 50), rate, 2))
    }

    @Test
    fun monoPassesUnchanged() {
        val random = Random(7)
        val input = DoubleArray(rate * 2)
        for (f in 0 until rate) {
            val x = random.nextDouble(-1.0, 1.0)
            input[f * 2] = x
            input[f * 2 + 1] = x
        }
        val out = run(widener(100), input)
        for (i in input.indices) assertEquals(input[i], out[i], 1e-12)
    }

    @Test
    fun sideRaisedAboveTheBassOnly() {
        for (space in listOf(30, 100)) {
            val expected = 20.0 * log10(1.0 + SoundStereoWidener.MAX_SIDE_BOOST * space / 100.0)
            assertEquals(expected, sideGainDb(space, 1000.0), 0.2, "1 kHz at space $space")
            assertEquals(0.0, sideGainDb(space, 60.0), 0.5, "60 Hz at space $space")
        }
    }

    @Test
    fun midUnchanged() {
        val random = Random(11)
        val input = DoubleArray(rate * 2) { random.nextDouble(-1.0, 1.0) }
        val out = run(widener(100), input)
        for (f in 0 until rate) {
            val midIn = (input[f * 2] + input[f * 2 + 1]) / 2
            val midOut = (out[f * 2] + out[f * 2 + 1]) / 2
            assertEquals(midIn, midOut, 1e-12)
        }
    }

    @Test
    fun fullScaleNoiseStaysFiniteAndBounded() {
        val random = Random(13)
        val independent = DoubleArray(rate * 2) { random.nextDouble(-1.0, 1.0) }
        val antiPhase = DoubleArray(rate * 2) { i -> if (i % 2 == 0) random.nextDouble(-1.0, 1.0) else 0.0 }
        for (f in 0 until rate) antiPhase[f * 2 + 1] = -antiPhase[f * 2]
        for (input in listOf(independent, antiPhase)) {
            val out = run(widener(100), input)
            var power = 0.0
            for (y in out) {
                assertTrue(y.isFinite())
                // |mid| + |side| <= 1 and the side shelf's impulse response sums to 2.28 in absolute value.
                assertTrue(abs(y) <= 2.3, "peak $y")
                power += y * y
            }
            assertTrue(sqrt(power / out.size) < 1.2)
        }
    }
}
