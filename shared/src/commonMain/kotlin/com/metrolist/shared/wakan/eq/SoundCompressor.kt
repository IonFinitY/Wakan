/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

/**
 * A gentle downward compressor, linked across channels, placed just before the limiter. It only ever
 * lowers the loud passages: there is no makeup gain, since the profile's makeup does the level matching
 * and must stay within its bounds. Below the threshold the gain is exactly 1, so quiet music passes
 * bit for bit.
 *
 * The detector is the RMS of the loudest channel over [DETECTOR_SECONDS]; the static curve has a soft
 * knee that starts at the threshold (not centred on it) so nothing below the threshold is touched. The
 * reduction, in dB, is smoothed with a fast attack and a slow release.
 */
internal class SoundCompressor(
    sampleRate: Int,
    private val channels: Int,
    amount: Double,
) : SoundModule {
    /** 1 - 1/ratio: the share of the level above the threshold that is taken away. */
    private val strength = 1.0 - 1.0 / ratio(amount)
    private val detect = coefficient(sampleRate, DETECTOR_SECONDS)
    private val attack = coefficient(sampleRate, ATTACK_SECONDS)
    private val release = coefficient(sampleRate, RELEASE_SECONDS)
    private var meanSquare = 0.0
    private var reductionDb = 0.0

    /** The reduction applied to the last frame, in dB: 0 when untouched, 4 when 4 dB quieter. Never negative. */
    val gainReductionDb get() = reductionDb

    override fun process(frame: DoubleArray) {
        var square = 0.0
        for (c in 0 until channels) {
            val sample = frame[c]
            square = maxOf(square, sample * sample)
        }
        meanSquare += (square - meanSquare) * detect
        // Keeps silence out of the denormals.
        if (meanSquare < FLOOR) meanSquare = 0.0

        val target = if (meanSquare <= THRESHOLD_SQUARE) 0.0 else staticReductionDb(10.0 * log10(meanSquare))
        reductionDb += (target - reductionDb) * (if (target > reductionDb) attack else release)
        // The release only nears 0 dB; the last step left is far below hearing.
        if (target == 0.0 && reductionDb < SNAP_DB) reductionDb = 0.0
        if (reductionDb == 0.0) return

        val gain = exp(-reductionDb * DB_TO_LN)
        for (c in 0 until channels) frame[c] *= gain
    }

    /** The steady-state reduction, in dB (≥ 0), for a detected RMS [levelDb]. */
    private fun staticReductionDb(levelDb: Double): Double {
        val over = levelDb - THRESHOLD_DB
        return when {
            over <= 0.0 -> 0.0
            over < KNEE_DB -> strength * over * over / (2.0 * KNEE_DB)
            else -> strength * (over - KNEE_DB / 2.0)
        }
    }

    companion object {
        /** RMS level, in dBFS, where the compression starts. */
        const val THRESHOLD_DB = -20.0

        /** Width of the soft knee above the threshold, in dB. */
        const val KNEE_DB = 6.0

        /** Ratio at full amount: 1 + this (3:1). */
        const val MAX_EXTRA_RATIO = 2.0

        const val DETECTOR_SECONDS = 0.010
        const val ATTACK_SECONDS = 0.015
        const val RELEASE_SECONDS = 0.200

        private const val SNAP_DB = 1e-3
        private const val FLOOR = 1e-20
        private val THRESHOLD_SQUARE = 10.0.pow(THRESHOLD_DB / 10.0)
        private val DB_TO_LN = ln(10.0) / 20.0

        private fun ratio(amount: Double): Double = 1.0 + MAX_EXTRA_RATIO * amount.coerceIn(0.0, 1.0)

        /** The compressor of [sound], or null when it is off: an off compressor is not built at all. */
        fun of(
            sound: SoundSettings,
            sampleRate: Int,
            channels: Int,
        ): SoundCompressor? {
            if (!sound.compressorOn || sound.compressor <= 0) return null
            return SoundCompressor(sampleRate, channels, sound.compressor.coerceAtMost(100) / 100.0)
        }

        private fun coefficient(
            sampleRate: Int,
            seconds: Double,
        ): Double = 1.0 - exp(-1.0 / (sampleRate * seconds))
    }
}
