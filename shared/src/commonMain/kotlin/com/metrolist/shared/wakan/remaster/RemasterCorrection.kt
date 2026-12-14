/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min

/**
 * The matching equalizer's correction, ported from the bench prototype (`~/audio-bench/scripts/
 * proto_remaster.py`, `correction`): how far a song's tonal balance is from the target, then the part
 * of that gap that is corrected per frequency, with its limits.
 */
internal object RemasterCorrection {
    /** Third-octave centres, the same 31 points as the bench. */
    val CENTRES =
        doubleArrayOf(
            20.0,
            25.0,
            31.5,
            40.0,
            50.0,
            63.0,
            80.0,
            100.0,
            125.0,
            160.0,
            200.0,
            250.0,
            315.0,
            400.0,
            500.0,
            630.0,
            800.0,
            1000.0,
            1250.0,
            1600.0,
            2000.0,
            2500.0,
            3150.0,
            4000.0,
            5000.0,
            6300.0,
            8000.0,
            10000.0,
            12500.0,
            16000.0,
            20000.0,
        )

    /**
     * The target: the mean balance of the AI productions he likes (`seances/courbe_cible.json`, 14/12),
     * in dB relative to the mean of 200 Hz to 4 kHz.
     */
    val TARGET =
        doubleArrayOf(
            -27.59,
            -19.42,
            -9.85,
            0.42,
            4.16,
            5.38,
            4.85,
            3.66,
            3.3,
            2.83,
            3.19,
            1.78,
            1.99,
            -0.95,
            0.24,
            1.92,
            1.95,
            0.6,
            -0.08,
            -0.62,
            -2.17,
            -1.48,
            -2.67,
            -3.71,
            -3.65,
            -5.88,
            -7.17,
            -6.54,
            -10.47,
            -14.13,
            -23.36,
        )

    /** Below this mean gap (40 Hz to 16 kHz) the song is left alone, as in the prototype. */
    const val ACTIVE_DB = 1.5

    /** Once active, the correction stays until the gap falls under this: no flapping at the edge. */
    const val INACTIVE_DB = 1.2

    private val WEIGHT_FREQUENCIES = doubleArrayOf(20.0, 120.0, 300.0, 3000.0, 4000.0, 20000.0)
    private val WEIGHT_VALUES = doubleArrayOf(0.6, 0.6, 0.2, 0.2, 0.6, 0.6)

    // CENTRES[28] is 12.5 kHz.
    private const val I12500 = 28

    /** The mean absolute smoothed gap from 40 Hz to 16 kHz, in dB. */
    fun gap(source: DoubleArray): Double {
        val diff = smoothedGap(source)
        var sum = 0.0
        var count = 0
        for (i in CENTRES.indices) {
            if (CENTRES[i] in 40.0..16000.0) {
                sum += abs(diff[i])
                count++
            }
        }
        return sum / count
    }

    /**
     * The correction in dB per third octave for a song whose balance is [source] (relative to its
     * 200 Hz to 4 kHz mean), before the intensity; [full] corrects the whole gap with wider limits
     * (the prototype's P8). The caller decides whether the song is far enough to be corrected.
     */
    fun of(
        source: DoubleArray,
        full: Boolean = false,
    ): DoubleArray {
        val diff = smoothedGap(source)
        val corr = DoubleArray(CENTRES.size)
        val limitMid = if (full) 8.0 else 4.0
        val limitOut = if (full) 10.0 else 6.0
        for (i in CENTRES.indices) {
            val f = CENTRES[i]
            var weight = if (full) 1.0 else interpolate(log2(f))
            // Build-up of 200-400 Hz above the target: a fault, corrected at 50 %.
            if (!full && f in 200.0..400.0 && diff[i] < -1.5) weight = 0.5
            val limit = if (f in 120.0..4000.0) limitMid else limitOut
            corr[i] = (diff[i] * weight).coerceIn(-limit, limit)
        }
        // No boost where the song has almost nothing: rumble under 63 Hz.
        var reference = Double.NEGATIVE_INFINITY
        for (i in CENTRES.indices) if (CENTRES[i] in 63.0..125.0) reference = max(reference, source[i])
        for (i in CENTRES.indices) {
            if (CENTRES[i] < 63.0 && source[i] < reference - 25.0) corr[i] = min(corr[i], 3.0)
        }
        for (i in CENTRES.indices) if (CENTRES[i] >= 16000.0) corr[i] = min(corr[i], corr[I12500])
        return corr
    }

    /** Target minus source, averaged over three neighbouring thirds (one octave), edges repeated. */
    private fun smoothedGap(source: DoubleArray): DoubleArray {
        val n = CENTRES.size
        val diff = DoubleArray(n) { TARGET[it] - source[it] }
        return DoubleArray(n) { i -> (diff[max(i - 1, 0)] + diff[i] + diff[min(i + 1, n - 1)]) / 3.0 }
    }

    private fun interpolate(logF: Double): Double {
        val first = log2(WEIGHT_FREQUENCIES.first())
        if (logF <= first) return WEIGHT_VALUES.first()
        for (k in 1 until WEIGHT_FREQUENCIES.size) {
            val x1 = log2(WEIGHT_FREQUENCIES[k])
            if (logF <= x1) {
                val x0 = log2(WEIGHT_FREQUENCIES[k - 1])
                val t = (logF - x0) / (x1 - x0)
                return WEIGHT_VALUES[k - 1] + t * (WEIGHT_VALUES[k] - WEIGHT_VALUES[k - 1])
            }
        }
        return WEIGHT_VALUES.last()
    }
}
