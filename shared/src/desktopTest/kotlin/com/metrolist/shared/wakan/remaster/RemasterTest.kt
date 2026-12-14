/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import com.metrolist.shared.wakan.eq.SoundBiquad
import com.metrolist.shared.wakan.eq.SoundFilter
import com.metrolist.shared.wakan.eq.SoundFilterType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemasterTest {
    private val rate = 48_000

    // « Stuck On You » (Lionel Richie, 1983) as the bench measured it, and the prototype's correction at 100 %.
    private val stuckCurve =
        doubleArrayOf(
            -37.4349,
            -34.3045,
            -24.8156,
            -9.7659,
            -4.0516,
            -0.3923,
            -0.0240,
            -1.9023,
            1.2073,
            2.7366,
            0.8787,
            0.8129,
            2.8084,
            2.5484,
            6.9383,
            6.2912,
            1.0764,
            5.6407,
            1.3369,
            -1.2090,
            -3.6056,
            -5.3167,
            -8.5939,
            -9.6067,
            -8.1878,
            -9.1589,
            -9.2431,
            -9.3378,
            -13.1386,
            -20.1218,
            -30.8008,
        )
    private val stuckCorrection =
        doubleArrayOf(
            3.0,
            3.0,
            3.0,
            6.0,
            4.8340,
            3.7716,
            3.2417,
            2.5058,
            1.5037,
            0.7112,
            0.4237,
            0.2293,
            -0.2233,
            -1.8359,
            -0.9712,
            -0.6797,
            -0.5692,
            -0.3723,
            -0.3912,
            0.0405,
            0.3908,
            0.7464,
            1.3979,
            3.2717,
            2.7427,
            1.9780,
            1.6300,
            1.5079,
            2.2916,
            2.2916,
            2.2916,
        )

    // The prototype's correction for it in full mode (±8/±10 dB, no weighting) at 100 %.
    private val stuckFullCorrection =
        doubleArrayOf(
            3.0,
            3.0,
            3.0,
            10.0,
            8.0566,
            6.2860,
            5.4029,
            4.1763,
            2.5828,
            1.4992,
            1.1240,
            0.8200,
            -1.1166,
            -3.6717,
            -4.8560,
            -3.3986,
            -2.8461,
            -1.8613,
            -1.9562,
            0.2026,
            1.9538,
            3.7321,
            5.2191,
            5.4528,
            4.5712,
            3.2966,
            2.7166,
            2.5132,
            3.8194,
            3.8194,
            3.8194,
        )

    private fun noise(
        frames: Int,
        channels: Int = 2,
        seed: Int = 7,
    ): DoubleArray = Random(seed).let { r -> DoubleArray(frames * channels) { r.nextDouble(-0.5, 0.5) } }

    private fun Remaster.run(
        input: DoubleArray,
        block: Int = 960,
    ): DoubleArray {
        val out = input.copyOf()
        val frames = input.size / channels
        var p = 0
        while (p < frames) {
            val n = minOf(block, frames - p)
            val chunk = out.copyOfRange(p * channels, (p + n) * channels)
            process(chunk, n)
            chunk.copyInto(out, p * channels)
            p += n
        }
        return out
    }

    @Test
    fun correctionIsThePrototypes() {
        val corr = RemasterCorrection.of(stuckCurve)
        for (i in corr.indices) assertEquals(stuckCorrection[i], corr[i], 0.001, "third octave $i")
    }

    @Test
    fun responseFollowsThePrototypeCurve() {
        // Weighted at 100 %, full at 100 % and 160 %: the measured gain at each third-octave centre is
        // the prototype's correction. Under 63 Hz the prototype's own FIR smooths its curve.
        val cases =
            listOf(
                Triple(false, 1.0, stuckCorrection),
                Triple(true, 1.0, stuckFullCorrection),
                Triple(true, 1.6, DoubleArray(stuckFullCorrection.size) { 1.6 * stuckFullCorrection[it] }),
            )
        for ((full, intensity, expected) in cases) {
            val remaster =
                Remaster(rate, 1, full = full, sourceCurveDb = stuckCurve, keepLoudness = false).apply {
                    this.intensity = intensity
                }
            // Let the ramp end on silence, then measure each third-octave centre with a sine.
            remaster.run(DoubleArray(rate))
            for (i in RemasterCorrection.CENTRES.indices) {
                val f = RemasterCorrection.CENTRES[i]
                if (f < 63.0 || f > 16000.0) continue
                val n = rate * 2
                val sine = DoubleArray(n) { 0.1 * sin(2 * PI * f * it / rate) }
                val out = remaster.run(sine)
                val tail = n / 2
                val gain = 20 * log10(rms(out, tail) / rms(sine, tail))
                assertEquals(expected[i], gain, if (intensity > 1.0) 0.7 else 0.6, "full=$full ${intensity * 100} % $f Hz")
            }
        }
    }

    @Test
    fun lowSampleRatesStayStableOrBypassed() {
        // Every band's poles inside the unit circle, at any gain; under 32 kHz the module does nothing.
        for (r in intArrayOf(16_000, 22_050, 32_000, 44_100, 48_000)) {
            val bank = RemasterBank(r)
            val c = DoubleArray(5)
            for (b in 0 until bank.size) {
                for (g in doubleArrayOf(-16.0, 16.0)) {
                    bank.coefficients(b, g, c, 0)
                    assertTrue(abs(c[4]) < 1.0 && abs(c[3]) < 1.0 + c[4], "$r Hz band $b at $g dB")
                }
            }
            val music = noise(r * 2, seed = 9)
            val out = Remaster(r, 2, sourceCurveDb = stuckCurve).apply { intensity = Remaster.MAX_INTENSITY }.run(music)
            assertTrue(out.all { it.isFinite() && abs(it) < 8.0 }, "$r Hz")
            if (r < Remaster.MIN_SAMPLE_RATE) assertContentEquals(music, out)
        }
    }

    @Test
    fun intensityStopsAt160Percent() {
        val music = noise(rate, seed = 4)
        val most = Remaster(rate, 2, sourceCurveDb = stuckCurve).apply { intensity = Remaster.MAX_INTENSITY }
        val beyond = Remaster(rate, 2, sourceCurveDb = stuckCurve).apply { intensity = 5.0 }
        assertContentEquals(most.run(music), beyond.run(music))
    }

    @Test
    fun densifierOffIsBitExact() {
        val music = noise(rate * 15)
        val densifier = RemasterDensifier(rate, 2)
        val out = music.copyOf()
        densifier.process(out, rate * 15)
        assertContentEquals(music, out)
        assertTrue(densifier.isBypassed)
    }

    @Test
    fun densifierLiftsQuietPassagesOnly() {
        // 12 s loud, then alternating 2 s quiet (-20 dB) and 2 s loud: after the warm-up, the quiet
        // passages are lifted, by 6 dB at most, and the loud ones barely.
        val seconds = 30
        val r = Random(2)
        val signal =
            DoubleArray(rate * seconds) {
                val t = it / rate
                val quiet = t >= 12 && (t - 12) % 4 < 2
                r.nextDouble(-0.5, 0.5) * if (quiet) 0.1 else 1.0
            }
        val densifier = RemasterDensifier(rate, 1).apply { enabled = true }
        val out = signal.copyOf()
        var p = 0
        while (p < out.size) {
            val chunk = out.copyOfRange(p, minOf(p + 960, out.size))
            densifier.process(chunk, chunk.size)
            chunk.copyInto(out, p)
            p += chunk.size
        }

        fun liftDb(
            from: Double,
            to: Double,
        ): Double {
            val a = (from * rate).toInt()
            val b = (to * rate).toInt()
            var e1 = 0.0
            var e0 = 0.0
            for (i in a until b) {
                e1 += out[i] * out[i]
                e0 += signal[i] * signal[i]
            }
            return 10 * log10(e1 / e0)
        }
        val quiet = liftDb(25.0, 26.0)
        val loud = liftDb(27.5, 28.0)
        assertTrue(quiet in 2.0..6.01, "quiet passage lifted by $quiet dB")
        assertTrue(loud < quiet, "loud passage lifted by $loud dB, quiet by $quiet dB")
        assertTrue(out.all { it.isFinite() })
        assertTrue(densifier.liftDb <= RemasterDensifier.MAX_GAIN_DB)
    }

    @Test
    fun zeroIntensityIsBitExact() {
        val music = noise(rate * 3)
        val off = Remaster(rate, 2)
        assertContentEquals(music, off.run(music))
        assertTrue(off.isBypassed)

        // On, then back to 0 %: once the ramp and the filters' tail are over, bit for bit again.
        val remaster = Remaster(rate, 2, sourceCurveDb = stuckCurve).apply { intensity = 1.0 }
        val on = remaster.run(music)
        assertTrue(on.indices.any { on[it] != music[it] })
        remaster.intensity = 0.0
        remaster.run(noise(rate * 2, seed = 8))
        assertTrue(remaster.isBypassed)
        val after = noise(rate, seed = 9)
        assertContentEquals(after, remaster.run(after))
    }

    @Test
    fun rampsMakeNoClick() {
        // A 100 Hz tone, where the correction moves by several dB: a smooth ramp only adds sidebands
        // a few hertz wide; a step in the filters would spread energy far above 4 kHz.
        val remaster = Remaster(rate, 1, sourceCurveDb = stuckCurve)
        val seconds = 6
        val tone = DoubleArray(rate * seconds) { 0.5 * sin(2 * PI * 100.0 * it / rate) }
        val out = DoubleArray(tone.size)
        var p = 0
        while (p < tone.size) {
            remaster.intensity =
                when (p / (rate / 2)) {
                    1, 2 -> 1.0
                    3 -> 0.3
                    4, 5, 6 -> 0.0
                    7 -> 0.6
                    else -> 0.15
                }
            val chunk = tone.copyOfRange(p, minOf(p + 512, tone.size))
            remaster.process(chunk, chunk.size)
            chunk.copyInto(out, p)
            p += chunk.size
        }
        val high = highPass(out)
        // Skip the high-pass's own start; the residue of the tone itself sits near -100 dBFS.
        var worst = 0.0
        for (i in rate / 10 until high.size) worst = maxOf(worst, abs(high[i]))
        assertTrue(worst < 1e-4, "energy above 4 kHz peaks at ${20 * log10(worst)} dBFS")
    }

    @Test
    fun noNaNOnHardSignals() {
        val n = rate * 4
        val signals =
            listOf(
                DoubleArray(n * 2) { if ((it / 2 / 50) % 2 == 0) 1.0 else -1.0 },
                DoubleArray(n * 2) { if ((it / 2) % 2 == 0) 1.0 else -1.0 },
                DoubleArray(n * 2) { 1.0 },
                Random(3).let { r -> DoubleArray(n * 2) { r.nextDouble(-1.0, 1.0) } },
            )
        for (signal in signals) {
            val remaster = Remaster(rate, 2, full = true).apply { intensity = 1.0 }
            val out = remaster.run(signal, block = 333)
            assertTrue(out.all { it.isFinite() })
            assertTrue(remaster.gainsDb.all { it.isFinite() })
        }
    }

    @Test
    fun monoIsTheSameAsDualMono() {
        val mono = noise(rate * 40, channels = 1, seed = 11)
        val stereo = DoubleArray(mono.size * 2) { mono[it / 2] }
        val one = Remaster(rate, 1).apply { intensity = 0.6 }.run(mono)
        val two = Remaster(rate, 2).apply { intensity = 0.6 }.run(stereo)
        assertTrue(one.indices.any { one[it] != mono[it] }, "white noise is far from the target: it is corrected")
        for (i in one.indices) {
            assertEquals(one[i], two[2 * i])
            assertEquals(one[i], two[2 * i + 1])
        }
    }

    @Test
    fun silenceStaysSilent() {
        val remaster = Remaster(rate, 2).apply { intensity = 1.0 }
        val out = remaster.run(DoubleArray(rate * 10 * 2))
        assertTrue(out.all { it == 0.0 })
        assertEquals(0.0, remaster.analysedSeconds)
    }

    private fun rms(
        x: DoubleArray,
        from: Int,
    ): Double {
        var s = 0.0
        for (i in from until x.size) s += x[i] * x[i]
        return sqrt(s / (x.size - from))
    }

    private fun highPass(x: DoubleArray): DoubleArray {
        val filter = SoundBiquad.of(SoundFilter(SoundFilterType.HIGH_PASS, 4000.0, 0.0, 0.707), rate)!!
        var y = x
        repeat(2) {
            val out = DoubleArray(y.size)
            var x1 = 0.0
            var x2 = 0.0
            var y1 = 0.0
            var y2 = 0.0
            for (i in y.indices) {
                val v = filter.b0 * y[i] + filter.b1 * x1 + filter.b2 * x2 - filter.a1 * y1 - filter.a2 * y2
                x2 = x1
                x1 = y[i]
                y2 = y1
                y1 = v
                out[i] = v
            }
            y = out
        }
        return y
    }
}
