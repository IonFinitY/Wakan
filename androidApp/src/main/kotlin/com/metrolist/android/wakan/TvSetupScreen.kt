/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.metrolist.shared.generated.resources.wakan_iptv_not_a_tv_code
import com.metrolist.shared.generated.resources.wakan_iptv_page_done
import com.metrolist.shared.generated.resources.wakan_iptv_page_hint
import com.metrolist.shared.generated.resources.wakan_iptv_page_send
import com.metrolist.shared.generated.resources.wakan_iptv_page_title
import com.metrolist.shared.generated.resources.wakan_iptv_send_failed
import com.metrolist.shared.generated.resources.wakan_iptv_send_to_tv
import com.metrolist.shared.generated.resources.wakan_iptv_sent_to_tv
import com.metrolist.shared.generated.resources.wakan_iptv_tv_qr
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.wakan.iptv.IptvPairingPage
import com.metrolist.shared.wakan.iptv.IptvPairingServer
import io.ktor.client.request.forms.submitForm
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import io.ktor.http.parameters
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.metrolist.shared.generated.resources.wakan_iptv_setup_desc
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import com.metrolist.shared.generated.resources.wakan_iptv_unreachable
import com.metrolist.shared.generated.resources.wakan_iptv_wrong_codes
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvAuthException
import com.metrolist.shared.wakan.iptv.IptvSubscription
import com.metrolist.shared.wakan.iptv.IptvUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.text.DateFormat
import java.util.Date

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
    // Reopened later, the screen asks the provider again for the end date; without an answer it says connected.
    LaunchedEffect(account) {
        val current = account ?: return@LaunchedEffect
        if (subscription == null) {
            subscription = runCatching { withContext(Dispatchers.IO) { IptvApi(current).subscription() } }.getOrNull()
        }
    }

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
            IconButton(onClick = onNavigateBack, modifier = Modifier.tvFocusHighlight(CircleShape)) {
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
                // A TV has no camera to read another TV's code.
                if (!LocalIsTv.current) SendToTvButton(current)
                val forget = remember { FocusRequester() }
                RequestTvFocus(forget)
                TextButton(
                    onClick = {
                        IptvAccounts.forget()
                        account = null
                        subscription = null
                    },
                    modifier = Modifier.focusRequester(forget).tvFocusHighlight(RoundedCornerShape(20.dp)),
                ) { Text(stringResource(Res.string.wakan_iptv_forget)) }
                return@Column
            }
            // On a TV the phone is the easy way: its code comes first.
            val onTv = LocalIsTv.current
            // What comes from the other phone or the clipboard holds the codes: used, never shown on screen.
            if (onTv) PairingQrCode(onReceived = ::connect)
            Text(stringResource(Res.string.wakan_iptv_setup_desc), style = MaterialTheme.typography.bodyMedium)
            // With a remote, the screen starts on its first button.
            val paste = remember { FocusRequester() }
            RequestTvFocus(paste)
            FilledTonalButton(
                onClick = {
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (pasted.isNotBlank()) connect(pasted)
                },
                enabled = !busy,
                modifier = Modifier.focusRequester(paste).tvFocusHighlight(RoundedCornerShape(20.dp)),
            ) { Text(stringResource(Res.string.wakan_iptv_paste)) }
            FilledTonalButton(
                onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy,
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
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
                Button(
                    onClick = { connect(text) },
                    enabled = !busy && text.isNotBlank(),
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
                ) {
                    Text(stringResource(Res.string.wakan_iptv_connect))
                }
                if (busy) {
                    Spacer(Modifier.width(16.dp))
                    CircularProgressIndicator()
                }
            }
            // From another phone or a tablet.
            if (!onTv) PairingQrCode(onReceived = ::connect)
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
            dismissButton = {
                TextButton(onClick = { choices = emptyList() }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }
}

/** The text on a picture (a screenshot of the provider's message), read on the device. */
private suspend fun readTextFromImage(
    context: Context,
    uri: Uri,
): String {
    // The picture is decoded off the main thread: a big screenshot would freeze the screen.
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
    return suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer
            .process(image)
            .addOnSuccessListener { continuation.resume(it.text) }
            .addOnFailureListener { continuation.resumeWithException(it) }
            .addOnCompleteListener { recognizer.close() }
    }
}

/** The QR code a phone scans to hand the subscription over; shown while this screen is open. */
@Composable
private fun PairingQrCode(onReceived: (String) -> Unit) {
    val page =
        IptvPairingPage(
            title = stringResource(Res.string.wakan_iptv_page_title),
            hint = stringResource(Res.string.wakan_iptv_page_hint),
            send = stringResource(Res.string.wakan_iptv_page_send),
            done = stringResource(Res.string.wakan_iptv_page_done),
        )
    val latest by rememberUpdatedState(onReceived)
    val main = remember { Handler(Looper.getMainLooper()) }
    var address by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        val server = IptvPairingServer()
        val thread =
            Thread {
                address = runCatching { server.start(page) { received -> main.post { latest(received) } } }.getOrNull()
            }.apply { start() }
        onDispose {
            // Stopped once start() is over, however long it takes: never on the main thread, never left running.
            Thread {
                thread.join()
                server.stop()
            }.start()
        }
    }
    val url = address ?: return
    val qr = remember(url) { qrBitmap(url, 512) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 16.dp),
    ) {
        Image(qr, contentDescription = null, modifier = Modifier.size(180.dp).background(Color.White).padding(8.dp))
        Spacer(Modifier.width(16.dp))
        Text(stringResource(Res.string.wakan_iptv_tv_qr), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun qrBitmap(
    text: String,
    size: Int,
): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size) { if (matrix[it % size, it / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** On the phone: scans the TV's code and sends it the subscription over the home network. */
@Composable
private fun SendToTvButton(account: IptvAccount) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<StringResource?>(null) }
    // The codes go to the TV over the home network, which Android 17 lets an app reach only once allowed.
    val scan =
        rememberLocalNetworkGate {
            message = null
            GmsBarcodeScanning.getClient(context).startScan().addOnSuccessListener { barcode ->
                val code = Uri.parse(barcode.rawValue.orEmpty())
                val token = code.getQueryParameter("t").orEmpty()
                val host = code.host
                // The codes go only to a TV of the home network, as its own code gives it.
                if (code.scheme != "http" || host == null || !isHomeNetworkAddress(host) || code.port <= 0 || token.isBlank()) {
                    message = Res.string.wakan_iptv_not_a_tv_code
                    return@addOnSuccessListener
                }
                scope.launch {
                    message =
                        if (sendAccount("http://$host:${code.port}", token, account)) Res.string.wakan_iptv_sent_to_tv else Res.string.wakan_iptv_send_failed
                }
            }
        }
    FilledTonalButton(onClick = scan, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
        Text(stringResource(Res.string.wakan_iptv_send_to_tv))
    }
    message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
}

/** A private IPv4 address (10.x, 172.16-31.x, 192.168.x), the kind the TV's pairing code carries. */
private fun isHomeNetworkAddress(host: String): Boolean {
    val parts = host.split('.')
    if (parts.size != 4 || parts.any { part -> part.isEmpty() || part.length > 3 || !part.all(Char::isDigit) }) return false
    val bytes = parts.map { it.toInt() }
    if (bytes.any { it > 255 }) return false
    val (a, b) = bytes
    return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
}

private suspend fun sendAccount(
    origin: String,
    token: String,
    account: IptvAccount,
): Boolean =
    runCatching {
        // The password is not last: the TV trims a final "." off a link (sentence punctuation), which a password may end with.
        val link =
            "${account.base}/get.php?username=${account.username.encodeURLParameter()}&password=${account.password.encodeURLParameter()}&type=m3u_plus"
        val response =
            pairingClient.submitForm(
                url = "$origin/pair",
                formParameters =
                    parameters {
                        append("t", token)
                        append("text", link)
                    },
            )
        response.status.isSuccess()
    }.getOrDefault(false)

private val pairingClient by lazy { createHttpClient() }
