/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.metrolist.android.deviceconnect.AndroidDeviceConnect
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.deviceconnect.DcPlaybackAction
import com.metrolist.shared.deviceconnect.DcPlaybackCommand
import com.metrolist.shared.settings.MusicVideoQuality
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.utils.normalizePlaybackTempo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the video controls drive: Metrolist's player for YouTube and phone videos, or a plain
 * Media3 player for IPTV films and episodes. One set of controls for both.
 */
@Stable
interface WakanVideoTarget {
    val isPlaying: StateFlow<Boolean>
    val position: StateFlow<Long>
    val duration: StateFlow<Long>
    val canPrevious: StateFlow<Boolean>
    val canNext: StateFlow<Boolean>
    val speed: StateFlow<Float>

    /** Whether previous/next buttons are shown at all (a film on its own has none). */
    val hasSkipButtons: Boolean

    /** Whether picture qualities can be chosen (YouTube only). */
    val hasQualities: Boolean

    /** The position right now, which may be ahead of the last [position] update. */
    fun currentPosition(): Long

    /** Whether it is asked to play, loading included: what [togglePlayPause] turns off. */
    fun wantsPlayback(): Boolean = isPlaying.value

    fun togglePlayPause()

    fun seekTo(positionMs: Long)

    fun previous()

    fun next()

    fun setSpeed(speed: Float)

    fun changeQuality(quality: MusicVideoQuality) {}
}

/** Metrolist's own player, as YouTube and phone videos play in it. */
class ConnectionVideoTarget(
    private val connection: PlayerConnection,
    override val hasQualities: Boolean,
) : WakanVideoTarget {
    override val isPlaying get() = connection.isPlaying
    override val position get() = connection.currentPosition
    override val duration get() = connection.duration
    override val canPrevious get() = connection.canSkipPrevious
    override val canNext get() = connection.canSkipNext
    override val speed get() = connection.playbackSpeedFlow
    override val hasSkipButtons = true

    override fun currentPosition() = connection.currentPositionMs()

    // Still loading (start, seek, slow network) counts as playing: the toggle would pause it.
    override fun wantsPlayback() = connection.castState.value.takeIf { it.isConnected }?.isPlaying ?: connection.wantsPlaybackState.value

    override fun togglePlayPause() = connection.togglePlayPause()

    override fun seekTo(positionMs: Long) {
        WakanUserSeek.record()
        connection.seekTo(positionMs)
    }

    override fun previous() = connection.skipToPrevious()

    override fun next() = connection.skipToNext()

    // Applied without being saved: the music keeps its own tempo (see WakanVideoSpeedScope). While the
    // phone follows another device, that device's speed changes, as play and seek act on it too.
    override fun setSpeed(speed: Float) {
        val normalized = normalizePlaybackTempo(speed) ?: return
        if (AndroidDeviceConnect.intercept(DcPlaybackCommand(DcPlaybackAction.SPEED, speed = normalized))) return
        connection.setPlaybackSpeedFromRemote(normalized)
    }

    override fun changeQuality(quality: MusicVideoQuality) = connection.changeMusicVideoResolution(quality)
}

@Composable
fun rememberConnectionVideoTarget(
    connection: PlayerConnection,
    hasQualities: Boolean = true,
): WakanVideoTarget = remember(connection, hasQualities) { ConnectionVideoTarget(connection, hasQualities) }

/**
 * YouTube and phone videos play in the music player, so their speed is kept apart from the music
 * tempo saved in the settings: the first video screen starts at normal speed, the speed chosen on
 * it lasts while the user stays among video screens, and leaving the last one gives the music its
 * own tempo back. Counted, as one video screen can replace another.
 */
@Composable
fun WakanVideoSpeedScope(connection: PlayerConnection?) {
    DisposableEffect(connection) {
        if (connection == null) return@DisposableEffect onDispose {}
        if (VideoSpeedHolders.count++ == 0) connection.setPlaybackSpeedFromRemote(1f)
        onDispose {
            if (--VideoSpeedHolders.count == 0) connection.setPlaybackSpeedFromRemote(Settings.shared.playbackSpeed)
        }
    }
}

internal object VideoSpeedHolders {
    var count = 0

    /** Whether one of Wakan's video screens (a video, a Short, a phone video) is on display. */
    val videoScreenShown: Boolean get() = count > 0
}

/** A Media3 player of its own (IPTV films); [onNext] is the next episode, when there is one. */
class PlayerVideoTarget(
    private val player: Player,
    private val onNext: (() -> Unit)?,
) : WakanVideoTarget {
    override val isPlaying = MutableStateFlow(false)
    override val position = MutableStateFlow(0L)
    override val duration = MutableStateFlow(0L)
    override val canPrevious = MutableStateFlow(false)
    override val canNext = MutableStateFlow(onNext != null)
    override val speed = MutableStateFlow(1f)
    override val hasSkipButtons = onNext != null
    override val hasQualities = false

    override fun currentPosition() = player.currentPosition

    override fun togglePlayPause() {
        when {
            // Stopped by an error (a network drop): loaded again, it goes on from where it stopped.
            player.playbackState == Player.STATE_IDLE && player.currentMediaItem != null -> {
                player.prepare()
                player.play()
            }

            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }

            player.playWhenReady -> {
                player.pause()
            }

            else -> {
                player.play()
            }
        }
        refresh()
    }

    override fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
        position.value = positionMs
    }

    override fun previous() {}

    override fun next() {
        onNext?.invoke()
    }

    override fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
    }

    internal fun refresh() {
        // Shown as playing while it loads too: the button then says what the user asked for. Stopped by an
        // error, it shows Play, keeps its controls and answers the remote's Play key.
        isPlaying.value = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null
        position.value = player.currentPosition
        duration.value = player.duration.takeIf { it > 0 } ?: 0L
        speed.value = player.playbackParameters.speed
    }

    internal val listener =
        object : Player.Listener {
            override fun onEvents(
                player: Player,
                events: Player.Events,
            ) = refresh()

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                speed.value = playbackParameters.speed
            }
        }
}

@Composable
fun rememberPlayerVideoTarget(
    player: Player,
    onNext: (() -> Unit)?,
): WakanVideoTarget {
    val hasNext = onNext != null
    val latestNext by rememberUpdatedState(onNext)
    val target = remember(player, hasNext) { PlayerVideoTarget(player, if (hasNext) ({ latestNext?.invoke() }) else null) }
    DisposableEffect(target) {
        player.addListener(target.listener)
        target.refresh()
        onDispose { player.removeListener(target.listener) }
    }
    LaunchedEffect(target) {
        while (true) {
            target.refresh()
            delay(POSITION_TICK_MS)
        }
    }
    return target
}

private const val POSITION_TICK_MS = 500L
