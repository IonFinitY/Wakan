/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import timber.log.Timber

/** Pages through one YouTube feed (home, subscriptions, a search, a channel). */
class WakanFeedLoader(
    private val scope: CoroutineScope,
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

    val canLoadMore: Boolean get() = continuation != null && !isLoading && !hasError

    fun loadIfNeeded() {
        if (!hasLoaded && !isLoading) refresh()
    }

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
        isLoading = true
        hasError = false
        job =
            scope.launch {
                try {
                    val page = load(token)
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
                    hasLoaded = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("WakanVideos").w(e, "Feed load failed")
                    hasError = true
                } finally {
                    isLoading = false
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
        search = WakanFeedLoader(viewModelScope) { WakanVideoRepository.search(submitted, it) }.also { it.refresh() }
    }
}

@Composable
fun VideosScreen(
    onOpenVideo: (String) -> Unit,
    onOpenShorts: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onSignIn: () -> Unit,
    viewModel: VideosViewModel = viewModel { VideosViewModel() },
) {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    remember(context) { installWakanDebugSink(context.applicationContext) }
    val signedIn = WakanVideoRepository.isSignedIn
    val tabs =
        listOf(
            stringResource(Res.string.wakan_tab_home),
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

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        PrimaryTabRow(selectedTabIndex = viewModel.selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = viewModel.selectedTab == index,
                    onClick = { viewModel.selectedTab = index },
                    text = { Text(title) },
                )
            }
        }
        when (viewModel.selectedTab) {
            0, 1 -> {
                if (!signedIn) {
                    WakanMessage(
                        text = stringResource(Res.string.wakan_sign_in_required),
                        actionLabel = stringResource(Res.string.wakan_sign_in),
                        onAction = onSignIn,
                    )
                } else {
                    val loader = if (viewModel.selectedTab == 0) viewModel.home else viewModel.subscriptions
                    LaunchedEffect(loader) { loader.loadIfNeeded() }
                    WakanFeedList(
                        loader = loader,
                        onVideoClick = ::playVideo,
                        onShortClick = { openShort(it, loader.shorts) },
                        onChannelClick = onOpenChannel,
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
