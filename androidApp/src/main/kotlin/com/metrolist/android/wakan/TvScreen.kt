/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import android.text.format.DateUtils
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import com.metrolist.shared.generated.resources.wakan_iptv_live
import com.metrolist.shared.generated.resources.wakan_iptv_movies
import com.metrolist.shared.generated.resources.wakan_iptv_series
import com.metrolist.shared.generated.resources.wakan_iptv_update
import com.metrolist.shared.generated.resources.wakan_iptv_update_failed
import com.metrolist.shared.generated.resources.wakan_iptv_updated
import com.metrolist.shared.generated.resources.wakan_iptv_updating_guide
import com.metrolist.shared.generated.resources.wakan_iptv_updating_live
import com.metrolist.shared.generated.resources.wakan_iptv_updating_movies
import com.metrolist.shared.generated.resources.wakan_iptv_updating_series
import com.metrolist.shared.wakan.iptv.IptvAccount
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvUpdateStep
import com.metrolist.shared.wakan.iptv.IptvUpdater
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.ui.component.tabContentTopPadding
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_all
import com.metrolist.shared.generated.resources.wakan_iptv_favorites
import com.metrolist.shared.generated.resources.wakan_iptv_loading_error
import com.metrolist.shared.generated.resources.wakan_iptv_recents
import com.metrolist.shared.generated.resources.wakan_iptv_search_hint
import com.metrolist.shared.generated.resources.wakan_iptv_theme_cinema
import com.metrolist.shared.generated.resources.wakan_iptv_theme_docs
import com.metrolist.shared.generated.resources.wakan_iptv_theme_general
import com.metrolist.shared.generated.resources.wakan_iptv_theme_kids
import com.metrolist.shared.generated.resources.wakan_iptv_theme_music
import com.metrolist.shared.generated.resources.wakan_iptv_theme_news
import com.metrolist.shared.generated.resources.wakan_iptv_theme_other
import com.metrolist.shared.generated.resources.wakan_iptv_theme_sport
import com.metrolist.shared.generated.resources.wakan_iptv_tnt
import com.metrolist.shared.generated.resources.wakan_retry
import com.metrolist.shared.ui.components.ChipShelf
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvChannel
import com.metrolist.shared.wakan.iptv.IptvEpg
import com.metrolist.shared.wakan.iptv.IptvLive
import com.metrolist.shared.wakan.iptv.IptvLiveCatalog
import com.metrolist.shared.wakan.iptv.IptvProgram
import com.metrolist.shared.wakan.iptv.IptvTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** The channels the player zaps through: the list the user picked a channel from. */
object WakanTvSession {
    var zapList: List<IptvChannel> = emptyList()
}

internal val IptvTheme.label: StringResource
    get() =
        when (this) {
            IptvTheme.GENERAL -> Res.string.wakan_iptv_theme_general
            IptvTheme.NEWS -> Res.string.wakan_iptv_theme_news
            IptvTheme.SPORT -> Res.string.wakan_iptv_theme_sport
            IptvTheme.CINEMA -> Res.string.wakan_iptv_theme_cinema
            IptvTheme.KIDS -> Res.string.wakan_iptv_theme_kids
            IptvTheme.DOCS -> Res.string.wakan_iptv_theme_docs
            IptvTheme.MUSIC -> Res.string.wakan_iptv_theme_music
            IptvTheme.OTHER -> Res.string.wakan_iptv_theme_other
        }

private sealed interface TvFilter {
    data object All : TvFilter

    data object Favorites : TvFilter

    data class Theme(
        val theme: IptvTheme,
    ) : TvFilter
}

private enum class TvSectionTab(
    val label: StringResource,
) {
    LIVE(Res.string.wakan_iptv_live),
    MOVIES(Res.string.wakan_iptv_movies),
    SERIES(Res.string.wakan_iptv_series),
}

/** The TV tab: live channels, films and series, with when they were last updated. */
@Composable
fun TvScreen(
    onOpenChannel: (IptvChannel) -> Unit,
    onOpenShow: (IptvShow) -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    var tab by rememberSaveable { mutableStateOf(TvSectionTab.LIVE) }
    // A day-old copy is updated on its own, in the background.
    LaunchedEffect(account) { if (IptvCatalogs.isStale()) IptvUpdater.start(account) }
    Column(Modifier.fillMaxSize().padding(top = tabContentTopPadding())) {
        ChipShelf(
            options = TvSectionTab.entries,
            selectedOption = tab,
            onSelectionChange = { if (it != null) tab = it },
            label = { stringResource(it.label) },
            selectionRequired = true,
        )
        TvUpdateBar(account)
        when (tab) {
            TvSectionTab.LIVE -> TvLiveContent(onOpenChannel)
            TvSectionTab.MOVIES -> TvVodContent(series = false, onOpenShow = onOpenShow)
            TvSectionTab.SERIES -> TvVodContent(series = true, onOpenShow = onOpenShow)
        }
    }
}

/** "Updated 2 hours ago · Update", or what the update is doing while it runs. */
@Composable
private fun TvUpdateBar(account: IptvAccount) {
    val step by IptvUpdater.step.collectAsState()
    val failed by IptvUpdater.failed.collectAsState()
    val version by IptvUpdater.version.collectAsState()
    val running = step
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        if (running != null) {
            Text(
                stringResource(
                    when (running) {
                        IptvUpdateStep.LIVE -> Res.string.wakan_iptv_updating_live
                        IptvUpdateStep.MOVIES -> Res.string.wakan_iptv_updating_movies
                        IptvUpdateStep.SERIES -> Res.string.wakan_iptv_updating_series
                        IptvUpdateStep.GUIDE -> Res.string.wakan_iptv_updating_guide
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { (running.ordinal + 1f) / (IptvUpdateStep.entries.size + 1) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val updated = remember(version) { IptvCatalogs.updatedAt() }
            Text(
                text =
                    if (failed) {
                        stringResource(Res.string.wakan_iptv_update_failed)
                    } else {
                        updated?.let {
                            stringResource(
                                Res.string.wakan_iptv_updated,
                                DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().lowercase(),
                            )
                        }.orEmpty()
                    },
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { IptvUpdater.start(account) }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Icon(MetrolistIcons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.wakan_iptv_update))
            }
        }
    }
}

/** The live channels, one line each, grouped the way people look for them. */
@Composable
private fun TvLiveContent(onOpenChannel: (IptvChannel) -> Unit) {
    val account = remember { IptvAccounts.current() } ?: return
    val version by IptvUpdater.version.collectAsState()
    val step by IptvUpdater.step.collectAsState()
    val ready = step == null || IptvCatalogs.has(IptvSection.LIVE)
    var attempt by remember { mutableIntStateOf(0) }
    val catalog by produceState<Result<IptvLiveCatalog>?>(null, attempt, version, ready) {
        if (!ready) return@produceState
        value = runCatching { IptvLive.catalog(account) }
    }
    var filter by remember { mutableStateOf<TvFilter>(TvFilter.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesVersion by remember { mutableIntStateOf(0) }
    val bottomInset = LocalMiniPlayerBottomInset.current

    Column(Modifier.fillMaxSize()) {
        val loaded = catalog
        if (loaded == null) {
            WakanLoading()
            return@Column
        }
        val data =
            loaded.getOrElse {
                WakanMessage(
                    text = stringResource(Res.string.wakan_iptv_loading_error),
                    actionLabel = stringResource(Res.string.wakan_retry),
                    onAction = { attempt++ },
                )
                return@Column
            }
        val channels = remember(data) { IptvLive.visible(data) }
        val themes = remember(channels) { IptvTheme.entries.filter { theme -> channels.any { it.theme == theme } } }
        val filters = remember(themes) { listOf(TvFilter.All, TvFilter.Favorites) + themes.map { TvFilter.Theme(it) } }
        ChipShelf(
            options = filters,
            selectedOption = filter,
            onSelectionChange = { if (it != null) filter = it },
            label = {
                when (it) {
                    TvFilter.All -> stringResource(Res.string.wakan_iptv_all)
                    TvFilter.Favorites -> stringResource(Res.string.wakan_iptv_favorites)
                    is TvFilter.Theme -> stringResource(it.theme.label)
                }
            },
            selectionRequired = true,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(Res.string.wakan_iptv_search_hint)) },
            singleLine = true,
            leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        val sections: List<Pair<StringResource?, List<IptvChannel>>> =
            remember(channels, filter, query, favoritesVersion) {
                val byKey = channels.associateBy { it.key }
                val favorites = IptvLive.favorites().mapNotNull { byKey[it] }
                when {
                    query.isNotBlank() -> listOf(null to IptvLive.search(channels, query))
                    filter == TvFilter.Favorites -> listOf(null to favorites)
                    filter is TvFilter.Theme -> listOf(null to channels.filter { it.theme == (filter as TvFilter.Theme).theme })
                    else ->
                        buildList {
                            if (favorites.isNotEmpty()) add(Res.string.wakan_iptv_favorites to favorites)
                            val recents = IptvLive.recents().mapNotNull { byKey[it] }.take(8)
                            if (recents.isNotEmpty()) add(Res.string.wakan_iptv_recents to recents)
                            add(Res.string.wakan_iptv_tnt to channels.filter { it.number != null })
                            themes.forEach { theme ->
                                val inTheme = channels.filter { it.number == null && it.theme == theme }
                                if (inTheme.isNotEmpty()) add(theme.label to inTheme)
                            }
                        }
                }
            }
        val flat = remember(sections) { sections.flatMap { it.second }.distinctBy { it.key } }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
        ) {
            sections.forEachIndexed { index, (title, list) ->
                if (title != null) {
                    item(key = "title-$index") {
                        Text(
                            stringResource(title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                }
                items(list, key = { "$index-${it.key}" }) { channel ->
                    TvChannelRow(
                        channel = channel,
                        onClick = {
                            WakanTvSession.zapList = flat
                            onOpenChannel(channel)
                        },
                        onLongClick = {
                            IptvLive.toggleFavorite(channel)
                            favoritesVersion++
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** A channel line: its number, logo and name, and what it shows now with how far along it is. */
@Composable
internal fun TvChannelRow(
    channel: IptvChannel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    val account = remember { IptvAccounts.current() }
    var programs by remember(channel.key) { mutableStateOf(IptvEpg.cached(channel)) }
    LaunchedEffect(channel.key) {
        if (programs == null && account != null) programs = IptvEpg.nowAndNext(account, channel)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = channel.number?.toString().orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(28.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(width = 64.dp, height = 40.dp).background(LogoBackground, RoundedCornerShape(8.dp)),
        ) {
            if (channel.logo != null) {
                TvImage(url = channel.logo, modifier = Modifier.fillMaxSize().padding(4.dp))
            } else {
                Text(channel.name.take(3), style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            programs?.firstOrNull()?.let { now -> NowLine(now) }
        }
    }
}

@Composable
internal fun NowLine(program: IptvProgram) {
    val now = Clock.System.now().toEpochMilliseconds()
    val span = (program.endMs - program.startMs).coerceAtLeast(1)
    Text(
        program.title,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (now in program.startMs..program.endMs) {
        LinearProgressIndicator(
            progress = { (now - program.startMs).toFloat() / span },
            modifier = Modifier.fillMaxWidth(0.6f).height(3.dp).padding(top = 2.dp),
        )
    }
}

private val LogoBackground = Color(0x14808080)
