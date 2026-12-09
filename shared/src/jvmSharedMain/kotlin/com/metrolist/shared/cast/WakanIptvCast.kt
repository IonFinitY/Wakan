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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

    // The TV [session] talks to: another TV chosen meanwhile must stop it first, else it goes on alone.
    private var sessionDevice: CastDevice? = null
    private var watch: Job? = null
    private var generation = 0L
    private val _state = MutableStateFlow<IptvCastState?>(null)
    val state: StateFlow<IptvCastState?> = _state.asStateFlow()

    /** Set by the app: the version FCast receivers are told. */
    @Volatile var appVersion: String = ""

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
            if (sessionDevice != null && sessionDevice?.id != device.id) stopLocked()
            closeLocked()
            _state.value = IptvCastState(device.name, key, title, live, positionMs = positionMs, durationMs = durationMs)
            WakanCastLog.line("IPTV \"$title\" → ${device.name} (${device.protocol}) $mimeType ${WakanCastLog.safe(url)}")
            runCatching {
                val next =
                    withContext(Dispatchers.IO) {
                        when (device.protocol) {
                            CastProtocol.GOOGLE_CAST -> GoogleCastSession(scope, address(device.host), device.port)
                            CastProtocol.FCAST -> FcastSession(scope, address(device.host), device.port, appVersion)
                            CastProtocol.DLNA, CastProtocol.SONOS -> DlnaSession(scope, requireNotNull(device.endpoint))
                        }
                    }
                session = next
                sessionDevice = device
                watch =
                    scope.launch {
                        // Once it played, a session that closes by itself (the TV switched off, the
                        // stream failing there) is a failure: the remote must not look alive.
                        var wasConnected = false
                        next.state.collect { remote ->
                            if (remote.connected) wasConnected = true
                            _state.value =
                                if (wasConnected && !remote.connected) {
                                    _state.value?.copy(playing = false, buffering = false, failed = true)
                                } else {
                                    _state.value?.copy(
                                        playing = remote.isPlaying,
                                        buffering = remote.isBuffering,
                                        positionMs = remote.positionMs,
                                        durationMs = remote.durationMs.takeIf { it > 0 } ?: durationMs,
                                    )
                                }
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
                    // The TV may already have been told to play: it stops too, or nothing could stop it.
                    withContext(NonCancellable) { stopLocked() }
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
            stopLocked()
            closeLocked()
            _state.value = null
        }

    /**
     * Another TV is chosen: the one playing now stops at once, even with nothing open on the phone to
     * send to the new one (the next channel goes there).
     */
    fun switchTo(device: CastDevice) {
        scope.launch {
            mutex.withLock {
                if (sessionDevice == null || sessionDevice?.id == device.id) return@withLock
                stopLocked()
                closeLocked()
                _state.value = null
            }
        }
    }

    private suspend fun control(block: suspend (CastSession) -> Unit) {
        mutex.withLock { session }?.let { current -> runCatching { block(current) }.onFailure { if (it is CancellationException) throw it } }
    }

    // The watch goes first: a TV told to stop must not show as a failure.
    private suspend fun stopLocked() {
        watch?.cancel()
        watch = null
        session?.let { current -> runCatching { withTimeoutOrNull(STOP_TIMEOUT_MS) { current.stop() } } }
    }

    private fun closeLocked() {
        watch?.cancel()
        watch = null
        session?.let { runCatching { it.close() } }
        session = null
        sessionDevice = null
    }

    private const val STOP_TIMEOUT_MS = 3_000L

    private fun address(host: String): InetAddress = InetAddress.getAllByName(host.substringBefore('%')).first()
}
