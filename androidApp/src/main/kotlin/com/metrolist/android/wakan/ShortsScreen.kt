/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.ui.player.MusicVideoSurface
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.share
import com.metrolist.shared.generated.resources.wakan_action_failed
import com.metrolist.shared.generated.resources.wakan_channel_hidden
import com.metrolist.shared.generated.resources.wakan_dislike
import com.metrolist.shared.generated.resources.wakan_hide_channel
import com.metrolist.shared.generated.resources.wakan_like
import com.metrolist.shared.generated.resources.wakan_subscribe
import com.metrolist.shared.generated.resources.wakan_subscribed
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanLikeStatus
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

class ShortsViewModel(
    startVideoId: String,
) : ViewModel() {
    var shorts by mutableStateOf(
        WakanShortsSession.shorts
            .takeIf { list -> list.any { it.id == startVideoId } }
            ?: listOf(WakanVideo(id = startVideoId, title = "", thumbnail = null, channelName = null, channelId = null, isShort = true)),
    )
        private set
    val startIndex = shorts.indexOfFirst { it.id == startVideoId }.coerceAtLeast(0)

    /** YouTube's endless Shorts feed, starting from the Short that was opened. */
    private val moreShorts = WakanFeedLoader(viewModelScope) { WakanVideoRepository.shorts(startVideoId, it) }

    /** Shorts shown in the last weeks, and when: they only come back when YouTube has nothing else. */
    private var seen: Map<String, Long>? = null

    /** Shorts already seen, set aside: they come back, the oldest seen first, when several pages in a row bring nothing new. */
    private val held = LinkedHashMap<String, WakanVideo>()
    private var lastPage = startIndex
    private var dryPages = 0
    private var retryJob: Job? = null

    private suspend fun seenTimes(): Map<String, Long> =
        seen ?: withContext(Dispatchers.IO) { WakanVideoHistory.seenShortTimes() }.also { seen = it }

    init {
        // The shelf the user came from keeps its order; only what follows the tapped Short is weeded.
        viewModelScope.launch {
            val skipped = seenTimes()
            val head = shorts.take(startIndex + 1)
            val rest =
                withContext(Dispatchers.IO) { shorts.drop(startIndex + 1).filterNot { WakanVideoHistory.isChannelHidden(it.channelId) } }
            val (old, fresh) = rest.partition { it.id in skipped }
            old.forEach { held.putIfAbsent(it.id, it) }
            shorts = head + fresh
            topUp()
        }
    }

    fun loadMoreIfNeeded(currentPage: Int) {
        lastPage = currentPage
        topUp()
    }

    /** Called for each page of the feed that arrived and when a load failed. */
    fun mergeLoaded() {
        if (moreShorts.isLoading || !moreShorts.hasLoaded && !moreShorts.hasError) return
        viewModelScope.launch {
            val skipped = seenTimes()
            val known = shorts.mapTo(HashSet()) { it.id }
            val (old, fresh) =
                withContext(Dispatchers.IO) {
                    moreShorts.shorts
                        .filter { it.id !in known && !WakanVideoHistory.isChannelHidden(it.channelId) }
                        .partition { it.id in skipped }
                }
            old.forEach { held.putIfAbsent(it.id, it) }
            if (fresh.isEmpty()) {
                dryPages++
            } else {
                // Read again: another page may have been added while the channels were checked.
                val now = shorts.mapTo(HashSet()) { it.id }
                shorts = shorts + fresh.filter { it.id !in now }
                dryPages = 0
            }
            topUp()
        }
    }

    /**
     * Near the end, more Shorts are always on their way: the next page of the feed; after several pages without
     * anything new, Shorts already seen; and after a failure or an ended feed, another try a little later, for
     * as long as the user stays there. The last Short must never be a dead end.
     */
    private fun topUp() {
        if (lastPage < shorts.size - NEAR_END || moreShorts.isLoading) return
        if (!moreShorts.hasLoaded && !moreShorts.hasError) {
            moreShorts.refresh()
            return
        }
        if (moreShorts.canLoadMore && dryPages < MAX_DRY_PAGES) {
            moreShorts.loadMore()
            return
        }
        held.keys.removeAll(shorts.mapTo(HashSet()) { it.id })
        if (held.isNotEmpty()) {
            val times = seen.orEmpty()
            val back = held.values.sortedBy { times[it.id] ?: 0L }.take(HELD_PER_TOP_UP)
            back.forEach { held.remove(it.id) }
            shorts = shorts + back
            dryPages = 0
        }
        if (retryJob?.isActive == true) return
        retryJob =
            viewModelScope.launch {
                delay(RETRY_MS)
                dryPages = 0
                if (lastPage < shorts.size - NEAR_END || moreShorts.isLoading) return@launch
                // From the top: the feed has a new choice each time it is started.
                moreShorts.refresh()
            }
    }

    /** Whose each Short is, once its details say it: the home shelf does not always. */
    private val channelOf = HashMap<String, String>()

    fun noteChannel(
        id: String,
        channelId: String?,
    ) {
        if (channelId != null) channelOf[id] = channelId
    }

    private fun channel(short: WakanVideo) = short.channelId ?: channelOf[short.id]

    /**
     * Keeps a channel from coming back screen after screen: when the next Short is from a channel
     * among the last ones watched, the first later Short from another channel takes its place.
     */
    fun spreadChannels(currentPage: Int) {
        val list = shorts
        val next = currentPage + 1
        val nextChannel = list.getOrNull(next)?.let(::channel) ?: return
        val recent =
            (
                maxOf(
                    0,
                    currentPage - RECENT_CHANNELS + 1,
                )..currentPage
            ).mapNotNullTo(HashSet()) { list.getOrNull(it)?.let(::channel) }
        if (nextChannel !in recent) return
        val other =
            (next + 1 until list.size).firstOrNull { channel(list[it]).let { c -> c == null || (c !in recent && c != nextChannel) } }
                ?: return
        shorts = list.toMutableList().apply { add(next, removeAt(other)) }
    }

    val loadedShorts get() = moreShorts.shorts

    /** Changes with every page of the feed, even one without any new Short, and when a load ends. */
    val feedProgress get() = moreShorts.pagesLoaded to moreShorts.isLoading

    private companion object {
        const val RECENT_CHANNELS = 3

        // Shorts left after the one on screen under which the feed is topped up: enough for quick swipes.
        const val NEAR_END = 6
        const val HELD_PER_TOP_UP = 5

        // Pages of the feed read in a row without a new Short before those already seen come back.
        const val MAX_DRY_PAGES = 5
        const val RETRY_MS = 4_000L
    }
}

/** The feed gives most Shorts without a title: the details fetched ahead name them for the lock screen and the history. */
private fun VideoWatchViewModel.named(short: WakanVideo): WakanVideo {
    val known = details[short.id] ?: return short
    return short.copy(
        title = short.title.ifBlank { known.title.orEmpty() },
        channelName = short.channelName ?: known.channelName,
        channelId = short.channelId ?: known.channelId,
    )
}

@Composable
fun ShortsScreen(
    startVideoId: String,
    onNavigateBack: () -> Unit,
    onOpenChannel: (String) -> Unit,
    viewModel: ShortsViewModel = viewModel(key = "wakan-shorts-$startVideoId") { ShortsViewModel(startVideoId) },
    detailsViewModel: VideoWatchViewModel = viewModel(key = "wakan-shorts-details") { VideoWatchViewModel() },
) {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    val actionFailed = stringResource(Res.string.wakan_action_failed)
    val isConnected by (playerConnection?.isConnected ?: remember { MutableStateFlow(false) }).collectAsState()
    val isPlaying by (playerConnection?.isPlaying ?: remember { MutableStateFlow(false) }).collectAsState()
    val playbackState by (
        playerConnection?.playbackState ?: remember { MutableStateFlow(PlayerConnection.PlaybackState.IDLE) }
    ).collectAsState()
    val pagerState = rememberPagerState(initialPage = viewModel.startIndex) { viewModel.shorts.size }

    WakanImmersiveScreen()
    WakanVideoScreenScope()

    // Shorts loop like on YouTube, while this page is open: started over at their end rather than by the
    // repeat mode, which is the user's (and, with Device Connect, the other device's).
    LaunchedEffect(playerConnection) {
        val connection = playerConnection ?: return@LaunchedEffect
        connection.playbackState.collect { state ->
            if (state != PlayerConnection.PlaybackState.ENDED) return@collect
            if (connection.currentSong.value?.id != viewModel.shorts.getOrNull(pagerState.settledPage)?.id) return@collect
            connection.seekTo(0)
            if (!connection.asksToPlay) connection.togglePlayPause()
        }
    }

    LaunchedEffect(viewModel.loadedShorts, viewModel.feedProgress) { viewModel.mergeLoaded() }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val short = viewModel.shorts.getOrNull(page) ?: return@collect
                if (playerConnection?.currentSong?.value?.id != short.id) playerConnection?.playVideos(listOf(detailsViewModel.named(short)))
                WakanVideoHistory.markShortSeen(short.id)
                detailsViewModel.load(short.id)
                viewModel.loadMoreIfNeeded(page)
            }
    }

    val scope = rememberCoroutineScope()
    val skipToNext: () -> Unit = {
        val next = pagerState.settledPage + 1
        if (next < viewModel.shorts.size) scope.launch { pagerState.animateScrollToPage(next) }
    }

    // Once the current Short's details arrive, one from a hidden channel (the feed does not say whose it is)
    // is skipped, unless the user opened it.
    val currentPage = pagerState.settledPage
    val currentDetails = viewModel.shorts.getOrNull(currentPage)?.let { detailsViewModel.details[it.id] }
    LaunchedEffect(currentDetails) {
        val details = currentDetails ?: return@LaunchedEffect
        viewModel.shorts.getOrNull(currentPage)?.let { viewModel.noteChannel(it.id, details.channelId) }
        if (currentPage != viewModel.startIndex &&
            withContext(Dispatchers.IO) { WakanVideoHistory.isChannelHidden(details.channelId) }
        ) {
            skipToNext()
        }
    }

    // The next Short's details are fetched ahead: once they say whose it is, a channel just watched
    // is pushed further down before the user scrolls to it.
    val nextShort = viewModel.shorts.getOrNull(currentPage + 1)
    val nextDetails = nextShort?.let { detailsViewModel.details[it.id] }
    LaunchedEffect(nextShort?.id) { nextShort?.let { detailsViewModel.load(it.id) } }
    LaunchedEffect(nextDetails, currentDetails) {
        val next = nextShort ?: return@LaunchedEffect
        nextDetails?.let { viewModel.noteChannel(next.id, it.channelId) }
        viewModel.spreadChannels(currentPage)
    }

    // The remote: on the Short itself, Up and Down go to the one before or after, OK pauses, Right reaches its
    // buttons and Left its channel; Back from them comes back to the Short.
    val isTv = LocalIsTv.current
    val screenFocus = remember { FocusRequester() }
    val actionsFocus = remember { FocusRequester() }
    val channelFocus = remember { FocusRequester() }
    var screenFocused by remember { mutableStateOf(false) }
    var focusInside by remember { mutableStateOf(false) }
    if (isTv) {
        LaunchedEffect(screenFocus) {
            // The page being left hands its focus on at the end of the transition: take it until then.
            repeat(TV_FOCUS_TRIES) {
                if (!screenFocused && !focusInside) runCatching { screenFocus.requestFocus() }
                delay(TV_FOCUS_TRY_MS)
            }
        }
        BackHandler(enabled = focusInside) { runCatching { screenFocus.requestFocus() } }
        // A Short skipped from its buttons (not for me, channel hidden): the remote stays on the new one.
        LaunchedEffect(currentPage) { if (focusInside) runCatching { screenFocus.requestFocus() } }
    }
    val tvKeys =
        if (!isTv) {
            Modifier
        } else {
            Modifier
                .onFocusChanged {
                    screenFocused = it.isFocused
                    focusInside = it.hasFocus && !it.isFocused
                }.focusRequester(screenFocus)
                .onPreviewKeyEvent { event ->
                    if (!screenFocused) return@onPreviewKeyEvent false
                    val down = event.type == KeyEventType.KeyDown
                    when (event.key) {
                        Key.DirectionUp, Key.DirectionDown -> {
                            val target = pagerState.settledPage + if (event.key == Key.DirectionDown) 1 else -1
                            if (down && target in viewModel.shorts.indices) scope.launch { pagerState.animateScrollToPage(target) }
                            true
                        }

                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (event.type == KeyEventType.KeyUp) playerConnection?.togglePlayPause()
                            true
                        }

                        Key.DirectionRight, Key.DirectionLeft -> {
                            if (down) runCatching { (if (event.key == Key.DirectionRight) actionsFocus else channelFocus).requestFocus() }
                            true
                        }

                        else -> {
                            false
                        }
                    }
                }.focusable()
        }

    Box(Modifier.fillMaxSize().background(Color.Black).then(tvKeys)) {
        VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val short = viewModel.shorts[page]
            val details = detailsViewModel.details[short.id]
            val isCurrent = page == pagerState.settledPage
            Box(
                Modifier
                    .fillMaxSize()
                    // With a remote the whole screen takes the keys, the Short itself is no stop.
                    .focusProperties { canFocus = !isTv }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { if (isCurrent) playerConnection?.togglePlayPause() },
            ) {
                // An upright Short fills a phone; on a wide TV, cut to fill, only its middle third would show.
                AsyncImage(
                    url = short.thumbnail ?: "https://i.ytimg.com/vi/${short.id}/oar2.jpg",
                    contentScale = if (isTv) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isCurrent) {
                    MusicVideoSurface(
                        player = if (isConnected) playerConnection?.videoPlayer else null,
                        artworkUrl = short.thumbnail,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 0.dp,
                        fillContainer = true,
                        cropVideoToFill = !isTv,
                        showControls = false,
                    )
                }
                if (isCurrent && !isPlaying && playbackState == PlayerConnection.PlaybackState.BUFFERING) {
                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center))
                } else if (isCurrent && !isPlaying) {
                    Icon(
                        MetrolistIcons.Filled.Pause,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.align(Alignment.Center).size(72.dp),
                    )
                }

                // Bottom gradient with title and channel, actions on the right, as on YouTube.
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        val channelName = details?.channelName ?: short.channelName
                        val channelId = details?.channelId ?: short.channelId
                        if (channelName != null) {
                            val subscribeFocus = remember { FocusRequester() }
                            val canSubscribe = details?.subscribed != null
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .then(if (isCurrent) Modifier.focusRequester(channelFocus) else Modifier)
                                        // The Subscribe button sits inside the channel's row: the remote reaches it with Right.
                                        .focusProperties { if (canSubscribe) right = subscribeFocus }
                                        .clickable(enabled = channelId != null) { channelId?.let(onOpenChannel) },
                            ) {
                                AsyncImage(url = details?.channelAvatar, shape = CircleShape, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(8.dp))
                                // A long name shortens itself so the Subscribe button keeps its one line.
                                Text(
                                    channelName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                val subscribed = details?.subscribed
                                if (subscribed != null) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(if (subscribed) Res.string.wakan_subscribed else Res.string.wakan_subscribe),
                                        color = if (subscribed) Color.White.copy(alpha = 0.8f) else Color.Black,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier =
                                            Modifier
                                                .background(
                                                    if (subscribed) Color.White.copy(alpha = 0.2f) else Color.White,
                                                    CircleShape,
                                                ).focusRequester(subscribeFocus)
                                                .focusProperties { left = channelFocus }
                                                .clickable {
                                                    detailsViewModel.setSubscribed(short.id, !subscribed) {
                                                        Toast.makeText(context, actionFailed, Toast.LENGTH_SHORT).show()
                                                    }
                                                }.padding(horizontal = 12.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Text(
                            text = details?.title ?: short.title,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val likeStatus = details?.likeStatus
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier =
                            Modifier
                                .padding(start = 8.dp)
                                .then(if (isCurrent) Modifier.focusRequester(actionsFocus) else Modifier)
                                .focusGroup(),
                    ) {
                        // Like and dislike need a signed-in account; sharing and hiding a channel do not.
                        if (likeStatus != null) {
                            val liked = likeStatus == WakanLikeStatus.LIKE
                            val disliked = likeStatus == WakanLikeStatus.DISLIKE
                            ShortAction(
                                selected = liked,
                                label = details.likeCountText ?: stringResource(Res.string.wakan_like),
                                description = stringResource(Res.string.wakan_like),
                                icon = MetrolistIcons.Outlined.ThumbDown,
                                selectedIcon = MetrolistIcons.Filled.ThumbDown,
                                upsideDown = true,
                            ) {
                                detailsViewModel.setLikeStatus(short.id, if (liked) WakanLikeStatus.INDIFFERENT else WakanLikeStatus.LIKE) {
                                    Toast.makeText(context, actionFailed, Toast.LENGTH_SHORT).show()
                                }
                            }
                            ShortAction(
                                selected = disliked,
                                label = stringResource(Res.string.wakan_dislike),
                                description = stringResource(Res.string.wakan_dislike),
                                icon = MetrolistIcons.Outlined.ThumbDown,
                                selectedIcon = MetrolistIcons.Filled.ThumbDown,
                                upsideDown = false,
                            ) {
                                detailsViewModel.setLikeStatus(
                                    short.id,
                                    if (disliked) WakanLikeStatus.INDIFFERENT else WakanLikeStatus.DISLIKE,
                                ) {
                                    Toast.makeText(context, actionFailed, Toast.LENGTH_SHORT).show()
                                }
                                // Not for me: YouTube learns from the dislike, and the next Short comes at once.
                                if (!disliked) skipToNext()
                            }
                        }
                        ShortAction(
                            selected = false,
                            label = stringResource(Res.string.share),
                            description = stringResource(Res.string.share),
                            icon = MetrolistIcons.Outlined.Share,
                            selectedIcon = MetrolistIcons.Outlined.Share,
                            upsideDown = false,
                        ) { shareWakanVideo(context, short.id, isShort = true) }
                        val channelId = details?.channelId
                        val channelName = details?.channelName
                        if (channelId != null) {
                            val hiddenMessage = stringResource(Res.string.wakan_channel_hidden)
                            ShortAction(
                                selected = false,
                                label = stringResource(Res.string.wakan_hide_channel),
                                description = stringResource(Res.string.wakan_hide_channel),
                                icon = MetrolistIcons.Outlined.Block,
                                selectedIcon = MetrolistIcons.Outlined.Block,
                                upsideDown = false,
                            ) {
                                WakanVideoHistory.hideChannel(channelId, channelName)
                                Toast.makeText(context, hiddenMessage, Toast.LENGTH_SHORT).show()
                                skipToNext()
                            }
                        }
                    }
                }
            }
        }
        // The remote has its own Back: on a TV, OK on a focused arrow would just close the page.
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(4.dp).focusProperties { canFocus = !isTv },
        ) {
            Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back), tint = Color.White)
        }
    }
}

@Composable
private fun ShortAction(
    selected: Boolean,
    label: String,
    description: String,
    icon: ImageVector,
    selectedIcon: ImageVector,
    upsideDown: Boolean,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .size(48.dp)
                .background(Color.White.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // Metrolist ships only a thumb-down glyph; turned upside down it is the thumb up.
            Icon(
                if (selected) selectedIcon else icon,
                contentDescription = description,
                tint = Color.White,
                modifier = if (upsideDown) Modifier.rotate(180f) else Modifier,
            )
        }
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

private const val TV_FOCUS_TRIES = 12
private const val TV_FOCUS_TRY_MS = 100L
