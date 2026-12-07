/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings

/** Where each film or episode was left, to start again from there. */
object IptvResume {
    private fun all(): Map<String, Long> =
        Settings.shared.wakanIptvResume.split('\n').mapNotNull { line ->
            val key = line.substringBefore('=', "")
            val position = line.substringAfter('=', "").toLongOrNull()
            if (key.isBlank() || position == null) null else key to position
        }.toMap()

    private fun key(
        id: Long,
        episode: Boolean,
    ) = (if (episode) "e" else "m") + id

    /** Ids left part way, the latest first. */
    fun started(episode: Boolean): List<Long> {
        val prefix = if (episode) "e" else "m"
        return all().keys.filter { it.startsWith(prefix) }.mapNotNull { it.drop(1).toLongOrNull() }
    }

    fun position(
        id: Long,
        episode: Boolean,
    ): Long = all()[key(id, episode)] ?: 0L

    /** Kept unless it is the very start or the very end: then it starts over next time. */
    fun save(
        id: Long,
        episode: Boolean,
        positionMs: Long,
        durationMs: Long,
    ) {
        val key = key(id, episode)
        val finished = durationMs > 0 && positionMs > durationMs - 3 * 60 * 1000L
        val kept = all() - key
        val updated = if (positionMs < 60 * 1000L || finished) kept else mapOf(key to positionMs) + kept
        Settings.shared.wakanIptvResume = updated.entries.take(100).joinToString("\n") { "${it.key}=${it.value}" }
    }
}
