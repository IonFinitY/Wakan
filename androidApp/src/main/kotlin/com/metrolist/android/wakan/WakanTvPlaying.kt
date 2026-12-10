package com.metrolist.android.wakan

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.metrolist.shared.generated.resources.wakan_iptv_next_channel
import com.metrolist.shared.generated.resources.wakan_iptv_previous_channel
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.wakan_tv
import com.metrolist.shared.wakan.iptv.IptvSubtitles
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen
import org.jetbrains.compose.resources.stringResource

/**
 * The channel or film playing, kept while the user goes elsewhere in the app. One thing plays at a
 * time: leaving its page shrinks it to a bar (the TV goes on), music or a video started stops it.
 */
object WakanTvPlaying {
    var route by mutableStateOf<Screen?>(null)
        private set

    /** What the bar shows, given by the player page: a channel's name and logo, or a film's title. */
    var title by mutableStateOf<String?>(null)
    var image by mutableStateOf<String?>(null)
    var player by mutableStateOf<Player?>(null)

    /** For a channel, the programme on now. */
    var subtitle by mutableStateOf<String?>(null)

    /** How far along, from 0 to 1: a film's place, or the programme on now. */
    var progress: () -> Float? = { null }

    /** Zaps to the channel before (-1) or after (1); null for a film. */
    var step by mutableStateOf<((Int) -> Unit)?>(null)

    /** Plays again (a live channel goes back to what is on now). */
    var resume: () -> Unit = {}

    private fun clear() {
        title = null
        image = null
        player = null
        subtitle = null
        progress = { null }
        step = null
        resume = {}
    }

    fun isPlayerRoute(route: Screen?) = route is Screen.TvPlayer || route is Screen.TvVodPlayer

    /** A TV page is shown: it becomes what plays, in place of the one before. */
    fun open(route: Screen) {
        if (this.route == route) return
        this.route = route
        clear()
    }

    /** Stopped: its page leaves every list, so Back never opens it again. */
    fun close(navigator: Navigator) {
        val closing = route ?: return
        route = null
        clear()
        if (navigator.state.currentRoute == closing) navigator.goBack()
        navigator.state.backStacks.values.forEach { stack ->
            if (stack.size > 1) stack.removeAll { it == closing && it != stack.first() }
        }
    }

    /** Back to the page playing: where it was left, or opened again over the page shown. */
    fun expand(navigator: Navigator) {
        val playing = route ?: return
        val part = navigator.state.backStacks.entries.firstOrNull { it.value.lastOrNull() == playing }?.key
        if (part != null && part != navigator.state.topLevelRoute) navigator.navigate(part) else navigator.navigate(playing)
    }
}

/**
 * The TV player, above the app's pages: full screen while its page is shown, kept out of sight while
 * the user goes elsewhere. On a remote, a channel left is a channel stopped.
 */
@Composable
fun WakanTvOverlay(
    navigator: Navigator,
    currentRoute: Screen,
    directional: Boolean,
) {
    LaunchedEffect(currentRoute) { if (WakanTvPlaying.isPlayerRoute(currentRoute)) WakanTvPlaying.open(currentRoute) }
    val route = WakanTvPlaying.route ?: return
    val shown = currentRoute == route
    if (!shown && directional) {
        LaunchedEffect(route) { WakanTvPlaying.close(navigator) }
        return
    }
    key(route) {
        Box(
            if (shown) {
                Modifier.fillMaxSize()
            } else {
                // Out of sight, it never takes the focus of the page shown.
                Modifier.size(0.dp).focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()
            },
        ) {
            when (route) {
                is Screen.TvPlayer -> {
                    TvPlayerScreen(channelKey = route.channelKey, reduced = !shown, onNavigateBack = { navigator.goBack() })
                }

                is Screen.TvVodPlayer -> {
                    TvVodPlayerScreen(
                        id = route.id,
                        episode = route.episode,
                        extension = route.extension,
                        title = route.title,
                        subtitles = route.subtitles ?: IptvSubtitles.Ref.movie(route.id, null).takeIf { !route.episode },
                        reduced = !shown,
                        onNavigateBack = { navigator.goBack() },
                        onOpenEpisode = { id, extension, title, subtitles ->
                            // In place of the one ending: back from the next episode is the series' sheet.
                            navigator.goBack()
                            navigator.navigate(Screen.TvVodPlayer(id, true, extension, title, subtitles))
                        },
                    )
                }

                else -> {}
            }
        }
    }
}

/**
 * The TV playing while the user is elsewhere, where music's bar would be. A tap or a swipe up goes back
 * to it, a swipe down stops it; a channel zaps from here and says what is on.
 */
@Composable
fun WakanTvBar(
    navigator: Navigator,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    WakanTvPlaying.route ?: return
    val player = WakanTvPlaying.player
    var playing by remember(player) { mutableStateOf(player?.playWhenReady == true) }
    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    playing = playWhenReady
                }
            }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    var progress by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(WakanTvPlaying.route) {
        while (true) {
            progress = WakanTvPlaying.progress()?.coerceIn(0f, 1f)
            delay(1_000)
        }
    }
    val swipe = with(LocalDensity.current) { 48.dp.toPx() }
    var dragged by remember { mutableFloatStateOf(0f) }
    val step = WakanTvPlaying.step
    // In landscape the screen is short: the bar slims down so as to hide less of the page.
    val slim = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .height(if (slim) SLIM_HEIGHT else height)
                .padding(horizontal = 12.dp)
                .graphicsLayer { translationY = dragged.coerceAtLeast(0f) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            when {
                                dragged > swipe -> WakanTvPlaying.close(navigator)
                                dragged < -swipe -> WakanTvPlaying.expand(navigator)
                            }
                            dragged = 0f
                        },
                        onDragCancel = { dragged = 0f },
                    ) { _, amount -> dragged += amount }
                },
    ) {
        Box(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().clickable { WakanTvPlaying.expand(navigator) }.padding(start = 12.dp, end = 4.dp),
            ) {
                // A channel's logo is wide, a film's poster tall.
                val poster = WakanTvPlaying.route is Screen.TvVodPlayer && WakanTvPlaying.image != null
                Box(
                    Modifier
                        .size(
                            width = (if (poster) 40.dp else 56.dp) * (if (slim) 0.7f else 1f),
                            height = (if (poster) 56.dp else 40.dp) * (if (slim) 0.7f else 1f),
                        )
                        .clip(RoundedCornerShape(if (poster) 6.dp else 8.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    val image = WakanTvPlaying.image
                    if (image != null) {
                        TvImage(
                            url = image,
                            contentScale = if (poster) ContentScale.Crop else ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(if (poster) 0.dp else 4.dp),
                        )
                    } else {
                        Icon(MetrolistIcons.Filled.Tv, contentDescription = null)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        WakanTvPlaying.title.orEmpty(),
                        style = if (slim) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        WakanTvPlaying.subtitle ?: stringResource(Res.string.wakan_tv),
                        style = if (slim) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (step != null) {
                    IconButton(onClick = { step(-1) }) {
                        Icon(MetrolistIcons.Rounded.SkipPrevious, contentDescription = stringResource(Res.string.wakan_iptv_previous_channel))
                    }
                }
                IconButton(onClick = { if (playing) player?.pause() else WakanTvPlaying.resume() }) {
                    Icon(
                        if (playing) MetrolistIcons.Filled.Pause else MetrolistIcons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (playing) Res.string.pause else Res.string.play),
                    )
                }
                if (step != null) {
                    IconButton(onClick = { step(1) }) {
                        Icon(MetrolistIcons.Rounded.SkipNext, contentDescription = stringResource(Res.string.wakan_iptv_next_channel))
                    }
                } else {
                    IconButton(onClick = { WakanTvPlaying.close(navigator) }) {
                        Icon(MetrolistIcons.Filled.Close, contentDescription = stringResource(Res.string.close))
                    }
                }
            }
            progress?.let { value ->
                LinearProgressIndicator(
                    progress = { value },
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp).height(2.dp),
                )
            }
        }
    }
}

private val SLIM_HEIGHT = 52.dp
