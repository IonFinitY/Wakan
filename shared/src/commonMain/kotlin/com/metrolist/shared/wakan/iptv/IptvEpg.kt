/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

/** What is on now and next, per channel, asked only for the channels shown and kept until the show ends. */
object IptvEpg {
    // Read by the screens while the background update fills it: replaced whole, never changed in place.
    private val cache = MutableStateFlow<Map<String, Pair<Long, List<IptvProgram>>>>(emptyMap())

    fun clear() {
        cache.value = emptyMap()
    }

    fun cached(channel: IptvChannel): List<IptvProgram>? {
        val now = Clock.System.now().toEpochMilliseconds()
        val (validUntil, programs) = cache.value[channel.key] ?: return null
        return programs.takeIf { now < validUntil }
    }

    suspend fun nowAndNext(
        account: IptvAccount,
        channel: IptvChannel,
    ): List<IptvProgram> {
        cached(channel)?.let { return it }
        val now = Clock.System.now().toEpochMilliseconds()
        val programs =
            runCatching { IptvApi(account).shortEpg(channel.epgStream.id, limit = 3) }
                .getOrDefault(emptyList())
                .filter { it.endMs > now }
                .take(2)
        // Kept until the current show ends, or ten minutes when the channel has no guide.
        val validUntil = programs.firstOrNull()?.endMs ?: (now + 10 * 60 * 1000L)
        cache.update { it + (channel.key to (validUntil to programs)) }
        return programs
    }
}
