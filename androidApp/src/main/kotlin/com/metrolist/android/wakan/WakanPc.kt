/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_pc_connected
import com.metrolist.shared.generated.resources.wakan_pc_direct
import com.metrolist.shared.generated.resources.wakan_pc_entry
import com.metrolist.shared.generated.resources.wakan_pc_forget
import com.metrolist.shared.generated.resources.wakan_pc_forgotten
import com.metrolist.shared.generated.resources.wakan_pc_hint
import com.metrolist.shared.generated.resources.wakan_pc_no_network
import com.metrolist.shared.generated.resources.wakan_pc_on_pc
import com.metrolist.shared.generated.resources.wakan_pc_page_denied
import com.metrolist.shared.generated.resources.wakan_pc_page_fullscreen
import com.metrolist.shared.generated.resources.wakan_pc_page_idle
import com.metrolist.shared.generated.resources.wakan_pc_page_pair
import com.metrolist.shared.generated.resources.wakan_pc_page_start
import com.metrolist.shared.generated.resources.wakan_pc_pair_address
import com.metrolist.shared.generated.resources.wakan_pc_pair_allow
import com.metrolist.shared.generated.resources.wakan_pc_pair_deny
import com.metrolist.shared.generated.resources.wakan_pc_pair_text
import com.metrolist.shared.generated.resources.wakan_pc_pair_title
import com.metrolist.shared.generated.resources.wakan_pc_pair_unknown
import com.metrolist.shared.generated.resources.wakan_pc_same_wifi
import com.metrolist.shared.generated.resources.wakan_pc_send
import com.metrolist.shared.generated.resources.wakan_pc_waiting
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.pc.PcNow
import com.metrolist.shared.wakan.pc.PcPageTexts
import com.metrolist.shared.wakan.pc.PcPairRequest
import com.metrolist.shared.wakan.pc.PcReport
import com.metrolist.shared.wakan.pc.WakanPcServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

/**
 * "Send to the PC": while on, a computer that opens the address plays what Wakan plays. YouTube videos and
 * music play in the computer's own YouTube player, the phone following silently as the remote; IPTV plays
 * through the phone (see [WakanPcServer]), the TV screens becoming its remote.
 */
object WakanPc {
    /** An IPTV stream the computer should play, set by the TV screens. */
    data class Media(
        val key: String,
        val url: String,
        val hls: Boolean,
        val live: Boolean,
        val title: String,
        val subtitle: String,
        val startMs: Long,
    )

    private data class Music(
        val song: SongItem?,
        val playing: Boolean,
        val positionMs: Long,
        val atMs: Long,
    )

    @Volatile private var server: WakanPcServer? = null

    // Starting and stopping take turns, and run to their end even when the screen that asked closes.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lifecycle = Mutex()
    val address = MutableStateFlow<String?>(null)
    val directAddress = MutableStateFlow<String?>(null)

    // Watches the network while on: the address shown must follow Wi-Fi coming back or changing.
    private var networkWatch: Job? = null

    // Android drops multicast packets unless an app holds this: the phone's name is answered through them.
    private var multicastLock: WifiManager.MulticastLock? = null
    val running = MutableStateFlow(false)

    /** True while a computer's page, started by its user, is open on the address: it takes over playback. */
    val connected = MutableStateFlow(false)
    val report = MutableStateFlow<PcReport?>(null)

    /** Computers waiting for the phone to let them in. */
    val pairRequests = MutableStateFlow<List<PcPairRequest>>(emptyList())
    val media = MutableStateFlow<Media?>(null)
    val mediaPlaying = MutableStateFlow(true)

    @Volatile private var lastStarted = 0L

    @Volatile private var music = Music(null, false, 0, 0)

    @Volatile private var contentKey: String? = null

    @Volatile private var contentSeq = 0L

    @Volatile private var seekSeq = 0L

    @Volatile private var seekTo = -1L

    fun start(context: Context) {
        val app = context.applicationContext
        scope.launch { lifecycle.withLock { startLocked(app) } }
    }

    fun stop() {
        scope.launch { lifecycle.withLock { stopLocked() } }
    }

    private suspend fun startLocked(context: Context) {
        if (server != null) return
        multicastLock =
            (context.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createMulticastLock("wakan-pc")
                ?.apply {
                    setReferenceCounted(false)
                    runCatching { acquire() }
                }
        val token =
            Settings.shared.wakanPcToken.ifBlank {
                ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }.also {
                    Settings.shared.wakanPcToken =
                        it
                }
            }
        val texts =
            PcPageTexts(
                start = getString(Res.string.wakan_pc_page_start),
                idle = getString(Res.string.wakan_pc_page_idle),
                fullscreen = getString(Res.string.wakan_pc_page_fullscreen),
                pair = getString(Res.string.wakan_pc_page_pair),
                denied = getString(Res.string.wakan_pc_page_denied),
            )
        val created =
            WakanPcServer(token, texts, ::now) { started, visit ->
                if (started) lastStarted = System.currentTimeMillis()
                visit?.let { report.value = it }
            }
        address.value = withContext(Dispatchers.IO) { runCatching { created.start() }.getOrNull() }
        server = created
        directAddress.value = created.directAddress?.takeIf { it != address.value }
        running.value = true
        networkWatch =
            scope.launch {
                while (true) {
                    delay(NETWORK_CHECK_MS)
                    if (withContext(Dispatchers.IO) { created.networkChanged() }) break
                }
                // Started again on the new address, unless it was stopped meanwhile.
                scope.launch {
                    lifecycle.withLock {
                        if (server !== created) return@withLock
                        stopLocked()
                        startLocked(context)
                    }
                }
            }
    }

    private suspend fun stopLocked() {
        networkWatch?.cancel()
        networkWatch = null
        server?.let { stopping ->
            server = null
            withContext(Dispatchers.IO) { stopping.stop() }
        }
        lastStarted = 0
        address.value = null
        directAddress.value = null
        multicastLock?.takeIf { it.isHeld }?.release()
        multicastLock = null
        running.value = false
        connected.value = false
        report.value = null
        pairRequests.value = emptyList()
    }

    fun answerPair(
        request: PcPairRequest,
        allowed: Boolean,
    ) {
        server?.answerPair(request.id, allowed)
        pairRequests.value = pairRequests.value - request
    }

    /** A new key: every computer let in so far must ask the phone again. */
    suspend fun forgetComputers(context: Context) {
        val app = context.applicationContext
        scope
            .launch {
                lifecycle.withLock {
                    Settings.shared.wakanPcToken = ""
                    if (server != null) {
                        stopLocked()
                        startLocked(app)
                    }
                }
            }.join()
    }

    /** The first of [urls] the provider answers, as the phone's own player would settle on. */
    suspend fun firstAnswering(urls: List<String>): String? =
        withContext(Dispatchers.IO) {
            urls.firstOrNull { url ->
                runCatching {
                    (URL(url).openConnection() as HttpURLConnection).run {
                        connectTimeout = 5_000
                        readTimeout = 5_000
                        setRequestProperty("Range", "bytes=0-0")
                        try {
                            responseCode in 200..399
                        } finally {
                            disconnect()
                        }
                    }
                }.getOrDefault(false)
            }
        }

    fun seekMedia(positionMs: Long) {
        seekTo = positionMs.coerceAtLeast(0)
        seekSeq++
    }

    /** Called often on the main thread: what the music player does, and whether a page still visits. */
    internal fun tick(player: PlayerConnection?) {
        music =
            Music(
                song = player?.currentSong?.value,
                playing = player?.isPlaying?.value == true,
                positionMs = player?.currentPositionMs() ?: 0,
                atMs = System.currentTimeMillis(),
            )
        // A page that misses a few visits (a Wi-Fi blip, a busy computer) keeps playback for a while.
        connected.value = running.value && System.currentTimeMillis() - lastStarted < DISCONNECT_MS
        pairRequests.value = server?.pendingPairs().orEmpty()
    }

    /** What the page must show: the IPTV stream on screen, otherwise the music player's track. */
    private fun now(): PcNow {
        val pc = server ?: return PcNow()
        val stream = media.value
        val song = music.song?.takeIf { !it.isLocal && !WakanLocalVideos.isLocalId(it.id) && !WakanTvTogether.isIptv(it.id) }
        val key = stream?.let { "m:${it.key}" } ?: song?.let { "y:${it.id}" }
        if (key != contentKey) {
            contentKey = key
            contentSeq++
        }
        return when {
            stream != null -> {
                PcNow(
                    seq = contentSeq,
                    kind = "media",
                    src = pc.mediaPath(stream.url),
                    hls = stream.hls,
                    live = stream.live,
                    title = stream.title,
                    subtitle = stream.subtitle,
                    playing = mediaPlaying.value,
                    position = stream.startMs,
                    at = System.currentTimeMillis(),
                    seekSeq = seekSeq,
                    seekTo = seekTo,
                )
            }

            song != null -> {
                PcNow(
                    seq = contentSeq,
                    kind = "youtube",
                    id = song.id,
                    title = song.title,
                    subtitle = song.artists.joinToString(", ") { it.name },
                    playing = music.playing,
                    position = music.positionMs,
                    at = music.atMs,
                )
            }

            else -> {
                PcNow(seq = contentSeq)
            }
        }
    }

    /** The music player falls silent while the computer plays its track. */
    internal fun musicOnPc(): Boolean = connected.value && media.value == null && contentKey?.startsWith("y:") == true

    private const val DISCONNECT_MS = 10_000L
    private const val NETWORK_CHECK_MS = 5_000L
}

/**
 * Keeps [WakanPc] informed of the music player, and the phone silent while the computer plays, for as
 * long as it is on (see [WakanPlaybackFollowers]): it does not depend on the screen.
 */
internal suspend fun followPc(player: () -> PlayerConnection) {
    WakanPc.running.collectLatest { on ->
        if (!on) return@collectLatest
        val connection = player()
        // Unknown at first: the player may still be silent from before.
        var muted: Boolean? = null
        var sinceMute = 0
        try {
            while (true) {
                WakanPc.tick(connection)
                val mute = WakanPc.musicOnPc()
                // Applied again now and then: the player may restore its volume on its own.
                if (mute != muted || (mute && ++sinceMute >= 8)) {
                    connection.setWakanPcMuted(mute)
                    muted = mute
                    sinceMute = 0
                }
                delay(250)
            }
        } finally {
            // Switched off: the phone plays aloud again.
            if (muted == true) connection.setWakanPcMuted(false)
        }
    }
}

/** What a computer asks of the phone, wherever the user is in the app. */
@Composable
fun WakanPcDialogs() {
    WakanPcPairDialog()
    WakanSendSheet()
}

/** "Let this computer in?", wherever the user is in the app, the first time a computer opens the address. */
@Composable
private fun WakanPcPairDialog() {
    val requests by WakanPc.pairRequests.collectAsState()
    val request = requests.firstOrNull() ?: return
    val who = request.label.ifBlank { stringResource(Res.string.wakan_pc_pair_unknown) }
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(MetrolistIcons.Filled.Devices, contentDescription = null) },
        title = { Text(stringResource(Res.string.wakan_pc_pair_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.wakan_pc_pair_text, who))
                Text(
                    stringResource(Res.string.wakan_pc_pair_address, request.address),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { WakanPc.answerPair(request, true) }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(Res.string.wakan_pc_pair_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = { WakanPc.answerPair(request, false) }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(Res.string.wakan_pc_pair_deny))
            }
        },
    )
}

@Composable
fun WakanPcScreen(onNavigateBack: () -> Unit) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Focused first on a TV box, as on the TV setup screen: the remote then has somewhere to start.
            val back = remember { FocusRequester() }
            RequestTvFocus(back)
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusRequester(back).tvFocusHighlight(CircleShape)) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(stringResource(Res.string.wakan_pc_entry), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.size(16.dp))
        WakanPcPanel()
    }
}

/** Sending to the PC on or off, the address to type, and taking back the computers' access. */
@Composable
internal fun WakanPcPanel(modifier: Modifier = Modifier) {
    val running by WakanPc.running.collectAsState()
    val address by WakanPc.address.collectAsState()
    val connected by WakanPc.connected.collectAsState()
    // Follows the server, which may be stopped elsewhere (the "send to" choice), but answers the tap at once.
    var wanted by remember(running) { mutableStateOf(running) }
    val direct by WakanPc.directAddress.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var forgotten by remember { mutableStateOf(false) }
    // The computer finds the phone by its name over the home network; by its address it works without.
    val start = rememberLocalNetworkGate(required = false) { WakanPc.start(context) }
    val toggle = { on: Boolean ->
        wanted = on
        if (on) start() else WakanPc.stop()
    }
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .tvFocusHighlight(RoundedCornerShape(16.dp))
                    .clickable { toggle(!wanted) }
                    .padding(8.dp),
        ) {
            Text(stringResource(Res.string.wakan_pc_send), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = wanted, onCheckedChange = null)
        }
        if (running) {
            Spacer(Modifier.size(16.dp))
            val shown = address
            if (shown == null) {
                Text(stringResource(Res.string.wakan_pc_no_network), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(stringResource(Res.string.wakan_pc_hint), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.size(4.dp))
                Text(
                    stringResource(Res.string.wakan_pc_same_wifi),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    shown,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
                            .padding(16.dp),
                )
                direct?.let {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stringResource(Res.string.wakan_pc_direct, it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(16.dp))
                Text(
                    stringResource(if (connected) Res.string.wakan_pc_connected else Res.string.wakan_pc_waiting),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(16.dp))
                TextButton(
                    onClick = {
                        scope.launch {
                            WakanPc.forgetComputers(context)
                            forgotten = true
                        }
                    },
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
                ) {
                    Text(stringResource(if (forgotten) Res.string.wakan_pc_forgotten else Res.string.wakan_pc_forget))
                }
            }
        }
    }
}

/** Over an IPTV screen while the computer plays it: says so, and for a film, the remote's buttons. */
@Composable
internal fun PcRemoteOverlay(
    title: String,
    seekable: Boolean,
    modifier: Modifier = Modifier,
) {
    val report by WakanPc.report.collectAsState()
    val playing by WakanPc.mediaPlaying.collectAsState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(24.dp)).padding(24.dp),
    ) {
        Icon(MetrolistIcons.Filled.Devices, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
        Text(stringResource(Res.string.wakan_pc_on_pc), color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (seekable) {
            report?.let { Text("${clock(it.positionMs)} / ${clock(it.durationMs)}", color = Color.White.copy(alpha = 0.8f)) }
            // Until the computer says where it is, a jump would be from the start.
            val at = report?.positionMs?.takeIf { it > 0 }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = {
                    at?.let { WakanPc.seekMedia(it - 10_000) }
                }, enabled = at != null, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                    Icon(MetrolistIcons.Outlined.Replay, contentDescription = null)
                }
                FilledIconButton(
                    onClick = { WakanPc.mediaPlaying.value = !playing },
                    modifier = Modifier.size(64.dp).tvFocusHighlight(CircleShape),
                ) {
                    Icon(if (playing) MetrolistIcons.Filled.Pause else MetrolistIcons.Rounded.PlayArrow, contentDescription = null)
                }
                FilledIconButton(onClick = {
                    at?.let { WakanPc.seekMedia(it + 30_000) }
                }, enabled = at != null, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                    Icon(MetrolistIcons.Outlined.FastForward, contentDescription = null)
                }
            }
        }
    }
}

private fun clock(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
