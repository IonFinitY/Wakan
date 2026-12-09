/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.shared.generated.resources.wakan_send_title
import com.metrolist.shared.cast.WakanIptvCast
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import com.metrolist.shared.generated.resources.wakan_iptv_subtitle_label
import com.metrolist.shared.wakan.iptv.IptvSubtitle
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import android.net.Uri
import android.view.KeyEvent
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_iptv_actor_none
import com.metrolist.shared.generated.resources.wakan_iptv_actor_unknown
import com.metrolist.shared.generated.resources.wakan_iptv_add_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_all
import com.metrolist.shared.generated.resources.wakan_iptv_cast
import com.metrolist.shared.generated.resources.wakan_iptv_continue
import com.metrolist.shared.generated.resources.wakan_iptv_director
import com.metrolist.shared.generated.resources.wakan_iptv_episode
import com.metrolist.shared.generated.resources.wakan_iptv_favorites
import com.metrolist.shared.generated.resources.wakan_iptv_genre_action
import com.metrolist.shared.generated.resources.wakan_iptv_genre_adventure
import com.metrolist.shared.generated.resources.wakan_iptv_genre_animation
import com.metrolist.shared.generated.resources.wakan_iptv_genre_comedy
import com.metrolist.shared.generated.resources.wakan_iptv_genre_crime
import com.metrolist.shared.generated.resources.wakan_iptv_genre_documentary
import com.metrolist.shared.generated.resources.wakan_iptv_genre_drama
import com.metrolist.shared.generated.resources.wakan_iptv_genre_family
import com.metrolist.shared.generated.resources.wakan_iptv_genre_fantasy
import com.metrolist.shared.generated.resources.wakan_iptv_genre_horror
import com.metrolist.shared.generated.resources.wakan_iptv_genre_romance
import com.metrolist.shared.generated.resources.wakan_iptv_genre_scifi
import com.metrolist.shared.generated.resources.wakan_iptv_genre_thriller
import com.metrolist.shared.generated.resources.wakan_iptv_genre_war
import com.metrolist.shared.generated.resources.wakan_iptv_genre_western
import com.metrolist.shared.generated.resources.wakan_iptv_language
import com.metrolist.shared.generated.resources.wakan_iptv_language_all
import com.metrolist.shared.generated.resources.wakan_iptv_language_channels
import com.metrolist.shared.generated.resources.wakan_iptv_loading_error
import com.metrolist.shared.generated.resources.wakan_iptv_no_results
import com.metrolist.shared.generated.resources.wakan_iptv_play
import com.metrolist.shared.generated.resources.wakan_iptv_recently_added
import com.metrolist.shared.generated.resources.wakan_iptv_remove_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_search_actor
import com.metrolist.shared.generated.resources.wakan_iptv_season
import com.metrolist.shared.generated.resources.wakan_iptv_stream_failed
import com.metrolist.shared.generated.resources.wakan_iptv_vod_search_hint
import com.metrolist.shared.generated.resources.wakan_retry
import com.metrolist.shared.generated.resources.wakan_tv
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.ChipShelf
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvSubtitles
import com.metrolist.shared.wakan.iptv.IptvActor
import com.metrolist.shared.wakan.iptv.IptvActors
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvDetails
import com.metrolist.shared.wakan.iptv.IptvEpisode
import com.metrolist.shared.wakan.iptv.IptvGenre
import com.metrolist.shared.wakan.iptv.IptvLive
import com.metrolist.shared.wakan.iptv.IptvResume
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvShelf
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvUpdater
import com.metrolist.shared.wakan.iptv.IptvVod
import com.metrolist.shared.wakan.iptv.IptvVodCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableLongStateOf
import java.io.File
import kotlin.math.abs
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_sub_sync_title
import com.metrolist.shared.generated.resources.wakan_sub_sync_desc
import com.metrolist.shared.generated.resources.wakan_sub_sync_earlier
import com.metrolist.shared.generated.resources.wakan_sub_sync_later
import com.metrolist.shared.generated.resources.wakan_sub_sync_value
import com.metrolist.shared.generated.resources.wakan_sub_sync_reset
import com.metrolist.shared.wakan.iptv.IptvSubtitleTiming

internal val IptvGenre.label: StringResource
    get() =
        when (this) {
            IptvGenre.ACTION -> Res.string.wakan_iptv_genre_action
            IptvGenre.ADVENTURE -> Res.string.wakan_iptv_genre_adventure
            IptvGenre.ANIMATION -> Res.string.wakan_iptv_genre_animation
            IptvGenre.COMEDY -> Res.string.wakan_iptv_genre_comedy
            IptvGenre.CRIME -> Res.string.wakan_iptv_genre_crime
            IptvGenre.DOCUMENTARY -> Res.string.wakan_iptv_genre_documentary
            IptvGenre.DRAMA -> Res.string.wakan_iptv_genre_drama
            IptvGenre.FAMILY -> Res.string.wakan_iptv_genre_family
            IptvGenre.FANTASY -> Res.string.wakan_iptv_genre_fantasy
            IptvGenre.HORROR -> Res.string.wakan_iptv_genre_horror
            IptvGenre.ROMANCE -> Res.string.wakan_iptv_genre_romance
            IptvGenre.SCIFI -> Res.string.wakan_iptv_genre_scifi
            IptvGenre.THRILLER -> Res.string.wakan_iptv_genre_thriller
            IptvGenre.WAR -> Res.string.wakan_iptv_genre_war
            IptvGenre.WESTERN -> Res.string.wakan_iptv_genre_western
        }

/** Films or series: posters by shelf, a genre to narrow down, a search by title or actor. */
@Composable
fun TvVodContent(
    series: Boolean,
    onOpenShow: (IptvShow) -> Unit,
    onOpenActor: (String) -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    val section = if (series) IptvSection.SERIES else IptvSection.MOVIES
    val version by IptvUpdater.version.collectAsState()
    val step by IptvUpdater.step.collectAsState()
    // While the first update runs, wait for it rather than downloading the same list twice.
    val ready = step == null || IptvCatalogs.has(section)
    var attempt by remember { mutableIntStateOf(0) }
    val catalog by produceState<Result<IptvVodCatalog>?>(null, version, attempt, ready) {
        if (!ready) return@produceState
        value = runCatching { if (series) IptvVod.series(account) else IptvVod.movies(account) }
    }
    // Films in the languages of the user's channels (French channels: French films, Quebec included),
    // unless a language was picked for films.
    var languageVersion by remember { mutableIntStateOf(0) }
    val channelCountries by produceState<Set<String>?>(null, version, ready) {
        if (!ready) return@produceState
        value = runCatching { IptvLive.chosenCountries(IptvLive.catalog(account)) }.getOrDefault(emptySet())
    }
    val countries = remember(channelCountries, languageVersion) { channelCountries?.let(IptvVod::chosenCountries) }
    var genre by rememberSaveable(series) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(series) { mutableStateOf("") }
    val bottomInset = LocalMiniPlayerBottomInset.current

    val loaded = catalog
    val chosen = countries
    if (loaded == null || chosen == null) {
        WakanLoading()
        return
    }
    val data =
        loaded.getOrElse {
            WakanMessage(
                text = stringResource(Res.string.wakan_iptv_loading_error),
                actionLabel = stringResource(Res.string.wakan_retry),
                onAction = { attempt++ },
            )
            return
        }
    val shelves = remember(data, chosen) { IptvVod.visibleShelves(data, chosen) }
    val shows = remember(data, shelves, chosen) { IptvVod.visibleShows(data, shelves, chosen) }
    val context = LocalContext.current
    LaunchedEffect(data) {
        // Shelf names and tags only, to tune the language sorting on a real catalog.
        wakanIptvLog(
            context,
            "vod ${if (series) "series" else "movies"} shelves=" +
                data.shelves.joinToString(" ; ") { "${it.title}[${it.country ?: "-"}]${data.byShelf[it.id].orEmpty().size}" },
        )
    }
    val genres = remember(shelves) { IptvGenre.entries.filter { g -> shelves.any { g in it.genres } } }
    val selectedGenre = genres.firstOrNull { it.name == genre }

    var favoritesVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { favoritesVersion++ }
    TvFilterBar(query = query, onQueryChange = { query = it }, hint = stringResource(Res.string.wakan_iptv_vod_search_hint)) { modifier ->
        ChipShelf(
            options = listOf<String?>(null, FAVORITES) + genres.map { it.name },
            selectedOption = genre?.takeIf { it == FAVORITES || selectedGenre != null },
            onSelectionChange = { genre = it },
            label = { key ->
                when (key) {
                    null -> stringResource(Res.string.wakan_iptv_all)
                    FAVORITES -> stringResource(Res.string.wakan_iptv_favorites)
                    else -> stringResource(IptvGenre.valueOf(key).label)
                }
            },
            modifier = modifier,
        )
    }
    val header: @Composable () -> Unit = {
        TvLanguageChip(
            languages = remember(data) { IptvVod.languages(data) },
            chosen = chosen,
            followsChannels = Settings.shared.wakanIptvVodCountries.isEmpty(),
            onChoose = {
                IptvVod.setChosenCountries(it)
                languageVersion++
            },
        )
    }
    when {
        // A name typed in the search can be an actor: their films are one tap away.
        query.isNotBlank() -> {
            val titleHits = remember(shows, query) { IptvVod.search(shows, query) }
            // A name typed in the search brings that actor's films at once, ahead of the title matches.
            // Wikidata can take ten seconds or more: the actor line spins meanwhile.
            var actorLoading by remember { mutableStateOf(false) }
            val actorHits by produceState<List<IptvShow>>(emptyList(), query, shows) {
                value = emptyList()
                actorLoading = false
                val typed = query.trim()
                if (typed.length < 4 || (' ' !in typed && titleHits.isNotEmpty())) return@produceState
                delay(ACTOR_SEARCH_DELAY_MS)
                actorLoading = true
                try {
                    val actor =
                        runCatching { IptvActors.find(typed, Locale.getDefault().language) }
                            .onFailure {
                                if (it !is CancellationException) {
                                    wakanIptvLog(
                                        context,
                                        "search actor failed: ${it::class.simpleName}",
                                    )
                                }
                            }.getOrNull() ?: return@produceState
                    value = IptvActors.matches(actor, shows)
                    wakanIptvLog(context, "search actor works=${actor.workCount} found=${value.size}")
                } finally {
                    actorLoading = false
                }
            }
            val results = remember(titleHits, actorHits) { (actorHits + titleHits).distinctBy { IptvVod.key(it) } }
            PosterGrid(results, onOpenShow, bottomInset) {
                if (query.trim().length >= 3) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .tvFocusHighlight(RoundedCornerShape(12.dp))
                                .clickable { onOpenActor(query.trim()) }
                                .padding(horizontal = 4.dp, vertical = 12.dp),
                    ) {
                        Icon(MetrolistIcons.Filled.Person, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(Res.string.wakan_iptv_search_actor, query.trim()),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (actorLoading) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        genre == FAVORITES -> {
            PosterGrid(remember(data, favoritesVersion) { IptvVod.favorites(data.shows) }, onOpenShow, bottomInset, header = header)
        }

        selectedGenre != null -> {
            PosterGrid(
                remember(data, shows, selectedGenre) {
                    shows
                        .filter { selectedGenre in data.genresOf(it) }
                        .sortedByDescending { it.added ?: 0 }
                        .distinctBy { IptvVod.key(it) }
                },
                onOpenShow,
                bottomInset,
                header = header,
            )
        }

        else -> {
            ShelfList(data, shelves, shows, onOpenShow, bottomInset, header, favoritesVersion)
        }
    }
}

private const val FAVORITES = "favorites"
private const val ACTOR_SEARCH_DELAY_MS = 700L

/** Which language the films and series are in: one tap opens the languages the catalog has. */
@Composable
private fun TvLanguageChip(
    languages: List<String>,
    chosen: Set<String>,
    followsChannels: Boolean,
    onChoose: (Set<String>?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val label =
        if (chosen.isEmpty()) {
            stringResource(Res.string.wakan_iptv_language_all)
        } else {
            chosen.joinToString(", ") { iptvLanguageName(it) }
        }
    Box(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        FilterChip(
            selected = chosen.isNotEmpty(),
            onClick = { open = true },
            label = { Text(stringResource(Res.string.wakan_iptv_language, label)) },
            leadingIcon = { Icon(MetrolistIcons.Outlined.Language, contentDescription = null) },
            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_iptv_language_channels)) },
                onClick = {
                    open = false
                    onChoose(null)
                },
                trailingIcon = { if (followsChannels) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_iptv_language_all)) },
                onClick = {
                    open = false
                    onChoose(emptySet())
                },
                trailingIcon = { if (!followsChannels && chosen.isEmpty()) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
            )
            languages.forEach { code ->
                DropdownMenuItem(
                    text = { Text(iptvLanguageName(code)) },
                    onClick = {
                        open = false
                        onChoose(setOf(code))
                    },
                    trailingIcon = {
                        if (!followsChannels &&
                            chosen == setOf(code)
                        ) {
                            Icon(MetrolistIcons.Filled.Check, contentDescription = null)
                        }
                    },
                )
            }
        }
    }
}

/** "FR" → "français", in the device's language; country codes that are not languages by country name. */
private fun iptvLanguageName(code: String): String {
    val language = Locale.forLanguageTag(code.lowercase())
    val name = language.getDisplayLanguage(Locale.getDefault())
    if (name.isNotBlank() && !name.equals(code, ignoreCase = true)) return name.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val country = Locale("", code).getDisplayCountry(Locale.getDefault())
    return country.ifBlank { code }
}

@Composable
private fun ShelfList(
    data: IptvVodCatalog,
    shelves: List<IptvShelf>,
    shows: List<IptvShow>,
    onOpenShow: (IptvShow) -> Unit,
    bottomInset: Dp,
    header: @Composable () -> Unit,
    favoritesVersion: Int,
) {
    val recent = remember(shows) { IptvVod.recentlyAdded(shows) }
    val favorites = remember(data, favoritesVersion) { IptvVod.favorites(data.shows) }
    val inProgress = remember(data, favoritesVersion) { IptvVod.inProgress(data.shows) }
    val filled = remember(data, shelves) { shelves.map { it to data.byShelf[it.id].orEmpty() }.filter { it.second.isNotEmpty() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item(key = "header") { header() }
        if (inProgress.isNotEmpty()) {
            item(key = "continue") { PosterRow(stringResource(Res.string.wakan_iptv_continue), inProgress, onOpenShow) }
        }
        if (favorites.isNotEmpty()) {
            item(key = "favorites") { PosterRow(stringResource(Res.string.wakan_iptv_favorites), favorites, onOpenShow) }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") { PosterRow(stringResource(Res.string.wakan_iptv_recently_added), recent, onOpenShow) }
        }
        items(filled, key = { it.first.id }) { (shelf, list) -> PosterRow(shelf.title, list, onOpenShow) }
    }
}

@Composable
private fun PosterRow(
    title: String,
    shows: List<IptvShow>,
    onOpenShow: (IptvShow) -> Unit,
) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shows, key = ::posterKey) { show -> PosterCard(show, onClick = { onOpenShow(show) }, modifier = Modifier.width(112.dp)) }
        }
    }
}

@Composable
private fun PosterGrid(
    shows: List<IptvShow>,
    onOpenShow: (IptvShow) -> Unit,
    bottomInset: Dp,
    showEmpty: Boolean = true,
    header: @Composable () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(112.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomInset + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        if (shows.isEmpty() && showEmpty) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(Res.string.wakan_iptv_no_results), modifier = Modifier.padding(24.dp))
            }
        }
        items(shows, key = ::posterKey) { show -> PosterCard(show, onClick = { onOpenShow(show) }) }
    }
}

// A film and a series can share a number (an actor's page shows both): the kind is part of the key.
private fun posterKey(show: IptvShow) = "show-${if (show.isSeries) "s" else "m"}${show.id}"

/** A poster with the title under it; the title stands in when the provider has no picture. */
@Composable
private fun PosterCard(
    show: IptvShow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Back from its sheet, the remote finds itself on this poster again.
    Column(
        modifier
            .focusReturn(posterKey(show))
            .tvFocusHighlight(RoundedCornerShape(10.dp))
            .clickable {
                WakanTvSession.opening(posterKey(show))
                onClick()
            }.padding(2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
        ) {
            Text(show.title, style = MaterialTheme.typography.labelMedium, maxLines = 4, modifier = Modifier.padding(6.dp))
            if (show.poster != null) {
                TvImage(
                    url = show.poster,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                )
            }
        }
        Text(
            show.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        show.year?.let {
            Text(
                it.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A film's or series' sheet: poster, story, cast; a series lists its episodes by season. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvShowScreen(
    id: Long,
    series: Boolean,
    onNavigateBack: () -> Unit,
    onOpenActor: (String) -> Unit,
    onPlay: (id: Long, episode: Boolean, extension: String?, title: String, subtitles: String?) -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    val api = remember(account) { IptvApi(account) }
    val show by produceState<IptvShow?>(null, id, series) {
        val catalog = runCatching { if (series) IptvVod.series(account) else IptvVod.movies(account) }.getOrNull()
        value = catalog?.shows?.firstOrNull { it.id == id }
    }
    val details by produceState<IptvDetails?>(null, id, series) {
        if (!series) value = runCatching { api.movieInfo(id) }.getOrNull()
    }
    val episodes by produceState<List<IptvEpisode>?>(null, id, series) {
        if (series) value = runCatching { api.seriesEpisodes(id) }.getOrDefault(emptyList())
    }
    var season by rememberSaveable(id) { mutableStateOf<Int?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "back") {
            // The remote has its own Back: on a TV, OK on a first-focused arrow would just close the page.
            val onTv = LocalIsTv.current
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusProperties { canFocus = !onTv }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
        }
        val current = show
        if (current == null) {
            item(key = "loading") { WakanLoading() }
            return@LazyColumn
        }
        item(key = "head") {
            Row(Modifier.padding(horizontal = 16.dp)) {
                Box(
                    Modifier
                        .width(
                            120.dp,
                        ).aspectRatio(2f / 3f)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
                ) {
                    TvImage(
                        url = current.poster,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(current.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val facts =
                        listOfNotNull(
                            current.year?.toString(),
                            (details?.genre ?: current.genre),
                            details?.duration?.takeIf { it.isNotBlank() },
                            current.rating?.let { "★ " + "%.1f".format(it) },
                        )
                    if (facts.isNotEmpty()) {
                        Text(
                            facts.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    var favorite by remember(current) { mutableStateOf(IptvVod.isFavorite(current)) }
                    FilledTonalButton(
                        onClick = {
                            IptvVod.toggleFavorite(current)
                            favorite = !favorite
                        },
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
                    ) {
                        Icon(
                            if (favorite) MetrolistIcons.Filled.Favorite else MetrolistIcons.Filled.FavoriteBorder,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (favorite) Res.string.wakan_iptv_remove_favorite else Res.string.wakan_iptv_add_favorite))
                    }
                    if (!series) {
                        Button(
                            onClick = {
                                WakanTvSession.opening("play-${current.id}")
                                onPlay(current.id, false, current.extension, current.title, IptvSubtitles.Ref.movie(current.id, current.year))
                            },
                            modifier = Modifier.focusReturn("play-${current.id}", first = true).tvFocusHighlight(RoundedCornerShape(20.dp)),
                        ) {
                            Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.wakan_iptv_play))
                        }
                    }
                }
            }
        }
        item(key = "about") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (details?.plot ?: current.plot)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                // Each actor opens their other films and series in the subscription.
                (details?.cast ?: current.cast)?.let { cast ->
                    val names =
                        remember(cast) {
                            cast
                                .split(',', ';')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .take(12)
                        }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        names.forEach { name ->
                            AssistChip(
                                onClick = { onOpenActor(name) },
                                label = { Text(name) },
                                leadingIcon = {
                                    Icon(
                                        MetrolistIcons.Filled.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
                details?.director?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        stringResource(Res.string.wakan_iptv_director, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (series) {
            val list = episodes
            if (list == null) {
                item(key = "episodes-loading") { WakanLoading() }
            } else {
                val seasons = list.map { it.season }.distinct()
                val chosen = season?.takeIf { it in seasons } ?: seasons.firstOrNull()
                if (seasons.size > 1) {
                    item(key = "seasons") {
                        ChipShelf(
                            options = seasons,
                            selectedOption = chosen,
                            onSelectionChange = { if (it != null) season = it },
                            label = { stringResource(Res.string.wakan_iptv_season, it) },
                            selectionRequired = true,
                        )
                    }
                }
                val shown = list.filter { it.season == chosen }
                items(shown, key = { "ep-${it.id}" }) { episode ->
                    // The sheet opens on the first episode, unless the user comes back from another one.
                    val first = remember { episode == shown.first() && !WakanTvSession.returningAny("episode-") }
                    EpisodeRow(episode, first = first, onClick = {
                        onPlay(
                            episode.id,
                            true,
                            episode.extension,
                            "${current.title} · ${episode.title}",
                            IptvSubtitles.Ref.episode(id, episode.season, episode.number, current.year),
                        )
                    })
                }
            }
        }
    }
}

/**
 * Takes the focus back when the user returns from what [key] opened (WakanTvSession.opening),
 * or whenever its screen shows when [first].
 */
@Composable
private fun Modifier.focusReturn(
    key: String,
    first: Boolean = false,
): Modifier {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (WakanTvSession.returningTo(key) || first) {
            // The screen we leave hands focus to the first button when it goes, at the end of the
            // transition: keep it here until then.
            repeat(15) {
                if (!focused) runCatching { focus.requestFocus() }
                delay(100)
            }
        }
    }
    return focusRequester(focus).onFocusChanged { focused = it.isFocused }
}

@Composable
private fun EpisodeRow(
    episode: IptvEpisode,
    first: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .focusReturn("episode-${episode.id}", first)
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .clickable {
                    WakanTvSession.opening("episode-${episode.id}")
                    onClick()
                }.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(Modifier.size(width = 112.dp, height = 63.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))) {
            TvImage(url = episode.image, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(Res.string.wakan_iptv_episode, episode.number, episode.title),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            episode.plot?.takeIf { it.isNotBlank() }?.let {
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

/** A film or an episode, full screen, with the usual controls; it starts again where it was left. */
@Composable
fun TvVodPlayerScreen(
    id: Long,
    episode: Boolean,
    extension: String?,
    title: String,
    subtitles: String?,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val account = remember { IptvAccounts.current() } ?: return
    val api = remember(account) { IptvApi(account) }
    var failed by remember { mutableStateOf(false) }
    FullscreenLandscape()
    // French subtitles from the internet, for films the provider gives without them.
    val internetSubs by produceState(emptyList<IptvSubtitle>(), subtitles) {
        wakanIptvLog(context, "subtitles ref=$subtitles")
        if (subtitles == null) return@produceState
        value =
            withContext(Dispatchers.IO) {
                runCatching { withTimeout(45_000) { IptvSubtitles.french(api, subtitles, title) { wakanIptvLog(context, it) } } }
                    .onFailure { wakanIptvLog(context, "subtitles failed: ${it::class.simpleName}") }
                    .getOrDefault(emptyList())
            }
        wakanIptvLog(context, "subtitles ref=$subtitles found=${value.size}")
    }
    val subLabels = (1..5).map { stringResource(Res.string.wakan_iptv_subtitle_label, it) }
    // The internet subtitles are rewritten for the speed the film plays at (a 25-image copy's subtitles
    // drift 4 % on a cinema-speed film) and moved by the user's shift, then read from files.
    var palFilm by remember { mutableStateOf(false) }
    var subShiftMs by remember { mutableLongStateOf(WakanSubtitleShift.of(id, episode)) }
    var chosenSub by remember { mutableStateOf<String?>(null) }
    // Set when this screen reloads the film with new subtitle files, so the chosen ones are put back.
    var reselectSub by remember { mutableStateOf(false) }
    val subFiles by produceState(emptyList<Pair<Uri, Int>>(), internetSubs, palFilm, subShiftMs) {
        value =
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "wakan-subs").apply { mkdirs() }
                val prefix = "${if (episode) "e" else "m"}$id-"
                dir.listFiles { file -> file.name.startsWith(prefix) }?.forEach(File::delete)
                val target = if (palFilm) IptvSubtitleTiming.PAL_FPS else IptvSubtitleTiming.FILM_FPS
                internetSubs.map { sub ->
                    val cues = IptvSubtitleTiming.retime(sub.cues, sub.fps ?: target, target, subShiftMs)
                    val file = File(dir, "$prefix${sub.number}-${target.toInt()}-$subShiftMs.srt")
                    file.writeText(IptvSubtitleTiming.toSrt(cues))
                    Uri.fromFile(file) to sub.number
                }
            }
        wakanIptvLog(context, "subtitles files=${value.size} pal=$palFilm shift=$subShiftMs")
    }
    var syncOpen by remember { mutableStateOf(false) }
    val playerConnection = LocalPlayerConnection.current
    LaunchedEffect(Unit) { if (playerConnection?.isPlaying?.value == true) playerConnection.togglePlayPause() }

    val player =
        remember {
            val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
                // Takes the sound from the music player (which pauses), even if the music starts later.
                .setAudioAttributes(wakanMovieAudio, true)
                .setRenderersFactory(wakanIptvRenderers(context))
                .build()
        }
    val url = remember { if (episode) api.episodeUrl(id, extension) else api.movieUrl(id, extension) }
    // Sent to the computer: it plays the film through the phone, which becomes its remote.
    val onPc by WakanPc.connected.collectAsState()
    val tvLabel = stringResource(Res.string.wakan_tv)
    // Where the computer was when it left: the phone goes on from there.
    var pcPosition by remember { mutableStateOf<Long?>(null) }
    // Sent to a TV: it plays the film itself; the phone is its remote, then goes on where the TV was.
    val onTv by WakanSend.tv.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(onPc, onTv, subFiles.takeIf { onTv == null && !onPc }) {
        onTv?.let { tv ->
            val start = if (player.playbackState == Player.STATE_IDLE) pcPosition ?: IptvResume.position(id, episode) else player.currentPosition
            val length = player.duration.takeIf { it > 0 } ?: 0
            player.stop()
            WakanSend.sendIptv(tv, IptvSendItem("vod:$id", title, live = false, urls = listOf(url), positionMs = { start }, durationMs = length))
            try {
                awaitCancellation()
            } finally {
                WakanIptvCast.state.value?.takeIf { it.key == "vod:$id" && it.positionMs > 0 }?.let {
                    pcPosition = it.positionMs
                    IptvResume.save(id, episode, it.positionMs, it.durationMs)
                }
            }
        }
        if (!onPc) {
            // Subtitles found once the film plays: it goes on from where it is, with them on offer.
            val position =
                pcPosition?.takeIf { player.playbackState == Player.STATE_IDLE }
                    ?: if (player.playbackState == Player.STATE_IDLE) IptvResume.position(id, episode) else player.currentPosition
            val item =
                MediaItem
                    .Builder()
                    .setUri(url)
                    .setSubtitleConfigurations(
                        subFiles.map { (uri, number) ->
                            MediaItem.SubtitleConfiguration
                                .Builder(uri)
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                // No language: the player never turns them on by itself; see below.
                                .setLabel(subLabels.getOrElse(number - 1) { subLabels.last() })
                                .setId("wakan-sub-$number")
                                .build()
                        },
                    ).build()
            reselectSub = chosenSub != null
            player.setMediaItem(item, position)
            player.playWhenReady = true
            player.prepare()
            return@LaunchedEffect
        }
        val start = if (player.playbackState == Player.STATE_IDLE) pcPosition ?: IptvResume.position(id, episode) else player.currentPosition
        player.stop()
        val stream = WakanPc.Media("vod:$id", url, url.substringBefore('?').endsWith(".m3u8"), live = false, title, tvLabel, start)
        WakanPc.report.value = null
        WakanPc.mediaPlaying.value = true
        WakanPc.media.value = stream
        try {
            awaitCancellation()
        } finally {
            WakanPc.report.value?.takeIf { it.positionMs > 0 }?.let {
                pcPosition = it.positionMs
                IptvResume.save(id, episode, it.positionMs, it.durationMs)
            }
            WakanPc.media.compareAndSet(stream, null)
        }
    }
    TvTogetherEffect(
        player = player,
        target = WakanTvTogether.Target.Vod(id, episode, extension),
        title = title,
        subtitle = stringResource(Res.string.wakan_tv),
        thumbnail = null,
    )
    // Shown at once when no voice is in French and the film has no French subtitles of its own; otherwise
    // left in the subtitles button. Decided once per film, so the user's own choice then stays.
    var subsDecided by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    failed = true
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) failed = false
                }

                override fun onTracksChanged(tracks: Tracks) {
                    val groups = tracks.groups
                    // A European copy plays at 25 images a second: the subtitles are timed for it then.
                    groups
                        .firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                        ?.getTrackFormat(0)
                        ?.frameRate
                        ?.takeIf { it > 0 }
                        ?.let { palFilm = abs(it - 25f) < 0.5f }
                    val internetGroups =
                        groups.filter { it.type == C.TRACK_TYPE_TEXT && it.getTrackFormat(0).id?.contains("wakan-sub-") == true }
                    if (internetGroups.isNotEmpty()) {
                        val selectedSub = internetGroups.firstOrNull { it.isSelected }
                        val again = if (reselectSub) internetGroups.firstOrNull { it.getTrackFormat(0).id == chosenSub } else null
                        when {
                            selectedSub != null -> {
                                chosenSub = selectedSub.getTrackFormat(0).id
                                reselectSub = false
                            }

                            // Reloaded by this screen with retimed files: the subtitles chosen stay on.
                            again != null -> {
                                reselectSub = false
                                player.trackSelectionParameters =
                                    player.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(again.mediaTrackGroup, 0))
                                        .build()
                            }

                            // The user turned them off or chose the film's own.
                            subsDecided -> {
                                chosenSub = null
                            }
                        }
                    }
                    if (subsDecided) return
                    val internet = groups.firstOrNull { group -> group.type == C.TRACK_TYPE_TEXT && group.getTrackFormat(0).id?.contains("wakan-sub-") == true }
                    if (internet == null) return
                    subsDecided = true
                    fun isFrench(language: String?) = language?.lowercase()?.let { it.startsWith("fr") || it == "fre" || it == "fra" } == true
                    val audio = groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group -> (0 until group.length).map { group.getTrackFormat(it).language } }
                    val ownText = groups.filter { it.type == C.TRACK_TYPE_TEXT && it != internet }.flatMap { group -> (0 until group.length).map { group.getTrackFormat(it).language } }
                    val foreign = audio.isNotEmpty() && audio.none(::isFrench) && audio.any { it != null && it != C.LANGUAGE_UNDETERMINED }
                    wakanIptvLog(context, "subtitles audio=$audio text=$ownText auto=${foreign && ownText.none(::isFrench)}")
                    if (foreign && ownText.none(::isFrench)) {
                        player.trackSelectionParameters =
                            player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(internet.mediaTrackGroup, 0))
                                .build()
                    }
                }
            }
        player.addListener(listener)
        onDispose {
            if (player.playbackState !=
                Player.STATE_IDLE
            ) {
                IptvResume.save(id, episode, player.currentPosition, player.duration.coerceAtLeast(0))
            }
            player.removeListener(listener)
            player.release()
        }
    }
    // Saved along the way too, in case the app is closed while it plays.
    LaunchedEffect(player) {
        while (true) {
            delay(30_000)
            // A computer still on "click to start" reports 0: that must not wipe the place the film was left at.
            val pc = WakanPc.report.value?.takeIf { WakanPc.media.value?.key == "vod:$id" && it.positionMs > 0 }
            val tv = WakanIptvCast.state.value?.takeIf { it.key == "vod:$id" && it.positionMs > 0 }
            when {
                tv != null -> {
                    IptvResume.save(id, episode, tv.positionMs, tv.durationMs)
                }

                pc != null -> {
                    IptvResume.save(id, episode, pc.positionMs, pc.durationMs)
                }

                player.playbackState != Player.STATE_IDLE -> {
                    IptvResume.save(
                        id,
                        episode,
                        player.currentPosition,
                        player.duration.coerceAtLeast(0),
                    )
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (onTv != null) {
            TvRemoteOverlay(
                title = title,
                seekable = true,
                onBackToPhone = { at ->
                    if (at > 0) pcPosition = at
                    scope.launch { WakanSend.backToPhone() }
                },
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (onPc) {
            PcRemoteOverlay(title = title, seekable = true, modifier = Modifier.align(Alignment.Center))
        } else {
            AndroidView(
                factory = {
                    object : PlayerView(it) {
                        private var heldOk = false

                        // The timing button on screen is for touch (OK belongs to the controls): from a remote,
                        // the menu or subtitles key, or OK held down, opens it while internet subtitles show.
                        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                            val confirm = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER
                            // Its release may have gone to the dialog: a new press starts afresh.
                            if (confirm && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) heldOk = false
                            if (confirm && heldOk && event.action == KeyEvent.ACTION_UP) {
                                heldOk = false
                                // Let go without clicking the control under the focus.
                                return super.dispatchKeyEvent(KeyEvent.changeFlags(event, event.flags or KeyEvent.FLAG_CANCELED))
                            }
                            if (chosenSub == null) return super.dispatchKeyEvent(event)
                            when {
                                event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_CAPTIONS -> {
                                    if (event.action == KeyEvent.ACTION_UP) syncOpen = true
                                    return true
                                }

                                confirm && event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 -> {
                                    if (!heldOk) syncOpen = true
                                    heldOk = true
                                    return true
                                }
                            }
                            return super.dispatchKeyEvent(event)
                        }
                    }.apply {
                        useController = true
                        // The subtitles button: off, the film's own, or the French ones found on the internet.
                        setShowSubtitleButton(true)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        this.player = player
                        // The remote drives the controls as soon as the film opens.
                        isFocusable = true
                        post { requestFocus() }
                    }
                },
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
        // For touch only: the remote has its own back key, and OK belongs to the player's controls.
        IconButton(onClick = onNavigateBack, modifier = Modifier.align(Alignment.TopStart).focusProperties { canFocus = false }) {
            Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back), tint = Color.White)
        }
        // Subtitle timing, while internet subtitles are shown.
        if (chosenSub != null && onTv == null && !onPc) {
            IconButton(
                onClick = { syncOpen = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 48.dp).focusProperties { canFocus = false },
            ) {
                Icon(MetrolistIcons.Default.ClosedCaption, contentDescription = stringResource(Res.string.wakan_sub_sync_title), tint = Color.White)
            }
        }
        if (syncOpen) {
            SubtitleSyncDialog(
                shiftMs = subShiftMs,
                onDone = { shift ->
                    syncOpen = false
                    if (shift != subShiftMs) {
                        WakanSubtitleShift.set(id, episode, shift)
                        subShiftMs = shift
                    }
                },
            )
        }
        // "Send to": the PC screen or a TV.
        IconButton(
            onClick = { WakanSend.open(WakanSend.Iptv(somethingOpen = true)) },
            modifier = Modifier.align(Alignment.TopEnd).focusProperties { canFocus = false },
        ) {
            Icon(
                if (onTv != null || onPc) MetrolistIcons.Filled.Cast else MetrolistIcons.Outlined.Cast,
                contentDescription = stringResource(Res.string.wakan_send_title),
                tint = Color.White,
            )
        }
    }
}

/** The shift chosen for each film's internet subtitles, kept while the app runs. */
private object WakanSubtitleShift {
    private val shifts = HashMap<String, Long>()

    fun of(
        id: Long,
        episode: Boolean,
    ): Long = shifts["$episode:$id"] ?: 0L

    fun set(
        id: Long,
        episode: Boolean,
        shiftMs: Long,
    ) {
        shifts["$episode:$id"] = shiftMs
    }
}

/** Moves the subtitles earlier or later by half seconds; applied when closed (the film reloads once). */
@Composable
private fun SubtitleSyncDialog(
    shiftMs: Long,
    onDone: (Long) -> Unit,
) {
    var shift by remember { mutableLongStateOf(shiftMs) }
    AlertDialog(
        onDismissRequest = { onDone(shift) },
        title = { Text(stringResource(Res.string.wakan_sub_sync_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.wakan_sub_sync_desc), style = MaterialTheme.typography.bodyMedium)
                val seconds = (if (shift > 0) "+" else "") + String.format(Locale.getDefault(), "%.1f", shift / 1000.0)
                Text(
                    stringResource(Res.string.wakan_sub_sync_value, seconds),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    FilledTonalButton(onClick = { shift -= SUB_SHIFT_STEP_MS }) { Text(stringResource(Res.string.wakan_sub_sync_earlier)) }
                    FilledTonalButton(onClick = { shift += SUB_SHIFT_STEP_MS }) { Text(stringResource(Res.string.wakan_sub_sync_later)) }
                }
                if (shift != 0L) {
                    TextButton(onClick = { shift = 0 }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(Res.string.wakan_sub_sync_reset))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(shift) }) { Text(stringResource(Res.string.close)) } },
    )
}

private const val SUB_SHIFT_STEP_MS = 500L

/** An actor: their photo and the films and series of the subscription they play in. */
@Composable
fun TvActorScreen(
    name: String,
    onNavigateBack: () -> Unit,
    onOpenShow: (IptvShow) -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    val language = remember { Locale.getDefault().language }
    val context = LocalContext.current
    val result by produceState<Pair<IptvActor?, List<IptvShow>>?>(null, name) {
        // Each step apart: Wikidata out of reach still leaves the cast lists of series to search.
        val actor =
            runCatching { IptvActors.find(name, language) }
                .onFailure { wakanIptvLog(context, "actor lookup failed: ${it::class.simpleName}") }
                .getOrNull()
        val shows =
            runCatching {
                val countries = IptvVod.chosenCountries(IptvLive.chosenCountries(IptvLive.catalog(account)))
                val catalogs = listOf(IptvVod.movies(account), IptvVod.series(account))
                // Both whole catalogs are gone through: not on the main thread.
                withContext(Dispatchers.Default) {
                    catalogs.flatMap { catalog -> IptvVod.visibleShows(catalog, IptvVod.visibleShelves(catalog, countries), countries) }
                }
            }.onFailure { wakanIptvLog(context, "actor catalog failed: ${it::class.simpleName}") }
                .getOrDefault(emptyList())
        val found =
            withContext(Dispatchers.Default) {
                if (actor != null) IptvActors.matches(actor, shows) else shows.filter { it.cast?.contains(name, ignoreCase = true) == true }
            }
        wakanIptvLog(context, "actor works=${actor?.workCount} searched=${shows.size} found=${found.size} lang=$language")
        value = actor to found
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The remote has its own Back: on a TV, OK on a first-focused arrow would just close the page.
            val onTv = LocalIsTv.current
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusProperties { canFocus = !onTv }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        val loaded = result
        if (loaded == null) {
            WakanLoading()
            return@Column
        }
        val (actor, shows) = loaded
        PosterGrid(shows, onOpenShow, 0.dp, showEmpty = false) {
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actor?.photo?.let { photo ->
                    Box(Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        TvImage(url = photo, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                when {
                    actor == null && shows.isEmpty() -> Text(stringResource(Res.string.wakan_iptv_actor_unknown))
                    shows.isEmpty() -> Text(stringResource(Res.string.wakan_iptv_actor_none))
                }
            }
        }
    }
}
