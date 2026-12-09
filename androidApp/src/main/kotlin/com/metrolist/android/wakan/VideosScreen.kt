/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.metrolist.android.ui.component.tabContentTopPadding
import com.metrolist.shared.ui.components.ChipShelf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_empty
import com.metrolist.shared.generated.resources.wakan_load_error
import com.metrolist.shared.generated.resources.wakan_search_videos_hint
import com.metrolist.shared.generated.resources.wakan_shorts
import com.metrolist.shared.generated.resources.wakan_sign_in
import com.metrolist.shared.generated.resources.wakan_sign_in_required
import com.metrolist.shared.generated.resources.wakan_tab_home
import com.metrolist.shared.generated.resources.wakan_tab_search
import com.metrolist.shared.generated.resources.wakan_tab_subscriptions
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoPage
import com.metrolist.shared.wakan.WakanVideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import timber.log.Timber

/** Pages through one YouTube feed (home, subscriptions, a search, a channel). */
class WakanFeedLoader(
    private val scope: CoroutineScope,
    /** Search keeps hidden channels findable, so the user can open one and show it again. */
    private val skipHiddenChannels: Boolean = true,
    private val load: suspend (continuation: String?) -> WakanVideoPage,
) {
    var videos by mutableStateOf<List<WakanVideo>>(emptyList())
        private set
    var shorts by mutableStateOf<List<WakanVideo>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var hasError by mutableStateOf(false)
        private set
    var hasLoaded by mutableStateOf(false)
        private set
    private var continuation: String? = null
    private var job: Job? = null

    // Only the latest fetch may clear the loading state: a cancelled one ends while its successor runs.
    private var fetchGeneration = 0

    val canLoadMore: Boolean get() = continuation != null && !isLoading && !hasError

    /** Loads on first display, and again when the last load came back empty (e.g. just before sign-in). */
    fun loadIfNeeded() {
        if (isLoading) return
        if (!hasLoaded || (videos.isEmpty() && shorts.isEmpty())) refresh()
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
                        videos = page.videos
                        shorts = page.shorts
                    } else {
                        val knownVideos = videos.mapTo(HashSet()) { it.id }
                        val knownShorts = shorts.mapTo(HashSet()) { it.id }
                        videos = videos + page.videos.filter { it.id !in knownVideos }
                        shorts = shorts + page.shorts.filter { it.id !in knownShorts }
                    }
                    // A page that adds nothing would loop forever on an endless continuation.
                    continuation = page.continuation.takeIf { page.videos.isNotEmpty() || page.shorts.isNotEmpty() }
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
    var selectedTab by mutableIntStateOf(0)
    var query by mutableStateOf("")
    var search by mutableStateOf<WakanFeedLoader?>(null)
        private set

    fun submitSearch() {
        val submitted = query.trim()
        if (submitted.isEmpty()) return
        search = WakanFeedLoader(viewModelScope, skipHiddenChannels = false) { WakanVideoRepository.search(submitted, it) }.also { it.refresh() }
    }
}

@Composable
fun VideosScreen(
    onOpenVideo: (String) -> Unit,
    onOpenShorts: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onSignIn: () -> Unit,
    onOpenWrapped: () -> Unit,
    viewModel: VideosViewModel = viewModel { VideosViewModel() },
) {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    remember(context) { installWakanDebugSink(context.applicationContext) }
    val signedIn = WakanVideoRepository.isSignedIn
    val tabs =
        listOf(
            stringResource(Res.string.wakan_tab_home),
            stringResource(Res.string.wakan_shorts),
            stringResource(Res.string.wakan_tab_subscriptions),
            stringResource(Res.string.wakan_tab_search),
        )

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

    // Wakan: laid out like the Music tab: the app bar above (title "Videos"), then a row of chips.
    Column(Modifier.fillMaxSize().padding(top = tabContentTopPadding())) {
        ChipShelf(
            options = tabs.indices.toList(),
            selectedOption = viewModel.selectedTab,
            onSelectionChange = { index -> if (index != null) viewModel.selectedTab = index },
            label = { tabs[it] },
            selectionRequired = true,
        )
        when (viewModel.selectedTab) {
            0, 1, 2 -> {
                if (!signedIn) {
                    WakanMessage(
                        text = stringResource(Res.string.wakan_sign_in_required),
                        actionLabel = stringResource(Res.string.wakan_sign_in),
                        onAction = onSignIn,
                    )
                } else if (viewModel.selectedTab == 1) {
                    WakanShortsTab(
                        home = viewModel.home,
                        subscriptions = viewModel.subscriptions,
                        onShortClick = ::openShort,
                    )
                } else {
                    val isHome = viewModel.selectedTab == 0
                    val loader = if (isHome) viewModel.home else viewModel.subscriptions
                    LaunchedEffect(loader) { loader.loadIfNeeded() }
                    // Re-read when the playing item changes, so a video just left shows up at once.
                    val currentId = playerConnection?.currentSong?.collectAsState()?.value?.id
                    var removedVersion by remember { mutableStateOf(0) }
                    val unfinished by produceState(emptyList<Pair<WakanVideo, Float>>(), isHome, currentId, removedVersion) {
                        if (isHome) value = withContext(Dispatchers.IO) { WakanVideoHistory.continueWatching() }
                    }
                    val removeScope = rememberCoroutineScope()
                    var showHiddenChannels by remember { mutableStateOf(false) }
                    // Counted again whenever the list closes, so showing a channel again updates the link.
                    val hiddenChannelCount by produceState(0, isHome, showHiddenChannels) {
                        if (isHome) value = withContext(Dispatchers.IO) { WakanVideoHistory.hiddenChannelList().size }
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
                                    wakanContinueWatchingShelf(unfinished, ::playVideo) { video ->
                                        removeScope.launch {
                                            withContext(Dispatchers.IO) { WakanVideoHistory.forgetProgress(video.id) }
                                            removedVersion++
                                        }
                                    }
                                    item(key = "video-wrapped") { WakanVideoWrappedCard(onClick = onOpenWrapped) }
                                    wakanHiddenChannelsEntry(hiddenChannelCount) { showHiddenChannels = true }
                                }
                            } else {
                                null
                            },
                    )
                }
            }

            else -> {
                val keyboard = LocalSoftwareKeyboardController.current
                OutlinedTextField(
                    value = viewModel.query,
                    onValueChange = { viewModel.query = it },
                    placeholder = { Text(stringResource(Res.string.wakan_search_videos_hint)) },
                    singleLine = true,
                    leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (viewModel.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.query = "" }) {
                                Icon(MetrolistIcons.Outlined.Close, contentDescription = null)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(onSearch = {
                            keyboard?.hide()
                            viewModel.submitSearch()
                        }),
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                )
                viewModel.search?.let { loader ->
                    WakanFeedList(
                        loader = loader,
                        onVideoClick = ::playVideo,
                        onShortClick = { openShort(it, loader.shorts) },
                        onChannelClick = onOpenChannel,
                    )
                }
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
) {
    val listState = rememberLazyListState()
    val bottomInset = LocalMiniPlayerBottomInset.current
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
        wakanShortsShelf(loader.shorts, onShortClick)
        items(loader.videos, key = { it.id }) { video ->
            WakanVideoCard(
                video = video,
                onClick = { onVideoClick(video) },
                onChannelClick = onChannelClick,
            )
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

/** Shorts from the subscriptions feed and from as many home pages as needed, in a 2-column grid. */
@Composable
private fun WakanShortsTab(
    home: WakanFeedLoader,
    subscriptions: WakanFeedLoader,
    onShortClick: (WakanVideo, List<WakanVideo>) -> Unit,
) {
    val shorts = remember(home.shorts, subscriptions.shorts) { (subscriptions.shorts + home.shorts).distinctBy { it.id } }
    val bottomInset = LocalMiniPlayerBottomInset.current
    val gridState = rememberLazyGridState()
    LaunchedEffect(Unit) {
        home.loadIfNeeded()
        subscriptions.loadIfNeeded()
    }
    // The first home page often has no Shorts shelf; keep paging a little until some show up.
    LaunchedEffect(shorts.size, home.isLoading, home.canLoadMore) {
        if (shorts.size < MIN_SHORTS && home.hasLoaded && home.pagesLoaded < MAX_HOME_PAGES_FOR_SHORTS) home.loadMore()
    }
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, home.canLoadMore) { if (nearEnd) home.loadMore() }

    PullToRefreshBox(
        isRefreshing = home.isLoading && home.pagesLoaded <= 1 && home.hasLoaded,
        onRefresh = {
            home.refresh()
            subscriptions.refresh()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomInset + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            gridItems(shorts, key = { it.id }) { short ->
                WakanShortTile(short, onClick = { onShortClick(short, shorts) })
            }
            if (home.isLoading || subscriptions.isLoading) {
                item(span = { GridItemSpan(2) }) { WakanLoading() }
            } else if (shorts.isEmpty() && home.hasLoaded) {
                item(span = { GridItemSpan(2) }) {
                    if (home.hasError) {
                        WakanRetry(stringResource(Res.string.wakan_load_error), onRetry = home::retry)
                    } else {
                        WakanMessage(stringResource(Res.string.wakan_empty))
                    }
                }
            }
        }
    }
}

private const val MIN_SHORTS = 24
private const val MAX_HOME_PAGES_FOR_SHORTS = 6
