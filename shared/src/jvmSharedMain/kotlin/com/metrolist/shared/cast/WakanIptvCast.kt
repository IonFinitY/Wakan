/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.cast

import com.metrolist.shared.youtube.playback.PlaybackResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.InetAddress

/** What a TV plays from IPTV, as the phone's remote shows it. */
data class IptvCastState(
    val deviceName: String,
    /** The channel or film it plays, as the IPTV screens name it ("live:…", "vod:…"). */
    val key: String,
    val title: String,
    val live: Boolean,
    val playing: Boolean = false,
    val buffering: Boolean = true,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val failed: Boolean = false,
)

/**
 * Sends an IPTV channel or film to a TV found on the home network: Google Cast (Android TV boxes,
 * Chromecast) or DLNA (Samsung and most smart TVs). The TV fetches the stream from the provider itself;
 * the phone only tells it what to play and stays its remote.
 */
object WakanIptvCast {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var session: CastSession? = null
    private var watch: Job? = null
    private var generation = 0L
    private val _state = MutableStateFlow<IptvCastState?>(null)
    val state: StateFlow<IptvCastState?> = _state.asStateFlow()

    /** The stream format a TV of [protocol] plays best: HLS for Google Cast, MPEG-TS or the file for DLNA. */
    fun prefersHls(protocol: CastProtocol): Boolean = protocol == CastProtocol.GOOGLE_CAST || protocol == CastProtocol.FCAST

    suspend fun start(
        device: CastDevice,
        key: String,
        url: String,
        mimeType: String,
        title: String,
        live: Boolean,
        positionMs: Long,
        durationMs: Long = 0,
    ): Boolean =
        mutex.withLock {
            closeLocked()
            _state.value = IptvCastState(device.name, key, title, live, positionMs = positionMs, durationMs = durationMs)
            WakanCastLog.line("IPTV \"$title\" → ${device.name} (${device.protocol}) $mimeType ${WakanCastLog.safe(url)}")
            runCatching {
                val next =
                    withContext(Dispatchers.IO) {
                        when (device.protocol) {
                            CastProtocol.GOOGLE_CAST -> GoogleCastSession(scope, address(device.host), device.port)
                            CastProtocol.FCAST -> FcastSession(scope, address(device.host), device.port, "wakan")
                            CastProtocol.DLNA, CastProtocol.SONOS -> DlnaSession(scope, requireNotNull(device.endpoint))
                        }
                    }
                session = next
                watch =
                    scope.launch {
                        next.state.collect { remote ->
                            _state.value =
                                _state.value?.copy(
                                    playing = remote.isPlaying,
                                    buffering = remote.isBuffering,
                                    positionMs = remote.positionMs,
                                    durationMs = remote.durationMs.takeIf { it > 0 } ?: durationMs,
                                )
                        }
                    }
                val resource =
                    PlaybackResource(
                        videoId = key,
                        url = url,
                        headers = emptyMap(),
                        loudnessDb = null,
                        expiresAt = null,
                        mimeType = mimeType,
                    )
                next.load(url, CastMedia(title, null, resource, durationMs), if (live) 0 else positionMs, true, 1f, ++generation)
            }.onFailure {
                // Given up by the caller (another channel, the screen closed): not a failure to report.
                if (it is CancellationException) {
                    closeLocked()
                    _state.value = null
                    throw it
                }
                WakanCastLog.line("IPTV to ${device.name} (${device.protocol}) failed: ${it::class.simpleName} ${it.message}")
                closeLocked()
                _state.value = IptvCastState(device.name, key, title, live, failed = true)
            }.isSuccess
        }

    suspend fun play() = control { it.play() }

    suspend fun pause() = control { it.pause() }

    suspend fun seekTo(positionMs: Long) = control { it.seekTo(positionMs.coerceAtLeast(0)) }

    /** Stops the TV and forgets it: the phone plays again. */
    suspend fun stop() =
        mutex.withLock {
            session?.let { runCatching { it.stop() } }
            closeLocked()
            _state.value = null
        }

    private suspend fun control(block: suspend (CastSession) -> Unit) {
        mutex.withLock { session }?.let { current -> runCatching { block(current) }.onFailure { if (it is CancellationException) throw it } }
    }

    private fun closeLocked() {
        watch?.cancel()
        watch = null
        session?.let { runCatching { it.close() } }
        session = null
    }

    private fun address(host: String): InetAddress = InetAddress.getAllByName(host.substringBefore('%')).first()
}
