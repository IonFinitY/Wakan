/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One RBJ biquad (Audio EQ Cookbook), normalized by a0. */
internal class SoundBiquad(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    fun magnitudeDb(
        frequency: Double,
        sampleRate: Int,
    ): Double {
        val w = 2.0 * PI * frequency / sampleRate
        val cos1 = cos(w)
        val sin1 = sin(w)
        val cos2 = cos(2 * w)
        val sin2 = sin(2 * w)
        val numeratorRe = b0 + b1 * cos1 + b2 * cos2
        val numeratorIm = b1 * sin1 + b2 * sin2
        val denominatorRe = 1.0 + a1 * cos1 + a2 * cos2
        val denominatorIm = a1 * sin1 + a2 * sin2
        return 10.0 *
            log10(
                (numeratorRe * numeratorRe + numeratorIm * numeratorIm) /
                    (denominatorRe * denominatorRe + denominatorIm * denominatorIm),
            )
    }

    companion object {
        /** Null when the filter cannot exist at this sample rate (at or above Nyquist, or a bad Q). */
        fun of(
            filter: SoundFilter,
            sampleRate: Int,
        ): SoundBiquad? {
            val nyquist = sampleRate / 2.0
            if (!filter.frequency.isFinite() || filter.frequency <= 0.0 || filter.frequency >= nyquist * 0.98) return null
            if (!filter.q.isFinite() || filter.q <= 0.0 || !filter.gainDb.isFinite()) return null
            val a = 10.0.pow(filter.gainDb / 40.0)
            val w = 2.0 * PI * filter.frequency / sampleRate
            val cosW = cos(w)
            val alpha = sin(w) / (2.0 * filter.q)
            val shelf = 2.0 * sqrt(a) * alpha
            val b: DoubleArray
            val d: DoubleArray
            when (filter.type) {
                SoundFilterType.PEAK -> {
                    b = doubleArrayOf(1 + alpha * a, -2 * cosW, 1 - alpha * a)
                    d = doubleArrayOf(1 + alpha / a, -2 * cosW, 1 - alpha / a)
                }

                SoundFilterType.LOW_SHELF -> {
                    b =
                        doubleArrayOf(
                            a * ((a + 1) - (a - 1) * cosW + shelf),
                            2 * a * ((a - 1) - (a + 1) * cosW),
                            a * ((a + 1) - (a - 1) * cosW - shelf),
                        )
                    d = doubleArrayOf((a + 1) + (a - 1) * cosW + shelf, -2 * ((a - 1) + (a + 1) * cosW), (a + 1) + (a - 1) * cosW - shelf)
                }

                SoundFilterType.HIGH_SHELF -> {
                    b =
                        doubleArrayOf(
                            a * ((a + 1) + (a - 1) * cosW + shelf),
                            -2 * a * ((a - 1) + (a + 1) * cosW),
                            a * ((a + 1) + (a - 1) * cosW - shelf),
                        )
                    d = doubleArrayOf((a + 1) - (a - 1) * cosW + shelf, 2 * ((a - 1) - (a + 1) * cosW), (a + 1) - (a - 1) * cosW - shelf)
                }

                SoundFilterType.HIGH_PASS -> {
                    b = doubleArrayOf((1 + cosW) / 2, -(1 + cosW), (1 + cosW) / 2)
                    d = doubleArrayOf(1 + alpha, -2 * cosW, 1 - alpha)
                }
            }
            val a0 = d[0]
            return SoundBiquad(b[0] / a0, b[1] / a0, b[2] / a0, d[1] / a0, d[2] / a0)
        }
    }
}
