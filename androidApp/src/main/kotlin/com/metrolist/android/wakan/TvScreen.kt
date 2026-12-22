/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.ui.component.tabContentTopPadding
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.search
import com.metrolist.shared.generated.resources.wakan_iptv_add_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_family_close
import com.metrolist.shared.generated.resources.wakan_iptv_family_count
import com.metrolist.shared.generated.resources.wakan_iptv_favorites
import com.metrolist.shared.generated.resources.wakan_iptv_favorites_empty
import com.metrolist.shared.generated.resources.wakan_iptv_live
import com.metrolist.shared.generated.resources.wakan_iptv_loading_error
import com.metrolist.shared.generated.resources.wakan_iptv_movies
import com.metrolist.shared.generated.resources.wakan_iptv_next
import com.metrolist.shared.generated.resources.wakan_iptv_recents
import com.metrolist.shared.generated.resources.wakan_iptv_remove_favorite
import com.metrolist.shared.generated.resources.wakan_iptv_series
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import com.metrolist.shared.generated.resources.wakan_iptv_shelf_loops
import com.metrolist.shared.generated.resources.wakan_iptv_shelf_world_4k
import com.metrolist.shared.generated.resources.wakan_iptv_theme_cinema
import com.metrolist.shared.generated.resources.wakan_iptv_theme_docs
import com.metrolist.shared.generated.resources.wakan_iptv_theme_general
import com.metrolist.shared.generated.resources.wakan_iptv_theme_kids
import com.metrolist.shared.generated.resources.wakan_iptv_theme_music
import com.metrolist.shared.generated.resources.wakan_iptv_theme_news
import com.metrolist.shared.generated.resources.wakan_iptv_theme_other
import com.metrolist.shared.generated.resources.wakan_iptv_theme_sport
import com.metrolist.shared.generated.resources.wakan_iptv_update
import com.metrolist.shared.generated.resources.wakan_iptv_update_failed
import com.metrolist.shared.generated.resources.wakan_iptv_updated
import com.metrolist.shared.generated.resources.wakan_iptv_updating_guide
import com.metrolist.shared.generated.resources.wakan_iptv_updating_live
import com.metrolist.shared.generated.resources.wakan_iptv_updating_movies
import com.metrolist.shared.generated.resources.wakan_iptv_updating_series
import com.metrolist.shared.generated.resources.wakan_profile_line
import com.metrolist.shared.generated.resources.wakan_retry
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.ChipShelf
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.LocalNavigator
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvAccount
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvChannel
import com.metrolist.shared.wakan.iptv.IptvChannelShelf
import com.metrolist.shared.wakan.iptv.IptvEpg
import com.metrolist.shared.wakan.iptv.IptvFamilies
import com.metrolist.shared.wakan.iptv.IptvGuideLine
import com.metrolist.shared.wakan.iptv.IptvLive
import com.metrolist.shared.wakan.iptv.IptvLiveCatalog
import com.metrolist.shared.wakan.iptv.IptvProfiles
import com.metrolist.shared.wakan.iptv.IptvProgram
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvTheme
import com.metrolist.shared.wakan.iptv.IptvUpdateStep
import com.metrolist.shared.wakan.iptv.IptvUpdater
import com.metrolist.shared.wakan.link.WakanTvSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.key as keyed
import java.util.Date
import kotlin.time.Clock

/** The channels the player zaps through: the list the user picked a channel from. */
object WakanTvSession {
    var zapList: List<IptvChannel> = emptyList()

    /** Live, films or series: chosen in the app bar, shown by the TV tab. */
    internal var tab by mutableStateOf(TvSectionTab.LIVE)

    /** The guide's theme, kept while the app runs; null until the user picks one. */
    internal var liveFilter by mutableStateOf<TvFilter?>(null)

    /** The numbered family opened in the guide ("DISNEY+"), null on the guide itself. */
    internal var openFamily by mutableStateOf<String?>(null)

    /** The line under the app bar, where the remote goes down to from the tabs. */
    internal val contentFocus = FocusRequester()

    /** The family just closed: the remote comes back on its line. */
    internal var familyLeft: String? = null
    internal var contentFocusAttached by mutableStateOf(false)

    /** « Qui regarde ? » is on the screen, from the guide's own line. */
    internal var choosingProfile by mutableStateOf(false)

    /** Someone said who they are since the app was last left for a while. */
    internal var profileChosen by mutableStateOf(false)
    internal var leftAtMs = 0L

    /** A profile was just chosen: the remote goes to the guide, not to the bar above it. */
    internal var enterContent by mutableStateOf(false)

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

    data object Recents : TvFilter

    data class Theme(
        val theme: IptvTheme,
    ) : TvFilter
}

/** Left this long, the TV asks again who is watching. */
private const val ASK_AGAIN_AFTER_MS = 30 * 60_000L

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
    val isTv = LocalIsTv.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { WakanTvSession.leftAtMs = System.currentTimeMillis() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        val left = WakanTvSession.leftAtMs
        if (left > 0 && System.currentTimeMillis() - left > ASK_AGAIN_AFTER_MS) WakanTvSession.profileChosen = false
        WakanTvSession.leftAtMs = 0
    }
    Column(Modifier.fillMaxSize().padding(top = tabContentTopPadding())) {
        // Asked only once there is someone to choose from; the family alone never sees it.
        if (isTv && (WakanTvSession.choosingProfile || (!WakanTvSession.profileChosen && IptvProfiles.all().size > 1))) {
            TvProfilePicker {
                WakanTvSession.choosingProfile = false
                WakanTvSession.profileChosen = true
                WakanTvSession.liveFilter = null
                WakanTvSession.openFamily = null
                WakanTvSession.enterContent = true
            }
            return@Column
        }
        // In the guide already: someone added on another TV does not bring the question up in the middle of it.
        LaunchedEffect(WakanTvSession.profileChosen) { WakanTvSession.profileChosen = true }
        LaunchedEffect(WakanTvSession.enterContent, WakanTvSession.contentFocusAttached) {
            if (!WakanTvSession.enterContent || !WakanTvSession.contentFocusAttached) return@LaunchedEffect
            withFrameNanos { }
            runCatching { WakanTvSession.contentFocus.requestFocus() }
            WakanTvSession.enterContent = false
        }
        CompositionLocalProvider(LocalTvOpenSetup provides onOpenSetup) {
            // Another profile: every list is read again.
            keyed(IptvProfiles.active().id) {
                when (WakanTvSession.tab) {
                    TvSectionTab.LIVE -> TvLiveContent(onOpenChannel)
                    TvSectionTab.MOVIES -> TvVodContent(series = false, onOpenShow = onOpenShow)
                    TvSectionTab.SERIES -> TvVodContent(series = true, onOpenShow = onOpenShow)
                }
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
        // Another TV of the house changed the favourites, the recents or the language.
        val shared by WakanTvSync.changes.collectAsState()
        LaunchedEffect(shared) {
            if (shared > 0) {
                favoritesVersion++
                languageVersion++
            }
        }
        val channels = remember(data, languageVersion) { IptvLive.visible(data) }
        val chosenLanguages = remember(data, languageVersion) { IptvLive.chosenCountries(data) }
        // A guide by themes, one at a time: favourites, then the themes in the order people look for them.
        val themes = remember(channels) { IptvTheme.entries.filter { theme -> channels.any { it.theme == theme } } }
        val recents =
            remember(channels, languageVersion) {
                val byKey = channels.associateBy { it.key }
                IptvLive.recents().mapNotNull { byKey[it] }
            }
        val filters =
            remember(themes, recents) {
                listOfNotNull(TvFilter.Favorites, TvFilter.Recents.takeIf { recents.isNotEmpty() }) + themes.map { TvFilter.Theme(it) }
            }
        val favorites =
            remember(channels, favoritesVersion) {
                val byKey = channels.associateBy { it.key }
                IptvLive.favorites().mapNotNull { byKey[it] }
            }
        // Favourites first when there are some, otherwise the general channels.
        val filter =
            WakanTvSession.liveFilter?.takeIf { it in filters }
                ?: if (favorites.isNotEmpty()) TvFilter.Favorites else filters.firstOrNull { it is TvFilter.Theme } ?: TvFilter.Favorites
        // Kept from then on: the first favourite put on must not take the guide away from under the remote.
        LaunchedEffect(filter, channels.isEmpty()) {
            if (WakanTvSession.liveFilter == null && channels.isNotEmpty()) WakanTvSession.liveFilter = filter
        }
        val list =
            remember(channels, filter, favorites) {
                when (filter) {
                    is TvFilter.Theme -> channels.filter { it.theme == filter.theme }
                    TvFilter.Recents -> recents
                    else -> favorites
                }
            }
        val resume = rememberWakanResume(WakanResumePart.TV)
        // Numbered channels ("DISNEY+ 1" to "33") hold on one line; the user's own lists stay as they are.
        val guide =
            remember(list, filter) {
                if (filter is TvFilter.Theme) IptvFamilies.lines(list) else list.map { IptvGuideLine.Single(it) }
            }
        // The families opened, one inside the other: "LUXPLAY", then "LUXPLAY ACTION".
        val opened =
            remember(guide, WakanTvSession.openFamily) {
                WakanTvSession.openFamily?.let { key -> guide.filterIsInstance<IptvGuideLine.Family>().map { it.path(key) }.firstOrNull { it.isNotEmpty() } }.orEmpty()
            }
        val family = opened.lastOrNull()
        val lines = family?.lines ?: guide
        // What the player zaps through: the family opened, or the guide without its families' dozens of channels.
        val zapList = remember(lines) { lines.mapNotNull { (it as? IptvGuideLine.Single)?.channel } }
        val selectFilter: (TvFilter) -> Unit = {
            WakanTvSession.openFamily = null
            WakanTvSession.liveFilter = it
        }
        val language: @Composable () -> Unit = {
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
        val content: @Composable (Modifier) -> Unit = { modifier ->
            // Each list keeps its own place: a family opened starts at its top, the guide comes back where it was.
            keyed(filter, family?.key) {
                TvGuideList(
                    lines = lines,
                    family = family,
                    parentKey = opened.getOrNull(opened.lastIndex - 1)?.key,
                    resume = resume.takeIf { filter == TvFilter.Favorites },
                    emptyFavorites = filter == TvFilter.Favorites && list.isEmpty(),
                    favorites = favorites,
                    onOpenChannel = { channel ->
                        WakanTvSession.zapList = if (channel in zapList) zapList else list
                        WakanTvSession.opening("channel-${channel.key}")
                        onOpenChannel(channel)
                    },
                    onToggleFavorite = {
                        IptvLive.toggleFavorite(it)
                        favoritesVersion++
                    },
                    modifier = modifier,
                )
            }
        }
        if (LocalIsTv.current) {
            // On a TV the categories stay beside the list: Left reaches them from any line, however far down.
            Row(Modifier.fillMaxSize()) {
                TvCategoryColumn(filters, filter, selectFilter, language)
                content(Modifier.weight(1f))
            }
        } else {
            TvFilterBar(nothingBelow = list.isEmpty() && resume.items.isEmpty()) { modifier ->
                Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                    ChipShelf(
                        options = filters,
                        selectedOption = filter,
                        onSelectionChange = { if (it != null) selectFilter(it) },
                        label = { tvFilterLabel(it) },
                        selectionRequired = true,
                        modifier = Modifier.weight(1f),
                    )
                    language()
                }
            }
            content(Modifier)
        }
    }
}

@Composable
private fun tvFilterLabel(filter: TvFilter): String =
    when (filter) {
        is TvFilter.Theme -> stringResource(filter.theme.label)
        TvFilter.Recents -> stringResource(Res.string.wakan_iptv_recents)
        TvFilter.Favorites -> stringResource(Res.string.wakan_iptv_favorites)
    }

/** The guide's categories down the left of a TV, with the search over them. */
@Composable
private fun TvCategoryColumn(
    filters: List<TvFilter>,
    selected: TvFilter,
    onSelect: (TvFilter) -> Unit,
    language: @Composable () -> Unit,
) {
    val navigator = LocalNavigator.current
    val updating by IptvUpdater.step.collectAsState()
    DisposableEffect(Unit) {
        WakanTvSession.contentFocusAttached = true
        onDispose { WakanTvSession.contentFocusAttached = false }
    }
    Column(
        modifier =
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .focusProperties {
                    // On the category shown, from wherever the remote comes, not on whichever is level with it.
                    onEnter = { runCatching { WakanTvSession.contentFocus.requestFocus() } }
                }.focusGroup()
                .verticalScroll(rememberScrollState())
                .padding(start = 8.dp, end = 8.dp, bottom = LocalMiniPlayerBottomInset.current + 24.dp),
    ) {
        TvCategoryLine(
            label = stringResource(Res.string.wakan_profile_line, profileName(IptvProfiles.active())),
            icon = MetrolistIcons.Filled.Person,
            selected = false,
            onClick = { WakanTvSession.choosingProfile = true },
        )
        TvCategoryLine(
            label = stringResource(Res.string.search),
            icon = MetrolistIcons.Filled.Search,
            selected = false,
            onClick = { WakanSearch.open(navigator, WakanSearchType.TV) },
        )
        filters.forEach { filter ->
            TvCategoryLine(
                label = tvFilterLabel(filter),
                icon = if (filter == TvFilter.Favorites) MetrolistIcons.Filled.Star else null,
                selected = filter == selected,
                onClick = { onSelect(filter) },
                modifier = if (filter == selected) Modifier.focusRequester(WakanTvSession.contentFocus) else Modifier,
            )
        }
        language()
        if (updating != null) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp)
    }
}

@Composable
private fun TvCategoryLine(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The guide's lines: channels and numbered families, or one family's channels. */
@Composable
private fun TvGuideList(
    lines: List<IptvGuideLine>,
    family: IptvGuideLine.Family?,
    /** The family [family] was opened from, when it is inside another. */
    parentKey: String?,
    resume: WakanResumeState?,
    emptyFavorites: Boolean,
    favorites: List<IptvChannel>,
    onOpenChannel: (IptvChannel) -> Unit,
    onToggleFavorite: (IptvChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalIsTv.current
    // A wide screen (a phone on its side, a tablet) shows the guide on two columns.
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600 && !isTv) 2 else 1
    val rows = remember(lines, columns) { lines.chunked(columns) }
    val headers = listOf(family != null, resume?.items?.isNotEmpty() == true, emptyFavorites).count { it }
    val state =
        rememberSaveable(saver = LazyListState.Saver) {
            // Back from a family: on its line again.
            val at = WakanTvSession.familyLeft?.let { left -> rows.indexOfFirst { row -> row.any { it.key == left } } } ?: -1
            LazyListState(firstVisibleItemIndex = if (at >= 0) (at + headers - 2).coerceAtLeast(0) else 0)
        }
    val bottomInset = LocalMiniPlayerBottomInset.current
    // The line the remote must land on, by its key: a page further, or a family just opened or closed.
    var wanted by remember {
        mutableStateOf(if (!isTv) null else WakanTvSession.familyLeft?.takeIf { left -> lines.any { it.key == left } } ?: lines.firstOrNull()?.key?.takeIf { family != null })
    }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { WakanTvSession.familyLeft = null }

    fun closeFamily() {
        WakanTvSession.familyLeft = family?.key
        WakanTvSession.openFamily = parentKey
    }

    fun page(direction: Int): Boolean {
        val from = rows.indexOfFirst { row -> row.any { it.key == focusedKey } }
        if (from < 0) return false
        val step = (state.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
        val to = (from + direction * step).coerceIn(0, rows.lastIndex)
        if (to != from) {
            scope.launch {
                state.scrollToItem(to + headers)
                wanted = rows[to].first().key
            }
        }
        return true
    }
    BackHandler(enabled = family != null) { closeFamily() }
    LazyColumn(
        state = state,
        modifier =
            modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    // P+ and P- turn the page.
                    val direction =
                        when (event.key) {
                            Key.ChannelUp, Key.PageUp -> -1
                            Key.ChannelDown, Key.PageDown -> 1
                            else -> return@onPreviewKeyEvent false
                        }
                    if (event.type == KeyEventType.KeyDown) page(direction) else true
                }.focusGroup(),
        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
    ) {
        if (family != null) item(key = "family-header") { TvFamilyHeader(family, onClose = ::closeFamily) }
        if (resume != null) wakanResumeShelf(resume)
        if (emptyFavorites) {
            item(key = "favorites-empty") {
                Text(
                    stringResource(Res.string.wakan_iptv_favorites_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                )
            }
        }
        items(rows, key = { row -> row.first().key }) { row ->
            Row {
                row.forEach { line ->
                    val requester = remember(line.key) { FocusRequester() }
                    if (wanted == line.key) {
                        LaunchedEffect(line.key) {
                            // The line that had the focus is gone: ask until this one holds it.
                            withTimeoutOrNull(FOCUS_WAIT_MS) {
                                while (focusedKey != line.key) {
                                    runCatching { requester.requestFocus() }
                                    delay(40)
                                }
                            }
                            wanted = null
                        }
                    }
                    val lineModifier =
                        Modifier.weight(1f).focusRequester(requester).onFocusChanged {
                            if (it.hasFocus) focusedKey = line.key else if (focusedKey == line.key) focusedKey = null
                        }
                    when (line) {
                        is IptvGuideLine.Single ->
                            TvChannelRow(
                                channel = line.channel,
                                onClick = { onOpenChannel(line.channel) },
                                onLongClick = { onToggleFavorite(line.channel) },
                                favorite = line.channel in favorites,
                                onToggleFavorite = { onToggleFavorite(line.channel) },
                                modifier = lineModifier,
                            )
                        is IptvGuideLine.Family ->
                            TvFamilyRow(line, onClick = { WakanTvSession.openFamily = line.key }, modifier = lineModifier)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun tvFamilyName(family: IptvGuideLine.Family): String =
    when (family.shelf) {
        IptvChannelShelf.LOOPS -> stringResource(Res.string.wakan_iptv_shelf_loops)
        IptvChannelShelf.WORLD_4K -> stringResource(Res.string.wakan_iptv_shelf_world_4k)
        null -> family.name
    }

/** A family on one line: its name, how many channels it holds, and the matches some announce. */
@Composable
private fun TvFamilyRow(
    family: IptvGuideLine.Family,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val events = remember(family) { family.events }
    val name = tvFamilyName(family)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        TvChannelLogo(family.logo.takeIf { family.shelf == null }, name)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (listOf(pluralStringResource(Res.plurals.wakan_iptv_family_count, family.channels.size, family.channels.size)) + events.take(1))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(MetrolistIcons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.padding(12.dp).size(24.dp))
    }
}

/** Over an opened family's channels: its name, and the way back (Back does the same). */
@Composable
private fun TvFamilyHeader(
    family: IptvGuideLine.Family,
    onClose: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        IconButton(onClick = onClose, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.wakan_iptv_family_close))
        }
        Spacer(Modifier.width(8.dp))
        Text(tvFamilyName(family), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TvChannelLogo(
    logo: String?,
    name: String,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(width = 76.dp, height = 48.dp).background(LogoBackground, RoundedCornerShape(8.dp)),
    ) {
        if (logo != null) {
            TvImage(url = logo, modifier = Modifier.fillMaxSize().padding(4.dp))
        } else {
            Text(name.take(3), style = MaterialTheme.typography.labelMedium)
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
        TvChannelLogo(channel.logo, channel.name)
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
            channel.event?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

private const val FOCUS_WAIT_MS = 1500L
