/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import kotlin.concurrent.Volatile
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * « Remaster auto », its optional densification: a slow upward compression that lifts the quiet
 * passages of a song and leaves its loud ones alone. The streaming version of the bench prototype's
 * `densify` (ratio 1.5, at most +6 dB, up in 1 s, back in 200 ms, steps of 1 ms).
 *
 * - The level is the mean power of the last 400 ms (the prototype centred that window on the moment:
 *   here only the past counts, so the gain answers 200 ms later).
 * - The threshold is the 80th percentile of the song's levels within 40 dB of its loudest, learnt as
 *   it plays; nothing is lifted during the first [WARM_UP_SECONDS] of a song.
 * - [enabled] fades the lift in and out over [RAMP_SECONDS]; off and settled, the buffer is not touched.
 *
 * Place it after [Remaster] and before the limiter: it can raise the level by up to [MAX_GAIN_DB].
 */
class RemasterDensifier(
    val sampleRate: Int,
    val channels: Int,
) {
    @Volatile var enabled: Boolean = false

    private val hop = max(1, (sampleRate / 1000.0).roundToInt())
    private val hopsPerSecond = sampleRate.toDouble() / hop
    private val window = (WINDOW_SECONDS * hopsPerSecond).roundToInt()
    private val powers = DoubleArray(window)
    private var powerPosition = 0
    private var powerSum = 0.0
    private val up = exp(-1.0 / (UP_SECONDS * hopsPerSecond))
    private val down = exp(-1.0 / (DOWN_SECONDS * hopsPerSecond))
    private val rampHops = max(1, (RAMP_SECONDS * hopsPerSecond).roundToInt())
    private val warmUpHops = (WARM_UP_SECONDS * hopsPerSecond).toLong()

    // Levels seen in this song, in 0.1 dB bins from LEVEL_FLOOR_DB.
    private val histogram = LongArray(BINS)
    private var hops = 0L
    private var loudestBin = -1
    private var threshold = Double.NaN

    private var hopEnergy = 0.0
    private var inHop = 0
    private var smoothedDb = 0.0
    private var amount = 0.0
    private var gain = 1.0
    private var previousGain = 1.0

    /** The lift applied now, in dB. */
    val liftDb: Double get() = smoothedDb * amount

    /** True while the buffer passes untouched. */
    val isBypassed: Boolean get() = amount == 0.0 && !enabled

    /** Works in place on [frames] interleaved frames of [buffer], ±1 full scale. */
    fun process(
        buffer: DoubleArray,
        frames: Int,
    ) {
        val scale = 1.0 / channels
        for (frame in 0 until frames) {
            if (inHop == 0) startHop()
            val base = frame * channels
            var mono = 0.0
            for (c in 0 until channels) mono += buffer[base + c]
            mono *= scale
            hopEnergy += mono * mono
            if (gain != 1.0 || previousGain != 1.0) {
                // Linear between the gains of two hops, as no step of 1 ms may be heard.
                val g = previousGain + (gain - previousGain) * (inHop + 1) / hop
                for (c in 0 until channels) buffer[base + c] *= g
            }
            if (++inHop == hop) endHop()
        }
    }

    /** A new song: its threshold is learnt again; the lift already playing fades with the level. */
    fun newSong() {
        histogram.fill(0L)
        hops = 0
        loudestBin = -1
        threshold = Double.NaN
    }

    private fun startHop() {
        previousGain = gain
        val level = 10.0 * log10(powerSum / window + 1e-12)
        val want =
            if (threshold.isNaN()) 0.0 else ((threshold - level) * (1.0 - 1.0 / RATIO)).coerceIn(0.0, MAX_GAIN_DB)
        val a = if (want > smoothedDb) up else down
        smoothedDb = a * smoothedDb + (1.0 - a) * want
        amount =
            if (enabled) min(1.0, amount + 1.0 / rampHops) else max(0.0, amount - 1.0 / rampHops)
        gain = if (amount == 0.0) 1.0 else 10.0.pow(smoothedDb * amount / 20.0)
    }

    private fun endHop() {
        inHop = 0
        val power = hopEnergy / hop
        hopEnergy = 0.0
        powerSum += power - powers[powerPosition]
        powers[powerPosition] = power
        powerPosition = if (powerPosition + 1 == window) 0 else powerPosition + 1
        if (powerSum < 0.0) powerSum = 0.0
        val level = 10.0 * log10(powerSum / window + 1e-12)
        val bin = ((level - LEVEL_FLOOR_DB) * 10.0).roundToInt().coerceIn(0, BINS - 1)
        histogram[bin]++
        if (bin > loudestBin) loudestBin = bin
        hops++
        if (hops >= warmUpHops && hops % THRESHOLD_EVERY_HOPS == 0L) threshold = percentile()
    }

    /** The 80th percentile of the levels within 40 dB of the loudest, as the prototype. */
    private fun percentile(): Double {
        val lowest = max(0, loudestBin - 400 + 1)
        var total = 0L
        for (b in lowest..loudestBin) total += histogram[b]
        if (total == 0L) return Double.NaN
        val rank = PERCENTILE * (total - 1)
        var seen = 0L
        for (b in lowest..loudestBin) {
            seen += histogram[b]
            if (seen > rank) return LEVEL_FLOOR_DB + b / 10.0
        }
        return LEVEL_FLOOR_DB + loudestBin / 10.0
    }

    companion object {
        const val RATIO = 1.5
        const val MAX_GAIN_DB = 6.0
        const val RAMP_SECONDS = 0.2
        const val WARM_UP_SECONDS = 10.0
        private const val WINDOW_SECONDS = 0.4
        private const val UP_SECONDS = 1.0
        private const val DOWN_SECONDS = 0.2
        private const val PERCENTILE = 0.8
        private const val LEVEL_FLOOR_DB = -120.0
        private const val BINS = 1400
        private const val THRESHOLD_EVERY_HOPS = 100L
    }
}
