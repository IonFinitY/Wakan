/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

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
) {
    val lookAheadFrames = (sampleRate * LOOK_AHEAD_SECONDS).roundToInt().coerceAtLeast(2)

    /** Frames between a sample going in and the same sample coming out. */
    val latencyFrames get() = lookAheadFrames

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
        for (c in 0 until channels) peak = maxOf(peak, abs(input[offset + c]))
        val asked = if (peak > CEILING) CEILING / peak else 1.0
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
            delay[base + c] = input[offset + c]
            output[offset + c] = leavingSample * gain
        }
        delayPosition = (delayPosition + 1) % lookAheadFrames
        frame++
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
        const val LOOK_AHEAD_SECONDS = 0.0015
        const val RELEASE_SECONDS = 0.08
        private const val SNAP = 1e-6
    }
}
