/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.abs
import kotlin.math.log10

/**
 * Stereo widening by mid/side only: no reverb, no delay, no crossfeed, so no comb filtering and no
 * room. The mid passes untouched; the side goes through a high shelf of [MAX_SIDE_BOOST] × amount
 * (up to +4.1 dB) centred on [SHELF_HZ], so the bass side stays as it is and the bass stays centred.
 *
 * The shelf is the split the widening needs: shelf(S) = S + (g − 1)·H(S), with S_high = H(S) and
 * S_low = S − S_high summing back exactly. A plain high-pass for H was rejected: its phase near the
 * crossover cancels part of the side (a dip of 0.7 to 5 dB, depending on its order), where the
 * Butterworth shelf (Q 0.707) rises monotonically from 0 dB to g and stays within 4° of phase at 1 kHz.
 *
 * A mono frame (L = R) has a side of exactly 0 and comes out bit for bit, so mono compatibility and
 * the chain's level at 1 kHz are kept.
 *
 * No loudness cap on the side: a cap would undo the widening on the very material it is asked for
 * (a wide mix is mostly side). In music the side is usually 10 to 20 dB below the mid, so the total
 * rise stays well under 1 dB; a source panned hard to one side gains at most 2.3 dB on that side at
 * full amount, and the limiter catches the peaks.
 */
internal class SoundStereoWidener(
    sampleRate: Int,
    amount: Double,
) : SoundModule {
    private val shelf =
        requireNotNull(
            SoundBiquad.of(
                SoundFilter(SoundFilterType.HIGH_SHELF, SHELF_HZ, sideGainDb(amount), SHELF_Q),
                sampleRate,
            ),
        ) { "No side shelf at $sampleRate Hz" }

    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    override fun process(frame: DoubleArray) {
        val left = frame[0]
        val right = frame[1]
        val mid = (left + right) * 0.5
        val side = (left - right) * 0.5
        var widened = shelf.b0 * side + shelf.b1 * x1 + shelf.b2 * x2 - shelf.a1 * y1 - shelf.a2 * y2
        // Keeps the decaying tail out of the denormals once the side falls silent.
        if (abs(widened) < FLOOR) widened = 0.0
        x2 = x1
        x1 = side
        y2 = y1
        y1 = widened
        frame[0] = mid + widened
        frame[1] = mid - widened
    }

    companion object {
        /** Side gain at full amount: 1 + this (×1.6, +4.1 dB). */
        const val MAX_SIDE_BOOST = 0.6

        /** Midpoint of the side shelf: half the boost here, all of it from about 700 Hz. */
        const val SHELF_HZ = 200.0

        const val SHELF_Q = 0.707

        private const val MIN_SAMPLE_RATE = 8_000
        private const val FLOOR = 1e-20

        /** The side gain, in dB, for an [amount] from 0 to 1. */
        fun sideGainDb(amount: Double): Double = 20.0 * log10(1.0 + MAX_SIDE_BOOST * amount.coerceIn(0.0, 1.0))

        /** Null when off, at 0, or not stereo: then the module does not exist and cannot touch the sound. */
        fun of(
            sound: SoundSettings,
            sampleRate: Int,
            channels: Int,
        ): SoundStereoWidener? {
            if (channels != 2 || !sound.spaceOn || sound.space <= 0 || sampleRate < MIN_SAMPLE_RATE) return null
            return SoundStereoWidener(sampleRate, sound.space.coerceAtMost(100) / 100.0)
        }
    }
}
