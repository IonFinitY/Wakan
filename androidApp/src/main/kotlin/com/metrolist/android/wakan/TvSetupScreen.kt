/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.wakan_iptv_choose_server
import com.metrolist.shared.generated.resources.wakan_iptv_from_image
import com.metrolist.shared.generated.resources.wakan_iptv_image_no_text
import com.metrolist.shared.wakan.iptv.IptvAccount
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_iptv_connect
import com.metrolist.shared.generated.resources.wakan_iptv_connected
import com.metrolist.shared.generated.resources.wakan_iptv_connected_no_date
import com.metrolist.shared.generated.resources.wakan_iptv_forget
import com.metrolist.shared.generated.resources.wakan_iptv_link_hint
import com.metrolist.shared.generated.resources.wakan_iptv_not_found
import com.metrolist.shared.generated.resources.wakan_iptv_paste
import com.metrolist.shared.generated.resources.wakan_iptv_settings_entry
import com.metrolist.shared.generated.resources.wakan_iptv_settings_entry_desc
import com.metrolist.shared.generated.resources.wakan_iptv_setup_desc
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import com.metrolist.shared.generated.resources.wakan_iptv_unreachable
import com.metrolist.shared.generated.resources.wakan_iptv_wrong_codes
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvAuthException
import com.metrolist.shared.wakan.iptv.IptvSubscription
import com.metrolist.shared.wakan.iptv.IptvUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.text.DateFormat
import java.util.Date

/** The profile menu's way to live TV: the subscription screen first, the TV tab once it is set up. */
@Composable
fun WakanTvMenuEntry(onClick: () -> Unit) {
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
        Icon(MetrolistIcons.Filled.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.wakan_iptv_settings_entry), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.wakan_iptv_settings_entry_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Setting up the IPTV subscription by pasting what the provider sent (a link or a whole message):
 * nothing to type field by field.
 */
@Composable
fun TvSetupScreen(
    onNavigateBack: () -> Unit,
    onConnected: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    var account by remember { mutableStateOf(IptvAccounts.current()) }
    var subscription by remember { mutableStateOf<IptvSubscription?>(null) }

    var choices by remember { mutableStateOf<List<IptvAccount>>(emptyList()) }

    fun connectTo(parsed: IptvAccount) {
        choices = emptyList()
        busy = true
        error = null
        scope.launch {
            try {
                val info = IptvApi(parsed).subscription()
                IptvAccounts.save(parsed)
                // Channels, films, series and the guide, downloaded once connected.
                IptvUpdater.start(parsed)
                account = parsed
                subscription = info
                text = ""
                onConnected()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (refused: IptvAuthException) {
                error = Res.string.wakan_iptv_wrong_codes
            } catch (failure: Exception) {
                error = Res.string.wakan_iptv_unreachable
            } finally {
                busy = false
            }
        }
    }

    // Several addresses (the provider's backup servers): the user picks one.
    fun connect(input: String) {
        val found = IptvAccounts.parseAll(input)
        when {
            found.isEmpty() -> error = Res.string.wakan_iptv_not_found
            found.size == 1 -> connectTo(found.first())
            else -> choices = found
        }
    }

    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            busy = true
            error = null
            scope.launch {
                val read = runCatching { readTextFromImage(context, uri) }.getOrNull().orEmpty()
                busy = false
                if (read.isBlank()) {
                    error = Res.string.wakan_iptv_image_no_text
                } else {
                    text = read
                    connect(read)
                }
            }
        }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateBack) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(stringResource(Res.string.wakan_iptv_setup_title), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val current = account
            if (current != null) {
                val expires = subscription?.expiresAtMs
                Text(
                    text =
                        if (expires != null) {
                            stringResource(Res.string.wakan_iptv_connected, DateFormat.getDateInstance(DateFormat.LONG).format(Date(expires)))
                        } else {
                            stringResource(Res.string.wakan_iptv_connected_no_date)
                        },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(current.base, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    IptvAccounts.forget()
                    account = null
                    subscription = null
                }) { Text(stringResource(Res.string.wakan_iptv_forget)) }
                return@Column
            }
            Text(stringResource(Res.string.wakan_iptv_setup_desc), style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(
                onClick = {
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (pasted.isNotBlank()) {
                        text = pasted
                        connect(pasted)
                    }
                },
                enabled = !busy,
            ) { Text(stringResource(Res.string.wakan_iptv_paste)) }
            FilledTonalButton(
                onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy,
            ) { Text(stringResource(Res.string.wakan_iptv_from_image)) }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = { Text(stringResource(Res.string.wakan_iptv_link_hint)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
            )
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { connect(text) }, enabled = !busy && text.isNotBlank()) {
                    Text(stringResource(Res.string.wakan_iptv_connect))
                }
                if (busy) {
                    Spacer(Modifier.width(16.dp))
                    CircularProgressIndicator()
                }
            }
        }
    }

    if (choices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { choices = emptyList() },
            title = { Text(stringResource(Res.string.wakan_iptv_choose_server)) },
            text = {
                Column {
                    choices.forEach { choice ->
                        Text(
                            choice.base,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .tvFocusHighlight(RoundedCornerShape(8.dp))
                                    .clickable { connectTo(choice) }
                                    .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choices = emptyList() }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

/** The text on a picture (a screenshot of the provider's message), read on the device. */
private suspend fun readTextFromImage(
    context: Context,
    uri: Uri,
): String =
    suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer
            .process(InputImage.fromFilePath(context, uri))
            .addOnSuccessListener { continuation.resume(it.text) }
            .addOnFailureListener { continuation.resumeWithException(it) }
            .addOnCompleteListener { recognizer.close() }
    }
