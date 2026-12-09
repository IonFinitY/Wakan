/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.android.listentogether.AndroidListenTogetherManager
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.ui.component.TopBarIconButton
import com.metrolist.android.ui.component.rememberMetroEqProfilePicker
import com.metrolist.android.ui.screens.settings.SettingsSubScreen
import com.metrolist.shared.cast.CastState
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_conn_eq_auto
import com.metrolist.shared.generated.resources.wakan_conn_eq_headphones
import com.metrolist.shared.generated.resources.wakan_conn_eq_none
import com.metrolist.shared.generated.resources.wakan_conn_eq_off
import com.metrolist.shared.generated.resources.wakan_conn_eq_open
import com.metrolist.shared.generated.resources.wakan_conn_eq_profile
import com.metrolist.shared.generated.resources.wakan_conn_eq_title
import com.metrolist.shared.generated.resources.wakan_conn_iptv_add
import com.metrolist.shared.generated.resources.wakan_conn_iptv_manage
import com.metrolist.shared.generated.resources.wakan_conn_iptv_none
import com.metrolist.shared.generated.resources.wakan_conn_iptv_open
import com.metrolist.shared.generated.resources.wakan_conn_iptv_provider
import com.metrolist.shared.generated.resources.wakan_conn_iptv_updated
import com.metrolist.shared.generated.resources.wakan_conn_lt_connecting
import com.metrolist.shared.generated.resources.wakan_conn_lt_guest
import com.metrolist.shared.generated.resources.wakan_conn_lt_host
import com.metrolist.shared.generated.resources.wakan_conn_lt_off
import com.metrolist.shared.generated.resources.wakan_conn_lt_people
import com.metrolist.shared.generated.resources.wakan_conn_lt_title
import com.metrolist.shared.generated.resources.wakan_conn_open
import com.metrolist.shared.generated.resources.wakan_conn_tv_choose
import com.metrolist.shared.generated.resources.wakan_conn_tv_disconnect
import com.metrolist.shared.generated.resources.wakan_conn_tv_iptv_on
import com.metrolist.shared.generated.resources.wakan_conn_tv_iptv_phone
import com.metrolist.shared.generated.resources.wakan_conn_tv_music_on
import com.metrolist.shared.generated.resources.wakan_conn_tv_music_phone
import com.metrolist.shared.generated.resources.wakan_conn_tv_title
import com.metrolist.shared.generated.resources.wakan_connections_menu_desc
import com.metrolist.shared.generated.resources.wakan_connections_title
import com.metrolist.shared.generated.resources.wakan_iptv_connected_no_date
import com.metrolist.shared.generated.resources.wakan_iptv_settings_entry
import com.metrolist.shared.generated.resources.wakan_iptv_update
import com.metrolist.shared.generated.resources.wakan_iptv_update_failed
import com.metrolist.shared.generated.resources.wakan_iptv_updating_guide
import com.metrolist.shared.generated.resources.wakan_iptv_updating_live
import com.metrolist.shared.generated.resources.wakan_iptv_updating_movies
import com.metrolist.shared.generated.resources.wakan_iptv_updating_series
import com.metrolist.shared.generated.resources.wakan_pc_entry
import com.metrolist.shared.generated.resources.wakan_send_stop_tv
import com.metrolist.shared.generated.resources.wakan_send_title
import com.metrolist.shared.generated.resources.wakan_settings_open
import com.metrolist.shared.listentogether.ListenTogetherConnectionState
import com.metrolist.shared.listentogether.ListenTogetherRoomRole
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.CastDeviceDialog
import com.metrolist.shared.ui.equalizer.MetroEqDialog
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.LocalNavigator
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvUpdateStep
import com.metrolist.shared.wakan.iptv.IptvUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

/**
 * One place for everything Wakan connects to: the TV, the PC screen, listening together, the IPTV
 * subscription and the headphones. Reached from the profile menu, the Music, Videos and TV tabs' bar,
 * and the "send to" choice.
 */
object WakanConnections {
    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Opens the connections screen from anywhere, the full-screen player included. */
    fun open() {
        requests.tryEmit(Unit)
    }

    /** Opens the screen when asked, out of the music player's way: called once, from the app's frame. */
    @Composable
    fun Requests(
        navigator: Navigator,
        collapsePlayer: () -> Unit,
    ) {
        LaunchedEffect(navigator) {
            requests.collect {
                collapsePlayer()
                navigator.navigate(Screen.WakanConnections)
            }
        }
    }
}

/**
 * Connections and Settings › Wakan lead to each other: back to the one just left rather than a new copy of
 * it, so Back never goes through them again and again.
 */
internal fun Navigator.openOrReturnTo(route: Screen) {
    if (previousRoute == route) goBack() else navigate(route)
}

/** Whether something is connected now: the bar's icon then shows it filled. */
@Composable
private fun anythingConnected(): Boolean {
    val pc by WakanPc.connected.collectAsState()
    val tv by WakanSend.tv.collectAsState()
    val cast by (LocalPlayerConnection.current?.castState ?: MutableStateFlow(CastState())).collectAsState()
    return pc || tv != null || cast.isConnected
}

/** The Music, Videos and TV tabs' bar: the way to the connections, and on the TV tab "send to". */
@Composable
fun WakanTopBarActions(
    route: Any?,
    floating: Boolean,
) {
    if (route != Screen.Home && route != Screen.Videos && route != Screen.Tv) return
    val navigator = LocalNavigator.current
    val connected = anythingConnected()
    // "Send to" the PC screen or a TV, for all of IPTV, before opening anything.
    if (route == Screen.Tv) {
        val sendingTv by WakanSend.tv.collectAsState()
        val sendingPc by WakanPc.connected.collectAsState()
        TopBarIconButton(
            floating = floating,
            onClick = { WakanSend.open(WakanSend.Iptv(somethingOpen = false)) },
            modifier = Modifier.tvFocusHighlight(CircleShape, scale = 1.08f, bringIntoView = false),
        ) {
            Icon(
                if (sendingTv != null || sendingPc) MetrolistIcons.Filled.Cast else MetrolistIcons.Outlined.Cast,
                contentDescription = stringResource(Res.string.wakan_send_title),
                modifier = Modifier.size(24.dp),
            )
        }
    }
    TopBarIconButton(
        floating = floating,
        onClick = { navigator.navigate(Screen.WakanConnections) },
        modifier = Modifier.tvFocusHighlight(CircleShape, scale = 1.08f, bringIntoView = false),
    ) {
        Icon(
            if (connected) MetrolistIcons.Filled.Devices else MetrolistIcons.Outlined.Devices,
            contentDescription = stringResource(Res.string.wakan_connections_title),
            modifier = Modifier.size(24.dp),
        )
    }
}

/** The profile menu's way to the connections. */
@Composable
fun WakanConnectionsMenuEntry(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
                .tvFocusHighlight(RoundedCornerShape(20.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(MetrolistIcons.Filled.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.wakan_connections_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.wakan_connections_menu_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun WakanConnectionsScreen(
    onNavigateBack: () -> Unit,
    onNavigate: (Screen) -> Unit,
) {
    val navigator = LocalNavigator.current
    SettingsSubScreen(title = stringResource(Res.string.wakan_connections_title), onNavigateBack = onNavigateBack) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvCard()
            ConnectionCard(MetrolistIcons.Outlined.Computer, stringResource(Res.string.wakan_pc_entry)) {
                WakanPcPanel()
            }
            ListenTogetherCard(onNavigate)
            IptvCard(onNavigate)
            HeadphonesCard()
            // Every Wakan option, the ones of the screens above included.
            TextButton(
                onClick = { navigator.openOrReturnTo(Screen.WakanSettings) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
            ) {
                Icon(MetrolistIcons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.wakan_settings_open))
            }
        }
    }
}

/** What music and IPTV play on now, the choice of a TV, and back to the phone. */
@Composable
private fun TvCard() {
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val cast by (player?.castState ?: MutableStateFlow(CastState())).collectAsState()
    val iptvTv by WakanSend.tv.collectAsState()
    val hasIptv = remember { IptvAccounts.current() != null }
    var showDevices by remember { mutableStateOf(false) }
    // With a remote, the screen starts on its first button.
    val firstButton = remember { FocusRequester() }
    RequestTvFocus(firstButton)
    // Chosen here, the TV is the reason to look for one: searching turns on, with the home network allowed.
    val openDevices =
        rememberLocalNetworkGate {
            Settings.shared.castEnabled = true
            showDevices = true
        }
    if (showDevices && player != null) {
        val devices by player.castDevices.collectAsState()
        CastDeviceDialog(
            devices = devices,
            state = cast,
            onDismiss = { showDevices = false },
            onStartDiscovery = player::startCastDiscovery,
            onStopDiscovery = player::stopCastDiscovery,
            onDeviceClick = {
                player.castTo(it)
                showDevices = false
            },
            onDisconnect = {
                player.disconnectCast()
                showDevices = false
            },
        )
    }
    val castDevice = cast.device?.takeIf { cast.isConnected }
    ConnectionCard(
        MetrolistIcons.Outlined.Cast,
        stringResource(Res.string.wakan_conn_tv_title),
        active = castDevice != null || iptvTv != null,
        actions = {
            CardButton(stringResource(Res.string.wakan_conn_tv_choose), primary = true, modifier = Modifier.focusRequester(firstButton)) {
                // Music goes to a TV through the player, not there yet right after the app starts.
                WakanSend.open(WakanSend.Music(openDevices = openDevices.takeIf { player != null }, fromConnections = true))
            }
            if (castDevice != null) {
                CardButton(stringResource(Res.string.wakan_conn_tv_disconnect)) { player?.disconnectCast() }
            }
            if (iptvTv != null) {
                CardButton(stringResource(Res.string.wakan_send_stop_tv)) { scope.launch { WakanSend.backToPhone() } }
            }
        },
    ) {
        StateLine(
            if (castDevice != null) {
                stringResource(Res.string.wakan_conn_tv_music_on, castDevice.name)
            } else {
                stringResource(Res.string.wakan_conn_tv_music_phone)
            },
            on = castDevice != null,
        )
        if (hasIptv || iptvTv != null) {
            StateLine(
                iptvTv?.let { stringResource(Res.string.wakan_conn_tv_iptv_on, it.name) }
                    ?: stringResource(Res.string.wakan_conn_tv_iptv_phone),
                on = iptvTv != null,
            )
        }
    }
}

@Composable
private fun ListenTogetherCard(onNavigate: (Screen) -> Unit) {
    val manager = AndroidListenTogetherManager.currentManager
    val inRoom by (manager?.isInRoom ?: MutableStateFlow(false)).collectAsState()
    val room by (manager?.roomState ?: MutableStateFlow(null)).collectAsState()
    val role by (manager?.role ?: MutableStateFlow(ListenTogetherRoomRole.NONE)).collectAsState()
    val connection by (manager?.connectionState ?: MutableStateFlow(ListenTogetherConnectionState.DISCONNECTED)).collectAsState()
    val current = room?.takeIf { inRoom }
    ConnectionCard(
        MetrolistIcons.Outlined.Group,
        stringResource(Res.string.wakan_conn_lt_title),
        active = current != null,
        actions = {
            CardButton(stringResource(Res.string.wakan_conn_open), primary = true) {
                onNavigate(if (Settings.shared.listenTogetherEnabled) Screen.ListenTogether else Screen.ListenTogetherSettings)
            }
        },
    ) {
        when {
            current != null -> {
                StateLine(
                    stringResource(
                        if (role == ListenTogetherRoomRole.HOST) Res.string.wakan_conn_lt_host else Res.string.wakan_conn_lt_guest,
                        current.roomCode,
                    ),
                    on = true,
                )
                StateLine(stringResource(Res.string.wakan_conn_lt_people, current.users.size))
            }

            connection == ListenTogetherConnectionState.CONNECTING -> {
                StateLine(stringResource(Res.string.wakan_conn_lt_connecting))
            }

            else -> {
                StateLine(stringResource(Res.string.wakan_conn_lt_off))
            }
        }
    }
}

/** The subscription: connected or not, to which provider (never the codes), and its lists. */
@Composable
private fun IptvCard(onNavigate: (Screen) -> Unit) {
    val account = remember { IptvAccounts.current() }
    val step by IptvUpdater.step.collectAsState()
    val failed by IptvUpdater.failed.collectAsState()
    val version by IptvUpdater.version.collectAsState()
    // Read from the device's storage, off the main thread.
    val updated by produceState<Long?>(null, version) { value = withContext(Dispatchers.IO) { IptvCatalogs.updatedAt() } }
    ConnectionCard(
        MetrolistIcons.Filled.Tv,
        stringResource(Res.string.wakan_iptv_settings_entry),
        active = account != null,
        actions = {
            if (account == null) {
                CardButton(stringResource(Res.string.wakan_conn_iptv_add), primary = true) { onNavigate(Screen.TvSetup) }
            } else {
                CardButton(stringResource(Res.string.wakan_conn_iptv_open), primary = true) { onNavigate(Screen.Tv) }
                if (step == null) {
                    CardButton(stringResource(Res.string.wakan_iptv_update)) { IptvUpdater.start(account) }
                }
                CardButton(stringResource(Res.string.wakan_conn_iptv_manage)) { onNavigate(Screen.TvSetup) }
            }
        },
    ) {
        if (account == null) {
            StateLine(stringResource(Res.string.wakan_conn_iptv_none))
            return@ConnectionCard
        }
        StateLine(stringResource(Res.string.wakan_iptv_connected_no_date), on = true)
        // The provider's address only: the user name and password stay out of sight.
        StateLine(stringResource(Res.string.wakan_conn_iptv_provider, account.base.substringAfter("://")))
        val running = step
        val lastUpdate = updated
        when {
            running != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    StateLine(
                        stringResource(
                            when (running) {
                                IptvUpdateStep.LIVE -> Res.string.wakan_iptv_updating_live
                                IptvUpdateStep.MOVIES -> Res.string.wakan_iptv_updating_movies
                                IptvUpdateStep.SERIES -> Res.string.wakan_iptv_updating_series
                                IptvUpdateStep.GUIDE -> Res.string.wakan_iptv_updating_guide
                            },
                        ),
                    )
                }
            }

            failed -> {
                StateLine(stringResource(Res.string.wakan_iptv_update_failed), error = true)
            }

            lastUpdate != null -> {
                StateLine(
                    stringResource(
                        Res.string.wakan_conn_iptv_updated,
                        relativeTime(lastUpdate),
                    ),
                )
            }
        }
    }
}

/** The Bluetooth headphones on now, and the equalizer setting they got. */
@Composable
private fun HeadphonesCard() {
    val headphones by WakanHeadphoneEq.headphones.collectAsState()
    val name = headphones?.takeIf { it.isNotEmpty() }
    var showEqualizer by remember { mutableStateOf(false) }
    // Read again when the headphones change, and once the equalizer closes: it follows them.
    val switched by WakanHeadphoneEq.switched.collectAsState()
    val profile = remember(headphones, switched, showEqualizer) { EqualizerProfiles.activeProfile?.name?.takeIf { Settings.shared.equalizerEnabled } }
    if (showEqualizer) {
        MetroEqDialog(
            onDismiss = { showEqualizer = false },
            rememberProfilePicker = { onPicked -> rememberMetroEqProfilePicker(onPicked) },
        )
    }
    ConnectionCard(
        MetrolistIcons.Outlined.Headphones,
        stringResource(Res.string.wakan_conn_eq_title),
        active = name != null,
        actions = {
            CardButton(stringResource(Res.string.wakan_conn_eq_open), primary = true) { showEqualizer = true }
        },
    ) {
        StateLine(
            name?.let { stringResource(Res.string.wakan_conn_eq_headphones, it) } ?: stringResource(Res.string.wakan_conn_eq_none),
            on = name != null,
        )
        StateLine(profile?.let { stringResource(Res.string.wakan_conn_eq_profile, it) } ?: stringResource(Res.string.wakan_conn_eq_off))
        StateLine(stringResource(Res.string.wakan_conn_eq_auto))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionCard(
    icon: ImageVector,
    title: String,
    active: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp))
                .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        content()
        if (actions != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) { actions() }
        }
    }
}

/** "7 minutes ago", to follow other words: "Il y a" is written mid-sentence in French. */
internal fun relativeTime(atMs: Long): String =
    DateUtils
        .getRelativeTimeSpanString(atMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        .toString()
        .replaceFirstChar { it.lowercase(Locale.getDefault()) }

@Composable
private fun StateLine(
    text: String,
    on: Boolean = false,
    error: Boolean = false,
) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color =
            when {
                error -> MaterialTheme.colorScheme.error
                on -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
    )
}

@Composable
private fun CardButton(
    text: String,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    if (primary) {
        FilledTonalButton(onClick = onClick, modifier = modifier.tvFocusHighlight(shape)) { Text(text) }
    } else {
        TextButton(onClick = onClick, modifier = modifier.tvFocusHighlight(shape)) { Text(text) }
    }
}
