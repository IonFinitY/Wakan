/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import androidx.compose.ui.graphics.vector.ImageVector
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.ui.platform.LocalConfiguration
import com.metrolist.shared.ui.LocalIsTv
import androidx.compose.ui.platform.LocalContext
import com.metrolist.shared.generated.resources.wakan_iptv_next
import java.util.Date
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import com.metrolist.shared.generated.resources.wakan_iptv_add_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_remove_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_favorites
import com.metrolist.shared.generated.resources.wakan_iptv_favorites_empty
import com.metrolist.shared.generated.resources.wakan_iptv_loading_error
import com.metrolist.shared.generated.resources.wakan_iptv_theme_cinema
import com.metrolist.shared.generated.resources.wakan_iptv_theme_docs
import com.metrolist.shared.generated.resources.wakan_iptv_theme_general
import com.metrolist.shared.generated.resources.wakan_iptv_theme_kids
import com.metrolist.shared.generated.resources.wakan_iptv_theme_music
import com.metrolist.shared.generated.resources.wakan_iptv_theme_news
import com.metrolist.shared.generated.resources.wakan_iptv_theme_other
import com.metrolist.shared.generated.resources.wakan_iptv_theme_sport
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

    /** The guide's theme, kept while the app runs; null until the user picks one. */
    internal var liveFilter by mutableStateOf<TvFilter?>(null)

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

internal sealed interface TvFilter {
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
    WakanPartTitle(
        title = title,
        tabs = remember { TvSectionTab.entries.map { WakanPartTab(it.label, it.icon) } },
        selected = WakanTvSession.tab.ordinal,
        onSelect = { WakanTvSession.tab = TvSectionTab.entries[it] },
        tabModifier = Modifier.focusProperties { if (WakanTvSession.contentFocusAttached) down = WakanTvSession.contentFocus },
    )
}

/** The TV tab: live channels, films or series, as chosen in the app bar. */
@Composable
fun TvScreen(
    onOpenChannel: (IptvChannel) -> Unit,
    onOpenShow: (IptvShow) -> Unit,
    onOpenSetup: () -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    // A day-old copy is updated on its own, in the background.
    LaunchedEffect(account) {
        // Read from disk away from the main thread; each section's presence is then known in memory.
        val stale =
            withContext(Dispatchers.IO) {
                IptvSection.entries.forEach { IptvCatalogs.has(it) }
                IptvCatalogs.isStale()
            }
        if (stale) IptvUpdater.start(account)
    }
    Column(Modifier.fillMaxSize().padding(top = tabContentTopPadding())) {
        CompositionLocalProvider(LocalTvOpenSetup provides onOpenSetup) {
            when (WakanTvSession.tab) {
                TvSectionTab.LIVE -> TvLiveContent(onOpenChannel)
                TvSectionTab.MOVIES -> TvVodContent(series = false, onOpenShow = onOpenShow)
                TvSectionTab.SERIES -> TvVodContent(series = true, onOpenShow = onOpenShow)
            }
        }
    }
}

/**
 * The line over the list: its filters, and the lists' update while it runs. With [nothingBelow] (an empty
 * list), Down stays here rather than jumping to the side menu.
 */
@Composable
internal fun TvFilterBar(
    nothingBelow: Boolean = false,
    filters: @Composable (Modifier) -> Unit,
) {
    DisposableEffect(Unit) {
        WakanTvSession.contentFocusAttached = true
        onDispose { WakanTvSession.contentFocusAttached = false }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .focusRequester(WakanTvSession.contentFocus)
                .focusProperties {
                    onExit = { if (nothingBelow && requestedFocusDirection == FocusDirection.Down) cancelFocusChange() }
                }.focusGroup(),
    ) {
        filters(Modifier.weight(1f))
        // The lists update on their own once a day; updating by hand and the subscription are in Wakan's
        // settings. Only an update running shows here.
        val running by IptvUpdater.step.collectAsState()
        if (running != null) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp)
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
        var languageVersion by remember { mutableIntStateOf(0) }
        val channels = remember(data, languageVersion) { IptvLive.visible(data) }
        val chosenLanguages = remember(data, languageVersion) { IptvLive.chosenCountries(data) }
        // A guide by themes, one at a time: favourites, then the themes in the order people look for them.
        val themes = remember(channels) { IptvTheme.entries.filter { theme -> channels.any { it.theme == theme } } }
        val filters = remember(themes) { listOf<TvFilter>(TvFilter.Favorites) + themes.map { TvFilter.Theme(it) } }
        val favorites =
            remember(channels, favoritesVersion) {
                val byKey = channels.associateBy { it.key }
                IptvLive.favorites().mapNotNull { byKey[it] }
            }
        // Favourites first when there are some, otherwise the general channels.
        val filter =
            WakanTvSession.liveFilter?.takeIf { it in filters }
                ?: if (favorites.isNotEmpty()) TvFilter.Favorites else filters.getOrElse(1) { TvFilter.Favorites }
        val list =
            remember(channels, filter, favorites) {
                when (filter) {
                    is TvFilter.Theme -> channels.filter { it.theme == filter.theme }
                    else -> favorites
                }
            }
        val resume = rememberWakanResume(WakanResumePart.TV)
        TvFilterBar(nothingBelow = list.isEmpty() && resume.items.isEmpty()) { modifier ->
            Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                ChipShelf(
                    options = filters,
                    selectedOption = filter,
                    onSelectionChange = { if (it != null) WakanTvSession.liveFilter = it },
                    label = {
                        when (it) {
                            is TvFilter.Theme -> stringResource(it.theme.label)
                            else -> stringResource(Res.string.wakan_iptv_favorites)
                        }
                    },
                    selectionRequired = true,
                    modifier = Modifier.weight(1f),
                )
                // The channels' language: the app's own (French) by default, first in the list.
                TvLanguageChip(
                    languages = remember(data) { IptvLive.languages(data) },
                    chosen = chosenLanguages,
                    followsChannels = false,
                    onChoose = {
                        IptvLive.setChosenCountries(it)
                        languageVersion++
                    },
                    offerChannels = false,
                )
            }
        }
        val columns = if (LocalConfiguration.current.screenWidthDp >= 600 && !LocalIsTv.current) 2 else 1
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
        ) {
            if (filter == TvFilter.Favorites) {
                wakanResumeShelf(resume)
                if (list.isEmpty()) {
                    item(key = "favorites-empty") {
                        Text(
                            stringResource(Res.string.wakan_iptv_favorites_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                        )
                    }
                }
            }
            // A wide screen (a phone on its side, a tablet) shows the guide on two columns.
            items(list.chunked(columns), key = { row -> row.first().key }) { row ->
                Row {
                    row.forEach { channel ->
                        TvChannelRow(
                            channel = channel,
                            onClick = {
                                WakanTvSession.zapList = list
                                WakanTvSession.opening("channel-${channel.key}")
                                onOpenChannel(channel)
                            },
                            onLongClick = {
                                IptvLive.toggleFavorite(channel)
                                favoritesVersion++
                            },
                            favorite = channel in favorites,
                            onToggleFavorite = {
                                IptvLive.toggleFavorite(channel)
                                favoritesVersion++
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** A channel line, as in a TV guide: logo and name, what it shows now with how far along it is, and what comes next. */
@Composable
internal fun TvChannelRow(
    channel: IptvChannel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    favorite: Boolean = false,
    // Shown as a star at the end of the line: one tap, where the long press could not be guessed.
    onToggleFavorite: (() -> Unit)? = null,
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(width = 76.dp, height = 48.dp).background(LogoBackground, RoundedCornerShape(8.dp)),
        ) {
            if (channel.logo != null) {
                TvImage(url = channel.logo, modifier = Modifier.fillMaxSize().padding(4.dp))
            } else {
                Text(channel.name.take(3), style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    channel.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (favorite && onToggleFavorite == null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(MetrolistIcons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }
            programs?.let { GuideLines(it) }
        }
        if (onToggleFavorite != null) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.tvFocusHighlight(CircleShape)) {
                Icon(
                    if (favorite) MetrolistIcons.Filled.Star else MetrolistIcons.Outlined.Star,
                    contentDescription = stringResource(if (favorite) Res.string.wakan_iptv_remove_favorite else Res.string.wakan_iptv_add_favorite),
                    tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** What a channel shows now, with how far along it is, and what comes next with its time. */
@Composable
private fun GuideLines(programs: List<IptvProgram>) {
    val context = LocalContext.current
    val timeFormat = remember(context) { DateFormat.getTimeFormat(context) }
    val now = Clock.System.now().toEpochMilliseconds()
    val current = programs.firstOrNull { now in it.startMs until it.endMs } ?: programs.firstOrNull { it.endMs > now }
    val next = current?.let { shown -> programs.firstOrNull { it.startMs >= shown.endMs } }
    if (current == null) return
    Text(
        current.title,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (now in current.startMs..current.endMs) {
        val span = (current.endMs - current.startMs).coerceAtLeast(1)
        LinearProgressIndicator(
            progress = { (now - current.startMs).toFloat() / span },
            modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth(0.7f).height(3.dp),
        )
    }
    if (next != null) {
        Text(
            stringResource(Res.string.wakan_iptv_next, timeFormat.format(Date(next.startMs)) + " " + next.title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val LogoBackground = Color(0x14808080)
