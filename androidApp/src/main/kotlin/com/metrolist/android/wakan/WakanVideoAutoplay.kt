/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import timber.log.Timber

/** A YouTube playlist being played: [continuation] is its next page, not loaded yet. */
data class WakanPlaylistPages(
    val playlistId: String,
    val continuation: String,
)

/**
 * Like YouTube's autoplay, next to the player rather than on a screen: when the last video queued
 * starts, the rest of its playlist follows, a page at a time, then YouTube's "up next" videos.
 */
internal object WakanVideoAutoplay {
    /** The rest of the playlist the video queue was started from; null for any other queue. */
    @Volatile
    var playlist: WakanPlaylistPages? = null

    private const val SUGGESTIONS = 10

    // A page may hold only videos already queued (or only Shorts): a few more are tried, not the whole list.
    private const val PAGES_PER_STEP = 3

    suspend fun follow(connection: PlayerConnection) {
        // Each video extends the queue once, even if the list moves around it while it plays.
        var extendedFor: String? = null
        combine(connection.currentSong, connection.queueSnapshot) { song, snapshot ->
            val items = snapshot.displayedItems
            song?.id?.takeIf { id -> snapshot.currentIndex == items.lastIndex && items.getOrNull(snapshot.currentIndex)?.id == id }
        }.distinctUntilChanged()
            .collect { lastId ->
                val id = lastId ?: return@collect
                if (id == extendedFor) return@collect
                val song = connection.currentSong.value ?: return@collect
                val isYoutubeVideo =
                    !WakanLocalVideos.isLocalVideoId(id) &&
                        withContext(Dispatchers.IO) { WakanPlaybackStart.isVideo(song) && !WakanVideoHistory.isShort(id) }
                if (!isYoutubeVideo) return@collect
                val queued =
                    connection.queueSnapshot.value.displayedItems
                        .mapTo(HashSet()) { it.id }
                val next = nextPlaylistVideos(queued) ?: relatedVideos(id, queued)
                // The user may have moved on while it loaded.
                if (next.isEmpty() || connection.currentSong.value?.id != id) return@collect
                extendedFor = id
                connection.addToQueue(next.map(WakanVideo::toSongItem))
            }
    }

    /** The playlist's next videos not queued yet, or null when there is no playlist (left) to go on with. */
    private suspend fun nextPlaylistVideos(queued: Set<String>): List<WakanVideo>? {
        var pages = playlist ?: return null
        repeat(PAGES_PER_STEP) {
            val page =
                try {
                    WakanVideoRepository.playlist(pages.playlistId, pages.continuation)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("WakanVideos").w(e, "Playlist page load failed")
                    if (playlist === pages) playlist = null
                    return null
                }
            val more = page.continuation?.let { WakanPlaylistPages(pages.playlistId, it) }
            // Unless another queue started meanwhile.
            if (playlist !== pages) return null
            playlist = more
            val videos = page.videos.filter { it.id !in queued }
            if (videos.isNotEmpty()) return videos
            pages = more ?: return null
        }
        return null
    }

    private suspend fun relatedVideos(
        id: String,
        queued: Set<String>,
    ): List<WakanVideo> =
        try {
            WakanVideoRepository
                .details(id)
                .related
                .filter { !it.isShort && !it.isLive && it.id !in queued }
                .take(SUGGESTIONS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("WakanVideos").w(e, "Up next load failed")
            emptyList()
        }
}
