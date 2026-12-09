/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.metrolist.shared.ui.icons.MetrolistIcons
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
