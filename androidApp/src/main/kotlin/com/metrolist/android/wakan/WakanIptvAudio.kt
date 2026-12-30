/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.os.Handler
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.MediaSession
import com.metrolist.android.deviceconnect.AndroidDeviceConnect
import com.metrolist.android.playback.EqualizerAudioProcessor
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.wakan.WakanPart

/** How the IPTV players play: a film's sound, which asks the music player to stop. */
internal val wakanMovieAudio: AudioAttributes =
    AudioAttributes
        .Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

/**
 * The IPTV players' sound goes through Wakan's sound too, with the TV part's ambiance, as music and
 * YouTube videos do with theirs. A TV that sends Dolby sound to its amplifier untouched
 * skips it, as it should.
 *
 * The FFmpeg decoder comes last: it only plays the sound nothing else on the device can decode (Dolby
 * and DTS film tracks on a phone), and everything that played before plays as before.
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
                .setAudioProcessors(arrayOf(EqualizerAudioProcessor(part = { WakanPart.TV }, downmix = !context.isAndroidTv())))
                .build()

        override fun buildAudioRenderers(
            context: Context,
            extensionRendererMode: Int,
            mediaCodecSelector: MediaCodecSelector,
            enableDecoderFallback: Boolean,
            audioSink: AudioSink,
            eventHandler: Handler,
            eventListener: AudioRendererEventListener,
            out: ArrayList<Renderer>,
        ) {
            val before = out.size
            super.buildAudioRenderers(
                context,
                extensionRendererMode,
                mediaCodecSelector,
                enableDecoderFallback,
                audioSink,
                eventHandler,
                eventListener,
                out,
            )
            val ffmpeg = out.drop(before).filterIsInstance<FfmpegAudioRenderer>()
            if (out.removeAll(ffmpeg.toSet())) out.addAll(ffmpeg)
        }
    }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

/**
 * Opening an IPTV player stops what this phone's music player holds (music or a video): one thing
 * plays at a time, and the user's new choice takes its place, bar included. Music sent to a speaker
 * or played by another device that this phone follows goes on: it does not share the phone's sound.
 */
@Composable
internal fun StopLocalPlayback() {
    val connection = LocalPlayerConnection.current
    LaunchedEffect(Unit) {
        val music = connection ?: return@LaunchedEffect
        if (music.castState.value.isConnected || AndroidDeviceConnect.manager.remote.isFollowing) return@LaunchedEffect
        if (music.currentSong.value != null) music.stop()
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

/**
 * While an IPTV player plays on this phone (picture-in-picture included), the play, pause, next and
 * previous keys of earbuds, a car or a watch act on it, never on the music paused behind it. Android
 * sends those keys to the app's media session that played last, not to the window on screen, so the
 * IPTV player gets a media session of its own while [enabled] and the app is in front; then the keys
 * go back to the music. [onPlay] replaces a plain play (a live channel goes back to what is on now);
 * [onNext] and [onPrevious] are the next and previous keys (channels, the next episode).
 */
@OptIn(UnstableApi::class)
@Composable
internal fun IptvMediaKeys(
    player: Player,
    enabled: Boolean,
    onPlay: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onPrevious: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = enabled && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val play by rememberUpdatedState(onPlay)
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)
    DisposableEffect(player, active) {
        if (!active) return@DisposableEffect onDispose {}
        val keys =
            object : ForwardingPlayer(player) {
                override fun play() {
                    play?.invoke() ?: super.play()
                }

                override fun seekToNext() {
                    next?.invoke()
                }

                override fun seekToNextMediaItem() = seekToNext()

                override fun seekToPrevious() {
                    previous?.invoke()
                }

                override fun seekToPreviousMediaItem() = seekToPrevious()

                override fun getAvailableCommands(): Player.Commands =
                    super
                        .getAvailableCommands()
                        .buildUpon()
                        .removeAll(
                            Player.COMMAND_SEEK_TO_NEXT,
                            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                            Player.COMMAND_SEEK_TO_PREVIOUS,
                            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        ).addIf(Player.COMMAND_SEEK_TO_NEXT, next != null)
                        .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, next != null)
                        .addIf(Player.COMMAND_SEEK_TO_PREVIOUS, previous != null)
                        .addIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, previous != null)
                        .build()

                override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)
            }
        val session = MediaSession.Builder(context, keys).setId("wakan-iptv-${iptvSessions++}").build()
        onDispose { session.release() }
    }
}

// Each media session needs its own ID, and two IPTV screens overlap while one replaces the other.
private var iptvSessions = 0
