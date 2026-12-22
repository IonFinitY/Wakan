/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.ui.screens.settings.SettingsSubScreen
import com.metrolist.shared.cast.WakanCastLog
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_iptv_from_image
import com.metrolist.shared.generated.resources.wakan_iptv_image_no_text
import com.metrolist.shared.generated.resources.wakan_iptv_not_found
import com.metrolist.shared.generated.resources.wakan_link_address_bad
import com.metrolist.shared.generated.resources.wakan_link_address_hint
import com.metrolist.shared.generated.resources.wakan_link_again
import com.metrolist.shared.generated.resources.wakan_link_by_address
import com.metrolist.shared.generated.resources.wakan_link_choose_tv
import com.metrolist.shared.generated.resources.wakan_link_closed
import com.metrolist.shared.generated.resources.wakan_link_code_hint
import com.metrolist.shared.generated.resources.wakan_link_done
import com.metrolist.shared.generated.resources.wakan_link_entry
import com.metrolist.shared.generated.resources.wakan_link_forget
import com.metrolist.shared.generated.resources.wakan_link_forgotten
import com.metrolist.shared.generated.resources.wakan_link_google_connect
import com.metrolist.shared.generated.resources.wakan_link_google_connect_desc
import com.metrolist.shared.generated.resources.wakan_link_google_done
import com.metrolist.shared.generated.resources.wakan_link_google_done_name
import com.metrolist.shared.generated.resources.wakan_link_google_failed
import com.metrolist.shared.generated.resources.wakan_link_google_ready
import com.metrolist.shared.generated.resources.wakan_link_google_title
import com.metrolist.shared.generated.resources.wakan_link_iptv_done
import com.metrolist.shared.generated.resources.wakan_link_iptv_failed
import com.metrolist.shared.generated.resources.wakan_link_iptv_mine
import com.metrolist.shared.generated.resources.wakan_link_iptv_other
import com.metrolist.shared.generated.resources.wakan_link_iptv_paste
import com.metrolist.shared.generated.resources.wakan_link_iptv_title
import com.metrolist.shared.generated.resources.wakan_link_no_network
import com.metrolist.shared.generated.resources.wakan_link_no_tv_there
import com.metrolist.shared.generated.resources.wakan_link_other_tv
import com.metrolist.shared.generated.resources.wakan_link_other_ways
import com.metrolist.shared.generated.resources.wakan_link_paired
import com.metrolist.shared.generated.resources.wakan_link_paired_phones
import com.metrolist.shared.generated.resources.wakan_link_paired_phones_desc
import com.metrolist.shared.generated.resources.wakan_link_phone_intro
import com.metrolist.shared.generated.resources.wakan_link_receiving
import com.metrolist.shared.generated.resources.wakan_link_searching
import com.metrolist.shared.generated.resources.wakan_link_send
import com.metrolist.shared.generated.resources.wakan_link_sent
import com.metrolist.shared.generated.resources.wakan_link_too_many
import com.metrolist.shared.generated.resources.wakan_link_tv_address
import com.metrolist.shared.generated.resources.wakan_link_tv_entry
import com.metrolist.shared.generated.resources.wakan_link_tv_steps
import com.metrolist.shared.generated.resources.wakan_link_unreachable
import com.metrolist.shared.generated.resources.wakan_link_unsupported
import com.metrolist.shared.generated.resources.wakan_link_waiting
import com.metrolist.shared.generated.resources.wakan_link_wrong_code
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.LocalNavigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccount
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.link.WakanTvLink
import com.metrolist.shared.wakan.link.WakanTvLinkCodec
import com.metrolist.shared.wakan.link.WakanTvLinkEndpoint
import com.metrolist.shared.wakan.link.WakanTvLinkGoogle
import com.metrolist.shared.wakan.link.WakanTvLinkPayload
import com.metrolist.shared.wakan.link.WakanTvLinkPeer
import com.metrolist.shared.wakan.link.WakanTvLinkResult
import com.metrolist.shared.wakan.link.WakanTvLinkSendOutcome
import com.metrolist.shared.wakan.link.WakanTvLinkServer
import com.metrolist.shared.wakan.link.WakanTvLinkTrustStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.net.Inet4Address
import kotlin.coroutines.resume

/**
 * Setting up a TV from the phone: on a TV, the screen waits for the phone and shows its code; on a phone,
 * it finds the TVs and sends them the Google account and the IPTV subscription. Nothing is typed on the TV.
 */
@Composable
fun WakanTvLinkScreen(
    onNavigateBack: () -> Unit,
    /** On a TV opened in place of the sign-in: the app's other ways in. */
    onOtherWays: (() -> Unit)? = null,
) {
    if (LocalIsTv.current) {
        TvWaitingScreen(onNavigateBack, onOtherWays)
    } else {
        SettingsSubScreen(title = stringResource(Res.string.wakan_link_entry), onNavigateBack = onNavigateBack) {
            PhoneSender()
        }
    }
}

@Composable
private fun TvWaitingScreen(
    onNavigateBack: () -> Unit,
    onOtherWays: (() -> Unit)?,
) {
    val context = LocalContext.current
    val name = remember { deviceName(context) }
    // The link listens while the app runs; this screen opens it to a new phone, with a new code each attempt.
    var attempt by remember { mutableIntStateOf(0) }
    var server by remember { mutableStateOf<WakanTvLinkServer?>(null) }
    var offline by remember { mutableStateOf(false) }
    val endpoint by WakanTvLinkHost.endpoint.collectAsState()
    LaunchedEffect(attempt) {
        val started = withContext(Dispatchers.IO) { WakanTvLinkHost.start(context) }
        offline = started == null
        started?.openPairing()
        server = started
    }
    DisposableEffect(Unit) { onDispose { server?.closePairing() } }
    val code by (server?.code ?: remember { MutableStateFlow("") }).collectAsState()
    val receiving by (server?.receiving ?: remember { MutableStateFlow(false) }).collectAsState()
    val result by (server?.result ?: remember { MutableStateFlow(null) }).collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 16.dp)
            .padding(bottom = LocalMiniPlayerBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val firstButton = remember { FocusRequester() }
        RequestTvFocus(firstButton)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateBack, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.wakan_link_tv_entry), style = MaterialTheme.typography.titleLarge)
        }
        val done = result
        when {
            done != null -> {
                TvResult(done, onNavigateBack, onAgain = { attempt++ })
            }

            receiving -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(Res.string.wakan_link_receiving), style = MaterialTheme.typography.headlineSmall)
                }
            }

            offline -> {
                Text(stringResource(Res.string.wakan_link_no_network), style = MaterialTheme.typography.headlineSmall)
                FilledTonalButton(
                    onClick = { attempt++ },
                    modifier = Modifier.focusRequester(firstButton).tvFocusHighlight(RoundedCornerShape(20.dp)),
                ) { Text(stringResource(Res.string.wakan_link_again)) }
            }

            server == null -> {
                CircularProgressIndicator()
            }

            else -> {
                Text(
                    stringResource(Res.string.wakan_link_waiting),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(stringResource(Res.string.wakan_link_tv_steps, name), style = MaterialTheme.typography.titleLarge)
                Text(
                    // In two halves, read and typed more easily.
                    code.chunked(3).joinToString(" "),
                    fontSize = 88.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 8.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                endpoint?.let {
                    Text(
                        stringResource(Res.string.wakan_link_tv_address, it.shown),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // With a remote, the screen starts on a button: Back or OK leave it.
                    TextButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.focusRequester(firstButton).tvFocusHighlight(RoundedCornerShape(20.dp)),
                    ) { Text(stringResource(Res.string.back)) }
                    if (onOtherWays != null) {
                        TextButton(onClick = onOtherWays, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                            Text(stringResource(Res.string.wakan_link_other_ways))
                        }
                    }
                }
            }
        }
        PairedPhones()
    }
}

/** The phones that reach this TV without a code, each one forgotten here in one press. */
@Composable
private fun PairedPhones() {
    val phones by WakanTvLinkTrustStore.phones.collectAsState()
    if (phones.isEmpty()) return
    Text(
        stringResource(Res.string.wakan_link_paired_phones),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp),
    )
    Text(
        stringResource(Res.string.wakan_link_paired_phones_desc),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    phones.forEach { paired ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(MetrolistIcons.Outlined.PhoneAndroid, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(paired.phone.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { WakanTvLinkTrustStore.forgetPhone(paired.phone.id) },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
            ) { Text(stringResource(Res.string.wakan_link_forget)) }
        }
    }
}

@Composable
private fun TvResult(
    result: WakanTvLinkResult,
    onNavigateBack: () -> Unit,
    onAgain: () -> Unit,
) {
    val context = LocalContext.current
    // The answer replaces the code: the remote lands on "Done".
    val firstButton = remember { FocusRequester() }
    RequestTvFocus(firstButton)
    ResultLines(result, MaterialTheme.typography.headlineSmall)
    val failed = result.google == false || result.iptv == false
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = {
                if (result.google == true) {
                    // As after a sign-in on the TV itself: the app starts again with the account.
                    context.packageManager
                        .getLaunchIntentForPackage(context.packageName)
                        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        ?.let(context::startActivity)
                } else {
                    onNavigateBack()
                }
            },
            modifier = Modifier.focusRequester(firstButton).tvFocusHighlight(RoundedCornerShape(20.dp)),
        ) { Text(stringResource(Res.string.wakan_link_done)) }
        if (failed) {
            FilledTonalButton(onClick = onAgain, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(Res.string.wakan_link_again))
            }
        }
    }
}

/** One line per part sent: added, or why not. */
@Composable
private fun ResultLines(
    result: WakanTvLinkResult,
    style: TextStyle,
) {
    result.google?.let { ok ->
        val name = result.accountName
        Text(
            when {
                !ok -> stringResource(Res.string.wakan_link_google_failed)
                name != null -> stringResource(Res.string.wakan_link_google_done_name, name)
                else -> stringResource(Res.string.wakan_link_google_done)
            },
            style = style,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
    result.iptv?.let { ok ->
        Text(
            stringResource(if (ok) Res.string.wakan_link_iptv_done else Res.string.wakan_link_iptv_failed),
            style = style,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}

/** A TV found on the home network, or typed by its address. */
private data class FoundTv(
    val name: String,
    val endpoint: WakanTvLinkEndpoint,
)

/**
 * The Wakan TVs waiting for a phone, found on the home network while the screen is open. Android
 * resolves one service at a time: found services wait their turn.
 */
@Composable
private fun rememberFoundTvs(enabled: Boolean): List<FoundTv> {
    val context = LocalContext.current
    val found = remember { mutableStateListOf<FoundTv>() }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        val nsd = context.getSystemService(NsdManager::class.java)
        val queue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener =
            object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit

                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onStartDiscoveryFailed(
                    serviceType: String,
                    errorCode: Int,
                ) = Unit

                override fun onStopDiscoveryFailed(
                    serviceType: String,
                    errorCode: Int,
                ) = Unit

                override fun onServiceFound(info: NsdServiceInfo) {
                    queue.trySend(info)
                }

                override fun onServiceLost(info: NsdServiceInfo) {
                    found.removeAll { it.name == info.serviceName }
                }
            }
        val started = runCatching { nsd.discoverServices(WakanTvLinkCodec.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
        try {
            for (info in queue) {
                val resolved = resolveService(nsd, info) ?: continue
                // The single host is what Android 7 to 13 give; newer versions keep it filled in too.
                @Suppress("DEPRECATION")
                val address = (resolved.host as? Inet4Address)?.hostAddress ?: continue
                if (!WakanTvLink.isHomeNetworkAddress(address)) continue
                val tv = FoundTv(resolved.serviceName, WakanTvLinkEndpoint(address, resolved.port))
                found.removeAll { it.name == tv.name }
                found += tv
            }
        } finally {
            if (started) {
                val _ = runCatching { nsd.stopServiceDiscovery(listener) }
            }
        }
    }
    return found
}

/** Where a service found on the network is reached; null when it is gone. One at a time: Android refuses two at once. */
internal suspend fun resolveService(
    nsd: NsdManager,
    info: NsdServiceInfo,
): NsdServiceInfo? =
    suspendCancellableCoroutine { continuation ->
        val listener =
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(
                    serviceInfo: NsdServiceInfo,
                    errorCode: Int,
                ) {
                    if (continuation.isActive) continuation.resume(null)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (continuation.isActive) continuation.resume(serviceInfo)
                }
            }
        if (runCatching { nsd.resolveService(info, listener) }.isFailure) continuation.resume(null)
    }

@Composable
private fun PhoneSender() {
    val scope = rememberCoroutineScope()
    val client = remember { createHttpClient() }
    DisposableEffect(client) { onDispose { client.close() } }
    // Finding TVs needs the home network, which Android 17 lets an app reach only once allowed.
    var searching by remember { mutableStateOf(false) }
    val allow = rememberLocalNetworkGate { searching = true }
    LaunchedEffect(Unit) { allow() }
    val found = rememberFoundTvs(searching)
    var chosen by remember { mutableStateOf<FoundTv?>(null) }
    var typing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var addressError by remember { mutableStateOf<StringResource?>(null) }
    var checking by remember { mutableStateOf(false) }

    val context = LocalContext.current
    // The TV's own Google account, signed in for it on this phone: kept in memory only, until it is sent.
    var google by remember { mutableStateOf<WakanTvLinkGoogle?>(null) }
    val signIn =
        rememberLauncherForActivityResult(WakanTvGoogleLoginContract()) { account ->
            wipeTvGoogleLoginStorage(context)
            WakanCastLog.line("TV link: Google sign-in ${if (account != null) "done" else "left without an account"}")
            if (account != null) google = account
        }
    DisposableEffect(Unit) { onDispose { wipeTvGoogleLoginStorage(context) } }
    val mine = remember { IptvAccounts.current() }
    // Another subscription than this phone's, pasted or read from a picture here.
    var other by remember { mutableStateOf<IptvAccount?>(null) }
    var iptv by remember { mutableStateOf(mine) }
    var iptvError by remember { mutableStateOf<StringResource?>(null) }
    var reading by remember { mutableStateOf(false) }

    fun useOther(text: String) {
        val parsed = IptvAccounts.parseAll(text).firstOrNull()
        if (parsed == null) {
            iptvError = Res.string.wakan_iptv_not_found
        } else {
            iptvError = null
            other = parsed
            iptv = parsed
        }
    }
    val picture =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            reading = true
            scope.launch {
                val read = runCatching { readTextFromImage(context, uri) }.getOrNull().orEmpty()
                reading = false
                if (read.isBlank()) iptvError = Res.string.wakan_iptv_image_no_text else useOther(read)
            }
        }
    var code by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<WakanTvLinkSendOutcome?>(null) }
    val me = remember { WakanTvLinkPeer(WakanTvLinkTrustStore.myId(), deviceName(context)) }
    // A TV that paired this phone before needs no code: it knows the phone's own key.
    var paired by remember { mutableStateOf(false) }
    LaunchedEffect(chosen) {
        paired = false
        val endpoint = chosen?.endpoint ?: return@LaunchedEffect
        paired = WakanTvLink.hello(client, endpoint)?.let { WakanTvLinkTrustStore.tv(it.id) } != null
    }

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Res.string.wakan_link_phone_intro), style = MaterialTheme.typography.bodyLarge)
        val tv = chosen
        if (tv == null) {
            Text(stringResource(Res.string.wakan_link_choose_tv), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            found.forEach { candidate ->
                TvRow(candidate.name, candidate.endpoint.shown) {
                    chosen = candidate
                    outcome = null
                }
            }
            if (found.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(Res.string.wakan_link_searching), style = MaterialTheme.typography.bodyMedium)
                }
            }
            // Without a TV in the list (a network that hides them): its address, as the TV shows it.
            if (!typing) {
                TextButton(onClick = { typing = true }) { Text(stringResource(Res.string.wakan_link_by_address)) }
            } else {
                fun check() {
                    val endpoint = WakanTvLink.parseEndpoint(address)
                    if (endpoint == null) {
                        addressError = Res.string.wakan_link_address_bad
                        return
                    }
                    checking = true
                    scope.launch {
                        val hello = WakanTvLink.hello(client, endpoint)
                        checking = false
                        if (hello == null) {
                            addressError = Res.string.wakan_link_no_tv_there
                        } else {
                            chosen = FoundTv(hello.name, endpoint)
                            outcome = null
                        }
                    }
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it.filter { char -> char.isDigit() || char == '.' || char == ':' }
                        addressError = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(Res.string.wakan_link_address_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { check() }),
                    trailingIcon = { if (checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
                    modifier = Modifier.fillMaxWidth(),
                )
                addressError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                FilledTonalButton(onClick = ::check, enabled = address.isNotBlank() && !checking) {
                    Text(stringResource(Res.string.wakan_link_choose_tv))
                }
            }
            return@Column
        }
        TvRow(tv.name, tv.endpoint.shown, selected = true) {}
        TextButton(onClick = {
            chosen = null
            outcome = null
            code = ""
        }) { Text(stringResource(Res.string.wakan_link_other_tv)) }
        if (paired) {
            Text(stringResource(Res.string.wakan_link_paired), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        } else {
            OutlinedTextField(
                value = code,
                onValueChange = {
                    code = WakanTvLinkCodec.normalizeCode(it).take(WakanTvLinkCodec.CODE_LENGTH)
                    outcome = null
                },
                singleLine = true,
                label = { Text(stringResource(Res.string.wakan_link_code_hint)) },
                textStyle = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 6.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
            )
        }
        Text(stringResource(Res.string.wakan_link_google_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val account = google
        if (account == null) {
            Text(stringResource(Res.string.wakan_link_google_connect_desc), style = MaterialTheme.typography.bodyMedium)
            if (canSignInForTv) {
                FilledTonalButton(onClick = {
                    wipeTvGoogleLoginStorage(context, endPage = false)
                    WakanCastLog.line("TV link: Google sign-in page opened")
                    signIn.launch(Unit)
                }) { Text(stringResource(Res.string.wakan_link_google_connect)) }
            }
        } else {
            CheckRow(stringResource(Res.string.wakan_link_google_ready), checked = true, enabled = true) { google = null }
        }
        Text(stringResource(Res.string.wakan_link_iptv_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        mine?.let { phone ->
            CheckRow(
                stringResource(Res.string.wakan_link_iptv_mine, phone.base.substringAfter("://")),
                checked = iptv == phone,
                enabled = true,
            ) { iptv = if (it) phone else null }
        }
        other?.let { pasted ->
            CheckRow(
                stringResource(Res.string.wakan_link_iptv_other, pasted.base.substringAfter("://")),
                checked = iptv == pasted,
                enabled = true,
            ) { iptv = if (it) pasted else null }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (pasted.isBlank()) iptvError = Res.string.wakan_iptv_not_found else useOther(pasted)
            }) { Text(stringResource(Res.string.wakan_link_iptv_paste)) }
            TextButton(
                onClick = { picture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !reading,
            ) { Text(stringResource(Res.string.wakan_iptv_from_image)) }
            if (reading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        iptvError?.let { ErrorLine(it) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    sending = true
                    outcome = null
                    val payload = WakanTvLinkPayload(google = google, iptv = iptv)
                    scope.launch {
                        val sendStarted = System.currentTimeMillis()
                        val sent = WakanTvLink.send(client, tv.endpoint, code.takeUnless { paired }, me, payload)
                        WakanCastLog.line(
                            "TV link: sent to ${tv.name} in ${System.currentTimeMillis() - sendStarted} ms: " +
                                (if (sent is WakanTvLinkSendOutcome.Done) "done" else sent.toString()),
                        )
                        // Once at the TV, the TV's account leaves this phone's memory too; the phone is now paired.
                        if (sent is WakanTvLinkSendOutcome.Done) {
                            google = null
                            paired = true
                            code = ""
                        }
                        if (sent == WakanTvLinkSendOutcome.Forgotten) paired = false
                        outcome = sent
                        sending = false
                    }
                },
                enabled = !sending && (paired || code.length == WakanTvLinkCodec.CODE_LENGTH) && (google != null || iptv != null),
            ) { Text(stringResource(Res.string.wakan_link_send)) }
            if (sending) {
                Spacer(Modifier.width(16.dp))
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
        when (val sent = outcome) {
            is WakanTvLinkSendOutcome.Done -> {
                Text(
                    stringResource(Res.string.wakan_link_sent),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                ResultLines(sent.result, MaterialTheme.typography.bodyLarge)
            }

            WakanTvLinkSendOutcome.WrongCode -> {
                ErrorLine(Res.string.wakan_link_wrong_code)
            }

            WakanTvLinkSendOutcome.TooManyTries -> {
                ErrorLine(Res.string.wakan_link_too_many)
            }

            WakanTvLinkSendOutcome.Closed -> {
                ErrorLine(Res.string.wakan_link_closed)
            }

            WakanTvLinkSendOutcome.Unreachable -> {
                ErrorLine(Res.string.wakan_link_unreachable)
            }

            WakanTvLinkSendOutcome.Forgotten -> {
                ErrorLine(Res.string.wakan_link_forgotten)
            }

            WakanTvLinkSendOutcome.Unsupported -> {
                ErrorLine(Res.string.wakan_link_unsupported)
            }

            null -> {}
        }
    }
}

@Composable
private fun ErrorLine(text: StringResource) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun TvRow(
    name: String,
    address: String,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .background(
                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    RoundedCornerShape(20.dp),
                ).clickable(onClick = onClick)
                .padding(16.dp),
    ) {
        Icon(MetrolistIcons.Filled.Tv, contentDescription = null, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CheckRow(
    text: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) },
    ) {
        Checkbox(checked = checked && enabled, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** In the account menu: the phone sends its sign-in to a TV, the TV receives it from the phone. */
@Composable
fun WakanAccountMenuTvLink(dismiss: (() -> Unit) -> Unit) {
    val navigator = LocalNavigator.current
    val onTv = LocalIsTv.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusHighlight(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer, shape)
                .clickable { dismiss { navigator.navigate(Screen.WakanTvLink) } }
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(
            if (onTv) MetrolistIcons.Outlined.PhoneAndroid else MetrolistIcons.Filled.Tv,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(if (onTv) Res.string.wakan_link_tv_entry else Res.string.wakan_link_entry),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
