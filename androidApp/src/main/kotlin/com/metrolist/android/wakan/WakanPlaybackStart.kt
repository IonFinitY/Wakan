/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.youtube.playback.PlaybackEventKind
import com.metrolist.shared.youtube.playback.PlaybackEventLog

/**
 * How playback starts in Wakan, where videos and music share Metrolist's player.
 *
 * Music always starts as music (with its Canvas when it has one): Metrolist remembers the picture
 * being on and would open the next song as its clip after a YouTube video. The clip stays one tap
 * away in the player. Only Wakan's own videos (Videos tab, Shorts, phone videos) and a clip the user
 * tapped as a clip in search open on the picture.
 *
 * A video is never brought back by a "play" sent from outside the app while nobody is watching it:
 * earbuds that send "play" when they connect, a car, the system's media controls after the app was
 * closed. That would play it as sound only, in the music player. Such a request is honoured for a
 * video only while one of Wakan's video screens is on display (the app in front or in
 * picture-in-picture), and ignored otherwise; music is not concerned, nor are Wakan's own buttons
 * (mini player, widget). Every play asked from outside goes to the playback log, with who asked.
 */
object WakanPlaybackStart {
    // A clip tapped as a clip in search (its "clip" line, the "Clips" filter, a video shelf), until its queue starts.
    @Volatile
    private var clipAsked: String? = null

    /** The user tapped the music video [song], shown as a clip: it opens on its picture, unlike songs. */
    fun askClip(song: SongItem) {
        if (song.isVideoSong) clipAsked = song.id
    }

    /** Whether a queue started at [song] with its picture asked for opens on the picture. */
    fun startsAsVideo(song: SongItem): Boolean =
        WakanLocalVideos.isLocalVideoId(song.id) || WakanVideoHistory.isPrepared(song.id) || takeClipAsked(song.id)

    private fun takeClipAsked(id: String): Boolean {
        if (clipAsked != id) return false
        clipAsked = null
        return true
    }

    /**
     * Whether [song] is one of Wakan's videos. Reads the video history once per app start for a
     * YouTube video, music aside.
     */
    fun isVideo(song: SongItem?): Boolean =
        song != null &&
            (WakanLocalVideos.isLocalVideoId(song.id) || (song.isWakanVideo && WakanVideoHistory.isWakanVideo(song.id)))

    /**
     * Whether a play asked from outside the app ([source]: "play" or "resumption", [controller]: the
     * package that asked) may go ahead on [song], the item the player is on.
     */
    fun allowsOutsidePlay(
        song: SongItem?,
        source: String,
        controller: String?,
    ): Boolean {
        val video = isVideo(song)
        val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val watching = inFront && VideoSpeedHolders.videoScreenShown
        val allowed = !video || watching
        PlaybackEventLog.info(
            PlaybackEventKind.PLAYER,
            if (allowed) {
                "Wakan: play asked from outside the app."
            } else {
                "Wakan: play asked from outside the app ignored: a video only plays while it is watched."
            },
            videoId = song?.id,
            details =
                mapOf(
                    "source" to source,
                    "controller" to (controller ?: "unknown"),
                    "video" to video.toString(),
                    "appInFront" to inFront.toString(),
                    "videoScreen" to VideoSpeedHolders.videoScreenShown.toString(),
                ),
        )
        return allowed
    }
}
