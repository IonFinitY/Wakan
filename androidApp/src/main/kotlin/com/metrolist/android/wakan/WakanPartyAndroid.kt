/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.shared.wakan.WakanDjPlan
import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import com.metrolist.android.BuildConfig
import com.metrolist.android.playback.AudioCacheManager
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.android.wakan.eq.DeviceSoundOutputKinds
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.PlayerSession
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.wakan.LocalWakanPartyClip
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.WakanPartyDeck
import com.metrolist.shared.wakan.WakanPartyPreview
import com.metrolist.shared.wakan.WakanPartyScreen
import com.metrolist.shared.wakan.WakanPreviewProblem
import com.metrolist.shared.wakan.WakanPreviewState
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles
import com.metrolist.shared.wakan.eq.DeviceSoundType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext

/** Outputs that only the host hears: the headphones plugged into the phone. */
private val HEADPHONES =
    setOf(
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
    )

/** Bluetooth outputs: the guests' speaker, unless the equalizer knows them as someone's earbuds. */
private val BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET)

/** What the equalizer's profiles say is worn, not heard by a room. */
private val WORN = setOf(DeviceSoundType.IN_EAR, DeviceSoundType.SEMI_IN_EAR, DeviceSoundType.HEADPHONES)

/**
 * Debug builds only, to try the pre-listen on an emulator that has no headphones:
 * `adb shell setprop debug.wakan.headphones <AudioDeviceInfo type>` makes that output count as headphones.
 */
private fun debugHeadphonesType(): Int? {
    if (!BuildConfig.DEBUG) return null
    return runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.wakan.headphones") as String
    }.getOrNull()?.toIntOrNull()
}

/** Each headphones' name in Android's settings, where it keeps their music volume as "volume_music_<name>". */
private val VOLUME_SETTING_NAMES =
    mapOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET to "headset",
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "headphone",
        AudioDeviceInfo.TYPE_USB_HEADSET to "usb_headset",
    )

private fun AudioDeviceInfo.isHeadphones() = type in HEADPHONES || (BuildConfig.DEBUG && type == debugHeadphonesType())

private fun AudioDeviceInfo?.describe() = if (this == null) "none" else "$productName (type $type, id $id)"

private fun AudioManager.outputs() = getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

private fun AudioManager.headphones() = outputs().firstOrNull { it.isHeadphones() }

/**
 * Bluetooth earbuds or headphones: by the type their equalizer profile has (the Air3 and Air5 are
 * semi in-ear); a LE Audio headset without a profile counts as worn too.
 */
private fun AudioDeviceInfo.isWornBluetooth(types: Map<String, DeviceSoundType>): Boolean {
    if (type !in BLUETOOTH) return false
    val id = DeviceSoundOutputKinds.of(type, address, productName?.toString().orEmpty()).deviceId
    val known = types[id]?.takeIf { it != DeviceSoundType.UNKNOWN }
    return known?.let { it in WORN } ?: (type == AudioDeviceInfo.TYPE_BLE_HEADSET)
}

/**
 * Where the party plays: any Bluetooth output, a speaker or car first, earbuds too when they are the only
 * one (16/12: the party, meant for the Air3 Deluxe HS, was kept out of them and played on the phone);
 * the phone's own speaker when only wired headphones are there (Android would otherwise move the party
 * into them, where the pre-listen plays). Null leaves the choice to Android.
 */
private fun AudioManager.partyOutput(types: Map<String, DeviceSoundType>): AudioDeviceInfo? {
    val outputs = outputs()
    val bluetooth = outputs.filter { it.type in BLUETOOTH }
    (bluetooth.firstOrNull { !it.isWornBluetooth(types) } ?: bluetooth.firstOrNull())?.let { return it }
    if (outputs.none { it.isHeadphones() }) return null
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
    private var profiles: Job? = null
    private var current: AudioDeviceInfo? = null

    // Each output's kind from the equalizer's profiles, by its id there.
    private var types: Map<String, DeviceSoundType> = emptyMap()

    init {
        // Known before a party starts: routed without them, earbuds counted as a speaker until they loaded,
        // and the song's track was built twice.
        scope.launch {
            withTimeoutOrNull(PROFILES_WAIT_MS) { DeviceSoundProfiles.profiles.first() }?.let { list ->
                if (types.isEmpty()) types = list.associate { it.deviceId to it.type }
            }
        }
    }

    override val session: PlayerSession get() = connection

    override fun log(line: String) = wakanIptvLog(context, line)

    override fun start(
        songs: List<SongItem>,
        title: String,
        startIndex: Int,
    ) = connection.playQueue(songs, startIndex = startIndex, queueTitle = title)

    override fun setGain(gain: Float) = connection.setWakanPartyGain(gain)

    override fun blendNow(
        blendMs: Long,
        dj: WakanDjPlan?,
    ) = connection.wakanBlendNow(blendMs, dj)

    override val djPrepareMs = DJ_PREPARE_LEAD_MS

    // The beat is read from the last seconds of sound, off the main thread.
    override suspend fun beat(hintBpm: Double?) = withContext(Dispatchers.Default) { connection.wakanBeat(hintBpm) }

    override val blends = true

    override fun prepare(song: SongItem) {
        if (!prepared.add(song.id)) return
        scope.launch {
            // One at a time, so the song playing never competes with the ones being fetched.
            preparing.withLock {
                // Another part or style took its place while it waited: the songs coming now go first.
                if (session.queueState.value.entries.none { it.song.id == song.id }) {
                    prepared -= song.id
                    return@withLock
                }
                try {
                    // Not fetched yet (being fetched by playback, or no stream): asked again next time.
                    val file = cache.prepareForParty(song)
                    if (file == null) {
                        prepared -= song.id
                    } else {
                        // Read once the song is on the phone, well before its turn.
                        val started = SystemClock.elapsedRealtime()
                        WakanPartyCueReader.read(context, file).onSuccess { (cue, grooveEnd) ->
                            log("party read ${song.id} in ${SystemClock.elapsedRealtime() - started} ms")
                            WakanParty.onCue(song, cue, grooveEnd)
                        }.onFailure { log("party cue failed ${song.id}: $it") }
                    }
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
        profiles?.cancel()
        profiles = null
        if (!active) {
            current = null
            connection.setWakanPartyOutput(null)
            return
        }

        fun route() {
            // The player pauses the party when the output that carried it is the one gone (see setPreferredDevice).
            current?.takeIf { gone -> audio.outputs().none { it.id == gone.id } }?.let { log("party output gone: ${it.describe()}") }
            val output = audio.partyOutput(types)
            current = output
            connection.setWakanPartyOutput(output)
            val others = audio.outputs().filter { it.type in BLUETOOTH && it.id != output?.id }.joinToString { "${it.productName} (${it.type})" }
            log("party output: ${output?.productName} (${output?.type})" + if (others.isEmpty()) "" else ", other Bluetooth: $others")
        }
        profiles =
            scope.launch {
                DeviceSoundProfiles.profiles.collect { list ->
                    val known = list.associate { it.deviceId to it.type }
                    if (known != types) {
                        types = known
                        route()
                    }
                }
            }
        routing =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = route()

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = route()
            }.also { audio.registerAudioDeviceCallback(it, Handler(Looper.getMainLooper())) }
        // Set before the first song plays, so that it is built where it belongs.
        route()
    }
}

/**
 * The headphones pre-listen: a player of its own that only ever plays in the headphones. It takes no
 * audio focus, so the party is not paused, and it stops at once if the headphones go or the phone
 * would send it anywhere else.
 *
 * It plays on a low-latency output. An ordinary music player shares one output with the party, and
 * Android sends a whole output to a single place: the party's speaker kept it, so the pre-listen was
 * sent to the speaker, stayed muted there, and nothing reached the headphones (12/12). A low-latency
 * output is a second one, that Android routes to the headphones on its own.
 *
 * Wired and USB headphones only. Bluetooth earbuds cannot take it: Android gives media one Bluetooth
 * route, and two players of one app share an output that follows the last device asked for, so the
 * pre-listen and the party end up in the same place (the earbuds took both on 12/11, 22:21). An app
 * cannot even check where the party went then, Android hides the other players' outputs.
 */
@OptIn(UnstableApi::class)
private class AndroidPartyPreview(
    private val context: Context,
    private val cache: AudioCacheManager,
) : WakanPartyPreview {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mutableState = MutableStateFlow(WakanPreviewState())

    private fun log(line: String) = wakanIptvLog(context, line)

    override val state: StateFlow<WakanPreviewState> = mutableState.asStateFlow()
    private var player: ExoPlayer? = null

    // The pre-listen's own AudioTrack, set from the player's thread: where Android really sends it.
    @Volatile private var track: AudioTrack? = null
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

    // The last Bluetooth output seen, to name the speaker when plugging the headphones drops it.
    private var lastBluetooth: String? = null

    /**
     * Plugging wired headphones makes Android take the music off a Bluetooth speaker that stays connected
     * (measured 17/12 on his phone: Air5 removed from the outputs as h2w came, Bluetooth still "in use").
     * Seen as: headphones there, no Bluetooth output, but a Bluetooth audio device connected.
     */
    private fun speakerSetAside(headphones: AudioDeviceInfo?): String? {
        val bluetooth = audio.outputs().firstOrNull { it.type in BLUETOOTH }
        if (bluetooth != null) {
            lastBluetooth = bluetooth.productName?.toString()
            return null
        }
        if (headphones == null || !bluetoothAudioConnected()) return null
        return lastBluetooth.orEmpty()
    }

    private fun bluetoothAudioConnected(): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        return runCatching { adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED }
            .getOrDefault(false)
    }

    private fun refresh() {
        val headphones = audio.headphones()
        val setAside = speakerSetAside(headphones)
        if (setAside != mutableState.value.speakerSetAside) {
            log(if (setAside == null) "party speaker back" else "party speaker set aside by the headphones: '$setAside'")
        }
        mutableState.update {
            it.copy(
                headphones =
                    headphones
                        ?.productName
                        ?.toString()
                        .orEmpty()
                        .takeIf { headphones != null },
                speakerSetAside = setAside,
            )
        }
        if (headphones == null && player != null) {
            log("party preview stopped: headphones gone")
            stop()
        }
    }

    /**
     * The headphones' own music volume, null when Android does not let it be read. While the party plays,
     * Android's music volume and the volume buttons are the guests' speaker's: the headphones' level is
     * read where Android keeps each output's volume.
     */
    private fun headphonesVolume(): Int? {
        val name = audio.headphones()?.type?.let(VOLUME_SETTING_NAMES::get) ?: return null
        return runCatching { Settings.System.getInt(context.contentResolver, "volume_music_$name") }.getOrNull()
    }

    private fun headphonesSilent() = headphonesVolume() == 0

    private fun volumeText() =
        "headphones volume ${headphonesVolume() ?: "unknown"}, music volume ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/" +
            "${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}" + if (audio.isStreamMute(AudioManager.STREAM_MUSIC)) " (muted)" else ""

    private fun newPlayer(headphones: AudioDeviceInfo): ExoPlayer {
        val output =
            object : ForwardingAudioOutputProvider(
                AudioTrackAudioOutputProvider
                    .Builder(context)
                    .setAudioTrackBuilderModifier { builder, _ ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    }.build(),
            ) {
                override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput =
                    super.getAudioOutput(config).also { output ->
                        val audioTrack = (output as? AudioTrackAudioOutput)?.audioTrack
                        track = audioTrack
                        // Headphones pulled out: Android moves the track to the room at once, before any device
                        // callback. Silent the moment its route leaves the headphones, stopped right after.
                        audioTrack?.addOnRoutingChangedListener(
                            AudioRouting.OnRoutingChangedListener { routing ->
                                if (audioTrack.inHeadphones()) return@OnRoutingChangedListener
                                player?.volume = 0f
                                if (state.value.playing) {
                                    log("party preview stopped: routed to ${routing.routedDevice.describe()}")
                                    stop()
                                }
                            },
                            Handler(Looper.getMainLooper()),
                        )
                    }
            }
        val renderers =
            object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioOutputPlaybackParams: Boolean,
                ): AudioSink = DefaultAudioSink.Builder(context).setAudioOutputProvider(output).build()
            }
        return ExoPlayer
            .Builder(context, renderers)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.setPreferredAudioDevice(headphones) }
    }

    override fun play(song: SongItem) {
        val headphones = audio.headphones()
        log("party preview start ${song.id}: headphones ${headphones.describe()}, ${volumeText()}")
        if (headphones == null) return refresh()
        release()
        mutableState.update {
            WakanPreviewState(song = song, headphones = it.headphones, loading = true, speakerSetAside = it.speakerSetAside)
        }
        job =
            scope.launch {
                val uri =
                    try {
                        // Never "getting the song ready" for ever: a song that does not come is said so.
                        withTimeoutOrNull(PREVIEW_PREPARE_TIMEOUT_MS) { cache.prepareForParty(song) ?: "" }.also {
                            if (it == null) log("party preview prepare timed out ${song.id} after ${PREVIEW_PREPARE_TIMEOUT_MS / 1000} s")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("party preview prepare failed ${song.id}: ${e.javaClass.simpleName} ${e.message}")
                        null
                    }
                if (uri.isNullOrEmpty()) {
                    log("party preview no file ${song.id}")
                    return@launch fail(WakanPreviewProblem.NO_FILE)
                }
                log("party preview file ${song.id}: ${uri.substringBefore(':')}")
                val media = newPlayer(headphones)
                player = media
                media.addListener(
                    object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) mutableState.update { it.copy(playing = false) }
                        }
                    },
                )
                // Silent until it is sure to be in the headphones: never a sound in the party speaker.
                media.volume = 0f
                media.setMediaItem(MediaItem.fromUri(uri))
                media.prepare()
                media.play()
                val started = withTimeoutOrNull(PREVIEW_START_TIMEOUT_MS) { while (!media.isPlaying && media.playerError == null) delay(100) } != null
                media.playerError?.let {
                    log("party preview cannot play ${song.id}: ${it.errorCodeName} ${it.cause?.javaClass?.simpleName} ${it.message}")
                    return@launch fail(WakanPreviewProblem.CANNOT_PLAY)
                }
                if (!started) {
                    log("party preview did not start ${song.id} in ${PREVIEW_START_TIMEOUT_MS / 1000} s, state ${media.playbackState}")
                    return@launch fail(WakanPreviewProblem.CANNOT_PLAY)
                }
                delay(300)
                log("party preview routed ${song.id}: ${track?.routedDevice.describe()}, at ${media.currentPosition} ms, ${volumeText()}")
                if (!inHeadphones()) {
                    log("party preview not routed to headphones: ${track?.routedDevice.describe()}")
                    return@launch fail(WakanPreviewProblem.NOT_IN_HEADPHONES)
                }
                media.volume = 1f
                val silent = headphonesSilent()
                mutableState.update {
                    it.copy(loading = false, playing = true, durationMs = media.duration.coerceAtLeast(0L), headphonesSilent = silent)
                }
                log("party preview playing ${song.id}" + if (silent) ", but the headphones volume is at zero" else "")
                startTicker()
            }
    }

    private fun inHeadphones() = track?.inHeadphones() == true

    // Every device the track plays on, where Android tells them all: one more would be heard by the room.
    private fun AudioTrack.inHeadphones() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            routedDevices.let { it.isNotEmpty() && it.all { device -> device.isHeadphones() } }
        } else {
            routedDevice?.isHeadphones() == true
        }

    private fun fail(problem: WakanPreviewProblem) {
        release()
        mutableState.update { it.copy(loading = false, playing = false, failed = true, problem = problem) }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker =
            scope.launch {
                while (isActive) {
                    val media = player ?: break
                    // A route change mid-song (headphones pulled out) must not reach the speaker.
                    if (media.isPlaying && !inHeadphones()) {
                        log("party preview stopped: now routed to ${track?.routedDevice.describe()}")
                        stop()
                        break
                    }
                    mutableState.update {
                        it.copy(positionMs = media.currentPosition, playing = media.isPlaying, headphonesSilent = headphonesSilent())
                    }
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
            if (media.playbackState == Player.STATE_ENDED) media.seekTo(0L)
            media.play()
        }
        mutableState.update { it.copy(playing = media.playWhenReady) }
    }

    override fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
        mutableState.update { it.copy(positionMs = positionMs) }
    }

    override fun bringBackSpeaker() {
        log("party speaker: output choice opened")
        // Android 14+ opens its own output choice for the app; before, the Bluetooth settings do the same.
        val shown =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)
        if (!shown) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    override fun stop() {
        release()
        mutableState.update { WakanPreviewState(headphones = it.headphones, speakerSetAside = it.speakerSetAside) }
    }

    private fun release() {
        job?.cancel()
        job = null
        ticker?.cancel()
        ticker = null
        player?.release()
        player = null
        track = null
    }
}

/** A whole song is a few megabytes: a minute is far more than a working connection needs. */
private const val PREVIEW_PREPARE_TIMEOUT_MS = 60_000L

// The DJ starts matching the beats this long before the mix is heard: the coming song plays silent meanwhile.
private const val DJ_PREPARE_LEAD_MS = 9_000L

/** The profiles come from the database at once: a party never waits long for them. */
private const val PROFILES_WAIT_MS = 2_000L

/** The song is on the phone by then: this is only the player opening the file. */
private const val PREVIEW_START_TIMEOUT_MS = 15_000L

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
        // On a TV, the stage can show the song's clip.
        val clip: (@Composable (SongItem, Modifier, (Boolean) -> Unit) -> Unit)? =
            remember(playerConnection, isTv) {
                if (isTv) { song, modifier, onShown -> WakanPartyClip(playerConnection, song, modifier, onShown) } else null
            }
        CompositionLocalProvider(LocalIsTv provides isTv, LocalWakanPartyClip provides clip) {
            WakanPartyActionsProvider { WakanPartyScreen() }
        }
    }
}
