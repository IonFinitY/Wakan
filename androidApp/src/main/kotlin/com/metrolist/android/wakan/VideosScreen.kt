/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.ui.component.tabContentTopPadding
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_empty
import com.metrolist.shared.generated.resources.wakan_liked_videos
import com.metrolist.shared.generated.resources.wakan_load_error
import com.metrolist.shared.generated.resources.wakan_sign_in
import com.metrolist.shared.generated.resources.wakan_sign_in_required
import com.metrolist.shared.generated.resources.wakan_subscriptions_title
import com.metrolist.shared.generated.resources.wakan_video_library_sign_in
import com.metrolist.shared.generated.resources.wakan_watch_later
import com.metrolist.shared.generated.resources.wakan_your_playlists
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.WakanPlaylist
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoPage
import com.metrolist.shared.wakan.WakanVideoRepository
import com.metrolist.shared.youtube.playback.PlaybackNetworkStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import timber.log.Timber
import androidx.compose.foundation.lazy.grid.items as gridItems

/** Pages through one YouTube feed (home, subscriptions, a search, a channel). */
class WakanFeedLoader(
    private val scope: CoroutineScope,
    /** Search keeps hidden channels findable, so the user can open one and show it again. */
    private val skipHiddenChannels: Boolean = true,
    private val load: suspend (continuation: String?) -> WakanVideoPage,
) {
    private var loadedVideos by mutableStateOf<List<WakanVideo>>(emptyList())
    private var loadedShorts by mutableStateOf<List<WakanVideo>>(emptyList())

    /** The playlists of a library page; other feeds have none. */
    var playlists by mutableStateOf<List<WakanPlaylist>>(emptyList())
        private set

    // Filtered again when a channel is hidden after its videos were loaded (from a video, a channel
    // or a Short): back on the feed, they are gone without a refresh.
    val videos: List<WakanVideo> by derivedStateOf { visible(loadedVideos) }
    val shorts: List<WakanVideo> by derivedStateOf { visible(loadedShorts) }

    private fun visible(list: List<WakanVideo>): List<WakanVideo> {
        if (!skipHiddenChannels || WakanVideoHistory.hiddenChannelsChanges == 0) return list
        return list.filterNot { WakanVideoHistory.isChannelHidden(it.channelId) }
    }

    var isLoading by mutableStateOf(false)
        private set
    var hasError by mutableStateOf(false)
        private set
    var hasLoaded by mutableStateOf(false)
        private set
    var continuation: String? = null
        private set
    private var job: Job? = null

    // Only the latest fetch may clear the loading state: a cancelled one ends while its successor runs.
    private var fetchGeneration = 0

    val canLoadMore: Boolean get() = continuation != null && !isLoading && !hasError

    /** Loads on first display, and again when the last load came back empty (e.g. just before sign-in). */
    fun loadIfNeeded() {
        if (isLoading) return
        if (!hasLoaded || (videos.isEmpty() && shorts.isEmpty() && playlists.isEmpty())) refresh()
    }

    var pagesLoaded by mutableIntStateOf(0)
        private set

    fun refresh() {
        job?.cancel()
        continuation = null
        fetch(reset = true)
    }

    fun loadMore() {
        if (canLoadMore) fetch(reset = false)
    }

    fun retry() {
        if (!hasLoaded || continuation == null) {
            refresh()
        } else {
            hasError = false
            fetch(reset = false)
        }
    }

    private fun fetch(reset: Boolean) {
        val token = if (reset) null else continuation
        val generation = ++fetchGeneration
        isLoading = true
        hasError = false
        job =
            scope.launch {
                try {
                    val loaded = load(token)
                    val page =
                        if (!skipHiddenChannels) {
                            loaded
                        } else {
                            withContext(Dispatchers.IO) {
                                loaded.copy(
                                    videos = loaded.videos.filterNot { WakanVideoHistory.isChannelHidden(it.channelId) },
                                    shorts = loaded.shorts.filterNot { WakanVideoHistory.isChannelHidden(it.channelId) },
                                )
                            }
                        }
                    if (reset) {
                        loadedVideos = page.videos
                        loadedShorts = page.shorts
                        playlists = page.playlists
                    } else {
                        val knownVideos = loadedVideos.mapTo(HashSet()) { it.id }
                        val knownShorts = loadedShorts.mapTo(HashSet()) { it.id }
                        loadedVideos = loadedVideos + page.videos.filter { it.id !in knownVideos }
                        loadedShorts = loadedShorts + page.shorts.filter { it.id !in knownShorts }
                        val knownPlaylists = playlists.mapTo(HashSet()) { it.id }
                        playlists = playlists + page.playlists.filter { it.id !in knownPlaylists }
                    }
                    // A page that adds nothing would loop forever on an endless continuation.
                    continuation =
                        page.continuation.takeIf { page.videos.isNotEmpty() || page.shorts.isNotEmpty() || page.playlists.isNotEmpty() }
                    pagesLoaded = if (reset) 1 else pagesLoaded + 1
                    hasLoaded = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("WakanVideos").w(e, "Feed load failed")
                    if (generation == fetchGeneration) hasError = true
                } finally {
                    if (generation == fetchGeneration) isLoading = false
                }
            }
    }
}

class VideosViewModel : ViewModel() {
    val home = WakanFeedLoader(viewModelScope) { WakanVideoRepository.home(it) }
    val subscriptions = WakanFeedLoader(viewModelScope) { WakanVideoRepository.subscriptions(it) }
    val playlists = WakanFeedLoader(viewModelScope) { WakanVideoRepository.playlists(it) }
    val shorts = WakanFeedLoader(viewModelScope) { WakanVideoRepository.shorts(continuation = it) }

    init {
        // Back online after a failed load: what showed "Retry" loads again by itself.
        viewModelScope.launch {
            PlaybackNetworkStateStore.state
                .map { it.connected }
                .distinctUntilChanged()
                .drop(1)
                .filter { it }
                .collect { listOf(home, subscriptions, playlists, shorts).filter { it.hasError }.forEach(WakanFeedLoader::retry) }
        }
    }
}

@Composable
fun VideosScreen(
    onOpenVideo: (String) -> Unit,
    onOpenShorts: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onSignIn: () -> Unit,
    onOpenWrapped: () -> Unit,
    onOpenPlaylist: (id: String, title: String) -> Unit,
    viewModel: VideosViewModel = viewModel { VideosViewModel() },
) {
    val playerConnection = LocalPlayerConnection.current
    val signedIn = WakanVideoRepository.isSignedIn

    fun playVideo(video: WakanVideo) {
        playerConnection?.playVideos(listOf(video))
        onOpenVideo(video.id)
    }

    fun openShort(
        short: WakanVideo,
        all: List<WakanVideo>,
    ) {
        WakanShortsSession.shorts = all
        onOpenShorts(short.id)
    }

    // Wakan: laid out like the Music tab: the app bar above, with the title "Videos" and its tabs.
    Column(Modifier.fillMaxSize().padding(top = tabContentTopPadding())) {
        when (WakanParts.videoTab) {
            0, 1, 2, 3 -> {
                if (!signedIn) {
                    // What was started on the phone or on TV goes on without a YouTube account.
                    val resume = if (WakanParts.videoTab == 0) rememberWakanResume(WakanResumePart.VIDEOS) else null
                    LazyColumn(Modifier.fillMaxSize()) {
                        resume?.let { wakanResumeShelf(it) }
                        item(key = "sign-in") {
                            WakanMessage(
                                text =
                                    stringResource(
                                        if (WakanParts.videoTab ==
                                            3
                                        ) {
                                            Res.string.wakan_video_library_sign_in
                                        } else {
                                            Res.string.wakan_sign_in_required
                                        },
                                    ),
                                actionLabel = stringResource(Res.string.wakan_sign_in),
                                onAction = onSignIn,
                            )
                        }
                    }
                } else if (WakanParts.videoTab == 3) {
                    WakanVideoLibraryTab(loader = viewModel.playlists, onOpenPlaylist = onOpenPlaylist)
                } else if (WakanParts.videoTab == 1) {
                    WakanShortsTab(
                        feed = viewModel.shorts,
                        subscriptions = viewModel.subscriptions,
                        onShortClick = ::openShort,
                    )
                } else {
                    val isHome = WakanParts.videoTab == 0
                    val loader = if (isHome) viewModel.home else viewModel.subscriptions
                    LaunchedEffect(loader) { loader.loadIfNeeded() }
                    val resume = if (isHome) rememberWakanResume(WakanResumePart.VIDEOS) else null
                    var showHiddenChannels by remember { mutableStateOf(false) }
                    // Counted again whenever a channel is hidden or shown again, so the link follows.
                    val hiddenChannelCount by produceState(0, isHome, WakanVideoHistory.hiddenChannelsChanges) {
                        if (isHome) value = WakanVideoHistory.hiddenChannelCount()
                    }
                    if (showHiddenChannels) WakanHiddenChannelsDialog(onDismiss = { showHiddenChannels = false })
                    WakanFeedList(
                        loader = loader,
                        onVideoClick = ::playVideo,
                        onShortClick = { openShort(it, loader.shorts) },
                        onChannelClick = onOpenChannel,
                        header =
                            if (isHome) {
                                {
                                    resume?.let { wakanResumeShelf(it) }
                                    item(key = "video-wrapped") { WakanVideoWrappedCard(onClick = onOpenWrapped) }
                                    wakanHiddenChannelsEntry(hiddenChannelCount) { showHiddenChannels = true }
                                }
                            } else {
                                {
                                    // Named at the top: the tab's own button only has room for its icon.
                                    item(key = "subscriptions-title") {
                                        Text(
                                            stringResource(Res.string.wakan_subscriptions_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            },
                        // Their Shorts are in the Shorts tab: here, only their videos, newest first.
                        showShorts = isHome,
                    )
                }
            }

            else -> {
                Unit
            }
        }
    }
}

@Composable
fun WakanFeedList(
    loader: WakanFeedLoader,
    onVideoClick: (WakanVideo) -> Unit,
    onShortClick: (WakanVideo) -> Unit,
    onChannelClick: (String) -> Unit,
    header: (LazyListScope.() -> Unit)? = null,
    badge: String? = null,
    showShorts: Boolean = true,
) {
    val listState = rememberLazyListState()
    val bottomInset = LocalMiniPlayerBottomInset.current
    val shelfShorts = rememberUnseenFirst(loader.shorts)
    val columns = if (LocalIsTv.current) (LocalConfiguration.current.screenWidthDp / TV_CARD_MIN_WIDTH_DP).coerceAtLeast(2) else 1
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, loader.canLoadMore) {
        if (nearEnd) loader.loadMore()
    }
    PullToRefreshBox(
        isRefreshing = loader.isLoading && loader.hasLoaded && loader.pagesLoaded <= 1,
        onRefresh = loader::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            header?.invoke(this)
            if (showShorts) wakanShortsShelf(shelfShorts, onShortClick)
            if (columns > 1) {
                // On a TV, a whole-width card filled the screen: one video per press. Side by side, a few at a glance.
                items(loader.videos.chunked(columns), key = { it.first().id }) { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { video ->
                            WakanVideoCard(
                                video = video,
                                onClick = { onVideoClick(video) },
                                onChannelClick = onChannelClick,
                                badge = badge,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            } else {
                items(loader.videos, key = { it.id }) { video ->
                    WakanVideoCard(
                        video = video,
                        onClick = { onVideoClick(video) },
                        onChannelClick = onChannelClick,
                        badge = badge,
                    )
                }
            }
            when {
                loader.isLoading -> {
                    item { WakanLoading() }
                }

                loader.hasError -> {
                    item {
                        WakanRetry(stringResource(Res.string.wakan_load_error), onRetry = loader::retry)
                    }
                }

                loader.hasLoaded && loader.videos.isEmpty() && loader.shorts.isEmpty() -> {
                    item { WakanMessage(stringResource(Res.string.wakan_empty)) }
                }
            }
        }
    }
}

/**
 * The account's own lists: Watch later and the liked videos, which every account has, then its
 * playlists, saved ones included.
 */
@Composable
private fun WakanVideoLibraryTab(
    loader: WakanFeedLoader,
    onOpenPlaylist: (id: String, title: String) -> Unit,
) {
    LaunchedEffect(loader) { loader.loadIfNeeded() }
    val bottomInset = LocalMiniPlayerBottomInset.current
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, loader.canLoadMore) { if (nearEnd) loader.loadMore() }
    val watchLater = stringResource(Res.string.wakan_watch_later)
    val liked = stringResource(Res.string.wakan_liked_videos)
    // YouTube lists these two among the playlists too: they are already pinned above.
    val playlists =
        loader.playlists.filter { it.id != WakanVideoRepository.WATCH_LATER_ID && it.id != WakanVideoRepository.LIKED_VIDEOS_ID }
    PullToRefreshBox(
        isRefreshing = loader.isLoading && loader.hasLoaded && loader.pagesLoaded <= 1,
        onRefresh = loader::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomInset + 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "watch-later") {
                WakanLibraryRow(
                    title = watchLater,
                    icon = MetrolistIcons.Outlined.Watch,
                    onClick = { onOpenPlaylist(WakanVideoRepository.WATCH_LATER_ID, watchLater) },
                )
            }
            item(key = "liked") {
                WakanLibraryRow(
                    title = liked,
                    icon = MetrolistIcons.Filled.Favorite,
                    onClick = { onOpenPlaylist(WakanVideoRepository.LIKED_VIDEOS_ID, liked) },
                )
            }
            if (playlists.isNotEmpty()) {
                item(key = "playlists-title") {
                    Text(
                        stringResource(Res.string.wakan_your_playlists),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
            }
            items(playlists, key = { "playlist-" + it.id }) { playlist ->
                WakanLibraryRow(
                    title = playlist.title,
                    thumbnail = playlist.thumbnail,
                    subtitle = listOfNotNull(playlist.countText, playlist.metadata).joinToString(" • ").ifBlank { null },
                    onClick = { onOpenPlaylist(playlist.id, playlist.title) },
                )
            }
            if (loader.isLoading) {
                item(key = "loading") { WakanLoading() }
            } else if (loader.hasError) {
                item(key = "error") { WakanRetry(stringResource(Res.string.wakan_load_error), onRetry = loader::retry) }
            }
        }
    }
}

@Composable
private fun WakanLibraryRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    thumbnail: String? = null,
    subtitle: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(width = 112.dp, height = 63.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (thumbnail != null) {
                AsyncImage(url = thumbnail, modifier = Modifier.fillMaxSize())
            } else if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Shorts not watched yet come first: the feeds keep offering the same ones for days. */
@Composable
private fun rememberUnseenFirst(shorts: List<WakanVideo>): List<WakanVideo> {
    val seen by produceState<Set<String>?>(null, shorts) { value = withContext(Dispatchers.IO) { WakanVideoHistory.seenShortIds() } }
    if (!LocalIsTv.current) return remember(shorts, seen) { shorts.sortedBy { it.id in seen.orEmpty() } }
    // On a TV the shelf keeps the order it was shown in: back from a short, the one just watched is still under
    // the remote instead of jumping to the end, which left the remote nowhere. Shorts loaded later come after.
    var kept by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val known = seen
    val order =
        remember(shorts, known, kept) {
            val present = shorts.mapTo(HashSet()) { it.id }
            val stay = kept.filter { it in present }
            val staying = stay.toHashSet()
            val added = shorts.filter { it.id !in staying }.let { new -> if (known == null) new else new.sortedBy { it.id in known } }
            ArrayList(stay + added.map { it.id })
        }
    SideEffect { if (known != null && order != kept) kept = order }
    return remember(shorts, order) {
        val rank = order.withIndex().associate { (index, id) -> id to index }
        shorts.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }
}

/** YouTube's Shorts feed and the Shorts of the subscriptions, in a 2-column grid. */
@Composable
private fun WakanShortsTab(
    feed: WakanFeedLoader,
    subscriptions: WakanFeedLoader,
    onShortClick: (WakanVideo, List<WakanVideo>) -> Unit,
) {
    val shorts =
        rememberUnseenFirst(remember(feed.shorts, subscriptions.shorts) { mixShorts(feed.shorts, subscriptions.shorts) })
    val bottomInset = LocalMiniPlayerBottomInset.current
    val gridState = rememberLazyGridState()
    LaunchedEffect(Unit) {
        feed.loadIfNeeded()
        subscriptions.loadIfNeeded()
    }
    // A page only has a handful: fill the screen first.
    LaunchedEffect(feed.shorts.size, feed.canLoadMore) { if (feed.shorts.size < MIN_SHORTS) feed.loadMore() }
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, feed.canLoadMore) { if (nearEnd) feed.loadMore() }

    PullToRefreshBox(
        isRefreshing = feed.isLoading && feed.pagesLoaded <= 1 && feed.hasLoaded,
        onRefresh = {
            feed.refresh()
            subscriptions.refresh()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyVerticalGrid(
            // Two columns of upright tiles fill a phone; on a TV they would be taller than the screen.
            columns = if (LocalIsTv.current) GridCells.Adaptive(TV_SHORT_TILE_WIDTH) else GridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomInset + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            gridItems(shorts, key = { it.id }) { short ->
                WakanShortTile(short, onClick = { onShortClick(short, shorts) })
            }
            if (feed.isLoading || subscriptions.isLoading) {
                item(span = { GridItemSpan(maxLineSpan) }) { WakanLoading() }
            } else if (shorts.isEmpty() && (feed.hasLoaded || feed.hasError)) {
                // A first load that failed has loaded nothing: it is offered again, also to a remote.
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (feed.hasError) {
                        WakanRetry(stringResource(Res.string.wakan_load_error)) {
                            if (feed.hasError) feed.retry()
                            if (subscriptions.hasError) subscriptions.retry()
                        }
                    } else {
                        WakanMessage(stringResource(Res.string.wakan_empty))
                    }
                }
            }
        }
    }
}

/** One Short of the subscriptions after every [FEED_PER_SUBSCRIPTION] of the feed: they barely change from one day to the next. */
private fun mixShorts(
    feed: List<WakanVideo>,
    subscriptions: List<WakanVideo>,
): List<WakanVideo> {
    val own = subscriptions.iterator()
    val mixed =
        feed.chunked(FEED_PER_SUBSCRIPTION).flatMap { part ->
            if (part.size == FEED_PER_SUBSCRIPTION && own.hasNext()) part + own.next() else part
        }
    // Without the feed (offline page kept, YouTube refusing it), the subscriptions alone.
    return (if (feed.isEmpty()) subscriptions else mixed).distinctBy { it.id }
}

private const val FEED_PER_SUBSCRIPTION = 3
private const val MIN_SHORTS = 24
private const val TV_CARD_MIN_WIDTH_DP = 280
private val TV_SHORT_TILE_WIDTH = 150.dp
