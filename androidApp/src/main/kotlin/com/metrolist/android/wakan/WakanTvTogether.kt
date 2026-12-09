/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.metrolist.shared.cast.IptvCastState
import com.metrolist.shared.cast.WakanIptvCast
import com.metrolist.shared.listentogether.PlaybackReadiness
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * IPTV in Listen Together. The room only carries a track: an open IPTV player is published as one whose
 * ID names what it plays ("wakan-iptv:live:FR|TF1", "wakan-iptv:movie:123:mkv"). A Wakan guest opens the
 * same channel or film from its own subscription; the provider's address and codes never leave the device.
 * Channels are named by country and name, so they match across providers; films and episodes by the
 * provider's ID, so they need the same provider.
 */
object WakanTvTogether {
    private const val PREFIX = "wakan-iptv:"

    sealed interface Target {
        val id: String

        data class Live(
            val channelKey: String,
        ) : Target {
            override val id get() = "${PREFIX}live:$channelKey"
        }

        data class Vod(
            val streamId: Long,
            val episode: Boolean,
            val extension: String?,
        ) : Target {
            override val id get() = "$PREFIX${if (episode) "episode" else "movie"}:$streamId:${extension.orEmpty()}"
        }
    }

    fun isIptv(id: String): Boolean = id.startsWith(PREFIX)

    fun parse(id: String): Target? {
        if (!isIptv(id)) return null
        val rest = id.removePrefix(PREFIX)
        val kind = rest.substringBefore(':')
        val value = rest.substringAfter(':', "")
        return when (kind) {
            "live" -> value.takeIf { it.isNotBlank() }?.let(Target::Live)
            "movie", "episode" -> {
                val streamId = value.substringBefore(':').toLongOrNull() ?: return null
                Target.Vod(streamId, kind == "episode", value.substringAfter(':', "").ifBlank { null })
            }
            else -> null
        }
    }

    /**
     * What the IPTV screen shows, and its state, read on the main thread. While it is sent to a TV or the
     * computer, the phone's own player is stopped: the state and the room's commands are those of the TV
     * or the computer.
     */
    class Session(
        val target: Target,
        val song: SongItem,
        internal val player: ExoPlayer,
    ) {
        val playing = MutableStateFlow(player.playWhenReady)
        val positionMs = MutableStateFlow(0L)
        val durationMs = MutableStateFlow(0L)
        val readiness = MutableStateFlow(PlaybackReadiness.BUFFERING)

        // The key the TV and computer senders give it: see the IPTV screens.
        private val sendKey =
            when (target) {
                is Target.Live -> "live:${target.channelKey}"
                is Target.Vod -> "vod:${target.streamId}"
            }

        private fun onTv(): IptvCastState? = WakanIptvCast.state.value?.takeIf { WakanSend.tv.value != null && it.key == sendKey }

        private fun onPc(): Boolean = WakanPc.media.value?.key == sendKey

        internal fun refresh() {
            val live = target is Target.Live
            val tv = onTv()
            val pc = WakanPc.report.value
            when {
                tv != null -> {
                    playing.value = tv.playing
                    positionMs.value = if (live) 0L else tv.positionMs
                    durationMs.value = if (live) 0L else tv.durationMs
                    readiness.value =
                        when {
                            tv.failed -> PlaybackReadiness.FAILED
                            tv.buffering -> PlaybackReadiness.BUFFERING
                            else -> PlaybackReadiness.READY
                        }
                }

                onPc() -> {
                    playing.value = WakanPc.mediaPlaying.value
                    positionMs.value = if (live) 0L else pc?.positionMs ?: positionMs.value
                    durationMs.value = if (live) 0L else pc?.durationMs ?: durationMs.value
                    readiness.value = if (pc != null || live) PlaybackReadiness.READY else PlaybackReadiness.BUFFERING
                }

                else -> {
                    playing.value = player.playWhenReady
                    // A live channel has no shared timeline: everyone is simply on it.
                    positionMs.value = if (live) 0L else player.currentPosition.coerceAtLeast(0L)
                    durationMs.value = if (live) 0L else player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
                    readiness.value =
                        when {
                            player.playerError != null -> PlaybackReadiness.FAILED
                            player.playbackState == Player.STATE_READY -> PlaybackReadiness.READY
                            player.playbackState == Player.STATE_BUFFERING -> PlaybackReadiness.BUFFERING
                            else -> readiness.value
                        }
                }
            }
        }

        /** Play or pause from the room, where it plays. Called on the main thread. */
        internal suspend fun setPlaying(playing: Boolean) {
            when {
                onTv() != null -> withContext(Dispatchers.IO) { if (playing) WakanIptvCast.play() else WakanIptvCast.pause() }
                onPc() -> WakanPc.mediaPlaying.value = playing
                else -> player.playWhenReady = playing
            }
            refresh()
        }

        /** A seek from the room, where it plays. Called on the main thread. */
        internal suspend fun seekTo(positionMs: Long) {
            if (target is Target.Live) return
            when {
                onTv() != null -> withContext(Dispatchers.IO) { WakanIptvCast.seekTo(positionMs) }
                onPc() -> WakanPc.seekMedia(positionMs)
                else -> player.seekTo(positionMs)
            }
            refresh()
        }
    }

    val session = MutableStateFlow<Session?>(null)

    /** A guest sent to what the host watches: the screen to open. */
    val open = MutableSharedFlow<Screen>(extraBufferCapacity = 1)

    /** A guest whose host started a YouTube video: open the player to show it. */
    val showVideo = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A guest whose host went back to music: leave the IPTV player. */
    val close = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The live player on screen, to change channel without leaving it. */
    internal var switchLive: ((String) -> Boolean)? = null

    fun routeFor(
        target: Target,
        title: String,
    ): Screen =
        when (target) {
            is Target.Live -> Screen.TvPlayer(target.channelKey)
            is Target.Vod -> Screen.TvVodPlayer(target.streamId, target.episode, target.extension, title)
        }
}

/** Publishes [player] to Listen Together while the screen is shown. */
@Composable
internal fun TvTogetherEffect(
    player: ExoPlayer,
    target: WakanTvTogether.Target,
    title: String,
    subtitle: String,
    thumbnail: String?,
) {
    DisposableEffect(player, target) {
        val session =
            WakanTvTogether.Session(
                target = target,
                song =
                    SongItem(
                        id = target.id,
                        title = title,
                        thumbnail = thumbnail,
                        artists = listOf(ArtistTiny(id = null, name = subtitle)),
                        album = null,
                    ),
                player = player,
            )
        val listener =
            object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    session.refresh()
                }

                override fun onPlayerError(error: PlaybackException) {
                    session.refresh()
                }
            }
        player.addListener(listener)
        session.refresh()
        WakanTvTogether.session.value = session
        onDispose {
            player.removeListener(listener)
            WakanTvTogether.session.compareAndSet(session, null)
        }
    }
    // The position moves without events: follow it while the player is shown.
    LaunchedEffect(player) {
        while (isActive) {
            WakanTvTogether.session.value?.takeIf { it.player === player }?.refresh()
            delay(500)
        }
    }
}

/** Sends a guest to the IPTV player the room plays, and out of it when the host goes back to music. */
@Composable
fun WakanTvTogetherRoutes(
    navigator: Navigator,
    currentRoute: Any?,
) {
    val route by rememberUpdatedState(currentRoute)
    fun onIptvPlayer() = route is Screen.TvPlayer || route is Screen.TvVodPlayer
    LaunchedEffect(navigator) {
        launch {
            WakanTvTogether.open.collect { screen ->
                if (onIptvPlayer()) navigator.goBack()
                navigator.navigate(screen)
            }
        }
        WakanTvTogether.close.collect { if (onIptvPlayer()) navigator.goBack() }
    }
}
