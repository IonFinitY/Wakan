/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/**
 * Where a song really starts for a dance floor: past a slow intro, at the first moment its bass, its beat and its
 * level are all those of the rest of the song. Read from the song's own sound (mono samples, fed in order), each
 * second against the song's usual second, so a quiet recording and a loud one are judged alike.
 * Measured on 64 songs (~/Wakan-dj/intros): Freed From Desire 57 s, Wake Me Up 38 s, Uptown Funk 16 s,
 * Billie Jean at once.
 */
class WakanPartyCueFinder(
    sampleRate: Int,
) {
    private val hop = max(1, sampleRate / HOPS_PER_SECOND)
    private val smooth = 1.0 - exp(-2.0 * PI * BASS_HZ / sampleRate)
    private var low1 = 0.0
    private var low2 = 0.0
    private var inHop = 0
    private var hopAll = 0.0
    private var hopLow = 0.0
    private var lastAll = Double.NaN
    private var lastLow = Double.NaN
    private var hops = 0
    private var all = 0.0
    private var low = 0.0
    private var beat = 0.0
    private val levels = mutableListOf<Double>()
    private val basses = mutableListOf<Double>()
    private val beats = mutableListOf<Double>()

    fun add(sample: Float) {
        val x = sample.toDouble()
        low1 += smooth * (x - low1)
        low2 += smooth * (low1 - low2)
        hopAll += x * x
        hopLow += low2 * low2
        if (++inHop >= hop) endHop()
    }

    private fun endHop() {
        val e = hopAll / inHop
        val b = hopLow / inHop
        val logAll = ln(1 + 1000 * e)
        val logLow = ln(1 + 1000 * b)
        if (!lastAll.isNaN()) beat += max(0.0, logAll - lastAll) + 2 * max(0.0, logLow - lastLow)
        lastAll = logAll
        lastLow = logLow
        all += e
        low += b
        inHop = 0
        hopAll = 0.0
        hopLow = 0.0
        if (++hops == HOPS_PER_SECOND) {
            levels += all / hops
            basses += low / hops
            beats += beat / hops
            hops = 0
            all = 0.0
            low = 0.0
            beat = 0.0
        }
    }

    /** The second the song's groove is in, in ms: 0 when it starts with it, null when it never comes early enough to dance. */
    fun cueMs(): Long? {
        if (levels.size < 4 * HOLD_S) return 0L
        val level = usual(levels) * 10.0.pow(LEVEL_DB / 10)
        val bass = usual(basses) * 10.0.pow(BASS_DB / 10)
        val rhythm = usual(beats) * BEAT_SHARE

        fun on(
            from: Int,
            seconds: Int,
        ) = mean(levels, from, seconds) >= level && mean(basses, from, seconds) >= bass && mean(beats, from, seconds) >= rhythm
        // The next seconds as a whole, and the first two as well: not a bar before the beat drops.
        val second = (0..minOf(LATEST_S, levels.size - HOLD_S)).firstOrNull { on(it, HOLD_S) && on(it, 2) } ?: return null
        return if (second < EARLY_S) 0L else second * 1_000L
    }

    /**
     * The second the song's groove ends, in ms: past it come the fade-out, the slowing down or the silence that
     * leave a hole on the floor (« certains sont très lents faisant un trou de rythme », 21/12). Null when the
     * groove runs to the end, or the song is too short to tell.
     * Measured on 64 songs (~/Wakan-dj/intros/sortie_kotlin.py): The Rakes 79 s before the end, Portugal. The Man
     * 39 s, Bruno Mars 34 s, Uptown Funk 2 s.
     */
    fun grooveEndMs(): Long? {
        if (levels.size < 4 * HOLD_S) return null
        val level = usual(levels) * 10.0.pow(LEVEL_DB / 10)
        val bass = usual(basses) * 10.0.pow(BASS_DB / 10)
        val rhythm = usual(beats) * BEAT_SHARE

        fun on(
            from: Int,
            seconds: Int,
        ) = mean(levels, from, seconds) >= level && mean(basses, from, seconds) >= bass && mean(beats, from, seconds) >= rhythm
        // The last seconds as a whole, and the last two as well: not a bar after the beat stops.
        val end = (levels.size downTo HOLD_S).firstOrNull { on(it - HOLD_S, HOLD_S) && on(it - 2, 2) } ?: return null
        return if (levels.size - end <= EARLY_S) null else end * 1_000L
    }

    private fun usual(values: List<Double>) = values.sorted()[(values.size * 0.7).toInt().coerceAtMost(values.lastIndex)]

    private fun mean(
        values: List<Double>,
        from: Int,
        seconds: Int,
    ) = values.subList(from, from + seconds).average()

    companion object {
        private const val HOPS_PER_SECOND = 100
        private const val BASS_HZ = 150.0
        private const val HOLD_S = 8
        private const val LEVEL_DB = -6.0
        private const val BASS_DB = -10.0
        private const val BEAT_SHARE = 0.55

        /** A groove that comes later than this is no dance song's: a ballad that builds up (Careless Whisper, 81 s). */
        private const val LATEST_S = 70

        /** A groove this early, or ending this close to the end, needs no cue: the mix covers it. */
        private const val EARLY_S = 4
    }
}
