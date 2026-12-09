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
    playQueue(
        songs = videos.map(WakanVideo::toSongItem),
        startIndex = startIndex.coerceIn(videos.indices),
        finite = true,
        startVideo = true,
    )
}

/** Shorts handed from a list to the full-screen Shorts pager (navigation routes only carry the start ID). */
object WakanShortsSession {
    var shorts: List<WakanVideo> = emptyList()
}
