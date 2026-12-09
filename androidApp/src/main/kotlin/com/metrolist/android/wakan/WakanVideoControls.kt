/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.ui.menu.displayName
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.enter_fullscreen
import com.metrolist.shared.generated.resources.exit_fullscreen
import com.metrolist.shared.generated.resources.music_video_resolution
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.playback_speed
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.settings
import com.metrolist.shared.generated.resources.wakan_seek_seconds
import com.metrolist.shared.settings.MusicVideoQuality
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.utils.formatDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.text.NumberFormat

private const val SEEK_STEP_MS = 10_000L
private const val DOUBLE_TAP_MS = 300L
private const val SEEK_CHAIN_MS = 900L
private const val CONTROLS_SHOWN_MS = 3_000L

/**
 * YouTube's controls over a playing video: a tap pauses or resumes and shows them (they fade out
 * while playing), a double tap on the left or right skips 10 s, and further quick taps on that
 * side skip faster (20 s, then 30 s a tap).
 */
@Composable
fun WakanVideoControls(
    connection: PlayerConnection,
    isFullscreen: Boolean,
    onFullscreenClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    channelName: String? = null,
    /** Off for the phone's own files, which come in one picture quality. */
    showQuality: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val isPlaying by connection.isPlaying.collectAsState()
    val position by connection.currentPosition.collectAsState()
    val duration by connection.duration.collectAsState()

    var controlsVisible by remember { mutableStateOf(false) }
    var controlsShownAt by remember { mutableStateOf(0L) }

    fun showControls(visible: Boolean) {
        controlsVisible = visible
        controlsShownAt = SystemClock.uptimeMillis()
    }

    var seekSide by remember { mutableIntStateOf(0) }
    var seekTotalSeconds by remember { mutableIntStateOf(0) }
    val tap = remember { TapState() }

    fun seek(side: Int) {
        val now = SystemClock.uptimeMillis()
        // Chained taps add up from the last target, not from a position the player has not reported yet.
        val base = if (seekSide == side && now - tap.lastSeekAt < SEEK_CHAIN_MS) tap.lastTarget else connection.currentPosition.value
        val chained = seekSide == side && now - tap.lastSeekAt < SEEK_CHAIN_MS
        if (!chained) {
            seekTotalSeconds = 0
            tap.chainTaps = 0
        }
        // Faster the more one taps: 10 s, then 20 s, then 30 s a tap.
        val step = SEEK_STEP_MS * (++tap.chainTaps).coerceAtMost(3)
        val max = connection.duration.value.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (base + side * step).coerceIn(0L, max)
        WakanUserSeek.record()
        connection.seekTo(target)
        tap.lastTarget = target
        tap.lastSeekAt = now
        seekSide = side
        seekTotalSeconds += (step / 1000).toInt()
        tap.seekHide?.cancel()
        tap.seekHide =
            scope.launch {
                delay(SEEK_CHAIN_MS)
                seekSide = 0
                seekTotalSeconds = 0
            }
    }

    LaunchedEffect(controlsVisible, controlsShownAt, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(CONTROLS_SHOWN_MS)
            controlsVisible = false
        }
    }

    Box(
        modifier =
            modifier.pointerInput(Unit) {
                detectTapGestures { offset ->
                    val now = SystemClock.uptimeMillis()
                    val side =
                        when {
                            offset.x < size.width * 0.4f -> -1
                            offset.x > size.width * 0.6f -> 1
                            else -> 0
                        }
                    when {
                        side != 0 && side == seekSide && now - tap.lastSeekAt < SEEK_CHAIN_MS -> {
                            seek(side)
                        }

                        side != 0 && tap.pendingTap?.isActive == true && now - tap.lastTapAt < DOUBLE_TAP_MS -> {
                            tap.pendingTap?.cancel()
                            seek(side)
                        }

                        else -> {
                            tap.lastTapAt = now
                            tap.pendingTap?.cancel()
                            tap.pendingTap =
                                scope.launch {
                                    delay(DOUBLE_TAP_MS)
                                    // A plain tap on the picture pauses or resumes, and shows where the video is.
                                    connection.togglePlayPause()
                                    showControls(true)
                                }
                        }
                    }
                }
            },
    ) {
        if (seekSide != 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .align(if (seekSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                        .fillMaxHeight()
                        .fillMaxWidth(0.35f)
                        .background(Color.White.copy(alpha = 0.12f)),
            ) {
                val seconds = stringResource(Res.string.wakan_seek_seconds, seekTotalSeconds)
                Text(
                    text = if (seekSide < 0) "« $seconds" else "$seconds »",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // A thin always-visible progress line, as on YouTube, while the full controls are hidden.
        if (!controlsVisible && duration > 0) {
            LinearProgressIndicator(
                progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.25f),
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                if (isFullscreen && title != null) {
                    Column(Modifier.align(Alignment.TopStart).padding(16.dp)) {
                        Text(
                            title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        channelName?.let {
                            Text(it, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        }
                    }
                }
                VideoSettingsButton(
                    connection = connection,
                    showQuality = showQuality,
                    onUse = { showControls(true) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                )
                val canPrevious by connection.canSkipPrevious.collectAsState()
                val canNext by connection.canSkipNext.collectAsState()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    IconButton(onClick = connection::skipToPrevious, enabled = canPrevious) {
                        Icon(
                            MetrolistIcons.Rounded.SkipPrevious,
                            contentDescription = stringResource(Res.string.previous),
                            tint = if (canPrevious) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            connection.togglePlayPause()
                            showControls(true)
                        },
                        modifier = Modifier.size(64.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape),
                    ) {
                        Icon(
                            if (isPlaying) MetrolistIcons.Filled.Pause else MetrolistIcons.Filled.PlayArrow,
                            contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    IconButton(onClick = connection::skipToNext, enabled = canNext) {
                        Icon(
                            MetrolistIcons.Rounded.SkipNext,
                            contentDescription = stringResource(Res.string.next),
                            tint = if (canNext) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                ) {
                    Text(
                        "${formatDuration(position)} / ${formatDuration(duration)}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    var dragging by remember { mutableStateOf(false) }
                    var dragValue by remember { mutableFloatStateOf(0f) }
                    Slider(
                        value = if (dragging) dragValue else position.toFloat().coerceIn(0f, duration.coerceAtLeast(1).toFloat()),
                        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                        onValueChange = {
                            dragging = true
                            dragValue = it
                            showControls(true)
                        },
                        onValueChangeFinished = {
                            WakanUserSeek.record()
                            connection.seekTo(dragValue.toLong())
                            dragging = false
                        },
                        enabled = duration > 0,
                        colors =
                            SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            ),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    IconButton(onClick = onFullscreenClick) {
                        Icon(
                            if (isFullscreen) MetrolistIcons.Filled.FullscreenExit else MetrolistIcons.Filled.Fullscreen,
                            contentDescription =
                                stringResource(
                                    if (isFullscreen) Res.string.exit_fullscreen else Res.string.enter_fullscreen,
                                ),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** Speed and picture quality, as behind YouTube's gear button. */
@Composable
private fun VideoSettingsButton(
    connection: PlayerConnection,
    showQuality: Boolean,
    onUse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val speed by connection.playbackSpeedFlow.collectAsState()
    // 0,75× in French, 0.75× in English.
    val speedFormat = remember { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 } }
    Box(modifier) {
        IconButton(onClick = {
            open = true
            onUse()
        }) {
            Icon(MetrolistIcons.Outlined.Settings, contentDescription = stringResource(Res.string.settings), tint = Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(Res.string.playback_speed),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SPEEDS.forEach { value ->
                DropdownMenuItem(
                    text = { Text("${speedFormat.format(value)}×") },
                    onClick = {
                        connection.setPlaybackSpeed(value)
                        open = false
                    },
                    trailingIcon = { if (speed == value) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
                )
            }
            if (!showQuality) return@DropdownMenu
            HorizontalDivider()
            Text(
                stringResource(Res.string.music_video_resolution),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val selected = Settings.shared.musicVideoQuality
            MusicVideoQuality.entries.forEach { quality ->
                DropdownMenuItem(
                    text = { Text(quality.displayName()) },
                    onClick = {
                        connection.changeMusicVideoResolution(quality)
                        open = false
                    },
                    trailingIcon = { if (selected == quality) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
                )
            }
        }
    }
}

private class TapState {
    var lastTapAt = 0L
    var lastSeekAt = 0L
    var lastTarget = 0L
    var chainTaps = 0
    var pendingTap: Job? = null
    var seekHide: Job? = null
}

/** Opens Android's share sheet with the video's YouTube link. */
fun shareWakanVideo(
    context: Context,
    videoId: String,
    isShort: Boolean = false,
) {
    val url = if (isShort) "https://youtube.com/shorts/$videoId" else "https://youtu.be/$videoId"
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
    context.startActivity(Intent.createChooser(intent, null))
}
