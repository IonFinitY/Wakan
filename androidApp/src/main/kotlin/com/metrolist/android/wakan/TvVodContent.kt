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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_all
import com.metrolist.shared.generated.resources.wakan_iptv_continue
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
import com.metrolist.shared.generated.resources.wakan_iptv_recently_added
import com.metrolist.shared.generated.resources.wakan_iptv_search_actor
import com.metrolist.shared.generated.resources.wakan_iptv_vod_search_hint
import com.metrolist.shared.generated.resources.wakan_retry
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.ChipShelf
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvActors
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvGenre
import com.metrolist.shared.wakan.iptv.IptvLive
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvShelf
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvUpdater
import com.metrolist.shared.wakan.iptv.IptvVod
import com.metrolist.shared.wakan.iptv.IptvVodCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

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
internal fun iptvLanguageName(code: String): String {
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
internal fun PosterGrid(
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
