/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrolist.android.playback.AudioCacheManager
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.PlayerSession
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.WakanPartyDeck
import com.metrolist.shared.wakan.WakanPartyPreview
import com.metrolist.shared.wakan.WakanPartyScreen
import com.metrolist.shared.wakan.WakanPreviewState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/** Outputs that only the host hears: the headphones plugged into the phone. */
private val HEADPHONES =
    setOf(
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
    )

/** Outputs the guests hear: a Bluetooth speaker. */
private val SPEAKERS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET)

private fun AudioManager.outputs() = getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

private fun AudioManager.headphones() = outputs().firstOrNull { it.type in HEADPHONES }

/**
 * Where the party plays: the Bluetooth speaker, or the phone's own speaker when only headphones are
 * plugged in (Android would otherwise move the party into them). Null leaves the choice to Android.
 */
private fun AudioManager.partyOutput(): AudioDeviceInfo? {
    val outputs = outputs()
    outputs.firstOrNull { it.type in SPEAKERS }?.let { return it }
    if (outputs.none { it.type in HEADPHONES }) return null
    return outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
}

/** The party's player: the app's own, kept on the speaker, with songs got ready ahead of their turn. */
private class AndroidPartyDeck(
    private val context: Context,
    private val connection: PlayerConnection,
    private val cache: AudioCacheManager,
) : WakanPartyDeck {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val preparing = Mutex()
    private val prepared = mutableSetOf<String>()
    private var routing: AudioDeviceCallback? = null

    override val session: PlayerSession get() = connection

    override fun log(line: String) = wakanIptvLog(context, line)

    override fun start(
        songs: List<SongItem>,
        title: String,
        startIndex: Int,
    ) = connection.playQueue(songs, startIndex = startIndex, queueTitle = title)

    override fun setGain(gain: Float) = connection.setWakanPartyGain(gain)

    override fun blendNow(blendMs: Long) = connection.wakanBlendNow(blendMs)

    override val blends = true

    override fun prepare(song: SongItem) {
        if (!prepared.add(song.id)) return
        scope.launch {
            // One at a time, so the song playing never competes with the ones being fetched.
            preparing.withLock {
                try {
                    cache.prepareForParty(song)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    prepared -= song.id
                    log("party prepare failed ${song.id}: ${e.message}")
                }
            }
        }
    }

    override fun onActiveChanged(active: Boolean) {
        routing?.let(audio::unregisterAudioDeviceCallback)
        routing = null
        if (!active) {
            connection.setWakanPartyOutput(null)
            return
        }

        fun route() {
            val output = audio.partyOutput()
            connection.setWakanPartyOutput(output)
            log("party output: ${output?.productName} (${output?.type})")
        }
        routing =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = route()

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = route()
            }.also { audio.registerAudioDeviceCallback(it, Handler(Looper.getMainLooper())) }
        route()
    }
}

/**
 * The headphones pre-listen: a player of its own that only ever plays in the headphones. It takes no
 * audio focus, so the party is not paused, and it stops at once if the headphones go or the phone
 * would send it anywhere else.
 */
private class AndroidPartyPreview(
    private val context: Context,
    private val cache: AudioCacheManager,
) : WakanPartyPreview {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mutableState = MutableStateFlow(WakanPreviewState())

    private fun log(line: String) = wakanIptvLog(context, line)

    override val state: StateFlow<WakanPreviewState> = mutableState.asStateFlow()
    private var player: MediaPlayer? = null
    private var job: Job? = null
    private var ticker: Job? = null
    private val devices =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
        }

    fun attach() {
        audio.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        refresh()
    }

    fun detach() {
        audio.unregisterAudioDeviceCallback(devices)
        stop()
    }

    private fun refresh() {
        val headphones = audio.headphones()
        mutableState.update {
            it.copy(
                headphones =
                    headphones
                        ?.productName
                        ?.toString()
                        .orEmpty()
                        .takeIf { headphones != null },
            )
        }
        if (headphones == null && player != null) stop()
    }

    override fun play(song: SongItem) {
        val headphones = audio.headphones() ?: return refresh()
        release()
        mutableState.update { WakanPreviewState(song = song, headphones = it.headphones, loading = true) }
        job =
            scope.launch {
                val uri =
                    try {
                        cache.prepareForParty(song)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("party preview prepare failed ${song.id}: ${e.message}")
                        null
                    }
                if (uri == null) return@launch fail()
                val media = MediaPlayer()
                player = media
                try {
                    media.setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build(),
                    )
                    withContext(Dispatchers.IO) { media.setDataSource(context, Uri.parse(uri)) }
                    media.setPreferredDevice(headphones)
                    withContext(Dispatchers.IO) { media.prepare() }
                    // Silent until it is sure to be in the headphones: never a sound in the party speaker.
                    media.setVolume(0f, 0f)
                    media.start()
                    delay(300)
                    if (!inHeadphones(media)) {
                        log("party preview not routed to headphones: ${routedName(media)}")
                        return@launch fail()
                    }
                    media.setVolume(1f, 1f)
                    media.setOnCompletionListener { mutableState.update { it.copy(playing = false) } }
                    mutableState.update { it.copy(loading = false, playing = true, durationMs = media.duration.toLong().coerceAtLeast(0L)) }
                    startTicker()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("party preview failed ${song.id}: ${e.message}")
                    fail()
                }
            }
    }

    private fun inHeadphones(media: MediaPlayer): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return true
        return media.routedDevice?.type in HEADPHONES
    }

    private fun routedName(media: MediaPlayer): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) "${media.routedDevice?.productName} (${media.routedDevice?.type})" else "?"

    private fun fail() {
        release()
        mutableState.update { it.copy(loading = false, playing = false, failed = true) }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker =
            scope.launch {
                while (isActive) {
                    val media = player ?: break
                    // A route change mid-song (headphones pulled out) must not reach the speaker.
                    if (media.isPlaying && !inHeadphones(media)) {
                        stop()
                        break
                    }
                    mutableState.update { it.copy(positionMs = media.currentPosition.toLong(), playing = media.isPlaying) }
                    delay(500)
                }
            }
    }

    override fun toggle() {
        val media = player ?: return
        if (media.isPlaying) {
            media.pause()
        } else {
            if (audio.headphones() == null) return stop()
            media.start()
        }
        mutableState.update { it.copy(playing = media.isPlaying) }
    }

    override fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.toInt())
        mutableState.update { it.copy(positionMs = positionMs) }
    }

    override fun stop() {
        release()
        mutableState.update { WakanPreviewState(headphones = it.headphones) }
    }

    private fun release() {
        job?.cancel()
        job = null
        ticker?.cancel()
        ticker = null
        player?.runCatching {
            stop()
            release()
        }
        player = null
    }
}

/**
 * Shows party mode over the whole app when it is open: its own screen, no navigation, the screen
 * kept on. The back key asks before leaving.
 */
@Composable
fun WakanPartyHost(playerConnection: PlayerConnection?) {
    val open by WakanParty.open.collectAsState()
    if (!open || playerConnection == null) return
    val context = LocalContext.current.applicationContext
    val isTv = remember(context) { context.isAndroidTv() }
    DisposableEffect(playerConnection) {
        val cache = GlobalContext.get().get<AudioCacheManager>()
        if (WakanParty.deck == null) WakanParty.deck = AndroidPartyDeck(context, playerConnection, cache)
        // A TV has no headphones to pre-listen in: no pre-listen, and nothing on the screen speaks of it.
        val preview = if (isTv) null else AndroidPartyPreview(context, cache).also { it.attach() }
        WakanParty.preview = preview
        onDispose {
            preview?.detach()
            if (preview != null && WakanParty.preview === preview) WakanParty.preview = null
        }
    }
    Dialog(
        onDismissRequest = { WakanParty.askLeave() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        // The dialog sits outside the app's frame: it is told itself whether it is on a TV, for the remote's focus.
        CompositionLocalProvider(LocalIsTv provides isTv) { WakanPartyActionsProvider { WakanPartyScreen() } }
    }
}
