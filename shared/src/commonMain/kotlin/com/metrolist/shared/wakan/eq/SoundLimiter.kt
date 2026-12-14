/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The last stage: a look-ahead peak limiter, linked across channels. Below the ceiling it leaves the
 * sound untouched (gain exactly 1, only delayed); before a real peak it lowers the gain smoothly over
 * the look-ahead, so the peak itself never passes the ceiling, then lets the gain back up.
 *
 * The gain asked for each frame goes through a minimum over the look-ahead window plus one frame,
 * then an average over the look-ahead: the average reaches the peak's gain exactly when the peak
 * leaves the delay.
 */
internal class SoundLimiter(
    sampleRate: Int,
    private val channels: Int,
    /**
     * Wakan Remaster: the peaks between samples count too (4x oversampled, as a true-peak meter) and
     * the ceiling is -1 dBTP. Costs [INTERPOLATION_HALF] frames of extra delay.
     */
    private val truePeak: Boolean = false,
) {
    val lookAheadFrames = (sampleRate * LOOK_AHEAD_SECONDS).roundToInt().coerceAtLeast(2)

    /** Frames between a sample going in and the same sample coming out. */
    val latencyFrames get() = lookAheadFrames + if (truePeak) INTERPOLATION_HALF else 0

    private val ceiling = if (truePeak) TRUE_PEAK_CEILING else CEILING

    // True peak: the last 2 x INTERPOLATION_HALF + 1 frames, newest at historyPosition.
    private val historySize = 2 * INTERPOLATION_HALF + 1
    private val history = DoubleArray(if (truePeak) historySize * channels else 0)
    private var historyPosition = 0
    private var previousInterval = 0.0
    private val delayed = DoubleArray(channels)

    private val release = 1.0 - exp(-1.0 / (sampleRate * RELEASE_SECONDS))
    private val delay = DoubleArray(lookAheadFrames * channels)
    private var delayPosition = 0

    // Sliding minimum of the asked gains: a monotone queue of (frame, gain).
    private val minFrames = LongArray(lookAheadFrames + 2)
    private val minGains = DoubleArray(lookAheadFrames + 2)
    private var minHead = 0
    private var minSize = 0

    // Moving average of that minimum.
    private val averageRing = DoubleArray(lookAheadFrames) { 1.0 }
    private var averagePosition = 0
    private var averageSum = lookAheadFrames.toDouble()
    private var belowOne = 0

    private var frame = 0L
    private var gain = 1.0

    /** The lowest gain since the last read, in dB of reduction. */
    var lowestGain = 1.0

    fun reset() {
        history.fill(0.0)
        historyPosition = 0
        previousInterval = 0.0
        delay.fill(0.0)
        delayPosition = 0
        minHead = 0
        minSize = 0
        averageRing.fill(1.0)
        averagePosition = 0
        averageSum = lookAheadFrames.toDouble()
        belowOne = 0
        frame = 0L
        gain = 1.0
        lowestGain = 1.0
    }

    /** Takes one frame from [input] at [offset] and writes the frame leaving the delay to [output] at [offset]. */
    fun process(
        input: DoubleArray,
        output: DoubleArray,
        offset: Int,
    ) {
        var peak = 0.0
        val entering: DoubleArray
        val enteringOffset: Int
        if (truePeak) {
            peak = truePeakOf(input, offset)
            entering = delayed
            enteringOffset = 0
        } else {
            for (c in 0 until channels) peak = maxOf(peak, abs(input[offset + c]))
            entering = input
            enteringOffset = offset
        }
        // NaN compares false: a peak that is not finite is cut to nothing rather than let through.
        val asked = if (!peak.isFinite()) 0.0 else if (peak > ceiling) ceiling / peak else 1.0
        pushMinimum(asked)
        val minimum = minGains[minHead]

        val leaving = averageRing[averagePosition]
        if (leaving < 1.0) belowOne--
        if (minimum < 1.0) belowOne++
        averageSum += minimum - leaving
        averageRing[averagePosition] = minimum
        averagePosition = (averagePosition + 1) % lookAheadFrames
        if (belowOne == 0) averageSum = lookAheadFrames.toDouble()
        val average = if (belowOne == 0) 1.0 else minOf(1.0, averageSum / lookAheadFrames)

        gain = if (average <= gain) average else gain + (average - gain) * release
        if (average == 1.0 && 1.0 - gain < SNAP) gain = 1.0
        lowestGain = minOf(lowestGain, gain)

        val base = delayPosition * channels
        for (c in 0 until channels) {
            val leavingSample = delay[base + c]
            delay[base + c] = entering[enteringOffset + c].takeIf { it.isFinite() } ?: 0.0
            output[offset + c] = leavingSample * gain
        }
        delayPosition = (delayPosition + 1) % lookAheadFrames
        frame++
    }

    /**
     * Stores the frame coming in, puts the frame INTERPOLATION_HALF older into [delayed], and returns
     * that older frame's peak: its samples and the 4x interpolated points on both sides of it.
     */
    private fun truePeakOf(
        input: DoubleArray,
        offset: Int,
    ): Double {
        historyPosition = if (historyPosition + 1 == historySize) 0 else historyPosition + 1
        for (c in 0 until channels) history[historyPosition * channels + c] = input[offset + c]
        // The frame m = newest - HALF, and the interval from m to m + 1.
        var samplePeak = 0.0
        var interval = 0.0
        for (c in 0 until channels) {
            val m = sampleAt(INTERPOLATION_HALF, c)
            delayed[c] = m
            samplePeak = maxOf(samplePeak, abs(m))
            for (phase in 0 until PHASES - 1) {
                var y = 0.0
                val taps = INTERPOLATION_TAPS[phase]
                // Tap k (from -HALF + 1 to HALF) weighs the sample at m + k.
                for (k in taps.indices) y += taps[k] * sampleAt(INTERPOLATION_HALF - (k - INTERPOLATION_HALF + 1), c)
                interval = maxOf(interval, abs(y))
            }
        }
        val peak = maxOf(samplePeak, interval, previousInterval)
        previousInterval = interval
        return peak
    }

    /** The sample [age] frames before the newest, channel [c]. */
    private fun sampleAt(
        age: Int,
        c: Int,
    ): Double {
        var i = historyPosition - age
        if (i < 0) i += historySize
        return history[i * channels + c]
    }

    private fun pushMinimum(asked: Double) {
        val capacity = minFrames.size
        // The window spans the delay and the frame coming in. Drop the gains that left it, then those
        // no lower than the new one.
        while (minSize > 0 && minFrames[minHead] < frame - lookAheadFrames) {
            minHead = (minHead + 1) % capacity
            minSize--
        }
        while (minSize > 0) {
            val last = (minHead + minSize - 1) % capacity
            if (minGains[last] < asked) break
            minSize--
        }
        val slot = (minHead + minSize) % capacity
        minFrames[slot] = frame
        minGains[slot] = asked
        minSize++
    }

    companion object {
        /** -0.5 dBFS: room for the dither and the rounding to 16 bits. */
        const val CEILING = 0.944

        /** -1.05 dBTP: -1 dBTP with a little room for what 4x interpolation can miss. */
        const val TRUE_PEAK_CEILING = 0.8861
        const val INTERPOLATION_HALF = 8
        private const val PHASES = 4

        // Windowed-sinc taps for the points at 1/4, 2/4 and 3/4 between two samples.
        private val INTERPOLATION_TAPS =
            Array(PHASES - 1) { p ->
                val fraction = (p + 1).toDouble() / PHASES
                DoubleArray(2 * INTERPOLATION_HALF) { j ->
                    val t = (j - INTERPOLATION_HALF + 1) - fraction
                    val sinc = sin(PI * t) / (PI * t)
                    sinc * (0.5 + 0.5 * cos(PI * t / INTERPOLATION_HALF))
                }
            }
        const val LOOK_AHEAD_SECONDS = 0.0015
        const val RELEASE_SECONDS = 0.08
        private const val SNAP = 1e-6
    }
}
