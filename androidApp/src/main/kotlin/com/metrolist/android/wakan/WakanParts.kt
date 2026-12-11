/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.filter_library
import com.metrolist.shared.generated.resources.wakan_shorts
import com.metrolist.shared.generated.resources.wakan_tab_home
import com.metrolist.shared.generated.resources.wakan_tab_subscriptions
import com.metrolist.shared.generated.resources.wakan_video_library
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.tv.tvFocusHighlight
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Wakan's three parts, Music, Videos and TV: one button each at the bottom, and in each, its own tabs
 * beside its title, then the same search and connections buttons at the same place.
 */
object WakanParts {
    /** Music's own tabs: its home, and the library, which lives in Music. */
    val musicTabs =
        listOf(
            WakanPartTab(Res.string.wakan_tab_home, MetrolistIcons.Filled.Home),
            WakanPartTab(Res.string.filter_library, MetrolistIcons.Filled.LibraryMusic),
        )

    val videoTabs =
        listOf(
            WakanPartTab(Res.string.wakan_tab_home, MetrolistIcons.Filled.Home),
            WakanPartTab(Res.string.wakan_shorts, MetrolistIcons.Filled.PlayArrow),
            WakanPartTab(Res.string.wakan_tab_subscriptions, MetrolistIcons.Filled.Groups),
            WakanPartTab(Res.string.wakan_video_library, MetrolistIcons.Filled.LibraryMusic),
        )

    /** The Videos part's tab: its home, the shorts, the subscriptions or the library. */
    var videoTab by mutableIntStateOf(0)

    /** The Music tab left last: the Music button brings it back. */
    var musicRoot by mutableStateOf<Screen>(Screen.Home)

    /** The part a top-level screen belongs to; null for the others. */
    fun partOf(route: Any?): WakanSearchType? =
        when (route) {
            Screen.Home, Screen.Library -> WakanSearchType.MUSIC
            Screen.Videos -> WakanSearchType.VIDEOS
            Screen.Tv -> WakanSearchType.TV
            else -> null
        }

    /** The bottom button standing for [part]. */
    fun screenOf(part: WakanSearchType): Screen =
        when (part) {
            WakanSearchType.VIDEOS -> Screen.Videos
            WakanSearchType.TV -> Screen.Tv
            else -> Screen.Home
        }

    /** Remembers Music's tab whichever way it was opened (a home shelf leads to the library too). */
    @Composable
    fun FollowEffect(navigator: Navigator) {
        val tab = navigator.state.topLevelRoute
        LaunchedEffect(tab) {
            if (tab == Screen.Home || tab == Screen.Library) musicRoot = tab
        }
        // The search belongs to the part that opened it.
        val searched = WakanSearch.part
        LaunchedEffect(tab, searched) {
            current = partOf(tab) ?: searched.takeIf { tab == Screen.Search } ?: current
        }
    }

    /** The part shown, for its colour: the app's colours follow the part, never a song's cover. */
    var current by mutableStateOf(WakanSearchType.MUSIC)
        private set

    /** Each part's own colour, the seed of the whole theme while it is shown. */
    fun seedColor(part: WakanSearchType): Color =
        when (part) {
            WakanSearchType.VIDEOS -> Color(0xFFD93B3B)
            WakanSearchType.TV -> Color(0xFF3B6FD9)
            else -> Color(0xFFE0892E)
        }

    /**
     * The mini player opens a video playing on the video screen, never in music's player: true when it did.
     * A phone video has its own screen.
     */
    fun openVideoScreen(
        navigator: Navigator,
        song: SongItem?,
    ): Boolean {
        if (song == null || !WakanPlaybackStart.isVideo(song)) return false
        navigator.navigate(if (WakanLocalVideos.isLocalVideoId(song.id)) Screen.LocalVideoWatch else Screen.VideoWatch(song.id))
        return true
    }

    /** Music's tab [index]: its home or its library, each with its own pages behind it. */
    fun openMusicTab(
        navigator: Navigator,
        index: Int,
    ) {
        val root = if (index == 1) Screen.Library else Screen.Home
        musicRoot = root
        navigator.navigate(root)
    }
}

class WakanPartTab(
    val label: StringResource,
    val icon: ImageVector,
)

/**
 * The app bar's title in each part: its name and, beside it, its tabs. On an upright phone with little
 * room, the tabs not chosen keep only their icon, and then the part's name goes.
 */
@Composable
fun WakanPartTitle(
    title: String,
    tabs: List<WakanPartTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    tabModifier: Modifier = Modifier,
) {
    val narrow = LocalConfiguration.current.screenWidthDp < 600
    val titleStyle = MaterialTheme.typography.titleLargeEmphasized
    val labelStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val selectedLabel = stringResource(tabs[selected.coerceIn(tabs.indices)].label)
    BoxWithConstraints {
        fun width(
            text: String,
            style: TextStyle,
        ) = with(density) {
            measurer
                .measure(text, style, maxLines = 1)
                .size.width
                .toDp()
        }
        // On an upright phone the tabs not chosen are slimmer, which leaves room for the chosen one's name.
        val idlePadding = if (narrow) 8.dp else 12.dp
        val chips = (12.dp * 2 + 18.dp) + (idlePadding * 2 + 18.dp) * (tabs.size - 1) + 6.dp * (tabs.size - 1)
        val withLabel = chips + 6.dp + width(selectedLabel, labelStyle)
        val showTitle = !narrow || maxWidth >= withLabel + 16.dp + width(title, titleStyle)
        val showLabel = !narrow || maxWidth >= withLabel
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showTitle) Text(title, style = titleStyle, maxLines = 1, modifier = Modifier.padding(end = 10.dp))
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == selected
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ).then(tabModifier)
                            .tvFocusHighlight(RoundedCornerShape(50))
                            .clickable { onSelect(index) }
                            .padding(horizontal = if (isSelected) 12.dp else idlePadding, vertical = 8.dp),
                ) {
                    val color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    val label = stringResource(tab.label)
                    Icon(tab.icon, contentDescription = label, tint = color, modifier = Modifier.size(18.dp))
                    if ((isSelected && showLabel) || !narrow) {
                        Spacer(Modifier.width(6.dp))
                        Text(label, color = color, style = labelStyle, maxLines = 1)
                    }
                }
            }
        }
    }
}
