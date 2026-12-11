/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.PI
import kotlin.math.abs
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

class SoundCompressorTest {
    private val rate = 48_000
    private val quiet = 10.0.pow(-30.0 / 20)
    private val loud = 10.0.pow(-6.0 / 20)

    private fun build(amount: Int = 100): SoundCompressor = assertNotNull(SoundCompressor.of(SoundSettings(compressor = amount), rate, 2))

    /** Interleaved stereo; [amplitude] may change along the way, the phase stays continuous. */
    private fun sine(
        frequency: Double,
        frames: Int,
        amplitude: (frame: Int) -> Double,
    ): DoubleArray =
        DoubleArray(frames * 2) { i ->
            val f = i / 2
            amplitude(f) * sin(2 * PI * frequency * f / rate)
        }

    private fun run(
        compressor: SoundCompressor,
        input: DoubleArray,
        check: (frame: Int, out: DoubleArray) -> Unit = { _, _ -> },
    ): DoubleArray {
        val out = DoubleArray(input.size)
        val frame = DoubleArray(2)
        for (f in 0 until input.size / 2) {
            frame[0] = input[f * 2]
            frame[1] = input[f * 2 + 1]
            compressor.process(frame)
            out[f * 2] = frame[0]
            out[f * 2 + 1] = frame[1]
            check(f, frame)
        }
        return out
    }

    /** Output over input power of [channel] on the last [frames], in dB. */
    private fun gainDb(
        input: DoubleArray,
        out: DoubleArray,
        channel: Int,
        frames: Int,
    ): Double {
        var inPower = 0.0
        var outPower = 0.0
        for (f in input.size / 2 - frames until input.size / 2) {
            inPower += input[f * 2 + channel].pow(2)
            outPower += out[f * 2 + channel].pow(2)
        }
        return 10 * log10(outPower / inPower)
    }

    /** The expected steady reduction: knee from the threshold to threshold + knee, then the ratio's slope. */
    private fun expectedReductionDb(
        rmsDb: Double,
        compressor: Int,
    ): Double {
        val ratio = 1 + 2 * compressor / 100.0
        val over = rmsDb - SoundCompressor.THRESHOLD_DB
        val knee = SoundCompressor.KNEE_DB
        return when {
            over <= 0 -> 0.0
            over < knee -> (1 - 1 / ratio) * over * over / (2 * knee)
            else -> (1 - 1 / ratio) * (over - knee / 2)
        }
    }

    @Test
    fun offOrZeroBuildsNothing() {
        assertNull(SoundCompressor.of(SoundSettings(compressor = 0), rate, 2))
        assertNull(SoundCompressor.of(SoundSettings(compressor = -5), rate, 2))
        assertNull(SoundCompressor.of(SoundSettings(compressor = 60, compressorOn = false), rate, 2))
        assertNotNull(SoundCompressor.of(SoundSettings(compressor = 1), rate, 2))
    }

    @Test
    fun quietSignalPassesBitForBit() {
        val compressor = build()
        val input = sine(1000.0, rate * 2) { quiet }
        val out = run(compressor, input)
        assertTrue(input.contentEquals(out))
        assertEquals(0.0, compressor.gainReductionDb)

        // After a loud passage the gain comes back to exactly 1.
        val after = build()
        val input2 = sine(1000.0, rate * 4) { f -> if (f < rate / 2) loud else quiet }
        val out2 = run(after, input2)
        val tail = rate * 3 * 2
        assertTrue(input2.copyOfRange(tail, input2.size).contentEquals(out2.copyOfRange(tail, out2.size)))
        assertEquals(0.0, after.gainReductionDb)
    }

    @Test
    fun loudSineFollowsTheStaticCurve() {
        for (amount in listOf(50, 100)) {
            val compressor = build(amount)
            val input = sine(1000.0, rate * 3 / 2) { loud }
            val out = run(compressor, input)
            val rmsDb = 20 * log10(loud / sqrt(2.0))
            val expected = -expectedReductionDb(rmsDb, amount)
            assertTrue(expected < -3.0, "the test signal must be well into the compression")
            assertEquals(expected, gainDb(input, out, 0, rate / 2), 0.3, "compressor $amount")
            assertEquals(expected, gainDb(input, out, 1, rate / 2), 0.3, "compressor $amount")
        }
    }

    @Test
    fun gainNeverAboveOne() {
        val random = Random(33)
        val frames = rate * 3
        var level = 0.1
        val input =
            DoubleArray(frames * 2) { i ->
                // A new level every 10 ms, one in four a loud burst.
                if (i % 960 == 0) level = if (random.nextInt(4) == 0) random.nextDouble(0.5, 1.0) else random.nextDouble(0.0, 0.3)
                level * random.nextDouble(-1.0, 1.0)
            }
        val compressor = build()
        var reduced = false
        run(compressor, input) { f, out ->
            for (c in 0..1) {
                val x = input[f * 2 + c]
                assertTrue(abs(out[c]) <= abs(x) && out[c] * x >= 0.0, "frame $f channel $c: $x -> ${out[c]}")
            }
            assertTrue(compressor.gainReductionDb >= 0.0)
            reduced = reduced || out[0] != input[f * 2]
        }
        assertTrue(reduced, "the bursts must have been compressed")
    }

    @Test
    fun stepUpMakesNoClick() {
        val frequency = 1000.0
        // The step falls on a zero crossing, so the input itself does not jump.
        val step = rate / 2
        val input = sine(frequency, rate * 3 / 2) { f -> if (f < step) quiet else loud }
        val out = run(build(), input)
        val bound = 2 * sin(PI * frequency / rate) * loud
        var largest = 0.0
        for (f in 1 until out.size / 2) largest = maxOf(largest, abs(out[f * 2] - out[f * 2 - 2]))
        assertTrue(largest <= bound * 1.02, "largest step $largest, a clean sine moves at most $bound")
    }

    @Test
    fun loudLeftLowersTheRightByTheSameGain() {
        val frames = rate * 3 / 2
        val left = sine(1000.0, frames) { loud }
        val right = sine(440.0, frames) { quiet }
        val input = DoubleArray(frames * 2) { i -> if (i % 2 == 0) left[i] else right[i] }
        val compressor = build()
        val out = run(compressor, input)
        for (f in 0 until frames) {
            // Same gain on both channels: out / in is equal, written without dividing by zero.
            val cross = out[f * 2] * input[f * 2 + 1] - out[f * 2 + 1] * input[f * 2]
            assertTrue(abs(cross) <= 1e-12, "frame $f")
        }
        val leftDb = gainDb(input, out, 0, rate / 2)
        val rightDb = gainDb(input, out, 1, rate / 2)
        assertTrue(rightDb < -3.0, "right reduced by ${-rightDb} dB")
        assertEquals(leftDb, rightDb, 0.1)
    }
}
