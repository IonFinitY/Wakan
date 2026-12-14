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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_iptv_add_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_director
import com.metrolist.shared.generated.resources.wakan_iptv_episodes_error
import com.metrolist.shared.generated.resources.wakan_iptv_no_episodes
import com.metrolist.shared.generated.resources.wakan_iptv_play
import com.metrolist.shared.generated.resources.wakan_iptv_remove_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_resume_at
import com.metrolist.shared.generated.resources.wakan_iptv_season
import com.metrolist.shared.generated.resources.wakan_iptv_show_error
import com.metrolist.shared.generated.resources.wakan_iptv_show_gone
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.ChipShelf
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.utils.formatDuration
import com.metrolist.shared.wakan.LocalWakanTvFocusMemory
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvDetails
import com.metrolist.shared.wakan.iptv.IptvEpisode
import com.metrolist.shared.wakan.iptv.IptvResume
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvSubtitles
import com.metrolist.shared.wakan.iptv.IptvVod
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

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
    var attempt by remember { mutableIntStateOf(0) }
    // Null while loading; a failure, or a title gone from the lists since the last update, says so.
    val found by produceState<Result<IptvShow?>?>(null, id, series, attempt) {
        value = null
        value = runCatching { if (series) IptvVod.series(account) else IptvVod.movies(account) }.map { catalog -> catalog.shows.firstOrNull { it.id == id } }
    }
    val show = found?.getOrNull()
    val details by produceState<IptvDetails?>(null, id, series, attempt) {
        if (!series) value = runCatching { api.movieInfo(id) }.getOrNull()
    }
    // Null while loading; a failure offers to try again rather than showing no season.
    val loadedEpisodes by produceState<Result<List<IptvEpisode>>?>(null, id, series, attempt) {
        value = null
        if (series) value = runCatching { api.seriesEpisodes(id) }
    }
    val episodes = loadedEpisodes?.getOrNull()
    var season by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    // Episodes left part way by an older version saved no series: now known, they join the "Continue" list.
    LaunchedEffect(show, episodes) {
        val current = show ?: return@LaunchedEffect
        val list = episodes ?: return@LaunchedEffect
        val undescribed = IptvResume.entries().filter { it.episode && it.info == null }.map { it.id }.toSet()
        list.filter { it.id in undescribed }.forEach { episode ->
            IptvResume.describe(
                episode.id,
                true,
                IptvResume.Info(
                    "${current.title} · ${episode.label}",
                    episode.extension,
                    IptvSubtitles.Ref.episode(id, episode.season, episode.number, current.year),
                ),
            )
        }
    }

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
            item(key = "loading") {
                when {
                    found == null -> WakanLoading()
                    found?.isFailure == true -> WakanRetry(stringResource(Res.string.wakan_iptv_show_error)) { attempt++ }
                    else -> WakanMessage(stringResource(Res.string.wakan_iptv_show_gone))
                }
            }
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
                        url = current.poster ?: details?.poster,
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
                            // Back from an actor's page, the remote lands on that actor, not here.
                            modifier =
                                Modifier
                                    .focusReturn("play-${current.id}", first = remember { !WakanTvSession.returningAny("actor-${current.id}-") })
                                    .tvFocusHighlight(RoundedCornerShape(20.dp)),
                        ) {
                            Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            // Started before: where it stands, from the player still open or the place saved.
                            val playingHere = (WakanTvPlaying.route as? Screen.TvVodPlayer)?.takeIf { it.id == current.id && !it.episode }
                            val resumeMs =
                                remember(current.id, playingHere) {
                                    playingHere?.let { WakanTvPlaying.player?.currentPosition } ?: IptvResume.position(current.id, false)
                                }
                            Text(
                                if (resumeMs > 0) {
                                    stringResource(Res.string.wakan_iptv_resume_at, formatDuration(resumeMs))
                                } else {
                                    stringResource(Res.string.wakan_iptv_play)
                                },
                            )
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
                                onClick = {
                                    WakanTvSession.opening("actor-${current.id}-$name")
                                    onOpenActor(name)
                                },
                                label = { Text(name) },
                                leadingIcon = {
                                    Icon(
                                        MetrolistIcons.Filled.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                modifier = Modifier.focusReturn("actor-${current.id}-$name").tvFocusHighlight(RoundedCornerShape(8.dp)),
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
            if (loadedEpisodes == null) {
                item(key = "episodes-loading") { WakanLoading() }
            } else if (list == null) {
                item(key = "episodes-error") { WakanRetry(stringResource(Res.string.wakan_iptv_episodes_error)) { attempt++ } }
            } else if (list.isEmpty()) {
                item(key = "episodes-none") { WakanMessage(stringResource(Res.string.wakan_iptv_no_episodes)) }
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
                            // The series' name too: the "Continue" list and the player show it with the episode.
                            "${current.title} · ${episode.label}",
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
internal fun Modifier.focusReturn(
    key: String,
    first: Boolean = false,
): Modifier {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // Once the user presses a key here, where the focus goes is theirs.
    var moved by remember { mutableStateOf(false) }
    val memory = LocalWakanTvFocusMemory.current
    LaunchedEffect(key) {
        val returning = WakanTvSession.returningTo(key)
        // Back on the sheet, the element named here (the episode now playing) wins over the one the screen
        // remembered; a mere first focus gives way to it.
        if (returning) {
            memory?.moved()
        } else if (memory?.restoring == true) {
            return@LaunchedEffect
        }
        if (returning || first) {
            // The screen we leave hands focus to the first button when it goes, at the end of the
            // transition: keep it here until then.
            repeat(15) {
                if (moved) return@LaunchedEffect
                if (!focused) runCatching { focus.requestFocus() }
                delay(100)
            }
        }
    }
    return focusRequester(focus)
        .onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent {
            // A key pressed here, not the end of the one that opened the screen.
            if (it.type == KeyEventType.KeyDown) moved = true
            false
        }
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
                episode.label,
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
