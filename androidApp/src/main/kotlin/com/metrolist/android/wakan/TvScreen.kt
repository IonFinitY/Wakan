/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import androidx.compose.ui.graphics.vector.ImageVector
import com.metrolist.shared.generated.resources.close
import android.text.format.DateUtils
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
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

    /** Live, films or series: chosen in the app bar, shown by the TV tab. */
    internal var tab by mutableStateOf(TvSectionTab.LIVE)

    /** The line under the app bar, where the remote goes down to from the tabs. */
    internal val contentFocus = FocusRequester()
    internal var contentFocusAttached by mutableStateOf(false)

    // What the user opened, one level inside the other (poster, then Play), for the remote to land
    // on each again on the way back.
    private val opened = ArrayDeque<String>()

    internal fun opening(key: String) {
        opened.remove(key)
        opened.addLast(key)
        while (opened.size > 4) opened.removeFirst()
    }

    /** True once, when the screen holding [key] shows again after the user opened it. */
    internal fun returningTo(key: String): Boolean = opened.remove(key)

    internal fun returningAny(prefix: String): Boolean = opened.any { it.startsWith(prefix) }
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

internal val LocalTvOpenSetup = staticCompositionLocalOf<() -> Unit> { {} }

internal enum class TvSectionTab(
    val label: StringResource,
    val icon: ImageVector,
) {
    LIVE(Res.string.wakan_iptv_live, MetrolistIcons.Filled.Tv),
    MOVIES(Res.string.wakan_iptv_movies, MetrolistIcons.Filled.Movie),
    SERIES(Res.string.wakan_iptv_series, MetrolistIcons.AutoMirrored.Filled.PlaylistPlay),
}

/** The app bar's title on the TV tab: "TV" and, beside it, live, films and series. */
@Composable
fun WakanTvTitle(title: String) {
    // Upright phones lack the room: the other two keep only their icon.
    val narrow = LocalConfiguration.current.screenWidthDp < 600
    val titleStyle = MaterialTheme.typography.titleLargeEmphasized
    val labelStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val selectedLabel = stringResource(WakanTvSession.tab.label)
    BoxWithConstraints {
        // With many buttons beside it on a small phone, "TV" goes first, then the chosen tab's word: the icons all stay.
        fun width(
            text: String,
            style: TextStyle,
        ) = with(density) {
            measurer
                .measure(text, style, maxLines = 1)
                .size.width
                .toDp()
        }
        val chips = (12.dp * 2 + 18.dp) * TvSectionTab.entries.size + 6.dp * (TvSectionTab.entries.size - 1)
        val withLabel = chips + 6.dp + width(selectedLabel, labelStyle)
        val showTitle = !narrow || maxWidth >= withLabel + 16.dp + width(title, titleStyle)
        val showLabel = !narrow || maxWidth >= withLabel
        TvTitleRow(title, titleStyle, labelStyle, narrow, showTitle, showLabel)
    }
}

@Composable
private fun TvTitleRow(
    title: String,
    titleStyle: TextStyle,
    labelStyle: TextStyle,
    narrow: Boolean,
    showTitle: Boolean,
    showLabel: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTitle) Text(title, style = titleStyle, maxLines = 1, modifier = Modifier.padding(end = 10.dp))
        TvSectionTab.entries.forEach { tab ->
            val selected = WakanTvSession.tab == tab
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .focusProperties { if (WakanTvSession.contentFocusAttached) down = WakanTvSession.contentFocus }
                        .tvFocusHighlight(RoundedCornerShape(50))
                        .clickable { WakanTvSession.tab = tab }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                val color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                val label = stringResource(tab.label)
                Icon(tab.icon, contentDescription = label, tint = color, modifier = Modifier.size(18.dp))
                if ((selected && showLabel) || !narrow) {
                    Spacer(Modifier.width(6.dp))
                    Text(label, color = color, style = labelStyle, maxLines = 1)
                }
            }
        }
    }
}

/** The TV tab: live channels, films or series, as chosen in the app bar. */
@Composable
fun TvScreen(
    onOpenChannel: (IptvChannel) -> Unit,
    onOpenShow: (IptvShow) -> Unit,
    onOpenActor: (String) -> Unit,
    onOpenSetup: () -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    // A day-old copy is updated on its own, in the background.
    LaunchedEffect(account) { if (IptvCatalogs.isStale()) IptvUpdater.start(account) }
    Column(Modifier.fillMaxSize().padding(top = tabContentTopPadding())) {
        CompositionLocalProvider(LocalTvOpenSetup provides onOpenSetup) {
            when (WakanTvSession.tab) {
                TvSectionTab.LIVE -> TvLiveContent(onOpenChannel)
                TvSectionTab.MOVIES -> TvVodContent(series = false, onOpenShow = onOpenShow, onOpenActor = onOpenActor)
                TvSectionTab.SERIES -> TvVodContent(series = true, onOpenShow = onOpenShow, onOpenActor = onOpenActor)
            }
        }
    }
}

/**
 * The line over the list: filters, when the lists were updated, and search. Searching turns it into
 * the search field; it stays at the top so the keyboard never covers it.
 */
@Composable
internal fun TvFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    filters: @Composable (Modifier) -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    var searching by rememberSaveable { mutableStateOf(false) }
    if (searching || query.isNotBlank()) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(hint) },
            singleLine = true,
            leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = {
                    onQueryChange("")
                    searching = false
                }) { Icon(MetrolistIcons.Filled.Close, contentDescription = stringResource(Res.string.close)) }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
        )
        return
    }
    DisposableEffect(Unit) {
        WakanTvSession.contentFocusAttached = true
        onDispose { WakanTvSession.contentFocusAttached = false }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.focusRequester(WakanTvSession.contentFocus).focusGroup(),
    ) {
        filters(Modifier.weight(1f))
        TvUpdateBar(account)
        IconButton(onClick = { searching = true }, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(MetrolistIcons.Outlined.Search, contentDescription = hint)
        }
        // The subscription: change it, send it to a TV, or forget it.
        val openSetup = LocalTvOpenSetup.current
        IconButton(onClick = openSetup, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(MetrolistIcons.Outlined.Settings, contentDescription = stringResource(Res.string.wakan_iptv_setup_title))
        }
    }
}

/** "Updated 2 hours ago" and the update button, or what the update is doing while it runs. */
@Composable
private fun TvUpdateBar(
    account: IptvAccount,
    modifier: Modifier = Modifier,
) {
    val step by IptvUpdater.step.collectAsState()
    val failed by IptvUpdater.failed.collectAsState()
    val version by IptvUpdater.version.collectAsState()
    val running = step
    val updated = remember(version) { IptvCatalogs.updatedAt() }
    // Short: "1 hr. ago" beside the button; the steps and the failure are told by its description.
    val description =
        when {
            running != null ->
                stringResource(
                    when (running) {
                        IptvUpdateStep.LIVE -> Res.string.wakan_iptv_updating_live
                        IptvUpdateStep.MOVIES -> Res.string.wakan_iptv_updating_movies
                        IptvUpdateStep.SERIES -> Res.string.wakan_iptv_updating_series
                        IptvUpdateStep.GUIDE -> Res.string.wakan_iptv_updating_guide
                    },
                )
            failed -> stringResource(Res.string.wakan_iptv_update_failed)
            else -> stringResource(Res.string.wakan_iptv_update)
        }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (running == null && updated != null) {
            Text(
                DateUtils
                    .getRelativeTimeSpanString(updated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
                    .toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (running != null) {
            CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp)
        } else {
            IconButton(onClick = { IptvUpdater.start(account) }, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                Icon(
                    MetrolistIcons.Filled.Refresh,
                    contentDescription = description,
                    tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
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
                            val tnt = channels.filter { it.number != null }
                            if (tnt.isNotEmpty()) add(Res.string.wakan_iptv_tnt to tnt)
                            themes.forEach { theme ->
                                val inTheme = channels.filter { it.number == null && it.theme == theme }
                                if (inTheme.isNotEmpty()) add(theme.label to inTheme)
                            }
                        }
                }
            }
        val flat = remember(sections) { sections.flatMap { it.second }.distinctBy { it.key } }
        TvFilterBar(query = query, onQueryChange = { query = it }, hint = stringResource(Res.string.wakan_iptv_search_hint)) { modifier ->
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
                modifier = modifier,
            )
        }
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
                            WakanTvSession.opening("channel-${channel.key}")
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
        if (programs == null && account != null) {
            programs = IptvEpg.nowAndNext(account, channel)
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(channel.key) {
        if (onLongClick != null && WakanTvSession.returningTo("channel-${channel.key}")) {
            runCatching { focus.requestFocus() }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .focusRequester(focus)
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
    // What the show is about, so the user knows before switching to it.
    if (program.description.isNotBlank()) {
        Text(
            program.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (now in program.startMs..program.endMs) {
        LinearProgressIndicator(
            progress = { (now - program.startMs).toFloat() / span },
            modifier = Modifier.fillMaxWidth(0.6f).height(3.dp).padding(top = 2.dp),
        )
    }
}

private val LogoBackground = Color(0x14808080)
