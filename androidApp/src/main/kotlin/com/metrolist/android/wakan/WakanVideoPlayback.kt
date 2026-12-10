/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_LIVE
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.wakan.WakanVideo

/** YouTube's own value for a regular (user-uploaded) video, which Metrolist treats as a video. */
internal const val MUSIC_VIDEO_TYPE_UGC = "MUSIC_VIDEO_TYPE_UGC"

/** An ordinary YouTube video or live stream, as Wakan plays them: shown, never just heard. */
val SongItem.isWakanVideo: Boolean
    get() = musicVideoType == MUSIC_VIDEO_TYPE_UGC || musicVideoType == MUSIC_VIDEO_TYPE_LIVE

/**
 * Builds the player's item for this video. It is filed as a Wakan video only once it really starts
 * playing (see [WakanVideoHistory.markPlaying]), not merely queued.
 */
fun WakanVideo.toSongItem(): SongItem {
    WakanVideoHistory.prepare(this)
    return SongItem(
        id = id,
        title = title,
        thumbnail = thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        artists = listOfNotNull(channelName?.let { ArtistTiny(id = channelId, name = it, thumbnail = channelAvatar) }),
        album = null,
        duration = durationSeconds,
        musicVideoType = if (isLive) MUSIC_VIDEO_TYPE_LIVE else MUSIC_VIDEO_TYPE_UGC,
    )
}

/**
 * Plays [videos] from [startIndex] in Metrolist's player, in video mode.
 *
 * The queue is finite so YouTube Music's song radio does not take over after a video;
 * the watch screen appends YouTube's own "up next" videos instead.
 */
fun PlayerConnection.playVideos(
    videos: List<WakanVideo>,
    startIndex: Int = 0,
) {
    if (videos.isEmpty()) return
    WakanPausedMusic.keep(this)
    playQueue(
        songs = videos.map(WakanVideo::toSongItem),
        startIndex = startIndex.coerceIn(videos.indices),
        finite = true,
        startVideo = true,
    )
}

/**
 * The music a video took the player from. Videos and music share one player: a video pauses the music
 * rather than losing it, and back in Music with the video stopped, the music is there again, paused
 * where it was.
 */
object WakanPausedMusic {
    private class Kept(
        val songs: List<SongItem>,
        val index: Int,
        val positionMs: Long,
    )

    @Volatile
    private var kept: Kept? = null

    /** A video is about to start: the music playing, if any, is kept (a video after a video keeps the first music). */
    fun keep(connection: PlayerConnection) {
        val song = connection.currentSong.value ?: return
        if (WakanPlaybackStart.isVideo(song)) return
        val queue = connection.queueSnapshot.value
        if (queue.currentIndex !in queue.displayedItems.indices) return
        kept = Kept(queue.displayedItems, queue.currentIndex, connection.currentPositionMs())
    }

    /** In Music, with the video stopped: the music kept comes back, paused. False when there was nothing to bring back. */
    fun restore(connection: PlayerConnection): Boolean {
        val music = kept ?: return false
        // Music started since: the one kept is not wanted any more.
        if (!WakanPlaybackStart.isVideo(connection.currentSong.value)) {
            kept = null
            return false
        }
        if (connection.wantsPlaybackState.value) return false
        kept = null
        connection.restorePausedQueue(music.songs, music.index, music.positionMs)
        return true
    }
}

/** Shorts handed from a list to the full-screen Shorts pager (navigation routes only carry the start ID). */
object WakanShortsSession {
    var shorts: List<WakanVideo> = emptyList()
}
