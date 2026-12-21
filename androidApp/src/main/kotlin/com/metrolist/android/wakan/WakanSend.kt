/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.cast.CastConnectionStatus
import com.metrolist.shared.cast.CastDevice
import com.metrolist.shared.cast.CastProtocol
import com.metrolist.shared.cast.CastState
import com.metrolist.shared.cast.WakanCastLog
import com.metrolist.shared.cast.WakanIptvCast
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.device_connect_enable
import com.metrolist.shared.generated.resources.dlna
import com.metrolist.shared.generated.resources.fcast
import com.metrolist.shared.generated.resources.sonos
import com.metrolist.shared.generated.resources.wakan_connections_all
import com.metrolist.shared.generated.resources.wakan_pc_connected_short
import com.metrolist.shared.generated.resources.wakan_pc_entry
import com.metrolist.shared.generated.resources.wakan_pc_off_desc
import com.metrolist.shared.generated.resources.wakan_pc_stop
import com.metrolist.shared.generated.resources.wakan_pc_type_address
import com.metrolist.shared.generated.resources.wakan_retry
import com.metrolist.shared.generated.resources.wakan_send_connecting
import com.metrolist.shared.generated.resources.wakan_send_failed
import com.metrolist.shared.generated.resources.wakan_send_google_cast
import com.metrolist.shared.generated.resources.wakan_send_kept_for_tv
import com.metrolist.shared.generated.resources.wakan_send_music_failed
import com.metrolist.shared.generated.resources.wakan_send_nothing_playing
import com.metrolist.shared.generated.resources.wakan_send_open_first
import com.metrolist.shared.generated.resources.wakan_send_playing_on
import com.metrolist.shared.generated.resources.wakan_send_remote_title
import com.metrolist.shared.generated.resources.wakan_send_search_off
import com.metrolist.shared.generated.resources.wakan_send_searching
import com.metrolist.shared.generated.resources.wakan_send_stop_tv
import com.metrolist.shared.generated.resources.wakan_send_title
import com.metrolist.shared.generated.resources.wakan_send_tvs
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.utils.formatDuration
import com.metrolist.shared.wakan.iptv.IptvAccounts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** An IPTV channel or film that can be sent to a TV. */
data class IptvSendItem(
    val key: String,
    val title: String,
    val live: Boolean,
    /** The provider's addresses for it, the preferred first (HLS and MPEG-TS for a channel). */
    val urls: List<String>,
    val positionMs: () -> Long = { 0 },
    val durationMs: Long = 0,
)

/**
 * "Send to": one button everywhere, then the choice of the PC screen or a TV. From the music player the
 * TVs are Wakan's usual device list; from IPTV they are listed here and get the channel or the film.
 */
object WakanSend {
    sealed interface Target

    data class Music(
        /** Wakan's usual device list; null when there is no player to send from yet. */
        val openDevices: (() -> Unit)?,
        /** Asked from the connections screen: the TV for IPTV is chosen here too, when there is a subscription. */
        val fromConnections: Boolean = false,
    ) : Target

    data class Iptv(
        /** A channel or film is open: choosing a TV sends it at once. */
        val somethingOpen: Boolean,
    ) : Target

    val request = MutableStateFlow<Target?>(null)

    /**
     * The TV IPTV goes to, until "back to the phone": every channel or film opened meanwhile plays there,
     * and zapping follows. Chosen from any IPTV screen, even before opening anything.
     */
    val tv = MutableStateFlow<CastDevice?>(null)

    /** Bumped to send again to the same TV after a failure: the open screen re-sends what it shows. */
    val resend = MutableStateFlow(0)

    fun retry() {
        resend.value++
    }

    /** Back to the phone: the TV stops and IPTV plays here again. */
    suspend fun backToPhone() {
        tv.value = null
        WakanIptvCast.stop()
    }

    fun open(target: Target) {
        request.value = target
    }

    /**
     * Plays [item] on [device], in the format that TV reads; a TV that refuses one address (a Freebox
     * refusing HLS) is given the next, MPEG-TS or another version.
     */
    suspend fun sendIptv(
        device: CastDevice,
        item: IptvSendItem,
    ): Boolean {
        val hls = WakanIptvCast.prefersHls(device.protocol)
        val ordered = item.urls.distinct().sortedBy { url -> if (url.substringBefore('?').endsWith(".m3u8") == hls) 0 else 1 }
        WakanCastLog.line("IPTV \"${item.title}\" for ${device.name}: checking ${ordered.size} addresses")
        val checkStarted = System.currentTimeMillis()
        val answering = WakanPc.firstAnswering(ordered)
        WakanCastLog.line(
            "IPTV \"${item.title}\": ${if (answering == null) "no address answered" else "an address answered"} " +
                "after ${System.currentTimeMillis() - checkStarted} ms",
        )
        val candidates = listOfNotNull(answering) + ordered.filter { it != answering }
        candidates.forEachIndexed { index, url ->
            if (index > 0) {
                // "Back to the phone" or another TV meanwhile: nothing more is sent to this one.
                if (tv.value?.id != device.id) return false
                WakanCastLog.line("IPTV: ${device.name} refused it, next address (${index + 1}/${candidates.size})")
            }
            val started =
                WakanIptvCast.start(
                    device = device,
                    key = item.key,
                    url = url,
                    mimeType = mimeOf(url),
                    title = item.title,
                    live = item.live,
                    positionMs = item.positionMs(),
                    durationMs = item.durationMs,
                    // Leaving the screen while the TV loads leaves it playing; "back to the phone" or another TV stops it.
                    stillWanted = { tv.value?.id == device.id },
                )
            if (started) return true
        }
        return false
    }

    private fun mimeOf(url: String): String =
        when (url.substringBefore('?').substringAfterLast('.', "").lowercase()) {
            "m3u8" -> "application/x-mpegURL"
            "ts" -> "video/mp2t"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            else -> "video/mp4"
        }
}

/** The "send to" choice, shown over whatever screen asked for it. */
@Composable
fun WakanSendSheet() {
    val target by WakanSend.request.collectAsState()
    val shown = target ?: return
    val context = LocalContext.current
    val dismiss = { WakanSend.request.value = null }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(Res.string.wakan_send_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PcChoice(context)
                when (shown) {
                    is WakanSend.Music -> {
                        // One list of TVs: a touch sends what plays now. Music or a video in the player goes there
                        // at once; with nothing in the player, the TV is kept for the channels and films opened next.
                        TvChoices(somethingOpen = false, onChosen = dismiss, music = true)
                    }

                    is WakanSend.Iptv -> {
                        TvChoices(shown.somethingOpen, onChosen = dismiss)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = dismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(Res.string.close))
            }
        },
        dismissButton = {
            if ((shown as? WakanSend.Music)?.fromConnections != true) {
                TextButton(
                    onClick = {
                        dismiss()
                        WakanConnections.open()
                    },
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
                ) {
                    Text(stringResource(Res.string.wakan_connections_all))
                }
            }
        },
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun PcChoice(context: Context) {
    val running by WakanPc.running.collectAsState()
    val address by WakanPc.address.collectAsState()
    val connected by WakanPc.connected.collectAsState()
    val start = rememberLocalNetworkGate(required = false) { WakanPc.start(context) }
    Choice(
        icon = MetrolistIcons.Filled.Devices,
        title = stringResource(Res.string.wakan_pc_entry),
        subtitle =
            when {
                !running -> stringResource(Res.string.wakan_pc_off_desc)
                connected -> stringResource(Res.string.wakan_pc_connected_short)
                address != null -> stringResource(Res.string.wakan_pc_type_address, address.orEmpty())
                else -> ""
            },
        selected = running,
        onClick = { if (!running) start() },
    )
    if (running) {
        TextButton(onClick = { WakanPc.stop() }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
            Text(stringResource(Res.string.wakan_pc_stop))
        }
    }
}

@Composable
private fun TvChoices(
    somethingOpen: Boolean,
    onChosen: () -> Unit,
    music: Boolean = false,
    title: StringResource = Res.string.wakan_send_tvs,
) {
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val casting by WakanIptvCast.state.collectAsState()
    val chosen by WakanSend.tv.collectAsState()
    // Looking for TVs needs the setting on, and from Android 17 the "local network" permission.
    var searchOn by remember { mutableStateOf(Settings.shared.castEnabled) }
    val context = LocalContext.current
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                playerConnection?.stopCastDiscovery()
                playerConnection?.startCastDiscovery()
            }
        }
    LaunchedEffect(searchOn) {
        if (searchOn && Build.VERSION.SDK_INT >= 37 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
    // The TVs are looked for while the choice is open, as Wakan's device list does.
    DisposableEffect(playerConnection, searchOn) {
        playerConnection?.startCastDiscovery()
        onDispose { playerConnection?.stopCastDiscovery() }
    }
    val found by (playerConnection?.castDevices ?: MutableStateFlow(emptyList())).collectAsState()
    // Speakers cannot show a picture; the chosen TV stays listed even before it answers again.
    val devices = (listOfNotNull(chosen.takeUnless { music }) + found.filter { music || it.protocol != CastProtocol.SONOS }).distinctBy { it.id }
    val cast by (playerConnection?.castState ?: MutableStateFlow(CastState())).collectAsState()
    // The TV the music was just sent to from here: its outcome is shown, and the choice closes once it plays.
    var musicSentTo by remember { mutableStateOf<CastDevice?>(null) }
    LaunchedEffect(musicSentTo, cast.isConnected, cast.device?.id) {
        val sent = musicSentTo ?: return@LaunchedEffect
        if (cast.isConnected && cast.device?.id == sent.id) {
            delay(1_200)
            onChosen()
        }
    }
    val hasIptv = remember { IptvAccounts.current() != null }
    val nothingPlaying = stringResource(Res.string.wakan_send_nothing_playing)
    val keptForTv = stringResource(Res.string.wakan_send_kept_for_tv)
    SectionTitle(stringResource(title))
    if (music) {
        val sent = musicSentTo
        val castDevice = cast.device
        when {
            cast.status == CastConnectionStatus.CONNECTING && castDevice != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(Res.string.wakan_send_connecting, castDevice.name), style = MaterialTheme.typography.bodyMedium)
                }
            }
            cast.isConnected && castDevice != null -> {
                Text(
                    stringResource(Res.string.wakan_send_playing_on, castDevice.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            sent != null && cast.error != null -> {
                Text(
                    stringResource(Res.string.wakan_send_music_failed, sent.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    casting?.let { now ->
        Text(
            stringResource(if (now.failed) Res.string.wakan_send_failed else Res.string.wakan_send_playing_on, now.deviceName),
            style = MaterialTheme.typography.bodyMedium,
            color = if (now.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
    if (!music && !somethingOpen && chosen == null) {
        Text(stringResource(Res.string.wakan_send_open_first), style = MaterialTheme.typography.bodyMedium)
    }
    devices.forEach { device ->
        Choice(
            icon = MetrolistIcons.Outlined.Cast,
            title = device.name,
            subtitle =
                when (device.protocol) {
                    CastProtocol.GOOGLE_CAST -> stringResource(Res.string.wakan_send_google_cast)
                    CastProtocol.DLNA -> stringResource(Res.string.dlna)
                    CastProtocol.SONOS -> stringResource(Res.string.sonos)
                    CastProtocol.FCAST -> stringResource(Res.string.fcast)
                },
            selected = if (music) cast.device?.id == device.id && cast.status != CastConnectionStatus.DISCONNECTED else chosen?.id == device.id,
            onClick = {
                val song = playerConnection?.currentSong?.value
                when {
                    music && song != null -> {
                        WakanCastLog.line("Send sheet: music to ${device.name} (${device.protocol})")
                        musicSentTo = device
                        playerConnection.castTo(device)
                    }

                    music && !hasIptv -> {
                        Toast.makeText(context, nothingPlaying, Toast.LENGTH_LONG).show()
                    }

                    else -> {
                        WakanCastLog.line("Send sheet: TV channels to ${device.name} (${device.protocol}), something open: $somethingOpen")
                        // The TV playing until now stops; the open screen sees the new TV and sends what it shows.
                        // The same TV after a failure: sent again.
                        if (chosen?.id == device.id && casting?.failed == true) WakanSend.retry()
                        WakanIptvCast.switchTo(device)
                        WakanSend.tv.value = device
                        if (!somethingOpen) {
                            Toast.makeText(context, keptForTv, Toast.LENGTH_LONG).show()
                        }
                        onChosen()
                    }
                }
            },
        )
    }
    if (!searchOn) {
        Choice(
            icon = MetrolistIcons.Outlined.Cast,
            title = stringResource(Res.string.device_connect_enable),
            subtitle = stringResource(Res.string.wakan_send_search_off),
            onClick = {
                Settings.shared.castEnabled = true
                searchOn = true
            },
        )
    } else if (found.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(Res.string.wakan_send_searching), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (music && cast.isConnected) {
        TextButton(
            onClick = {
                musicSentTo = null
                playerConnection?.disconnectCast()
            },
            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
        ) {
            Text(stringResource(Res.string.wakan_send_stop_tv))
        }
    }
    if (chosen != null) {
        TextButton(
            onClick = { scope.launch { WakanSend.backToPhone() } },
            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
        ) {
            Text(stringResource(Res.string.wakan_send_stop_tv))
        }
    }
}

@Composable
private fun Choice(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .background(
                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    RoundedCornerShape(16.dp),
                ).tvFocusHighlight(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** On the phone while a TV plays the channel or film: what plays where, and its remote. */
@Composable
internal fun TvRemoteOverlay(
    title: String,
    seekable: Boolean,
    onBackToPhone: (positionMs: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val now by WakanIptvCast.state.collectAsState()
    val tv by WakanSend.tv.collectAsState()
    val name = now?.deviceName ?: tv?.name.orEmpty()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(24.dp)).padding(24.dp),
    ) {
        Icon(MetrolistIcons.Filled.Cast, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
        Text(stringResource(Res.string.wakan_send_remote_title, name), color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        val state = now
        when {
            state == null || (state.buffering && !state.failed) -> {
                CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
            }

            state.failed -> {
                Text(stringResource(Res.string.wakan_send_failed, name), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { WakanSend.retry() }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                    Text(stringResource(Res.string.wakan_retry), color = Color.White)
                }
            }
        }
        if (seekable && state != null && !state.failed) {
            Text("${formatDuration(state.positionMs)} / ${formatDuration(state.durationMs)}", color = Color.White.copy(alpha = 0.8f))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = {
                    scope.launch { WakanIptvCast.seekTo(state.positionMs - 10_000) }
                }, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                    Icon(MetrolistIcons.Outlined.Replay, contentDescription = null)
                }
                FilledIconButton(
                    onClick = { scope.launch { if (state.playing) WakanIptvCast.pause() else WakanIptvCast.play() } },
                    modifier = Modifier.size(64.dp).tvFocusHighlight(CircleShape),
                ) {
                    Icon(if (state.playing) MetrolistIcons.Filled.Pause else MetrolistIcons.Rounded.PlayArrow, contentDescription = null)
                }
                FilledIconButton(onClick = {
                    scope.launch { WakanIptvCast.seekTo(state.positionMs + 30_000) }
                }, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                    Icon(MetrolistIcons.Outlined.FastForward, contentDescription = null)
                }
            }
        }
        TextButton(onClick = { onBackToPhone(now?.positionMs ?: 0) }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
            Text(stringResource(Res.string.wakan_send_stop_tv), color = Color.White)
        }
    }
}
