/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.shared.db.daos.DatabaseDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/**
 * Keeps the endless queue from sinking into one niche. YouTube Music's radio follows the song it
 * started from ever more closely (one violin piece, then only violin), so every other refill
 * starts again from one of the user's own most played songs instead.
 */
object WakanVariety {
    private const val HISTORY_DAYS = 60L
    private const val TOP_SONGS = 30

    /** Refill count per queue session: even ones are re-anchored on the user's own taste. */
    private var refills = 0
    private var session = -1L

    fun shouldReanchor(sessionId: Long): Boolean {
        if (sessionId != session) {
            session = sessionId
            refills = 0
        }
        return ++refills % 2 == 0
    }

    /** One of the user's most played songs of the last weeks that is not already queued, or null. */
    suspend fun anchorSeed(queued: Set<String>): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val since = System.currentTimeMillis() - HISTORY_DAYS * 86_400_000L
                GlobalContext
                    .get()
                    .get<DatabaseDao>()
                    .mostPlayedSongs(since, limit = TOP_SONGS)
                    .first()
                    .map { it.song.id }
                    // Phone files have no YouTube radio to start from.
                    .filter { it !in queued && !WakanVideoHistory.isWakanVideo(it) && !WakanLocalVideos.isLocalId(it) }
                    .randomOrNull()
            }.getOrNull()
        }
}
