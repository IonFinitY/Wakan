/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.shared.wakan.WakanDjPlan
import kotlin.math.abs

/**
 * The DJ's sync: from the beats of the song playing (out) and of the one coming in (in), the speed the
 * incoming song must play at so its beats land on the others', corrected again at every look, as a DJ
 * keeps a hand on the platter. Its times are the songs' own (their positions), the speeds relative to normal.
 */
internal class WakanDjMixer(
    val plan: WakanDjPlan,
) {
    /** The incoming song's speed for its tempo to be the outgoing one's; null until both beats are read. */
    var tempoFactor: Double? = null
        private set

    /** The last gap between the two songs' beats, in ms as heard: positive when the incoming beats come late. */
    var errorMs = Double.NaN
        private set

    private var steady = 0

    /** Every look's gap, in ms, for the log: how the sync went. */
    val trail = mutableListOf<Int>()

    /** Both songs' beats within [LOCKED_MS] at the last looks: the mix can be heard. */
    val locked get() = steady >= LOCKED_LOOKS

    /** The beat as it plays now: read again at every look from the song playing. */
    var outGrid: WakanBeatGrid? = null
        private set

    /**
     * One look: the incoming song's speed to set now (relative to normal), or null when the beats cannot be
     * matched (no clear beat, or tempos too far apart to bend one to the other).
     */
    fun look(
        out: WakanBeatGrid?,
        incoming: WakanBeatGrid?,
        outPositionMs: Double,
        inPositionMs: Double,
        outSpeed: Double,
    ): Double? {
        if (out == null || incoming == null) return null
        if (out.confidence < MIN_CONFIDENCE || incoming.confidence < MIN_CONFIDENCE) return null
        outGrid = out
        // The incoming beat at the outgoing tempo, or at its double or half (a song at 64 mixes into one at 128).
        val period = listOf(incoming.periodMs, incoming.periodMs * 2, incoming.periodMs / 2).minBy { abs(it - out.periodMs) }
        val factor = outSpeed * period / out.periodMs
        if (abs(factor - 1.0) > MAX_STRETCH) return null
        tempoFactor = factor
        val inGrid = incoming.copy(periodMs = period)
        // When the next beat of each is heard, from now.
        val outNext = (out.nextBeat(outPositionMs) - outPositionMs) / outSpeed
        val inNext = (inGrid.nextBeat(inPositionMs) - inPositionMs) / factor
        val beat = out.periodMs / outSpeed
        var error = inNext - outNext
        while (error > beat / 2) error -= beat
        while (error < -beat / 2) error += beat
        errorMs = error
        trail += error.toInt()
        steady = if (abs(error) < LOCKED_MS) steady + 1 else 0
        // Late beats: a touch faster until they have caught up, over about a second.
        val correction = (error / CATCH_UP_MS).coerceIn(-MAX_CORRECTION, MAX_CORRECTION)
        return factor * (1.0 + correction)
    }

    companion object {
        /** A tempo is bent this much at most, as a DJ's pitch fader: past that, the songs are mixed without it. */
        const val MAX_STRETCH = 0.08
        const val MIN_CONFIDENCE = 2.0
        const val LOCKED_MS = 15.0
        const val LOCKED_LOOKS = 2
        const val CATCH_UP_MS = 1_000.0
        const val MAX_CORRECTION = 0.05

        /** How often the beats are read again. */
        const val LOOK_EVERY_MS = 350L
    }
}
