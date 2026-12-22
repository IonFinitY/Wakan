/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_party_ahead
import com.metrolist.shared.generated.resources.wakan_party_stage_bpm
import com.metrolist.shared.generated.resources.wakan_party_stage_hint
import com.metrolist.shared.generated.resources.wakan_party_stage_hint_clip
import com.metrolist.shared.generated.resources.wakan_party_stage_no_clip
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.tv.RequestTvFocus
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The TV's stage: the song's clip over the whole screen or, without one, its cover, large, on itself blurred,
 * and the next song below. Nothing on the cover moves: beating with the music, it hurt the eyes (22/12).
 * Songs change as the DJ mixes them: one image melts into the other. OK brings the party's controls.
 */
/**
 * The platform's player of a song's clip for the stage, muted and kept on the song's time; null where there is
 * none. It says true at its first picture, false when the song has no clip.
 */
val LocalWakanPartyClip =
    staticCompositionLocalOf<(@Composable (song: SongItem, modifier: Modifier, onShown: (Boolean) -> Unit) -> Unit)?> { null }

@Composable
internal fun StageView() {
    val session = WakanParty.deck?.session ?: return
    val song by session.currentSong.collectAsState()
    val queue by session.queueState.collectAsState()
    val progress by session.progress.collectAsState()
    val next = queue.entries.getOrNull(queue.currentIndex + 1)?.song
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    val clipPlayer = LocalWakanPartyClip.current
    val clipWanted by WakanParty.stageClip.collectAsState()
    val clip = clipPlayer.takeIf { clipWanted }

    // The hint fades after a while, and comes back with any key.
    var keys by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(keys) {
        hint = true
        delay(HINT_MS)
        hint = false
    }
    val hintAlpha by animateFloatAsState(if (hint) 1f else 0f, tween(800))

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                keys++
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionUp, Key.DirectionDown, Key.Menu -> {
                        WakanParty.showStage(false)
                        true
                    }
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (clipPlayer != null) WakanParty.setStageClip(!clipWanted)
                        true
                    }
                    else -> false
                }
            }.focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { WakanParty.showStage(false) },
    ) {
        AnimatedContent(
            targetState = song,
            contentKey = { it?.id },
            transitionSpec = { fadeIn(tween(MELT_MS)) togetherWith fadeOut(tween(MELT_MS)) },
            label = "stage",
        ) { shown ->
            if (shown != null) {
                StageSong(shown, clip)
            }
        }
        // What does not change with the song stays still while the songs melt into each other.
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 40.dp)) {
            val coverSize = min(maxHeight.value * 0.62f, maxWidth.value * 0.38f).dp
            Column(
                Modifier.align(Alignment.BottomStart).padding(start = coverSize + COVER_GAP).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = PartyAccent,
                    trackColor = Color.White.copy(alpha = 0.18f),
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                )
                if (next != null) NextUp(next)
            }
            Text(
                stringResource(if (clipPlayer != null) Res.string.wakan_party_stage_hint_clip else Res.string.wakan_party_stage_hint),
                color = PartyDim,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = hintAlpha },
            )
        }
    }
}

/** One song on the stage: its blurred cover over the whole screen, the cover itself, the names. */
@Composable
private fun StageSong(
    song: SongItem,
    clip: (@Composable (song: SongItem, modifier: Modifier, onShown: (Boolean) -> Unit) -> Unit)?,
) {
    val cover = largeCover(song.thumbnail)
    // The clip takes the screen from its first picture; until then, and without one, the cover stays.
    var clipShown by remember(song.id, clip != null) { mutableStateOf<Boolean?>(null) }
    val clipAlpha by animateFloatAsState(if (clip != null && clipShown == true) 1f else 0f, tween(MELT_MS))
    Box(Modifier.fillMaxSize()) {
        // A tiny cover stretched over the screen is blurred by itself: the blur on top only exists from Android 12.
        AsyncImage(
            url = tinyCover(song.thumbnail),
            showPlaceholderBackground = false,
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = BACKDROP_SCALE
                        scaleY = BACKDROP_SCALE
                        alpha = 0.6f
                    }.blur(56.dp),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.7f))),
            ),
        )
        if (clip != null) {
            clip(song, Modifier.fillMaxSize().graphicsLayer { alpha = clipAlpha }) { clipShown = it }
            // The song's names over the clip, low on the left, on a shade that keeps them readable.
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = clipAlpha }.background(
                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f)),
                ),
            ) {
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.38f).padding(start = 64.dp, bottom = 40.dp)) {
                    Text(
                        song.title,
                        color = PartyText,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(song.artistNames(), color = PartyDim, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (clipShown == false) {
                Text(
                    stringResource(Res.string.wakan_party_stage_no_clip),
                    color = PartyDim,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 64.dp, top = 32.dp),
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - clipAlpha }.padding(horizontal = 64.dp, vertical = 40.dp)) {
            val coverSize = min(maxHeight.value * 0.62f, maxWidth.value * 0.38f).dp
            Row(Modifier.fillMaxSize().padding(bottom = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    url = cover,
                    contentDescription = song.title,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.size(coverSize),
                )
                Spacer(Modifier.width(COVER_GAP))
                Column(Modifier.weight(1f)) {
                    val year = WakanTrackYear.cached(song)
                    val bpm = WakanTrackInfo.cached(song)?.bpm?.takeIf { it > 0 }?.roundToInt()
                    val bpmText = bpm?.let { stringResource(Res.string.wakan_party_stage_bpm, it) }
                    val about = listOfNotNull(year?.toString(), bpmText).joinToString(" · ")
                    if (about.isNotEmpty()) {
                        Text(about, color = PartyAccent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(
                        song.title,
                        color = PartyText,
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        song.artistNames(),
                        color = PartyDim,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun NextUp(song: SongItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(url = song.thumbnail, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(64.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(stringResource(Res.string.wakan_party_ahead), color = PartyAccent, style = MaterialTheme.typography.labelLarge)
            Text(song.title, color = PartyText, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artistNames(), color = PartyDim, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** YouTube Music's covers come small in lists: the stage asks for one fit for a TV. */
private fun largeCover(url: String?): String? = url?.replace(ARTWORK_SIZE, "=w1200-h1200")

private fun tinyCover(url: String?): String? = url?.replace(ARTWORK_SIZE, "=w32-h32")

private val ARTWORK_SIZE = Regex("=w\\d+-h\\d+.*$")
private const val BACKDROP_SCALE = 1.25f
private const val HINT_MS = 8_000L
private const val MELT_MS = 1_600
private val COVER_GAP = 56.dp
