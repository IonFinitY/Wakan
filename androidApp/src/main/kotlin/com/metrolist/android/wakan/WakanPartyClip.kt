/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.playback.buildVideoMediaSource
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.SeekableMediaSource
import com.metrolist.shared.state.GlobalYouTube
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The party's stage on a TV: the song's clip, muted, kept on the song as it plays (its position mapped to the
 * clip's when the clip runs longer or shorter). Cropped to fill the screen. [onShown] says true at its first
 * frame, false when the song has no clip or it cannot play.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun WakanPartyClip(
    connection: PlayerConnection,
    song: SongItem,
    modifier: Modifier,
    onShown: (Boolean) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val shown by rememberUpdatedState(onShown)
    var player by remember(song.id) { mutableStateOf<ExoPlayer?>(null) }
    var aspect by remember(song.id) { mutableFloatStateOf(16f / 9f) }
    LaunchedEffect(song.id) {
        val (resource, map) = connection.wakanClip(song) ?: return@LaunchedEffect shown(false)

        fun target() = connection.currentPositionMs().let { map?.mapPosition(it) ?: it }
        val sources = mutableListOf<SeekableMediaSource>()
        val start = target()
        val source =
            buildVideoMediaSource(context, resource, GlobalYouTube.client, onVideoSourceOpened = { sources += it }, initialPositionMs = start)
                ?: return@LaunchedEffect shown(false)
        val exo =
            ExoPlayer
                .Builder(context)
                .setTrackSelector(
                    DefaultTrackSelector(context).apply {
                        parameters =
                            buildUponParameters()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                    },
                ).build()
        try {
            exo.volume = 0f
            exo.addListener(
                object : Player.Listener {
                    override fun onRenderedFirstFrame() = shown(true)

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    }

                    override fun onPlayerError(error: PlaybackException) = shown(false)
                },
            )
            exo.setMediaSource(source, start)
            exo.prepare()
            exo.playWhenReady = connection.isPlaying.value
            player = exo
            // The next song's clip is looked for now: it takes over from its first seconds.
            launch {
                delay(NEXT_CLIP_MS)
                val queue = connection.queueState.value
                queue.entries.getOrNull(queue.currentIndex + 1)?.song?.let { val _ = runCatching { connection.wakanClip(it) } }
            }
            // The clip follows the song: a touch faster or slower while it is a little off, a jump when far.
            while (isActive) {
                delay(SYNC_EVERY_MS)
                exo.playWhenReady = connection.isPlaying.value
                if (exo.playbackState != Player.STATE_READY) continue
                val wanted = target()
                val drift = wanted - exo.currentPosition
                if (abs(drift) > JUMP_MS) {
                    sources.forEach { it.updatePlaybackPosition(wanted) }
                    exo.seekTo(wanted)
                    exo.setPlaybackSpeed(1f)
                } else {
                    exo.setPlaybackSpeed(1f + (drift / CATCH_UP_MS).coerceIn(-MAX_BEND, MAX_BEND))
                    sources.forEach { it.updatePlaybackPosition(exo.currentPosition) }
                }
            }
        } finally {
            player = null
            exo.release()
            sources.forEach(SeekableMediaSource::close)
        }
    }
    AndroidView(
        factory = { viewContext ->
            AspectRatioFrameLayout(viewContext).apply {
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                addView(
                    TextureView(viewContext),
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
            }
        },
        update = { frame ->
            frame.setAspectRatio(aspect)
            val exo = player
            // Given its view once: setting it again would blank the picture a moment.
            if (exo != null && frame.tag !== exo) {
                frame.tag = exo
                exo.setVideoTextureView(frame.getChildAt(0) as TextureView)
            }
        },
        modifier = modifier,
    )
}

private const val NEXT_CLIP_MS = 20_000L
private const val SYNC_EVERY_MS = 500L
private const val JUMP_MS = 1_500L
private const val CATCH_UP_MS = 4_000f
private const val MAX_BEND = 0.1f
