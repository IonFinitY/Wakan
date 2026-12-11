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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceSoundChainTest {
    private val rate = 48_000
    private val block = 1024

    private val profiles: Map<String, SoundSettings> =
        DeviceSoundType.entries.associate { it.name to DeviceSoundPresets.forType(it) } +
            mapOf(
                "air5" to DeviceSoundPresets.byId(DeviceSoundPresets.AIR5)!!,
                "megaboom3" to DeviceSoundPresets.byId(DeviceSoundPresets.MEGABOOM3)!!,
            )

    /** Runs interleaved stereo through the chain in player-sized buffers; [sound] is asked per buffer. */
    private fun run(
        chain: DeviceSoundChain,
        input: DoubleArray,
        gain: Double = 1.0,
        dry: DoubleArray = input,
        sound: (frame: Int) -> SoundSettings?,
    ): ShortArray {
        val out = ShortArray(input.size)
        val frames = input.size / 2
        var frame = 0
        while (frame < frames) {
            val n = minOf(block, frames - frame)
            val raw = input.copyOfRange(frame * 2, (frame + n) * 2)
            val dryPart = dry.copyOfRange(frame * 2, (frame + n) * 2)
            val part = ShortArray(n * 2)
            chain.process(raw, dryPart, n, gain, sound(frame), part)
            part.copyInto(out, frame * 2)
            frame += n
        }
        return out
    }

    private fun sine(
        frequency: Double,
        amplitude: Double,
        frames: Int,
    ): DoubleArray =
        DoubleArray(frames * 2) { i ->
            // Quantized like decoded PCM.
            (amplitude * sin(2 * PI * frequency * (i / 2) / rate) * 32768).roundToInt() / 32768.0
        }

    /** The chain's real gain at [frequency], from the RMS of a whole number of periods once settled. */
    private fun measuredDb(
        sound: SoundSettings,
        frequency: Double,
    ): Double {
        val amplitude = 10.0.pow(-30.0 / 20)
        val input = sine(frequency, amplitude, rate * 3 / 2)
        val out = run(DeviceSoundChain(rate, 2), input) { sound }
        val periods = (rate / 2 / (rate / frequency)).toInt().coerceAtLeast(1)
        val window = (periods * rate / frequency).roundToInt()
        val start = input.size / 2 - window
        var inPower = 0.0
        var outPower = 0.0
        for (f in start until start + window) {
            inPower += input[f * 2] * input[f * 2]
            val y = out[f * 2] / 32768.0
            outPower += y * y
        }
        return 10 * log10(outPower / inPower)
    }

    @Test
    fun offLeavesTheSoundExactlyAsItWas() {
        val random = Random(1)
        val input = DoubleArray(rate * 2) { random.nextInt(-32768, 32768) / 32768.0 }
        // The dry sound differs from the raw one, as when the normalization boosts it.
        val dry = DoubleArray(input.size) { (input[it] * 0.9 * 32768).roundToInt() / 32768.0 }
        val chain = DeviceSoundChain(rate, 2)
        val out = run(chain, input, gain = 1.3, dry = dry) { null }
        assertTrue(chain.isIdle)
        for (i in out.indices) assertEquals((dry[i] * 32768).roundToInt().toShort(), out[i])

        // Switched on then off again: once the fade is over, exactly the dry sound again.
        val air5 = profiles.getValue("air5")
        val back = run(chain, input, dry = dry) { frame -> if (frame < rate / 2) air5 else null }
        assertTrue(chain.isIdle)
        val afterFade = rate / 2 + block + (rate * DeviceSoundChain.FADE_SECONDS).toInt()
        for (i in afterFade * 2 until back.size) assertEquals((dry[i] * 32768).roundToInt().toShort(), back[i])
    }

    @Test
    fun eachProfilePlaysItsCurveAndHoldsTheLevelAt1kHz() {
        val frequencies = listOf(60.0, 150.0, 400.0, 1000.0, 2500.0, 6000.0, 12_000.0)
        for ((name, sound) in profiles) {
            val curve = SoundCurve.of(sound, rate)
            // The curve is the equalizer's: measured with the modules off (the bass adds harmonics).
            val equalizerOnly = sound.copy(bassOn = false, spaceOn = false, compressorOn = false)
            for (frequency in frequencies) {
                val measured = measuredDb(equalizerOnly, frequency)
                val expected = curve.responseDb(frequency)
                assertTrue(abs(measured - expected) < 0.15, "$name at $frequency Hz: measured $measured dB, curve $expected dB")
            }
            val at1k = measuredDb(sound, 1000.0)
            assertTrue(abs(at1k) <= SoundCurve.LEVEL_WINDOW_DB + 0.15, "$name: $at1k dB at 1 kHz")
            // The preamp leaves the curve's peak at or under the makeup gain.
            assertTrue(curve.peakDb + curve.preampDb <= 1e-9, "$name: peak ${curve.peakDb} with preamp ${curve.preampDb}")
        }
    }

    @Test
    fun theAir5CurveIsTheirAutoEqCorrectionAt80Percent() {
        val air5 = profiles.getValue("air5")
        assertEquals(SoundSettings.MEASURED_CORRECTION, air5.correction)
        val curve = SoundCurve.of(air5, rate)
        val full = SoundCurve.of(air5.copy(correction = 100), rate)
        // The bass shelf (+6.7 dB at 105 Hz) and the 3.5 kHz bump (+5 dB) relative to 1 kHz, scaled to 80 %.
        for (frequency in listOf(50.0, 473.0, 3520.0)) {
            val relative = curve.filtersDb(frequency) - curve.filtersDb(1000.0)
            val relativeFull = full.filtersDb(frequency) - full.filtersDb(1000.0)
            assertTrue(abs(relative - 0.8 * relativeFull) < 0.6, "$frequency Hz: $relative dB against ${0.8 * relativeFull} dB")
        }
        // The guard against subsonic rumble is there: 20 Hz well under 50 Hz.
        assertTrue(curve.filtersDb(20.0) < curve.filtersDb(50.0) - 3)
    }

    @Test
    fun theLevelAt1kHzStaysWithin3dBForEveryCorrectionAndRate() {
        val extremes =
            mapOf(
                "boost at 1 kHz" to SoundSettings(listOf(SoundFilter(SoundFilterType.PEAK, 1000.0, 12.0, 1.0))),
                "cut at 1 kHz" to SoundSettings(listOf(SoundFilter(SoundFilterType.PEAK, 1000.0, -12.0, 1.0))),
                "big makeup" to SoundSettings(makeupGainDb = 12.0),
                "big cut" to SoundSettings(makeupGainDb = -12.0),
            )
        for ((name, sound) in profiles + extremes) {
            for (sampleRate in listOf(44_100, 48_000, 96_000)) {
                for (correction in listOf(0, 20, 50, 80, 100)) {
                    val level = SoundCurve.of(sound.copy(correction = correction), sampleRate).referenceLevelDb
                    assertTrue(abs(level) <= SoundCurve.LEVEL_WINDOW_DB + 1e-9, "$name at $sampleRate Hz, $correction %: $level dB")
                }
            }
        }
    }

    @Test
    fun thePreampFollowsTheRealPeakAbove30Hz() {
        // A narrow peak between the octaves of a coarse grid still sets the preamp.
        val narrow = SoundCurve.of(SoundSettings(listOf(SoundFilter(SoundFilterType.PEAK, 13_700.0, 6.0, 8.0))), 44_100)
        assertTrue(abs(narrow.preampDb + 6.0) < 0.05, "preamp ${narrow.preampDb}")
        // A boost under 30 Hz does not cost headroom.
        val subsonic = SoundCurve.of(SoundSettings(listOf(SoundFilter(SoundFilterType.PEAK, 15.0, 9.0, 2.0))), 48_000)
        assertTrue(subsonic.preampDb > -3.0, "preamp ${subsonic.preampDb}")
    }

    @Test
    fun noSampleGoesOverFullScaleAfterTheLimiter() {
        val random = Random(7)
        val noise = DoubleArray(rate * 2 * 2) { random.nextInt(-32768, 32768) / 32768.0 }
        val loud = SoundSettings(listOf(SoundFilter(SoundFilterType.PEAK, 1000.0, -12.0, 0.7)), makeupGainDb = 12.0)
        val ceiling = (SoundLimiter.CEILING * 32768).toInt() + 2
        for (sound in profiles.values + loud) {
            // Full-scale noise with the normalization's largest boost (+3 dB).
            val out = run(DeviceSoundChain(rate, 2), noise, gain = 10.0.pow(3.0 / 20)) { sound }
            // Once the fade-in from the dry sound (itself full scale here) is over.
            val fade = (rate * DeviceSoundChain.FADE_SECONDS).toInt() * 2
            val peak = out.drop(fade).maxOf { abs(it.toInt()) }
            assertTrue(peak <= ceiling, "peak $peak over $ceiling")
        }
    }

    @Test
    fun belowTheCeilingTheLimiterChangesNothing() {
        val random = Random(3)
        val amplitude = 10.0.pow(-12.0 / 20)
        val input = DoubleArray(rate * 2) { (random.nextDouble(-amplitude, amplitude) * 32768).roundToInt() / 32768.0 }
        val unity = SoundSettings()
        val chain = DeviceSoundChain(rate, 2)
        val out = run(chain, input) { unity }
        val delay = SoundLimiter(rate, 2).latencyFrames * 2
        val fade = (rate * DeviceSoundChain.FADE_SECONDS).toInt() * 2
        for (i in fade + delay until out.size) {
            val expected = input[i - delay] * 32768
            assertTrue(abs(out[i] - expected) <= 1.5, "sample $i: ${out[i]} against $expected")
        }
        assertEquals(0.0, chain.gainReductionDb)
    }

    @Test
    fun changingTheProfileWhilePlayingMakesNoClick() {
        val frequency = 440.0
        val input = sine(frequency, 0.5, rate * 2)
        val air5 = profiles.getValue("air5")
        val speaker = profiles.getValue("SPEAKER")
        val car = profiles.getValue("CAR")
        // Off, on, another profile, a correction change mid-fade, another normalization, off.
        // Off, on, a module switched off and on, another profile, a correction change mid-fade, off.
        val out =
            run(DeviceSoundChain(rate, 2), input) { frame ->
                when {
                    frame < rate / 5 -> null
                    frame < rate * 3 / 10 -> air5
                    frame < rate * 2 / 5 -> air5.copy(bassOn = false, compressorOn = false)
                    frame < rate / 2 -> air5
                    frame < rate * 7 / 10 -> speaker
                    frame < rate * 7 / 10 + block -> car
                    frame < rate * 3 / 2 -> car.copy(correction = 40)
                    else -> null
                }
            }
        // A click is a broadband step: above 4 kHz, where this 440 Hz tone and the bass harmonics
        // (600 Hz at most) leave only the dither, it would stand out by tens of LSB.
        val highPass = SoundBiquad.of(SoundFilter(SoundFilterType.HIGH_PASS, 4000.0, q = 0.707), rate)!!
        var loudestClick = 0.0
        var clickFrame = 0
        for (c in 0 until 2) {
            val state = DoubleArray(8)
            for (f in 0 until out.size / 2) {
                var x = out[f * 2 + c].toDouble()
                for (stage in 0 until 2) {
                    val o = stage * 4
                    val y =
                        highPass.b0 * x + highPass.b1 * state[o] + highPass.b2 * state[o + 1] -
                            highPass.a1 * state[o + 2] - highPass.a2 * state[o + 3]
                    state[o + 1] = state[o]
                    state[o] = x
                    state[o + 3] = state[o + 2]
                    state[o + 2] = y
                    x = y
                }
                if (f > rate / 50 && abs(x) > loudestClick) {
                    loudestClick = abs(x)
                    clickFrame = f
                }
            }
        }
        assertTrue(loudestClick < 40.0, "broadband step of $loudestClick LSB at frame $clickFrame")
    }

    @Test
    fun theNormalizationGainGlidesInsteadOfJumping() {
        val input = sine(440.0, 0.25, rate)
        val chain = DeviceSoundChain(rate, 2)
        val sound = SoundSettings()
        val first = run(chain, input, gain = 1.0) { sound }
        val second = run(chain, input, gain = 1.4) { sound }
        val step = 2 * sin(PI * 440.0 / rate)
        val loudest = maxOf(first.maxOf { abs(it.toInt()) }, second.maxOf { abs(it.toInt()) })
        var largest = abs(second[0] - first[first.size - 2])
        for (f in 1 until second.size / 2) largest = maxOf(largest, abs(second[f * 2] - second[(f - 1) * 2]))
        assertTrue(largest <= step * loudest * 1.1 + 3, "largest step $largest")
        val rms = sqrt(second.takeLast(rate / 2).sumOf { (it / 32768.0).pow(2) } / (rate / 2))
        assertTrue(abs(20 * log10(rms / (0.25 * 1.4 / sqrt(2.0)))) < 0.1)
    }
}
