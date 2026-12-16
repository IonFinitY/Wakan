/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.viewmodels.SearchViewModel as MusicSearchViewModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_movies
import com.metrolist.shared.generated.resources.wakan_iptv_search_actor
import com.metrolist.shared.generated.resources.wakan_iptv_series
import com.metrolist.shared.generated.resources.wakan_load_error
import com.metrolist.shared.generated.resources.wakan_search_all
import com.metrolist.shared.generated.resources.wakan_search_filter_all_music
import com.metrolist.shared.generated.resources.wakan_search_filter_music_videos
import com.metrolist.shared.generated.resources.wakan_search_hint
import com.metrolist.shared.generated.resources.wakan_search_hint_all
import com.metrolist.shared.generated.resources.wakan_search_hint_all_no_tv
import com.metrolist.shared.generated.resources.wakan_search_hint_tv
import com.metrolist.shared.generated.resources.wakan_search_start_tv
import com.metrolist.shared.generated.resources.wakan_search_start_videos
import com.metrolist.shared.generated.resources.wakan_search_hint_videos
import com.metrolist.shared.generated.resources.wakan_search_music
import com.metrolist.shared.generated.resources.wakan_search_music_error
import com.metrolist.shared.generated.resources.wakan_search_nothing
import com.metrolist.shared.generated.resources.wakan_search_see_all
import com.metrolist.shared.generated.resources.wakan_search_tv
import com.metrolist.shared.generated.resources.wakan_search_tv_channels
import com.metrolist.shared.generated.resources.wakan_search_tv_error
import com.metrolist.shared.generated.resources.wakan_iptv_update
import com.metrolist.shared.generated.resources.wakan_search_tv_missing
import com.metrolist.shared.generated.resources.wakan_search_tv_updating
import com.metrolist.shared.generated.resources.wakan_search_videos
import com.metrolist.shared.generated.resources.wakan_type_music
import com.metrolist.shared.generated.resources.wakan_type_music_album
import com.metrolist.shared.generated.resources.wakan_type_music_artist
import com.metrolist.shared.generated.resources.wakan_type_music_episode
import com.metrolist.shared.generated.resources.wakan_type_music_playlist
import com.metrolist.shared.generated.resources.wakan_type_music_podcast
import com.metrolist.shared.generated.resources.wakan_type_music_song
import com.metrolist.shared.generated.resources.wakan_type_music_video
import com.metrolist.shared.generated.resources.wakan_type_tv_channel
import com.metrolist.shared.generated.resources.wakan_type_tv_film
import com.metrolist.shared.generated.resources.wakan_type_tv_series
import com.metrolist.shared.generated.resources.wakan_type_video
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.EpisodeItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.PodcastItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.SongThumbnailPlayingIndicator
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.screens.SearchScreenText
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.viewmodels.SearchViewModel
import com.metrolist.shared.viewmodels.SearchViewModel.SearchUiState
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoRepository
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvChannel
import com.metrolist.shared.wakan.iptv.IptvNames
import com.metrolist.shared.wakan.iptv.IptvSearch
import com.metrolist.shared.wakan.iptv.IptvSearchResults
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.androidx.compose.koinViewModel

/**
 * The search field says what it looks through (everything, unless a chip narrowed it); and under music,
 * Metrolist's own "All" and "Videos" say they are music.
 */
@Composable
fun wakanSearchText(text: SearchScreenText): SearchScreenText =
    text.copy(
        searchPlaceholder =
            stringResource(
                when (WakanSearch.filter) {
                    WakanSearchType.ALL ->
                        if (IptvAccounts.current() != null) Res.string.wakan_search_hint_all else Res.string.wakan_search_hint_all_no_tv
                    WakanSearchType.VIDEOS -> Res.string.wakan_search_hint_videos
                    WakanSearchType.TV -> Res.string.wakan_search_hint_tv
                    WakanSearchType.MUSIC -> Res.string.wakan_search_hint
                },
            ),
        contentText =
            text.contentText.copy(
                startTypingToSearch =
                    when (WakanSearch.filter) {
                        WakanSearchType.VIDEOS -> stringResource(Res.string.wakan_search_start_videos)
                        WakanSearchType.TV -> stringResource(Res.string.wakan_search_start_tv)
                        else -> text.contentText.startTypingToSearch
                    },
                filterAll = stringResource(Res.string.wakan_search_filter_all_music),
                filterVideos = stringResource(Res.string.wakan_search_filter_music_videos),
            ),
    )

/** What a search looks through: everything, or the one kind a chip narrowed it to. */
enum class WakanSearchType(
    val label: StringResource,
) {
    ALL(Res.string.wakan_search_all),
    MUSIC(Res.string.wakan_search_music),
    VIDEOS(Res.string.wakan_search_videos),
    TV(Res.string.wakan_search_tv),
}

object WakanSearch {
    /** The part whose button opened the search: its colour and its bottom button stay lit. */
    var part by mutableStateOf(WakanSearchType.MUSIC)
        private set

    /**
     * What the search looks through: one mode at a time, music, videos or TV (16/12: "backrooms" searched from
     * the TV gave YouTube videos when it looked through everything). It starts as the part that opened it.
     */
    var filter by mutableStateOf(WakanSearchType.MUSIC)

    /** The part that opened the search: Back on the search's first page returns there, not to the start tab. */
    private var origin: Screen? = null

    /** Opens the search from [type], the part the user is in: it looks through that part's mode. */
    fun open(
        navigator: Navigator,
        type: WakanSearchType,
    ) {
        part = type
        filter = if (type == WakanSearchType.ALL) WakanSearchType.MUSIC else type
        origin = navigator.state.topLevelRoute.takeIf { it != Screen.Search }
        navigator.navigateToRoot(Screen.Search)
    }

    /** A search asked from outside the app (the assistant, a "play" that found nothing): music's. */
    fun askedFromOutside(type: WakanSearchType) {
        part = if (type == WakanSearchType.ALL) WakanSearchType.MUSIC else type
        filter = part
    }

    /** Back on the search's own page, when a part opened it: returns there. False leaves Back as it is. */
    fun backToOrigin(navigator: Navigator): Boolean {
        val tab = origin ?: return false
        if (navigator.state.currentRoute != Screen.Search) return false
        origin = null
        navigator.navigate(tab)
        return true
    }

    /**
     * Back on the results leaves the search at once (not first its empty page, then the part): to the part
     * that opened it, or the part it was lit as.
     */
    fun leave(navigator: Navigator) {
        if (!backToOrigin(navigator)) navigator.navigate(WakanParts.screenOf(part))
    }

    /** Remembered as one of the TV part's searches when the TV part opened the search. */
    fun submitted(query: String) {
        if (filter != WakanSearchType.TV || Settings.shared.pauseSearchHistory) return
        tvSearches = (listOf(query) + tvSearches.filterNot { it.equals(query, ignoreCase = true) }).take(TV_SEARCHES_KEPT)
    }

    /** Opened from the TV part, its recent searches are the TV's own: no music played from the search. */
    fun recentFor(state: SearchUiState): SearchUiState {
        if (filter != WakanSearchType.TV) return state
        return state.copy(searchHistory = tvSearches, recentSearchItems = emptyList())
    }

    /**
     * Taken off the recent searches (all of them when [query] is null). From the TV part, only off the TV's
     * own, the music's staying as they are: true then.
     */
    fun forgot(query: String?): Boolean {
        if (filter != WakanSearchType.TV) return false
        tvSearches = if (query == null) emptyList() else tvSearches.filterNot { it.equals(query, ignoreCase = true) }
        return true
    }

    // Kept on the device, one per line, and shown as soon as it changes.
    private val tvSearchesShown by lazy { mutableStateOf(Settings.shared.wakanTvSearches.lines().filter { it.isNotBlank() }) }
    private var tvSearches: List<String>
        get() = tvSearchesShown.value
        set(value) {
            tvSearchesShown.value = value
            Settings.shared.wakanTvSearches = value.joinToString("\n")
        }

    private const val TV_SEARCHES_KEPT = 20

    /** Forgets the part, and the chip, once the user leaves the search another way. */
    @Composable
    fun OriginEffect(navigator: Navigator) {
        val tab = navigator.state.topLevelRoute
        LaunchedEffect(tab) {
            if (tab != Screen.Search) {
                origin = null
                filter = WakanSearchType.MUSIC
            }
        }
    }
}

/** The videos and TV found for the query the user submitted; music stays with Metrolist's search. */
class WakanSearchViewModel : ViewModel() {
    var query by mutableStateOf<String?>(null)
        private set
    var videos by mutableStateOf<WakanFeedLoader?>(null)
        private set

    /** Null while it is looked up; empty without a subscription. */
    var tv by mutableStateOf<IptvSearchResults?>(null)
        private set

    /** The TV lists could not be read: offered again rather than shown as "nothing found". */
    var tvFailed by mutableStateOf(false)
        private set
    private var tvJob: Job? = null

    // The TV lists it was looked through: a search is run again once an update brings new ones.
    private var tvListsVersion = -1

    /** [withVideos] only once videos are shown: a search through the TV lists alone sends nothing to YouTube. */
    fun search(
        submitted: String,
        withVideos: Boolean,
    ) {
        if (submitted != query) {
            query = submitted
            videos = null
            searchTv(submitted)
        } else if (tvFailed || (tv?.isEmpty == true && tvListsVersion != IptvUpdater.version.value)) {
            // The same words again (submitted once more, another chip, the TV lists updated): only what failed
            // or found nothing in older lists is looked up again.
            searchTv(submitted)
        }
        if (!withVideos) return
        val loaded = videos
        if (loaded == null) {
            // As Metrolist's music search, which leaves the account's history alone when the user paused it.
            val record = !Settings.shared.pauseSearchHistory
            videos =
                WakanFeedLoader(viewModelScope, skipHiddenChannels = false) {
                    WakanVideoRepository.search(submitted, it, recordSearchHistory = record)
                }.also { it.refresh() }
        } else if (loaded.hasError) {
            loaded.retry()
        }
    }

    fun retryTv() {
        query?.let(::searchTv)
    }

    private fun searchTv(submitted: String) {
        tvJob?.cancel()
        tvFailed = false
        val account = IptvAccounts.current()
        if (account == null) {
            tv = IptvSearchResults()
            return
        }
        tv = null
        tvListsVersion = IptvUpdater.version.value
        tvJob =
            viewModelScope.launch {
                try {
                    val found = IptvSearch.find(account, submitted)
                    tv = found
                    tvFailed = found.failed && found.isEmpty
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    tv = IptvSearchResults()
                    tvFailed = true
                }
            }
    }
}

/**
 * Around Metrolist's search: one search through everything, each line saying what it is (music, video,
 * TV), and chips to narrow it to one kind. Music alone shows Metrolist's own results (with its own filters).
 */
@Composable
fun WakanSearchFrame(
    uiState: SearchViewModel.SearchUiState,
    onMusicClick: (YTItem) -> Unit,
    onMusicVideoClick: (YTItem) -> Unit,
    onMusicLongClick: (YTItem) -> Unit,
    navigator: Navigator,
    musicContent: @Composable () -> Unit,
) {
    val viewModel = viewModel { WakanSearchViewModel() }
    // Metrolist's own search, the one this frame is around.
    val musicSearch: MusicSearchViewModel = koinViewModel()
    val hasTv = IptvAccounts.current() != null
    // A TV chip left on from before the TV account was removed.
    val shown = WakanSearch.filter.takeIf { it != WakanSearchType.ALL && (hasTv || it != WakanSearchType.TV) } ?: WakanSearchType.MUSIC
    val submitted = uiState.isQuerySubmitted && uiState.query.isNotBlank()
    val tvListsVersion by IptvUpdater.version.collectAsState()
    val tvOnly = shown == WakanSearchType.TV
    SideEffect {
        musicSearch.shared.holdOnlineSearch = shown == WakanSearchType.VIDEOS || tvOnly
        musicSearch.shared.holdSuggestions = tvOnly
    }
    LaunchedEffect(submitted, uiState.query, shown, tvListsVersion) {
        if (!submitted) return@LaunchedEffect
        if (shown == WakanSearchType.MUSIC || shown == WakanSearchType.ALL) musicSearch.shared.searchHeldBack()
        if (shown != WakanSearchType.MUSIC) viewModel.search(uiState.query.trim(), withVideos = !tvOnly)
    }
    Column(Modifier.fillMaxSize()) {
        // The mode is chosen before typing too: its chip says where the words will be looked for.
        SearchFilterChips(shown, hasTv) { WakanSearch.filter = it }
        Box(Modifier.fillMaxSize()) {
            if (!submitted || shown == WakanSearchType.MUSIC || viewModel.query != uiState.query.trim()) {
                musicContent()
            } else {
                WakanSearchResults(
                    type = shown,
                    uiState = uiState,
                    viewModel = viewModel,
                    onMusicClick = onMusicClick,
                    onMusicVideoClick = onMusicVideoClick,
                    onMusicLongClick = onMusicLongClick,
                    onSeeAll = { WakanSearch.filter = it },
                    navigator = navigator,
                )
            }
        }
    }
}

/** Everything, or one kind: TV only with a TV account. */
@Composable
private fun SearchFilterChips(
    selected: WakanSearchType,
    hasTv: Boolean,
    onSelect: (WakanSearchType) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
    ) {
        // With a remote the search starts on the mode it is in: OK there changes nothing by mistake, Up is the field.
        val selectedFocus = remember { FocusRequester() }
        RequestTvFocus(selectedFocus)
        WakanSearchType.entries.filter { it != WakanSearchType.ALL && (hasTv || it != WakanSearchType.TV) }.forEach { type ->
            FilterChip(
                selected = type == selected,
                onClick = { onSelect(type) },
                label = { Text(stringResource(type.label)) },
                modifier =
                    Modifier
                        .then(if (type == selected) Modifier.focusRequester(selectedFocus) else Modifier)
                        .tvFocusHighlight(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
private fun WakanSearchResults(
    type: WakanSearchType,
    uiState: SearchViewModel.SearchUiState,
    viewModel: WakanSearchViewModel,
    onMusicClick: (YTItem) -> Unit,
    onMusicVideoClick: (YTItem) -> Unit,
    onMusicLongClick: (YTItem) -> Unit,
    onSeeAll: (WakanSearchType) -> Unit,
    navigator: Navigator,
) {
    val playerConnection = LocalPlayerConnection.current
    val currentSong by playerConnection?.currentSong?.collectAsState() ?: remember { mutableStateOf(null) }
    val isPlaying by playerConnection?.isPlaying?.collectAsState() ?: remember { mutableStateOf(false) }
    // Metrolist's own search, the same one as this screen's: its music is asked again from here.
    val musicSearch: MusicSearchViewModel = koinViewModel()
    val updating by IptvUpdater.step.collectAsState()
    val query = viewModel.query.orEmpty()

    fun openVideo(video: WakanVideo) {
        playerConnection?.playVideos(listOf(video))
        navigator.navigate(Screen.VideoWatch(video.id))
    }

    fun openShort(
        short: WakanVideo,
        all: List<WakanVideo>,
    ) {
        WakanShortsSession.shorts = all
        navigator.navigate(Screen.VideoShorts(short.id))
    }

    val onChannel: (IptvChannel, List<IptvChannel>) -> Unit = { channel, all ->
        WakanTvSession.zapList = all
        navigator.navigate(Screen.TvPlayer(channel.key))
    }
    val onShow: (IptvShow) -> Unit = { navigator.navigate(Screen.TvShow(it.id, it.isSeries)) }
    val onActor: () -> Unit = { navigator.navigate(Screen.TvActor(query)) }

    if (type == WakanSearchType.VIDEOS) {
        val videos = viewModel.videos ?: return
        // On a TV the remote lands on the results once they are in, as with the other kinds.
        val videoFocus = remember(query) { FocusRequester() }
        RequestTvFocus(videoFocus, enabled = videos.videos.isNotEmpty() || videos.shorts.isNotEmpty())
        Box(Modifier.fillMaxSize().focusRequester(videoFocus).focusGroup().focusRestorer()) {
            WakanFeedList(
                loader = videos,
                onVideoClick = ::openVideo,
                onShortClick = { openShort(it, videos.shorts) },
                onChannelClick = { navigator.navigate(Screen.VideoChannel(it)) },
                badge = stringResource(Res.string.wakan_type_video),
            )
        }
        return
    }
    val tv = viewModel.tv
    val bottomInset = LocalMiniPlayerBottomInset.current
    // On a TV the remote lands on the results, as with Metrolist's own, and back on the one it left.
    val focus = remember(query, type) { FocusRequester() }
    // Under "TV" alone, the music search is held back and never ends.
    RequestTvFocus(focus, enabled = (type == WakanSearchType.TV || !uiState.isSearching) && tv != null)
    val tvState = TvSearchState(tv, viewModel.tvFailed, updating != null, viewModel::retryTv)
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRequester(focus).focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
    ) {
        if (type == WakanSearchType.TV) {
            tvResults(tvState, query, limit = Int.MAX_VALUE, onSeeAll = null, onChannel, onShow, onActor)
            return@LazyColumn
        }
        val videos = viewModel.videos ?: return@LazyColumn
        val showTv = IptvAccounts.current() != null
        // The words are a channel's name ("tf1"): the channel comes first, not under the songs and videos.
        val folded = IptvNames.fold(query)
        val channelFirst = showTv && tv != null && tv.channels.any { IptvNames.fold(it.name) == folded }
        if (channelFirst) {
            tvResults(tvState, query, limit = ALL_TV, onSeeAll = { onSeeAll(WakanSearchType.TV) }, onChannel, onShow, onActor)
        }
        // Everything: a few of each, and "See all" opens that kind. Without what the user blocked, as under "Music".
        val music =
            uiState.searchSummary
                ?.summaries
                .orEmpty()
                .flatMap { it.items }
                .distinctBy { it.id }
                .take(ALL_MUSIC)
        section(Res.string.wakan_search_music, loading = uiState.isSearching, empty = music.isEmpty()) { onSeeAll(WakanSearchType.MUSIC) }
        items(music, key = { "music-${it.id}" }) { item ->
            MusicResultRow(
                item = item,
                isActive = item is SongItem && item.id == currentSong?.id,
                isPlaying = isPlaying,
                // A music video opens as a video, as under "Music".
                onClick = { if (item is SongItem && item.isVideoSong) onMusicVideoClick(item) else onMusicClick(item) },
                onLongClick = { onMusicLongClick(item) },
            )
        }
        val musicFailed = uiState.searchFailed && !uiState.isSearching && music.isEmpty()
        if (musicFailed) {
            item(key = "music-error") { WakanRetry(stringResource(Res.string.wakan_search_music_error)) { musicSearch.shared.search() } }
        }
        section(Res.string.wakan_search_videos, loading = videos.isLoading && videos.videos.isEmpty(), empty = videos.videos.isEmpty()) {
            onSeeAll(WakanSearchType.VIDEOS)
        }
        items(videos.videos.take(ALL_VIDEOS), key = { "video-${it.id}" }) { video ->
            VideoResultRow(video) { openVideo(video) }
        }
        if (videos.hasError && videos.videos.isEmpty()) {
            item(key = "video-error") { WakanRetry(stringResource(Res.string.wakan_load_error), onRetry = videos::retry) }
        }
        if (showTv && !channelFirst) {
            tvResults(tvState, query, limit = ALL_TV, onSeeAll = { onSeeAll(WakanSearchType.TV) }, onChannel, onShow, onActor)
        }
        // Only once every kind has answered, and none of them failed (those offer to try again).
        val nothing =
            !uiState.isSearching && music.isEmpty() && !musicFailed &&
                !videos.isLoading && videos.videos.isEmpty() && !videos.hasError &&
                tv != null && tv.isEmpty && !tvState.failed && !tvState.updating && !tv.missing
        if (nothing) item(key = "nothing") { WakanMessage(stringResource(Res.string.wakan_search_nothing)) }
    }
}

private const val ALL_MUSIC = 5
private const val ALL_VIDEOS = 4
private const val ALL_TV = 3
private const val ACTOR_MIN_LENGTH = 3

/** A kind's title with its "See all"; nothing when it found nothing. */
private fun LazyListScope.section(
    title: StringResource,
    loading: Boolean,
    empty: Boolean,
    onSeeAll: (() -> Unit)?,
) {
    if (empty && !loading) return
    item(key = "section-${title.key}") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp),
        ) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (loading) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            } else if (onSeeAll != null) {
                TextButton(onClick = onSeeAll, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(50))) {
                    Text(stringResource(Res.string.wakan_search_see_all))
                }
            }
        }
    }
}

/** What the TV side answered, and why it may have nothing to show. */
private class TvSearchState(
    val results: IptvSearchResults?,
    val failed: Boolean,
    /** The lists are being downloaded: what is not on the device yet cannot be found. */
    val updating: Boolean,
    val retry: () -> Unit,
)

private fun LazyListScope.tvResults(
    state: TvSearchState,
    query: String,
    limit: Int,
    onSeeAll: (() -> Unit)?,
    onChannel: (IptvChannel, List<IptvChannel>) -> Unit,
    onShow: (IptvShow) -> Unit,
    onActor: () -> Unit,
) {
    val tv = state.results
    if (tv == null) {
        section(Res.string.wakan_search_tv, loading = true, empty = true, onSeeAll = null)
        return
    }
    if (tv.isEmpty && (state.failed || state.updating || tv.missing)) {
        if (onSeeAll != null) section(Res.string.wakan_search_tv, loading = false, empty = false, onSeeAll = null)
        item(key = "tv-unavailable") {
            when {
                state.updating -> WakanMessage(stringResource(Res.string.wakan_search_tv_updating))
                state.failed -> WakanRetry(stringResource(Res.string.wakan_search_tv_error), onRetry = state.retry)
                // Downloading them runs the search again (on the new lists' version).
                else ->
                    WakanMessage(
                        text = stringResource(Res.string.wakan_search_tv_missing),
                        actionLabel = stringResource(Res.string.wakan_iptv_update),
                        onAction = { IptvAccounts.current()?.let(IptvUpdater::start) },
                    )
            }
        }
        return
    }
    if (onSeeAll != null) {
        // Everything: one TV section, a few of each.
        section(Res.string.wakan_search_tv, loading = false, empty = tv.isEmpty, onSeeAll = onSeeAll)
    } else if (tv.isEmpty) {
        item(key = "tv-nothing") { WakanMessage(stringResource(Res.string.wakan_search_nothing)) }
    }
    if (onSeeAll == null) section(Res.string.wakan_search_tv_channels, loading = false, empty = tv.channels.isEmpty(), onSeeAll = null)
    items(tv.channels.distinctBy { it.key }.take(limit), key = { "tv-channel-${it.key}" }) { channel ->
        TvResultRow(
            image = channel.logo,
            poster = false,
            title = channel.name,
            subtitle = null,
            badge = stringResource(Res.string.wakan_type_tv_channel),
        ) { onChannel(channel, tv.channels) }
    }
    if (onSeeAll == null) section(Res.string.wakan_iptv_movies, loading = false, empty = tv.films.isEmpty(), onSeeAll = null)
    items(tv.films.distinctBy { it.id }.take(limit), key = { "tv-film-${it.id}" }) { film ->
        TvResultRow(film.poster, true, film.title, film.year?.toString(), stringResource(Res.string.wakan_type_tv_film)) { onShow(film) }
    }
    if (onSeeAll == null) section(Res.string.wakan_iptv_series, loading = false, empty = tv.series.isEmpty(), onSeeAll = null)
    items(tv.series.distinctBy { it.id }.take(limit), key = { "tv-series-${it.id}" }) { show ->
        TvResultRow(show.poster, true, show.title, show.year?.toString(), stringResource(Res.string.wakan_type_tv_series)) { onShow(show) }
    }
    // The words may be an actor's name: their page finds their films even when the provider lists no cast.
    // In "everything", only when a cast here has the name.
    if (tv.actorFound || (onSeeAll == null && query.trim().length >= ACTOR_MIN_LENGTH)) {
        item(key = "tv-actor") {
            ResultRow(
                image = {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Icon(MetrolistIcons.Filled.Person, contentDescription = null)
                    }
                },
                imageRatio = 1f,
                title = stringResource(Res.string.wakan_iptv_search_actor, query),
                subtitle = null,
                badge = stringResource(Res.string.wakan_search_tv),
                tone = WakanBadgeTone.TV,
                onClick = onActor,
            )
        }
    }
}

@Composable
private fun MusicResultRow(
    item: YTItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val (kind, subtitle) =
        when (item) {
            is SongItem ->
                (if (item.isVideoSong) Res.string.wakan_type_music_video else Res.string.wakan_type_music_song) to
                    item.artists.joinToString { it.name }
            is AlbumItem -> Res.string.wakan_type_music_album to listOfNotNull(item.artists.joinToString { it.name }, item.year).joinToString(" • ")
            is ArtistItem -> Res.string.wakan_type_music_artist to null
            is PlaylistItem -> Res.string.wakan_type_music_playlist to item.author
            is PodcastItem -> Res.string.wakan_type_music_podcast to item.author
            is EpisodeItem -> Res.string.wakan_type_music_episode to item.author?.name
            else -> Res.string.wakan_type_music to null
        }
    ResultRow(
        image = {
            val shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(8.dp)
            Box(Modifier.fillMaxSize()) {
                AsyncImage(url = item.thumbnail, contentDescription = null, shape = shape, modifier = Modifier.fillMaxSize())
                // The song playing now, as under the "Music" chip.
                SongThumbnailPlayingIndicator(isActive = isActive, isPlaying = isPlaying, shape = shape)
            }
        },
        imageRatio = 1f,
        title = item.title,
        subtitle = subtitle?.ifBlank { null },
        badge = stringResource(kind),
        tone = WakanBadgeTone.MUSIC,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun VideoResultRow(
    video: WakanVideo,
    onClick: () -> Unit,
) {
    ResultRow(
        image = {
            AsyncImage(url = video.thumbnail, contentDescription = null, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxSize())
        },
        imageRatio = 16f / 9f,
        title = video.title,
        subtitle = listOfNotNull(video.channelName, video.durationText).joinToString(" • ").ifBlank { null },
        badge = stringResource(Res.string.wakan_type_video),
        tone = WakanBadgeTone.VIDEO,
        onClick = onClick,
    )
}

@Composable
private fun TvResultRow(
    image: String?,
    poster: Boolean,
    title: String,
    subtitle: String?,
    badge: String,
    onClick: () -> Unit,
) {
    ResultRow(
        image = {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    TvImage(
                        url = image,
                        contentScale = if (poster) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(if (poster) 0.dp else 4.dp),
                    )
                } else {
                    Text(title.take(3), style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        imageRatio = if (poster) 2f / 3f else 16f / 10f,
        title = title,
        subtitle = subtitle,
        badge = badge,
        tone = WakanBadgeTone.TV,
        onClick = onClick,
    )
}

/** One line of results: a picture, the title, what it is, and a detail. */
@Composable
private fun ResultRow(
    image: @Composable () -> Unit,
    imageRatio: Float,
    title: String,
    subtitle: String?,
    badge: String,
    tone: WakanBadgeTone,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Box(Modifier.height(56.dp).aspectRatio(imageRatio), contentAlignment = Alignment.Center) { image() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                WakanTypeBadge(badge, tone)
                if (subtitle != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Each kind has its own colour, so music, videos and TV tell apart at a glance. */
enum class WakanBadgeTone { MUSIC, VIDEO, TV, PHONE }

/** What an item is ("Music · song", "Video", "TV · film"), the same small label everywhere. */
@Composable
fun WakanTypeBadge(
    text: String,
    tone: WakanBadgeTone,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (background, content) =
        when (tone) {
            WakanBadgeTone.MUSIC -> colors.primaryContainer to colors.onPrimaryContainer
            WakanBadgeTone.VIDEO -> Color(0xFFCC0000) to Color.White
            WakanBadgeTone.TV -> colors.tertiaryContainer to colors.onTertiaryContainer
            WakanBadgeTone.PHONE -> colors.secondaryContainer to colors.onSecondaryContainer
        }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = content,
        maxLines = 1,
        modifier =
            modifier
                .background(background, RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
