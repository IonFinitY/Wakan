/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_movies
import com.metrolist.shared.generated.resources.wakan_iptv_search_actor
import com.metrolist.shared.generated.resources.wakan_iptv_series
import com.metrolist.shared.generated.resources.wakan_load_error
import com.metrolist.shared.generated.resources.wakan_search_all
import com.metrolist.shared.generated.resources.wakan_search_hint
import com.metrolist.shared.generated.resources.wakan_search_music
import com.metrolist.shared.generated.resources.wakan_search_nothing
import com.metrolist.shared.generated.resources.wakan_search_see_all
import com.metrolist.shared.generated.resources.wakan_search_tv
import com.metrolist.shared.generated.resources.wakan_search_tv_channels
import com.metrolist.shared.generated.resources.wakan_search_videos
import com.metrolist.shared.generated.resources.wakan_type_music
import com.metrolist.shared.generated.resources.wakan_type_music_album
import com.metrolist.shared.generated.resources.wakan_type_music_artist
import com.metrolist.shared.generated.resources.wakan_type_music_episode
import com.metrolist.shared.generated.resources.wakan_type_music_playlist
import com.metrolist.shared.generated.resources.wakan_type_music_podcast
import com.metrolist.shared.generated.resources.wakan_type_music_song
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
import com.metrolist.shared.ui.components.ChipShelf
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.screens.SearchScreenText
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.viewmodels.SearchViewModel
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoRepository
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvChannel
import com.metrolist.shared.wakan.iptv.IptvSearch
import com.metrolist.shared.wakan.iptv.IptvSearchResults
import com.metrolist.shared.wakan.iptv.IptvShow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The search field says it looks through everything, not only music. */
@Composable
fun wakanSearchText(text: SearchScreenText): SearchScreenText = text.copy(searchPlaceholder = stringResource(Res.string.wakan_search_hint))

/** What the app's one search looks through. */
enum class WakanSearchType(
    val label: StringResource,
) {
    ALL(Res.string.wakan_search_all),
    MUSIC(Res.string.wakan_search_music),
    VIDEOS(Res.string.wakan_search_videos),
    TV(Res.string.wakan_search_tv),
}

object WakanSearch {
    internal val requested = MutableStateFlow<WakanSearchType?>(null)

    /** Opens the search on [type]: the Videos and TV tabs send the user there. */
    fun open(
        navigator: Navigator,
        type: WakanSearchType,
    ) {
        requested.value = type
        navigator.navigateToRoot(Screen.Search)
    }
}

/** The videos and TV found for the query the user submitted; music stays with Metrolist's search. */
class WakanSearchViewModel : ViewModel() {
    // Here rather than in the screen: the search shows its first page and its results as two screens.
    var type by mutableStateOf(WakanSearchType.ALL)

    var query by mutableStateOf<String?>(null)
        private set
    var videos by mutableStateOf<WakanFeedLoader?>(null)
        private set

    /** Null while it is looked up; empty without a subscription. */
    var tv by mutableStateOf<IptvSearchResults?>(null)
        private set
    private var tvJob: Job? = null

    fun search(submitted: String) {
        if (submitted == query) return
        query = submitted
        videos = WakanFeedLoader(viewModelScope, skipHiddenChannels = false) { WakanVideoRepository.search(submitted, it) }.also { it.refresh() }
        tvJob?.cancel()
        val account = IptvAccounts.current()
        if (account == null) {
            tv = IptvSearchResults()
            return
        }
        tv = null
        tvJob = viewModelScope.launch { tv = runCatching { IptvSearch.find(account, submitted) }.getOrDefault(IptvSearchResults()) }
    }
}

/**
 * Around Metrolist's search: chips to look through everything, music, videos or TV. Music shows
 * Metrolist's own results (with its own filters); the rest is Wakan's, each line saying what it is.
 */
@Composable
fun WakanSearchFrame(
    uiState: SearchViewModel.SearchUiState,
    onMusicClick: (YTItem) -> Unit,
    navigator: Navigator,
    musicContent: @Composable () -> Unit,
) {
    val viewModel = viewModel { WakanSearchViewModel() }
    LaunchedEffect(Unit) {
        WakanSearch.requested.collect { asked ->
            if (asked != null) {
                viewModel.type = asked
                WakanSearch.requested.value = null
            }
        }
    }
    val type = viewModel.type
    val hasTv = remember { IptvAccounts.current() != null }
    val types = WakanSearchType.entries.filter { it != WakanSearchType.TV || hasTv }
    val shown = type.takeIf { it in types } ?: WakanSearchType.ALL
    val submitted = uiState.isQuerySubmitted && uiState.query.isNotBlank()
    LaunchedEffect(submitted, uiState.query, shown) {
        if (submitted && shown != WakanSearchType.MUSIC) viewModel.search(uiState.query.trim())
    }
    Column(Modifier.fillMaxSize()) {
        ChipShelf(
            options = types,
            selectedOption = shown,
            onSelectionChange = { if (it != null) viewModel.type = it },
            label = { stringResource(it.label) },
            selectionRequired = true,
        )
        Box(Modifier.weight(1f)) {
            if (!submitted || shown == WakanSearchType.MUSIC || viewModel.query != uiState.query.trim()) {
                musicContent()
            } else {
                WakanSearchResults(
                    type = shown,
                    uiState = uiState,
                    viewModel = viewModel,
                    onMusicClick = onMusicClick,
                    onSeeAll = { viewModel.type = it },
                    navigator = navigator,
                )
            }
        }
    }
}

@Composable
private fun WakanSearchResults(
    type: WakanSearchType,
    uiState: SearchViewModel.SearchUiState,
    viewModel: WakanSearchViewModel,
    onMusicClick: (YTItem) -> Unit,
    onSeeAll: (WakanSearchType) -> Unit,
    navigator: Navigator,
) {
    val playerConnection = LocalPlayerConnection.current
    val videos = viewModel.videos ?: return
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
        WakanFeedList(
            loader = videos,
            onVideoClick = ::openVideo,
            onShortClick = { openShort(it, videos.shorts) },
            onChannelClick = { navigator.navigate(Screen.VideoChannel(it)) },
            badge = stringResource(Res.string.wakan_type_video),
        )
        return
    }
    val tv = viewModel.tv
    val bottomInset = LocalMiniPlayerBottomInset.current
    // On a TV the remote lands on the results, as with Metrolist's own, and back on the one it left.
    val focus = remember(query, type) { FocusRequester() }
    RequestTvFocus(focus, enabled = !uiState.isSearching && tv != null)
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRequester(focus).focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
    ) {
        if (type == WakanSearchType.TV) {
            tvResults(tv, query, limit = Int.MAX_VALUE, onSeeAll = null, onChannel, onShow, onActor)
            return@LazyColumn
        }
        // Everything: a few of each, and "See all" opens that kind.
        val music =
            (uiState.unfilteredSearchSummary ?: uiState.searchSummary)
                ?.summaries
                .orEmpty()
                .flatMap { it.items }
                .distinctBy { it.id }
                .take(ALL_MUSIC)
        section(Res.string.wakan_search_music, loading = uiState.isSearching, empty = music.isEmpty()) { onSeeAll(WakanSearchType.MUSIC) }
        items(music, key = { "music-${it.id}" }) { item -> MusicResultRow(item) { onMusicClick(item) } }
        section(Res.string.wakan_search_videos, loading = videos.isLoading && videos.videos.isEmpty(), empty = videos.videos.isEmpty()) {
            onSeeAll(WakanSearchType.VIDEOS)
        }
        items(videos.videos.take(ALL_VIDEOS), key = { "video-${it.id}" }) { video ->
            VideoResultRow(video) { openVideo(video) }
        }
        if (videos.hasError && videos.videos.isEmpty()) {
            item(key = "video-error") { WakanRetry(stringResource(Res.string.wakan_load_error), onRetry = videos::retry) }
        }
        if (IptvAccounts.current() != null) {
            tvResults(tv, query, limit = ALL_TV, onSeeAll = { onSeeAll(WakanSearchType.TV) }, onChannel, onShow, onActor)
        }
        val nothing =
            !uiState.isSearching && music.isEmpty() && !videos.isLoading && videos.videos.isEmpty() && (tv == null || tv.isEmpty)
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

private fun LazyListScope.tvResults(
    tv: IptvSearchResults?,
    query: String,
    limit: Int,
    onSeeAll: (() -> Unit)?,
    onChannel: (IptvChannel, List<IptvChannel>) -> Unit,
    onShow: (IptvShow) -> Unit,
    onActor: () -> Unit,
) {
    if (tv == null) {
        section(Res.string.wakan_search_tv, loading = true, empty = true, onSeeAll = null)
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
    onClick: () -> Unit,
) {
    val (kind, subtitle) =
        when (item) {
            is SongItem -> Res.string.wakan_type_music_song to item.artists.joinToString { it.name }
            is AlbumItem -> Res.string.wakan_type_music_album to listOfNotNull(item.artists.joinToString { it.name }, item.year).joinToString(" • ")
            is ArtistItem -> Res.string.wakan_type_music_artist to null
            is PlaylistItem -> Res.string.wakan_type_music_playlist to item.author
            is PodcastItem -> Res.string.wakan_type_music_podcast to item.author
            is EpisodeItem -> Res.string.wakan_type_music_episode to item.author?.name
            else -> Res.string.wakan_type_music to null
        }
    ResultRow(
        image = {
            AsyncImage(
                url = item.thumbnail,
                contentDescription = null,
                shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxSize(),
            )
        },
        imageRatio = 1f,
        title = item.title,
        subtitle = subtitle?.ifBlank { null },
        badge = stringResource(kind),
        tone = WakanBadgeTone.MUSIC,
        onClick = onClick,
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
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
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
