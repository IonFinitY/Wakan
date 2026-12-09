/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings

/**
 * The timing the user set for each film's or episode's internet subtitles, kept across restarts: a
 * film resumed the next day from "Continue" has its subtitles in sync again. Only the latest ones
 * are kept.
 */
object IptvSubtitleShifts {
    internal const val MAX_KEPT = 100

    private fun key(
        id: Long,
        episode: Boolean,
    ) = (if (episode) "e" else "m") + id

    // "m123=1500,e45=-500", the latest last.
    internal fun parse(text: String): List<Pair<String, Long>> =
        text.split(',').mapNotNull { item ->
            val key = item.substringBefore('=', "")
            val shift = item.substringAfter('=', "").toLongOrNull()
            if (key.length < 2 || key[0] !in "em" || key.drop(1).toLongOrNull() == null || shift == null) null else key to shift
        }

    internal fun format(entries: List<Pair<String, Long>>): String = entries.joinToString(",") { (key, shift) -> "$key=$shift" }

    /** [entries] with [shiftMs] for [id]: put last, or taken out when back to 0. */
    internal fun updated(
        entries: List<Pair<String, Long>>,
        id: Long,
        episode: Boolean,
        shiftMs: Long,
    ): List<Pair<String, Long>> {
        val key = key(id, episode)
        val kept = entries.filterNot { it.first == key }
        return (if (shiftMs == 0L) kept else kept + (key to shiftMs)).takeLast(MAX_KEPT)
    }

    fun of(
        id: Long,
        episode: Boolean,
    ): Long = parse(Settings.shared.wakanIptvSubtitleShifts).lastOrNull { it.first == key(id, episode) }?.second ?: 0L

    fun set(
        id: Long,
        episode: Boolean,
        shiftMs: Long,
    ) {
        Settings.shared.wakanIptvSubtitleShifts = format(updated(parse(Settings.shared.wakanIptvSubtitleShifts), id, episode, shiftMs))
    }
}
