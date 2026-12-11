/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * What a profile's filters do at one sample rate. The filters are scaled by the profile's correction;
 * the preamp comes from the real peak of that curve, and the makeup gain keeps the level at 1 kHz
 * within [LEVEL_WINDOW_DB] of the sound without equalizer.
 */
class SoundCurve private constructor(
    internal val biquads: List<SoundBiquad>,
    val sampleRate: Int,
    /** The curve's highest point above 30 Hz, before the preamp. */
    val peakDb: Double,
    val preampDb: Double,
    val makeupDb: Double,
) {
    /** The gain after the filters: preamp plus makeup. */
    val outputGainDb: Double get() = preampDb + makeupDb

    /** The filters alone at [frequency], without preamp or makeup. */
    fun filtersDb(frequency: Double): Double = biquads.sumOf { it.magnitudeDb(frequency, sampleRate) }

    /** The whole curve at [frequency]: filters, preamp and makeup. */
    fun responseDb(frequency: Double): Double = filtersDb(frequency) + outputGainDb

    /** The level difference at 1 kHz between the equalizer on and off. */
    val referenceLevelDb: Double get() = responseDb(REFERENCE_HZ)

    companion object {
        const val REFERENCE_HZ = 1000.0
        const val LEVEL_WINDOW_DB = 3.0
        const val LOWEST_HZ = 30.0
        const val HIGHEST_HZ = 20_000.0
        const val GRID_POINTS = 2048

        fun of(
            sound: SoundSettings,
            sampleRate: Int,
        ): SoundCurve {
            val biquads = scaled(sound.filters, sound.correction).mapNotNull { SoundBiquad.of(it, sampleRate) }
            val peak = peakDb(biquads, sampleRate)
            val preamp = -peak.coerceAtLeast(0.0)
            val level = biquads.sumOf { it.magnitudeDb(REFERENCE_HZ, sampleRate) } + preamp
            // The profile's own makeup, held so 1 kHz stays within the window; the limiter catches what passes 0 dBFS.
            val makeup = sound.makeupGainDb.coerceIn(-LEVEL_WINDOW_DB - level, LEVEL_WINDOW_DB - level)
            return SoundCurve(biquads, sampleRate, peak, preamp, makeup)
        }

        /** The filters at [correction] percent: gains scaled, high-passes kept while any correction applies. */
        fun scaled(
            filters: List<SoundFilter>,
            correction: Int,
        ): List<SoundFilter> {
            val share = correction.coerceIn(0, 100) / 100.0
            if (share == 0.0) return emptyList()
            return filters.mapNotNull { filter ->
                when (filter.type) {
                    SoundFilterType.HIGH_PASS -> filter
                    else -> filter.copy(gainDb = filter.gainDb * share).takeIf { it.gainDb != 0.0 }
                }
            }
        }

        /** The highest point of the curve on a dense log grid from 30 Hz up to 20 kHz or just below Nyquist. */
        internal fun peakDb(
            biquads: List<SoundBiquad>,
            sampleRate: Int,
        ): Double {
            if (biquads.isEmpty()) return 0.0
            val top = minOf(HIGHEST_HZ, sampleRate * 0.49)
            val step = ln(top / LOWEST_HZ) / (GRID_POINTS - 1)
            var peak = Double.NEGATIVE_INFINITY
            for (i in 0 until GRID_POINTS) {
                val frequency = LOWEST_HZ * exp(step * i)
                peak = maxOf(peak, biquads.sumOf { it.magnitudeDb(frequency, sampleRate) })
            }
            return peak
        }

        /** Tenths of a dB, for the screen and the log. */
        fun tenths(db: Double): Double = (db * 10).roundToInt() / 10.0
    }
}
