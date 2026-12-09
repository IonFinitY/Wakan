/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.metrolist.android.deviceconnect.AndroidDeviceConnect
import com.metrolist.android.playback.EqualizerAudioProcessor
import com.metrolist.android.playback.LocalPlayerConnection

/** How the IPTV players play: a film's sound, which asks the music player to stop. */
internal val wakanMovieAudio: AudioAttributes =
    AudioAttributes
        .Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

/**
 * The IPTV players' sound goes through Wakan's equalizer too (the profile chosen for the music, AutoEQ
 * included), as music and YouTube videos do. A TV that sends Dolby sound to its amplifier untouched
 * skips it, as it should.
 */
@OptIn(UnstableApi::class)
internal fun wakanIptvRenderers(context: Context): DefaultRenderersFactory =
    object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParams: Boolean,
        ): AudioSink =
            DefaultAudioSink
                .Builder(context)
                .setEnableFloatOutput(false)
                .setAudioProcessors(arrayOf(EqualizerAudioProcessor()))
                .build()
    }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

/**
 * Opening an IPTV player pauses the music playing on this phone. Music sent to a speaker or played
 * by another device that this phone follows goes on: it does not share the phone's sound.
 */
@Composable
internal fun PauseLocalMusic() {
    val connection = LocalPlayerConnection.current
    LaunchedEffect(Unit) {
        val music = connection ?: return@LaunchedEffect
        if (music.castState.value.isConnected || AndroidDeviceConnect.manager.remote.isFollowing) return@LaunchedEffect
        if (music.isPlaying.value) music.togglePlayPause()
    }
}

/**
 * Home, another app or the screen turned off: [onLeave] stops the IPTV player, and [onReturn] runs
 * when the user comes back. Not while [playsElsewhere] (a TV or the computer plays it, the phone is
 * only the remote), nor in a picture-in-picture window, which keeps playing.
 *
 * While the app is away, nothing makes the hidden [player] play again: not a Listen Together host
 * zapping or resuming, not a TV or the computer leaving. It stays paused until the user comes back.
 */
@Composable
internal fun IptvBackgroundEffect(
    player: Player,
    playsElsewhere: Boolean,
    onLeave: () -> Unit,
    onReturn: () -> Unit,
) {
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val elsewhere by rememberUpdatedState(playsElsewhere)
    val leave by rememberUpdatedState(onLeave)
    val back by rememberUpdatedState(onReturn)
    var left by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (elsewhere || activity?.isInPictureInPictureMode == true) return@LifecycleEventEffect
        left = true
        leave()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (!left) return@LifecycleEventEffect
        left = false
        back()
    }
    DisposableEffect(player, lifecycle) {
        fun hold() {
            if (!player.playWhenReady || elsewhere || activity?.isInPictureInPictureMode == true) return
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
            player.playWhenReady = false
            left = true
        }
        val listener =
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) = hold()

                override fun onPlaybackStateChanged(playbackState: Int) = hold()
            }
        player.addListener(listener)
        // Opened while the app is away (a Listen Together host opening a channel).
        hold()
        onDispose { player.removeListener(listener) }
    }
}
