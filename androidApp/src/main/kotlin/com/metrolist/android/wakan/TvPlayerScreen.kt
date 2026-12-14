/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.provider.Settings
import android.view.KeyEvent
import android.view.OrientationEventListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_add_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_channels
import com.metrolist.shared.generated.resources.wakan_iptv_next
import com.metrolist.shared.generated.resources.wakan_iptv_previous_channel
import com.metrolist.shared.generated.resources.wakan_iptv_remove_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_stream_failed
import com.metrolist.shared.generated.resources.wakan_send_title
import com.metrolist.shared.generated.resources.wakan_tv
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvChannel
import com.metrolist.shared.wakan.iptv.IptvEpg
import com.metrolist.shared.wakan.iptv.IptvLive
import com.metrolist.shared.wakan.iptv.IptvLiveCatalog
import com.metrolist.shared.wakan.iptv.IptvProgram
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.text.DateFormat
import java.util.Date

/**
 * Live TV, full screen. Zapping as on a TV box: down (remote) or the list button opens the channel list
 * on the left over the picture; choosing a channel shows what it is airing, choosing it again switches.
 * Left/right (or a sideways swipe) go to the previous/next channel straight away. Up and down swipes on
 * the left half set the brightness; the sound is the phone's own keys'.
 */
@Composable
fun TvPlayerScreen(
    channelKey: String,
    onNavigateBack: () -> Unit,
    // Wakan: kept playing out of sight while the user goes elsewhere in the app.
    reduced: Boolean = false,
) {
    val context = LocalContext.current
    if (!reduced) WakanVideoFrameRate()
    val account = remember { IptvAccounts.current() } ?: return
    // Null while loading; a failure (no network, provider down) says so instead of loading forever.
    val catalog by produceState<Result<IptvLiveCatalog>?>(null) {
        value = runCatching { IptvLive.catalog(account) }
    }
    val loaded =
        catalog ?: run {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return
        }
    val all = loaded.getOrNull()
    // Looked up in the whole list (a channel of another country, sent by Listen Together): never another channel instead.
    val start = remember(all) { all?.channels?.firstOrNull { it.key == channelKey } }
    if (all == null || start == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            IptvFailureMessage()
            WakanControlsTopBar(title = null, subtitle = null, onBack = onNavigateBack, modifier = Modifier.align(Alignment.TopStart)) {}
        }
        return
    }
    val channels = remember(all) { IptvLive.visible(all) }
    val zapList = remember(channels) { WakanTvSession.zapList.ifEmpty { channels } }
    var current by remember { mutableStateOf(start) }
    var previous by remember { mutableStateOf<IptvChannel?>(null) }
    var listOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<IptvChannel?>(null) }
    var infoVisible by remember { mutableIntStateOf(1) }
    var failed by remember { mutableStateOf(false) }
    // The channel's picture showed once: until then (loading, a channel that does not answer) the bar stays up; a
    // later pause to load more leaves the picture alone.
    var pictureShown by remember { mutableStateOf(false) }
    var favoriteVersion by remember { mutableIntStateOf(0) }

    if (!reduced) FullscreenLandscape()

    // Live TV and music never play together.
    StopLocalPlayback()

    val api = remember(account) { IptvApi(account) }
    val quality = remember { if (context.isAndroidTv()) IptvLive.TV_QUALITY else IptvLive.PHONE_QUALITY }
    val player =
        remember {
            // Providers answer the secure address with a redirect to a plain one: allow it.
            val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
                // Takes the sound from the music player (which pauses), even if the music starts later.
                .setAudioAttributes(wakanMovieAudio, true)
                .setRenderersFactory(wakanIptvRenderers(context))
                .build()
                .apply { playWhenReady = true }
        }
    DisposableEffect(player) { onDispose { player.release() } }

    // Sent to the computer: it plays the channel through the phone, which only shows what is on.
    val onPc by WakanPc.connected.collectAsState()
    val tvLabel = stringResource(Res.string.wakan_tv)
    // Sent to a TV: it plays the channel itself, zapping included; the phone is its remote.
    val onTv by WakanSend.tv.collectAsState()
    // Asked again after a failure: the same TV gets it once more.
    val resend by WakanSend.resend.collectAsState()
    val scope = rememberCoroutineScope()

    // Back to what is on now: after a pause (the music took the sound, the remote's pause key) or a stop.
    fun resumeLive() {
        if (player.currentMediaItem == null) return
        player.seekToDefaultPosition()
        player.playWhenReady = true
        player.prepare()
    }

    // What the bar shows while the user is elsewhere.
    SideEffect {
        WakanTvPlaying.title = current.name
        WakanTvPlaying.image = current.logo
        WakanTvPlaying.player = player
        WakanTvPlaying.resume = ::resumeLive
    }

    // Home, another app or the screen off: the sound stops (nothing is kept of a live channel), and the
    // channel comes back live when the user does.
    IptvBackgroundEffect(
        player = player,
        playsElsewhere = onTv != null || onPc,
        onLeave = { player.stop() },
        onReturn = { resumeLive() },
    )

    // Every version of the channel, each as HLS then MPEG-TS: the first that plays wins.
    LaunchedEffect(current.key, onPc, onTv, resend) {
        IptvLive.markWatched(current)
        failed = false
        pictureShown = false
        infoVisible++
        val candidates = IptvLive.versions(current, quality).flatMap { stream -> api.liveUrls(stream) }
        onTv?.let { tv ->
            player.stop()
            WakanSend.sendIptv(tv, IptvSendItem("live:${current.key}", current.name, live = true, urls = candidates))
            awaitCancellation()
        }
        if (onPc) {
            player.stop()
            val url = WakanPc.firstAnswering(candidates) ?: candidates.first()
            val stream =
                WakanPc.Media(
                    "live:${current.key}",
                    url,
                    url.substringBefore('?').endsWith(".m3u8"),
                    live = true,
                    current.name,
                    tvLabel,
                    0,
                )
            WakanPc.mediaPlaying.value = true
            WakanPc.media.value = stream
            try {
                awaitCancellation()
            } finally {
                WakanPc.media.compareAndSet(stream, null)
            }
        }
        var index = 0
        // Failures in a row: once one plays, a later hiccup goes round the versions again instead of ending on "failed".
        var failures = 0

        fun start() {
            val url = candidates[index]
            val item =
                MediaItem
                    .Builder()
                    .setUri(url)
                    .apply {
                        if (url.endsWith(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8)
                    }.build()
            player.setMediaItem(item)
            // Zapping plays the new channel even when the last one was paused.
            player.playWhenReady = true
            player.prepare()
        }
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    // Fallen behind the live window: the same stream, back at the live edge.
                    if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                        player.seekToDefaultPosition()
                        player.prepare()
                        return
                    }
                    failures++
                    if (failures >= candidates.size) {
                        failed = true
                        return
                    }
                    index = (index + 1) % candidates.size
                    start()
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        pictureShown = true
                        failures = 0
                        failed = false
                    }
                }
            }
        player.addListener(listener)
        start()
        try {
            awaitCancellation()
        } finally {
            player.removeListener(listener)
        }
    }

    fun switchTo(channel: IptvChannel) {
        if (channel.key != current.key) {
            previous = current
            current = channel
        }
        listOpen = false
        preview = null
    }

    // Listen Together: the room sees this channel, and a guest's player follows the host's zapping.
    TvTogetherEffect(
        player = player,
        target = WakanTvTogether.Target.Live(current.key),
        title = current.name,
        subtitle = stringResource(Res.string.wakan_tv),
        thumbnail = current.logo,
    )
    DisposableEffect(all) {
        val switch = { key: String -> all.channels.firstOrNull { it.key == key }?.let(::switchTo) != null }
        WakanTvTogether.switchLive = switch
        onDispose { if (WakanTvTogether.switchLive === switch) WakanTvTogether.switchLive = null }
    }

    fun step(delta: Int) {
        if (zapList.isEmpty()) return
        val at = zapList.indexOfFirst { it.key == current.key }
        // A channel outside the list (sent by Listen Together): next is the list's first, previous its last.
        val to = if (at < 0) (if (delta > 0) 0 else zapList.lastIndex) else (at + delta).mod(zapList.size)
        switchTo(zapList[to])
    }

    val onStep by rememberUpdatedState<(Int) -> Unit> { step(it) }
    // The bar zaps too (not through a list of one channel, where the buttons would do nothing), and says
    // what is on now and how far along it is.
    SideEffect { WakanTvPlaying.step = if (zapList.size > 1) ({ onStep(it) }) else null }
    LaunchedEffect(current.key) {
        WakanTvPlaying.subtitle = null
        WakanTvPlaying.progress = { null }
        val programs = IptvEpg.cached(current) ?: runCatching { IptvEpg.nowAndNext(account, current) }.getOrNull() ?: return@LaunchedEffect
        fun now() = Clock.System.now().toEpochMilliseconds()
        WakanTvPlaying.progress = {
            programs.firstOrNull { now() in it.startMs until it.endMs }?.let { (now() - it.startMs).toFloat() / (it.endMs - it.startMs) }
        }
        while (true) {
            WakanTvPlaying.subtitle = programs.firstOrNull { now() in it.startMs until it.endMs }?.title
            delay(60_000)
        }
    }
    // Earbuds, a car or a watch: their keys pause and play the channel, and zap.
    IptvMediaKeys(
        player = player,
        enabled = onTv == null && !onPc,
        onPlay = { resumeLive() },
        onNext = { onStep(1) },
        onPrevious = { onStep(-1) },
    )
    val zapSwipe = remember { WakanSideSwipe.Step { onStep(it) } }
    val swipes = rememberWakanSwipes(volume = false)

    BackHandler(enabled = listOpen && !reduced) {
        listOpen = false
        preview = null
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(listOpen) { if (!listOpen) runCatching { focus.requestFocus() } }
    // Up on the remote goes into the bar along the bottom (favourite, send, previous, back).
    val barFocus = remember { FocusRequester() }
    var barShown by remember { mutableStateOf(false) }
    var barFocused by remember { mutableStateOf(false) }
    BackHandler(enabled = barFocused && !reduced) { runCatching { focus.requestFocus() } }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // The remote's play/pause keys act on the channel, not on the music paused behind it.
                if (event.nativeKeyEvent.keyCode in MEDIA_PLAY_KEYS && onTv == null && !onPc) {
                    if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && event.nativeKeyEvent.repeatCount == 0) {
                        val playing = player.playWhenReady && player.playbackState != Player.STATE_IDLE
                        when (event.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> player.pause()
                            KeyEvent.KEYCODE_MEDIA_PLAY -> if (!playing) resumeLive()
                            else -> if (playing) player.pause() else resumeLive()
                        }
                        infoVisible++
                    }
                    return@onPreviewKeyEvent true
                }
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN || listOpen) return@onPreviewKeyEvent false
                // In the bar, left/right move between its buttons and OK presses them; down goes back to the picture.
                if (barFocused) {
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            runCatching { focus.requestFocus() }
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_UP -> {
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            return@onPreviewKeyEvent false
                        }
                    }
                }
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        listOpen = true
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_UP -> {
                        // The first press shows the bar, the next one goes into it.
                        if (barShown) runCatching { barFocus.requestFocus() }
                        infoVisible++
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP -> {
                        step(1)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        step(-1)
                        true
                    }

                    KeyEvent.KEYCODE_LAST_CHANNEL -> {
                        previous?.let { switchTo(it) }
                        true
                    }

                    else -> {
                        false
                    }
                }
            }.wakanSwipes(swipes, zapSwipe)
            .pointerInput(Unit) {
                detectTapGestures {
                    // A channel paused (the music took the sound) plays again with a tap.
                    if (!player.playWhenReady && onTv == null && !onPc) resumeLive()
                    infoVisible++
                }
            },
    ) {
        if (onTv != null) {
            TvRemoteOverlay(
                title = current.name,
                seekable = false,
                onBackToPhone = { scope.launch { WakanSend.backToPhone() } },
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (onPc) {
            PcRemoteOverlay(title = current.name, seekable = false, modifier = Modifier.align(Alignment.Center))
        } else {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        this.player = player
                    }
                },
                update = { it.keepScreenOn = !reduced },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (failed) {
            IptvFailureMessage(
                modifier =
                    Modifier
                        .align(
                            Alignment.Center,
                        ).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(16.dp),
            )
        }
        InfoBar(
            channel = current,
            visibleToken = infoVisible,
            hidden = listOpen,
            // While nothing shows, its buttons (the channel list first) stay where the user reaches for them.
            waiting = !pictureShown && onTv == null && !onPc,
            isFavorite = remember(current.key, favoriteVersion) { IptvLive.isFavorite(current) },
            onToggleFavorite = {
                IptvLive.toggleFavorite(current)
                favoriteVersion++
            },
            onPrevious = previous?.let { { switchTo(it) } },
            onOpenList = { listOpen = true },
            onSend = { WakanSend.open(WakanSend.Iptv(somethingOpen = true)) },
            sending = onTv != null || onPc,
            onBack = onNavigateBack,
            focusRequester = barFocus,
            focused = barFocused,
            onFocusedChange = { barFocused = it },
            onShownChange = { barShown = it },
            modifier = Modifier.fillMaxSize(),
        )
        WakanSwipeIndicator(swipes, Modifier.align(Alignment.Center))
        AnimatedVisibility(
            visible = listOpen,
            enter = slideInHorizontally { -it } + fadeIn(),
            exit = slideOutHorizontally { -it } + fadeOut(),
        ) {
            ZapPanel(
                channels = zapList,
                current = current,
                preview = preview,
                onPreview = { preview = it },
                onChoose = ::switchTo,
            )
        }
    }
}

/** The channel list over the left of the picture, with what the highlighted channel is airing beside it. */
@Composable
private fun ZapPanel(
    channels: List<IptvChannel>,
    current: IptvChannel,
    preview: IptvChannel?,
    onPreview: (IptvChannel) -> Unit,
    onChoose: (IptvChannel) -> Unit,
) {
    val start = remember(current.key) { channels.indexOfFirst { it.key == current.key }.coerceAtLeast(0) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    // An upright phone has no room beside the list: what is airing then shows at the bottom, over it.
    val upright = LocalConfiguration.current.screenWidthDp < 760
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxHeight()
                .then(if (upright) Modifier.fillMaxWidth() else Modifier.width(360.dp))
                .background(Color.Black.copy(alpha = 0.85f)),
        ) {
            Text(
                stringResource(Res.string.wakan_iptv_channels),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(16.dp),
            )
            LazyColumn(state = listState) {
                itemsIndexed(channels, key = { _, it -> it.key }) { index, channel ->
                    val shown = preview ?: current
                    TvChannelRow(
                        channel = channel,
                        selected = channel.key == shown.key,
                        onClick = {
                            // First choice shows what it airs, the second switches: no blind zapping.
                            if (preview?.key == channel.key || channel.key == current.key) onChoose(channel) else onPreview(channel)
                        },
                        modifier =
                            Modifier
                                .then(if (index == start) Modifier.focusRequester(firstFocus) else Modifier)
                                .onFocusPreview { onPreview(channel) },
                    )
                }
            }
        }
        if (!upright) preview?.takeIf { it.key != current.key }?.let { PreviewCard(it, Modifier.padding(24.dp)) }
    }
    if (upright) {
        preview?.takeIf { it.key != current.key }?.let {
            PreviewCard(it, Modifier.align(Alignment.BottomCenter).padding(12.dp), fullWidth = true)
        }
    }
    }
}

/** What a channel is airing, before switching to it. */
@Composable
private fun PreviewCard(
    channel: IptvChannel,
    modifier: Modifier = Modifier,
    fullWidth: Boolean = false,
) {
    val account = remember { IptvAccounts.current() }
    // Reset on each channel: the previous one's programme must not linger under the new name.
    val programs by produceState(IptvEpg.cached(channel), channel.key) {
        value = IptvEpg.cached(channel)
        if (value == null && account != null) value = IptvEpg.nowAndNext(account, channel)
    }
    Column(
        modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier.width(360.dp))
            .background(Color.Black.copy(alpha = if (fullWidth) 0.95f else 0.8f), RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            channel.logo?.let { TvImage(url = it, modifier = Modifier.size(64.dp, 40.dp)) }
            Spacer(Modifier.width(12.dp))
            Text(channel.name, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        programs.orEmpty().forEachIndexed { index, program ->
            Spacer(Modifier.height(12.dp))
            ProgramLines(program, isNext = index > 0)
        }
    }
}

@Composable
private fun ProgramLines(
    program: IptvProgram,
    isNext: Boolean,
) {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT)
    val span = "${time.format(Date(program.startMs))} – ${time.format(Date(program.endMs))}"
    Text(
        if (isNext) stringResource(Res.string.wakan_iptv_next, program.title) else program.title,
        color = Color.White,
        style = if (isNext) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Text(span, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
    if (!isNext && program.description.isNotBlank()) {
        Text(
            program.description,
            color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 8,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Shown a few seconds after each change or tap: back, the channel and the buttons along the top, as on
 * every Wakan video, and what is airing along the bottom.
 */
@Composable
private fun InfoBar(
    channel: IptvChannel,
    visibleToken: Int,
    hidden: Boolean,
    waiting: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPrevious: (() -> Unit)?,
    onOpenList: () -> Unit,
    onSend: () -> Unit,
    sending: Boolean,
    onBack: () -> Unit,
    focusRequester: FocusRequester,
    focused: Boolean,
    onFocusedChange: (Boolean) -> Unit,
    onShownChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(visibleToken, focused, waiting) {
        visible = true
        // It stays while the remote is on its buttons: hiding them would leave the focus nowhere.
        if (focused || waiting) return@LaunchedEffect
        delay(5_000)
        visible = false
    }
    val shown = visible && !hidden
    LaunchedEffect(shown) { onShownChange(shown) }
    val account = remember { IptvAccounts.current() }
    // Reset on each channel: the previous one's programme must not linger under the new name.
    val programs by produceState(IptvEpg.cached(channel), channel.key) {
        value = IptvEpg.cached(channel)
        if (value == null && account != null) value = IptvEpg.nowAndNext(account, channel)
    }
    AnimatedVisibility(visible = shown, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Box(Modifier.fillMaxSize()) {
            WakanControlsTopBar(
                title = channel.number?.let { "$it · ${channel.name}" } ?: channel.name,
                subtitle = null,
                onBack = onBack,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .onFocusChanged { onFocusedChange(it.hasFocus) }
                        .focusGroup()
                        .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                WakanControlButton(
                    icon = MetrolistIcons.AutoMirrored.Filled.List,
                    contentDescription = stringResource(Res.string.wakan_iptv_channels),
                    onClick = onOpenList,
                )
                if (onPrevious != null) {
                    WakanControlButton(
                        icon = MetrolistIcons.Outlined.History,
                        contentDescription = stringResource(Res.string.wakan_iptv_previous_channel),
                        onClick = onPrevious,
                    )
                }
                // The remote lands on the favourite, not on back: OK pressed at once must not leave the channel.
                WakanControlButton(
                    icon = if (isFavorite) MetrolistIcons.Filled.Favorite else MetrolistIcons.Filled.FavoriteBorder,
                    contentDescription =
                        stringResource(
                            if (isFavorite) Res.string.wakan_iptv_remove_favorite else Res.string.wakan_iptv_add_favorite,
                        ),
                    onClick = onToggleFavorite,
                    modifier = Modifier.focusRequester(focusRequester),
                )
                WakanControlButton(
                    icon = if (sending) MetrolistIcons.Filled.Cast else MetrolistIcons.Outlined.Cast,
                    contentDescription = stringResource(Res.string.wakan_send_title),
                    onClick = onSend,
                )
                WakanSleepTimerButton()
            }
            if (channel.logo == null && programs.isNullOrEmpty()) return@Box
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                channel.logo?.let { TvImage(url = it, modifier = Modifier.size(72.dp, 44.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    programs.orEmpty().forEachIndexed { index, program -> ProgramLines(program, isNext = index > 0) }
                }
            }
        }
    }
}

/** Landscape, without system bars or the app's bars, for as long as the TV plays. */
@Composable
internal fun FullscreenLandscape() {
    // A TV box is never asked for an orientation: it is landscape already, and may misread the request.
    val activity = LocalActivity.current
    val view = LocalView.current
    val tv = LocalIsTv.current
    // The way the page was held when the player opened: leaving gives it back.
    val portraitBefore = remember { activity?.resources?.configuration?.orientation == Configuration.ORIENTATION_PORTRAIT }
    WakanImmersiveScreen()
    DisposableEffect(activity, view) {
        WakanScreenHolders.landscape++
        WakanScreenHolders.stopOrientationWatch()
        if (!tv) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        val window = activity?.window
        window?.let(WakanScreenHolders::pictureBesideNotch)
        onDispose {
            // One player can replace another (a Listen Together guest following the host): the one
            // leaving last must not undo the one that just came.
            if (--WakanScreenHolders.landscape == 0) {
                if (!tv) activity?.let { restoreOrientation(it, portraitBefore) }
                controller?.show(WindowInsetsCompat.Type.systemBars())
                window?.let(WakanScreenHolders::restoreNotch)
            }
        }
    }
    // Going immersive removes the music mini-player, which frees the orientation as it leaves (a
    // frame later): asked again once it is gone, or a film opened with music queued stays upright.
    LaunchedEffect(activity) {
        if (tv) return@LaunchedEffect
        repeat(3) { withFrameNanos { } }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
}

/**
 * Back to how the page was held. A phone lying flat never tells the sensor it turned, so freeing the
 * orientation alone would leave the app sideways: a page opened upright is put upright, and the sensor
 * takes over again once the phone is held upright (or at once when auto-rotate is off), as YouTube's
 * full screen does.
 */
private fun restoreOrientation(
    activity: Activity,
    portraitBefore: Boolean,
) {
    if (!portraitBefore) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        return
    }
    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    val autoRotate = Settings.System.getInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
    if (!autoRotate) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        return
    }
    val listener =
        object : OrientationEventListener(activity) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN || (degrees in 31..329)) return
                WakanScreenHolders.stopOrientationWatch()
                // Another player may have taken landscape since: it keeps it.
                if (WakanScreenHolders.landscape == 0 && !activity.isDestroyed) {
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    if (listener.canDetectOrientation()) {
        WakanScreenHolders.watchOrientation(activity, listener)
    } else {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}

/** Reports when the remote's focus lands on this line. */
private fun Modifier.onFocusPreview(onFocused: () -> Unit): Modifier = onFocusChanged { if (it.isFocused) onFocused() }

private val MEDIA_PLAY_KEYS = setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)
