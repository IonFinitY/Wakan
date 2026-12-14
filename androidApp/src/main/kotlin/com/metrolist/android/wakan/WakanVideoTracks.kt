/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.none
import com.metrolist.shared.generated.resources.subtitles
import com.metrolist.shared.generated.resources.wakan_sub_sync_title
import com.metrolist.shared.generated.resources.wakan_video_audio
import com.metrolist.shared.generated.resources.wakan_video_track
import com.metrolist.shared.generated.resources.wakan_subtitles_off
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanCaptionCue
import com.metrolist.shared.wakan.WakanCaptionTrack
import com.metrolist.shared.wakan.WakanVideoCaptions
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

/**
 * The film's voices and subtitles, behind one button: its own tracks and the subtitles added to it
 * (found on the internet), then their timing when [onTiming] is given. Hidden when there is no choice.
 */
@Composable
fun WakanTracksButton(
    player: Player,
    onTiming: (() -> Unit)?,
    onUse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tracks by remember { mutableStateOf(player.currentTracks) }
    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onTracksChanged(changed: Tracks) {
                    tracks = changed
                }
            }
        tracks = player.currentTracks
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val audio = tracks.choices(C.TRACK_TYPE_AUDIO)
    val text = tracks.choices(C.TRACK_TYPE_TEXT)
    if (audio.size < 2 && text.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        WakanControlButton(
            icon = MetrolistIcons.Filled.ClosedCaption,
            contentDescription = stringResource(Res.string.subtitles),
            onClick = {
                open = true
                onUse()
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun choose(choice: TrackChoice) {
                player.trackSelectionParameters =
                    player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(choice.group.type, false)
                        .setOverrideForType(TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
                        .build()
                open = false
            }
            if (audio.size > 1) {
                MenuHeader(stringResource(Res.string.wakan_video_audio))
                audio.forEachIndexed { n, choice ->
                    DropdownMenuItem(
                        text = { Text(choice.label(n)) },
                        onClick = { choose(choice) },
                        trailingIcon = { if (choice.selected) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
                    )
                }
                HorizontalDivider()
            }
            MenuHeader(stringResource(Res.string.subtitles))
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.none)) },
                onClick = {
                    player.trackSelectionParameters =
                        player.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    open = false
                },
                trailingIcon = { if (text.none { it.selected }) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
            )
            text.forEachIndexed { n, choice ->
                DropdownMenuItem(
                    text = { Text(choice.label(n)) },
                    onClick = { choose(choice) },
                    trailingIcon = { if (choice.selected) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
                )
            }
            if (onTiming != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.wakan_sub_sync_title)) },
                    onClick = {
                        open = false
                        onTiming()
                    },
                )
            }
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

private class TrackChoice(
    val group: Tracks.Group,
    val index: Int,
) {
    val format: Format get() = group.getTrackFormat(index)
    val selected: Boolean get() = group.isTrackSelected(index)

    /** Its own name, else its language, else its number. */
    @Composable
    fun label(n: Int): String =
        format.label?.takeIf { it.isNotBlank() }
            ?: format.language
                ?.takeIf { it != C.LANGUAGE_UNDETERMINED }
                ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.getDefault()) }
                ?.takeIf { it.isNotBlank() }
                ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
            ?: stringResource(Res.string.wakan_video_track, n + 1)
}

private fun Tracks.choices(type: Int): List<TrackChoice> =
    groups
        .filter { it.type == type }
        .flatMap { group -> (0 until group.length).filter(group::isTrackSupported).map { TrackChoice(group, it) } }

/** A YouTube video's subtitles: the tracks it has, the one chosen (null: off) and its cues. */
@Stable
class WakanCaptionsState {
    var tracks by mutableStateOf<List<WakanCaptionTrack>>(emptyList())
        internal set
    var chosen by mutableStateOf<WakanCaptionTrack?>(null)
    internal var cues by mutableStateOf<List<WakanCaptionCue>>(emptyList())
}

/**
 * Loads [videoId]'s subtitles (none for null). They start off, unless the video is spoken in another
 * language than the app's and has a track in the app's language.
 */
@Composable
fun rememberWakanCaptions(videoId: String?): WakanCaptionsState {
    val state = remember(videoId) { WakanCaptionsState() }
    // The app's own language (Wakan may speak French on a phone set to English).
    val language = appLanguage()
    LaunchedEffect(state, videoId) {
        if (videoId == null) return@LaunchedEffect
        val tracks = WakanVideoCaptions.tracks(videoId)
        state.tracks = tracks
        state.chosen = WakanVideoCaptions.defaultTrack(tracks, language)
    }
    val chosen = state.chosen
    LaunchedEffect(state, chosen) {
        state.cues = emptyList()
        if (chosen != null) state.cues = WakanVideoCaptions.cues(chosen)
    }
    return state
}

/** The line being said, over the bottom of the picture. */
@Composable
fun WakanCaptionText(
    captions: WakanCaptionsState,
    target: WakanVideoTarget,
    /** Full screen: bigger, as on a TV; in the page's small picture, smaller so the picture stays visible. */
    large: Boolean,
    modifier: Modifier = Modifier,
) {
    val cues = captions.cues
    if (captions.chosen == null || cues.isEmpty()) return
    // The position as it runs: the reported one only moves every so often.
    var now by remember { mutableLongStateOf(target.currentPosition()) }
    LaunchedEffect(target, cues) {
        while (true) {
            now = target.currentPosition()
            delay(CAPTION_TICK_MS)
        }
    }
    // Automatic tracks overlap their lines: the latest started wins.
    val text = cues.lastOrNull { now >= it.startMs && now < it.endMs }?.text ?: return
    Text(
        text,
        color = Color.White,
        style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier =
            modifier
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The subtitles page of the video settings: off, then the video's tracks. */
@Composable
fun WakanCaptionChoices(
    captions: WakanCaptionsState,
    onChosen: () -> Unit,
) {
    MenuHeader(stringResource(Res.string.subtitles))
    fun choose(track: WakanCaptionTrack?) {
        captions.chosen = track
        onChosen()
    }
    DropdownMenuItem(
        text = { Text(stringResource(Res.string.wakan_subtitles_off)) },
        onClick = { choose(null) },
        trailingIcon = { if (captions.chosen == null) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
    )
    captions.tracks.forEach { track ->
        DropdownMenuItem(
            text = { Text(track.name) },
            onClick = { choose(track) },
            trailingIcon = { if (captions.chosen == track) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
        )
    }
}

@Composable
private fun appLocale(): Locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()

@Composable
private fun appLanguage(): String = appLocale().language

private const val CAPTION_TICK_MS = 100L
