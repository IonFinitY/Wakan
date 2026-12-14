/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.metrolist.android.MainActivity
import com.metrolist.android.R
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.wakan_party_handoff
import com.metrolist.shared.generated.resources.wakan_party_handoff_desc
import com.metrolist.shared.generated.resources.wakan_party_handoff_failed
import com.metrolist.shared.generated.resources.wakan_party_handoff_forgotten
import com.metrolist.shared.generated.resources.wakan_party_handoff_none
import com.metrolist.shared.generated.resources.wakan_party_handoff_not_ready
import com.metrolist.shared.generated.resources.wakan_party_handoff_sending
import com.metrolist.shared.generated.resources.wakan_party_handoff_unsupported
import com.metrolist.shared.generated.resources.wakan_party_remote_channel
import com.metrolist.shared.generated.resources.wakan_party_remote_channel_desc
import com.metrolist.shared.generated.resources.wakan_party_remote_notice
import com.metrolist.shared.generated.resources.wakan_party_remote_title
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.LocalWakanPartyActions
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.link.WakanPartyHandoffOutcome
import com.metrolist.shared.wakan.link.WakanPartyRemote
import com.metrolist.shared.wakan.link.WakanPartyRemoteScreen
import com.metrolist.shared.wakan.link.WakanTvLinkPairedTv
import com.metrolist.shared.wakan.link.WakanTvLinkPeer
import com.metrolist.shared.wakan.link.WakanTvLinkSendOutcome
import com.metrolist.shared.wakan.link.WakanTvLinkTrustStore
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private const val CHANNEL_ID = "wakan_party_remote"
private const val NOTIFICATION_ID = 0x5A7E
private const val ACTION_PARTY_REMOTE = "com.metrolist.android.wakan.PARTY_REMOTE"

/** The party button: the remote of a party running on a TV, or the phone's own party. */
fun openWakanParty() {
    if (WakanPartyRemote.tv.value != null) WakanPartyRemote.show() else WakanParty.enter()
}

/** A tap on the "party on the TV" notification opens its remote. */
fun consumeWakanPartyRemoteIntent(intent: Intent?) {
    if (intent?.action == ACTION_PARTY_REMOTE) WakanPartyRemote.show()
}

/** The party's own "hand to the TV" button, on a phone. */
@Composable
fun WakanPartyActionsProvider(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isTv = remember(context) { context.isAndroidTv() }
    if (isTv) return content()
    CompositionLocalProvider(LocalWakanPartyActions provides { HandoffButton() }, content = content)
}

@Composable
private fun HandoffButton() {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(MetrolistIcons.Filled.Tv, contentDescription = stringResource(Res.string.wakan_party_handoff), tint = MaterialTheme.colorScheme.onSurface)
    }
    if (open) HandoffDialog { open = false }
}

@Composable
private fun HandoffDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tvs by WakanTvLinkTrustStore.tvs.collectAsState()
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf<WakanTvLinkPairedTv?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (sending == null) onDismiss() },
        title = { Text(stringResource(Res.string.wakan_party_handoff)) },
        text = {
            Column {
                Text(stringResource(if (tvs.isEmpty()) Res.string.wakan_party_handoff_none else Res.string.wakan_party_handoff_desc))
                problem?.let {
                    Spacer(Modifier.size(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                sending?.let { tv ->
                    Spacer(Modifier.size(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(Res.string.wakan_party_handoff_sending, tv.tv.name))
                    }
                }
                if (sending == null) {
                    tvs.forEach { tv ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    sending = tv
                                    problem = null
                                    scope.launch {
                                        val me = WakanTvLinkPeer(WakanTvLinkTrustStore.myId(), deviceName(context))
                                        val outcome = WakanPartyRemote.handoff(tv, me)
                                        sending = null
                                        if (outcome == WakanPartyHandoffOutcome.Done) onDismiss() else problem = handoffProblem(outcome, tv.tv.name)
                                    }
                                }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(MetrolistIcons.Filled.Tv, contentDescription = null)
                            Spacer(Modifier.width(16.dp))
                            Text(tv.tv.name, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss, enabled = sending == null) { Text(stringResource(Res.string.cancel)) } },
    )
}

private suspend fun handoffProblem(
    outcome: WakanPartyHandoffOutcome,
    tv: String,
): String? =
    when (outcome) {
        WakanPartyHandoffOutcome.Done, WakanPartyHandoffOutcome.NoParty -> null
        WakanPartyHandoffOutcome.NotReady -> getString(Res.string.wakan_party_handoff_not_ready, tv)
        is WakanPartyHandoffOutcome.Failed ->
            when (outcome.outcome) {
                WakanTvLinkSendOutcome.Forgotten -> getString(Res.string.wakan_party_handoff_forgotten, tv)
                WakanTvLinkSendOutcome.Unsupported -> getString(Res.string.wakan_party_handoff_unsupported, tv)
                else -> getString(Res.string.wakan_party_handoff_failed, tv)
            }
    }

/**
 * On a phone: the remote of the party it handed to a TV, over the whole app when open, and a notification that
 * leads back to it while the TV plays the party.
 */
@Composable
fun WakanPartyRemoteHost() {
    val context = LocalContext.current.applicationContext
    val isTv = remember(context) { context.isAndroidTv() }
    if (isTv) return
    val tv by WakanPartyRemote.tv.collectAsState()
    val open by WakanPartyRemote.open.collectAsState()
    LaunchedEffect(Unit) { WakanPartyRemote.attach(WakanTvLinkPeer(WakanTvLinkTrustStore.myId(), deviceName(context))) }
    LaunchedEffect(tv) {
        val name = tv?.tv?.name
        if (name == null) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) else notify(context, name)
    }
    if (!open || tv == null) return
    Dialog(
        onDismissRequest = { WakanPartyRemote.back() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        WakanPartyRemoteScreen()
    }
}

private suspend fun notify(
    context: Context,
    tv: String,
) {
    val manager = NotificationManagerCompat.from(context)
    manager.createNotificationChannel(
        NotificationChannelCompat
            .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(Res.string.wakan_party_remote_channel))
            .setDescription(getString(Res.string.wakan_party_remote_channel_desc))
            .build(),
    )
    if (!manager.areNotificationsEnabled()) return
    val open =
        PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).setAction(ACTION_PARTY_REMOTE).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    val notification =
        NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(Res.string.wakan_party_remote_title, tv))
            .setContentText(getString(Res.string.wakan_party_remote_notice))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
    try {
        manager.notify(NOTIFICATION_ID, notification)
    } catch (_: SecurityException) {
        // Notifications refused: the party button still leads to the remote.
    }
}
