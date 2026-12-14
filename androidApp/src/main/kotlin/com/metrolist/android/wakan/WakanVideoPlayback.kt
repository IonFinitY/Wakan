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
        // mqdefault, not hqdefault: no black bars, and the artwork loader swaps it for maxresdefault when shown large.
        thumbnail = thumbnail ?: "https://i.ytimg.com/vi/$id/mqdefault.jpg",
        artists = listOfNotNull(channelName?.let { ArtistTiny(id = channelId, name = it, thumbnail = channelAvatar) }),
        album = null,
        duration = durationSeconds,
        musicVideoType = if (isLive) MUSIC_VIDEO_TYPE_LIVE else MUSIC_VIDEO_TYPE_UGC,
    )
}

/**
 * Plays [videos] from [startIndex] in Metrolist's player, in video mode.
 *
 * The queue is finite so YouTube Music's song radio does not take over after a video; [WakanVideoAutoplay]
 * goes on with the rest of [playlist], when it was played from one, then with YouTube's own "up next" videos.
 */
fun PlayerConnection.playVideos(
    videos: List<WakanVideo>,
    startIndex: Int = 0,
    playlist: WakanPlaylistPages? = null,
) {
    if (videos.isEmpty()) return
    if (videos.size == 1 && resumeIfCurrent(videos.single().id)) return
    WakanVideoAutoplay.playlist = playlist
    playQueue(
        songs = videos.map(WakanVideo::toSongItem),
        startIndex = startIndex.coerceIn(videos.indices),
        finite = true,
        startVideo = true,
    )
}

/**
 * Whether the video [id] is already the player's current item: then it goes on from where it is,
 * started again if paused, since queued again it would start over at zero.
 */
fun PlayerConnection.resumeIfCurrent(id: String): Boolean {
    val song = currentSong.value ?: return false
    if (song.id != id || !WakanPlaybackStart.isVideo(song)) return false
    if (!asksToPlay) togglePlayPause()
    return true
}

/** Whether playback is asked for, loading included (start, seek, slow network): what [PlayerConnection.togglePlayPause] turns off. */
val PlayerConnection.asksToPlay: Boolean
    get() = castState.value.takeIf { it.isConnected }?.isPlaying ?: wantsPlaybackState.value

/** Shorts handed from a list to the full-screen Shorts pager (navigation routes only carry the start ID). */
object WakanShortsSession {
    var shorts: List<WakanVideo> = emptyList()
}
