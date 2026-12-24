/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.access

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_access_allow
import com.metrolist.shared.generated.resources.wakan_access_ask
import com.metrolist.shared.generated.resources.wakan_access_ask_again
import com.metrolist.shared.generated.resources.wakan_access_desc
import com.metrolist.shared.generated.resources.wakan_access_devices
import com.metrolist.shared.generated.resources.wakan_access_devices_none
import com.metrolist.shared.generated.resources.wakan_access_later
import com.metrolist.shared.generated.resources.wakan_access_name
import com.metrolist.shared.generated.resources.wakan_access_offline
import com.metrolist.shared.generated.resources.wakan_access_refuse
import com.metrolist.shared.generated.resources.wakan_access_refused
import com.metrolist.shared.generated.resources.wakan_access_refused_desc
import com.metrolist.shared.generated.resources.wakan_access_remove
import com.metrolist.shared.generated.resources.wakan_access_request
import com.metrolist.shared.generated.resources.wakan_access_state_allowed
import com.metrolist.shared.generated.resources.wakan_access_state_pending
import com.metrolist.shared.generated.resources.wakan_access_state_refused
import com.metrolist.shared.generated.resources.wakan_access_state_unsent
import com.metrolist.shared.generated.resources.wakan_access_title
import com.metrolist.shared.generated.resources.wakan_access_updates
import com.metrolist.shared.generated.resources.wakan_access_waiting
import com.metrolist.shared.generated.resources.wakan_access_waiting_desc
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.text.DateFormat
import java.util.Date

private val buttonShape = RoundedCornerShape(24.dp)

/**
 * Shown instead of the app until the administrator has authorized this device. [onOpenUpdates] stays
 * within reach: a device that is not let in must still be able to receive a repaired version.
 */
@Composable
fun WakanAccessGate(onOpenUpdates: () -> Unit) {
    val status by WakanAccess.status.collectAsState()
    val offline by WakanAccess.offline.collectAsState()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(WakanAccess.name) }
    var sending by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val ask = {
        if (name.isNotBlank() && !sending) {
            sending = true
            scope.launch {
                WakanAccess.ask(name)
                sending = false
            }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(
                    stringResource(
                        when (status) {
                            WakanAccessStatus.REFUSED -> Res.string.wakan_access_refused
                            WakanAccessStatus.NEW -> Res.string.wakan_access_title
                            else -> Res.string.wakan_access_waiting
                        },
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    when (status) {
                        WakanAccessStatus.REFUSED -> stringResource(Res.string.wakan_access_refused_desc)
                        WakanAccessStatus.NEW -> stringResource(Res.string.wakan_access_desc)
                        else -> stringResource(Res.string.wakan_access_waiting_desc, WakanAccess.name)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (status == WakanAccessStatus.NEW) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        label = { Text(stringResource(Res.string.wakan_access_name)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { ask() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    Button(
                        onClick = ask,
                        enabled = name.isNotBlank() && !sending,
                        modifier = Modifier.tvFocusHighlight(buttonShape),
                    ) { Text(stringResource(Res.string.wakan_access_ask)) }
                } else {
                    if (status == WakanAccessStatus.WAITING && !offline) CircularProgressIndicator()
                    Button(
                        onClick = ask,
                        // Kept in place while it sends: on a TV, a button that greys out loses the focus.
                        modifier = Modifier.focusRequester(focus).tvFocusHighlight(buttonShape),
                    ) { Text(stringResource(Res.string.wakan_access_ask_again)) }
                }
                if (offline) {
                    Text(
                        stringResource(Res.string.wakan_access_offline),
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                TextButton(onClick = onOpenUpdates, modifier = Modifier.tvFocusHighlight(buttonShape)) {
                    Text(stringResource(Res.string.wakan_access_updates))
                }
            }
        }
    }
    RequestTvFocus(focus)
}

/** On the administrator's phone, asks about each device that waits, as long as the app is in front. */
@Composable
fun WakanAccessRequests() {
    val admin = WakanAccess.admin ?: return
    val devices by admin.devices.collectAsState()
    var later by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    val device = devices.firstOrNull { it.decision == WakanAccessDecision.PENDING && it.id !in later } ?: return
    AlertDialog(
        onDismissRequest = { later = later + device.id },
        title = { Text(stringResource(Res.string.wakan_access_request, device.name)) },
        text = { Text("${device.device} · ${device.kind}") },
        confirmButton = {
            Button(onClick = { scope.launch { admin.decide(device.id, allowed = true) } }) {
                Text(stringResource(Res.string.wakan_access_allow))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { later = later + device.id }) { Text(stringResource(Res.string.wakan_access_later)) }
                TextButton(onClick = { scope.launch { admin.decide(device.id, allowed = false) } }) {
                    Text(stringResource(Res.string.wakan_access_refuse))
                }
            }
        },
    )
}

/** Every device that asked, with what was decided and when it was last seen. */
@Composable
fun WakanAccessDevicesDialog(onDismiss: () -> Unit) {
    val admin = WakanAccess.admin ?: return
    val devices by admin.devices.collectAsState()
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.wakan_access_devices)) },
        text = {
            if (devices.isEmpty()) Text(stringResource(Res.string.wakan_access_devices_none))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(devices.sortedWith(compareBy({ it.decision }, { it.name.lowercase() })), key = { it.id }) { device ->
                    DeviceRow(device) { allowed -> scope.launch { admin.decide(device.id, allowed) } }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

@Composable
private fun DeviceRow(
    device: WakanAccessDevice,
    onDecide: (Boolean) -> Unit,
) {
    val seen = remember(device.lastSeen) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(device.lastSeen)) }
    val decision =
        stringResource(
            when {
                device.unsent -> Res.string.wakan_access_state_unsent
                device.decision == WakanAccessDecision.PENDING -> Res.string.wakan_access_state_pending
                device.decision == WakanAccessDecision.ALLOWED -> Res.string.wakan_access_state_allowed
                else -> Res.string.wakan_access_state_refused
            },
        )
    Column(Modifier.fillMaxWidth()) {
        Text("${device.name} · ${device.device}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        Text(
            "$decision · ${device.kind} · ${device.version} · $seen",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            if (device.decision != WakanAccessDecision.ALLOWED) {
                TextButton(onClick = { onDecide(true) }) { Text(stringResource(Res.string.wakan_access_allow)) }
            }
            if (device.decision != WakanAccessDecision.REFUSED) {
                TextButton(onClick = { onDecide(false) }) {
                    Text(
                        stringResource(
                            if (device.decision == WakanAccessDecision.ALLOWED) Res.string.wakan_access_remove else Res.string.wakan_access_refuse,
                        ),
                    )
                }
            }
        }
    }
}
