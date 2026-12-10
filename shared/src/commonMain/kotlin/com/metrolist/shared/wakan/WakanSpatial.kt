/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Space around a stereo sound, on samples between -1 and 1, interleaved left/right:
 * - crossfeed, for headphones: each ear hears a little of the other side's low and middle sounds,
 *   a fraction of a millisecond later, as from speakers in front of you, instead of the sound
 *   sitting inside the head. A sound in the middle (a voice) is left exactly as it was;
 * - width: the sides of the image made wider (or narrower), the bass kept in the middle so it never
 *   turns hollow;
 * - room: a few early reflections, softened like on real walls, left and right different, which
 *   give the sound a place around you.
 * One instance per audio pipeline: it keeps the filters' and the reflections' history.
 */
class WakanSpatial(
    private val sampleRate: Int,
) {
    private var settings = WakanAudio.Spatial.NONE

    val isActive: Boolean get() = settings.isActive

    // One-pole low-pass coefficients.
    private val crossAlpha = alpha(CROSSFEED_HZ)
    private val bassAlpha = alpha(WIDTH_BASS_HZ)
    private val roomAlpha = alpha(ROOM_DAMPING_HZ)

    private val crossDelay = (sampleRate * CROSSFEED_DELAY_S).roundToInt().coerceAtLeast(1)
    private val leftTaps = ROOM_LEFT_MS.map { (sampleRate * it / 1000.0).roundToInt() }.toIntArray()
    private val rightTaps = ROOM_RIGHT_MS.map { (sampleRate * it / 1000.0).roundToInt() }.toIntArray()
    private val historySize = (maxOf(leftTaps.max(), rightTaps.max(), crossDelay) + 1)

    private val historyLeft = DoubleArray(historySize)
    private val historyRight = DoubleArray(historySize)
    private var position = 0

    private var crossLowLeft = 0.0
    private var crossLowRight = 0.0
    private var directLowLeft = 0.0
    private var directLowRight = 0.0
    private var sideLow = 0.0
    private var roomLowLeft = 0.0
    private var roomLowRight = 0.0

    fun update(settings: WakanAudio.Spatial) {
        this.settings = settings
    }

    fun reset() {
        historyLeft.fill(0.0)
        historyRight.fill(0.0)
        position = 0
        crossLowLeft = 0.0
        crossLowRight = 0.0
        directLowLeft = 0.0
        directLowRight = 0.0
        sideLow = 0.0
        roomLowLeft = 0.0
        roomLowRight = 0.0
    }

    /** Processes [count] interleaved stereo samples in place. */
    fun process(
        samples: DoubleArray,
        count: Int,
    ) {
        val s = settings
        if (!s.isActive) return
        val feed = s.crossfeed
        val width = s.width
        val room = s.room
        var i = 0
        while (i + 1 < count) {
            var left = samples[i]
            var right = samples[i + 1]
            // The dry input, kept for the delays.
            historyLeft[position] = left
            historyRight[position] = right

            if (feed > 0.0) {
                val delayed = (position - crossDelay + historySize) % historySize
                crossLowLeft += crossAlpha * (historyLeft[delayed] - crossLowLeft)
                crossLowRight += crossAlpha * (historyRight[delayed] - crossLowRight)
                directLowLeft += crossAlpha * (left - directLowLeft)
                directLowRight += crossAlpha * (right - directLowRight)
                // What each side gives to the other, it loses itself: a centred sound is unchanged.
                left = left - feed * directLowLeft + feed * crossLowRight
                right = right - feed * directLowRight + feed * crossLowLeft
            }

            if (width != 1.0) {
                val mid = (left + right) * 0.5
                val side = (left - right) * 0.5
                sideLow += bassAlpha * (side - sideLow)
                val wide = sideLow + (side - sideLow) * width
                left = mid + wide
                right = mid - wide
            }

            if (room > 0.0) {
                var reflectedLeft = 0.0
                var reflectedRight = 0.0
                for (t in leftTaps.indices) {
                    val gain = ROOM_GAINS[t]
                    val l = historyLeft[(position - leftTaps[t] + historySize) % historySize]
                    val r = historyRight[(position - leftTaps[t] + historySize) % historySize]
                    // Alternate walls: some reflections come from the other side.
                    reflectedLeft += gain * (if (t % 2 == 0) l else r)
                    val l2 = historyLeft[(position - rightTaps[t] + historySize) % historySize]
                    val r2 = historyRight[(position - rightTaps[t] + historySize) % historySize]
                    reflectedRight += gain * (if (t % 2 == 0) r2 else l2)
                }
                roomLowLeft += roomAlpha * (reflectedLeft - roomLowLeft)
                roomLowRight += roomAlpha * (reflectedRight - roomLowRight)
                left += room * roomLowLeft
                right += room * roomLowRight
            }

            samples[i] = left
            samples[i + 1] = right
            position = (position + 1) % historySize
            i += 2
        }
    }

    private fun alpha(cutoff: Double): Double = 1.0 - exp(-2.0 * PI * cutoff / sampleRate)

    private companion object {
        const val CROSSFEED_HZ = 700.0
        const val CROSSFEED_DELAY_S = 0.0003
        const val WIDTH_BASS_HZ = 160.0
        const val ROOM_DAMPING_HZ = 5000.0
        val ROOM_LEFT_MS = doubleArrayOf(7.3, 13.1, 19.7, 27.1)
        val ROOM_RIGHT_MS = doubleArrayOf(8.9, 15.4, 22.3, 29.6)
        val ROOM_GAINS = doubleArrayOf(0.9, 0.7, 0.55, 0.4)
    }
}
