/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.WakanOutsidePlay
import com.metrolist.shared.youtube.playback.PlaybackEventKind
import com.metrolist.shared.youtube.playback.PlaybackEventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * How playback starts in Wakan, where videos and music share Metrolist's player.
 *
 * Music always starts as music (with its Canvas when it has one): Metrolist remembers the picture
 * being on and would open the next song as its clip after a YouTube video. The clip stays one tap
 * away in the player. Only Wakan's own videos (Videos tab, Shorts, phone videos) and a clip the user
 * tapped as a clip in search open on the picture.
 *
 * A video is never brought back by itself from outside the app: not by earbuds that send "play" when
 * they connect, not by the system's playback resumption after the app was closed, not by a play key
 * long after it was paused. A play key, the lock screen, the notification or a car still resume a
 * video paused a few minutes ago (listened to with the screen off), and always one whose picture is
 * on screen; see [WakanOutsidePlay]. Music is not concerned, nor are Wakan's own buttons (mini
 * player, widget). Every play asked from outside goes to the playback log, with who asked.
 */
object WakanPlaybackStart {
    private const val VIDEO_QUEUE = "video"
    private const val MUSIC_QUEUE = "music"

    // A clip tapped as a clip in search (its "clip" line, the "Clips" filter, a video shelf), until its queue starts.
    @Volatile
    private var clipAsked: String? = null

    // When the player last stopped playing (elapsed realtime), null while it plays or before it ever played.
    @Volatile
    private var pausedAt: Long? = null

    @Volatile
    private var everPlayed = false

    // Metrolist's expanded player or its picture-in-picture window showing the video's picture.
    @Volatile
    private var pictureShown = false

    /** The user tapped the music video [song], shown as a clip: it opens on its picture, unlike songs. */
    fun askClip(song: SongItem) {
        if (song.isVideoSong) clipAsked = song.id
    }

    /**
     * A queue starts at [song] with its picture asked for: whether it opens on the picture. Remembers
     * whether it is a queue of Wakan videos, which a clip is not.
     */
    fun startsAsVideo(song: SongItem): Boolean {
        val wakanVideo = WakanLocalVideos.isLocalVideoId(song.id) || WakanVideoHistory.isPrepared(song.id)
        Settings.shared.wakanQueueStart = if (wakanVideo) VIDEO_QUEUE else MUSIC_QUEUE
        WakanVideoHistory.queueStarted(asVideos = wakanVideo)
        if (!wakanVideo) WakanVideoAutoplay.playlist = null
        return wakanVideo || takeClipAsked(song.id)
    }

    /** A queue starts as music. */
    fun startsAsMusic() {
        Settings.shared.wakanQueueStart = MUSIC_QUEUE
        WakanVideoHistory.queueStarted(asVideos = false)
        WakanVideoAutoplay.playlist = null
    }

    private fun takeClipAsked(id: String): Boolean {
        if (clipAsked != id) return false
        clipAsked = null
        return true
    }

    /**
     * Whether [song] is one of Wakan's videos: a phone video, or a YouTube video of a queue started from
     * the Videos tab. Decided by how the queue started, so a song once watched there stays music when
     * played from the music side. Main-thread safe, except for a queue started by an older version
     * (then the video history is read once).
     */
    fun isVideo(song: SongItem?): Boolean {
        if (song == null) return false
        if (WakanLocalVideos.isLocalVideoId(song.id)) return true
        if (!song.isWakanVideo) return false
        return when (Settings.shared.wakanQueueStart) {
            VIDEO_QUEUE -> true
            MUSIC_QUEUE -> false
            else -> WakanVideoHistory.isWakanVideo(song.id)
        }
    }

    /** Follows the player's [wantsPlayback], to know how long ago it was paused. */
    fun follow(
        scope: CoroutineScope,
        wantsPlayback: StateFlow<Boolean>,
    ) {
        scope.launch {
            wantsPlayback.collect { playing ->
                if (playing) {
                    everPlayed = true
                    pausedAt = null
                } else if (everPlayed && pausedAt == null) {
                    pausedAt = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    /** Tells, while composed, whether Metrolist's player shows the video's picture (expanded, or in picture-in-picture). */
    @Composable
    fun PictureShownEffect(shown: Boolean) {
        DisposableEffect(shown) {
            pictureShown = shown
            onDispose { pictureShown = false }
        }
    }

    /**
     * Whether a play asked from outside the app ([source], [controller]: the package that asked) may go
     * ahead on [song], the item the player is on.
     */
    fun allowsOutsidePlay(
        song: SongItem?,
        source: WakanOutsidePlay.Source,
        controller: String?,
    ): Boolean {
        val video = isVideo(song)
        val inFront =
            ProcessLifecycleOwner
                .get()
                .lifecycle.currentState
                .isAtLeast(Lifecycle.State.STARTED)
        val shown = inFront && (VideoSpeedHolders.videoScreenShown || pictureShown)
        val sincePause =
            when {
                !everPlayed -> null
                else -> pausedAt?.let { SystemClock.elapsedRealtime() - it } ?: 0L
            }
        val allowed = WakanOutsidePlay.allows(video, source, shown, sincePause)
        PlaybackEventLog.info(
            PlaybackEventKind.PLAYER,
            if (allowed) {
                "Wakan: play asked from outside the app."
            } else {
                "Wakan: play asked from outside the app ignored: a video only comes back while it is watched or just paused."
            },
            videoId = song?.id,
            details =
                mapOf(
                    "source" to source.name.lowercase(),
                    "controller" to (controller ?: "unknown"),
                    "video" to video.toString(),
                    "appInFront" to inFront.toString(),
                    "pictureShown" to shown.toString(),
                    "pausedForMs" to (sincePause?.toString() ?: "never played"),
                ),
        )
        return allowed
    }
}
