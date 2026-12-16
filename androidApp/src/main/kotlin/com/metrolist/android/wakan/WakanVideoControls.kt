/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.ui.menu.displayName
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.enter_fullscreen
import com.metrolist.shared.generated.resources.equalizer
import com.metrolist.shared.generated.resources.exit_fullscreen
import com.metrolist.shared.generated.resources.music_video_resolution
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.playback_speed
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.settings
import com.metrolist.shared.generated.resources.subtitles
import com.metrolist.shared.generated.resources.wakan_seek_seconds
import com.metrolist.shared.generated.resources.wakan_subtitles_off
import com.metrolist.shared.settings.MusicVideoQuality
import com.metrolist.shared.settings.targetHeight
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.utils.formatDuration
import com.metrolist.shared.wakan.eq.DeviceSoundDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.text.NumberFormat

private const val SEEK_STEP_MS = 10_000L
private const val DOUBLE_TAP_MS = 300L
private const val SEEK_CHAIN_MS = 900L
private const val CONTROLS_SHOWN_MS = 5_000L
private const val FOCUS_TRIES = 10
private const val FOCUS_TRY_MS = 100L

/**
 * Wakan's video controls, the same over every video (YouTube, the phone's own, IPTV films): a tap shows
 * them (they fade out after 5 s while playing) or, when shown, hides them; only their centre button pauses, so a tap
 * aimed at a hidden button never stops the video. A double tap on the left or right skips 10 s, and further
 * quick taps on that side skip faster (20 s, then 30 s a tap). Swipes move through the video (sideways),
 * set the sound (right edge) or the brightness (left edge).
 *
 * With a remote: OK pauses or resumes, left/right skip, up/down show the controls then go into them,
 * back leaves them; [onTimingShortcut] (subtitle timing) answers the menu or subtitles key, or OK held.
 */
@Composable
fun WakanVideoControls(
    target: WakanVideoTarget,
    isFullscreen: Boolean,
    onFullscreenClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    channelName: String? = null,
    swipes: WakanSwipes = rememberWakanSwipes(),
    /** Shown with the controls, before the title (players that are always full screen). */
    onBack: (() -> Unit)? = null,
    onTimingShortcut: (() -> Unit)? = null,
    /** A YouTube video: its subtitles are offered in the settings and shown over the picture. */
    captionsVideoId: String? = null,
    /** More buttons at the top right, before the settings; [onUse] keeps the controls shown. */
    actions: @Composable RowScope.(onUse: () -> Unit) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val isPlaying by target.isPlaying.collectAsState()
    val position by target.position.collectAsState()
    val duration by target.duration.collectAsState()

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
        val chained = seekSide == side && now - tap.lastSeekAt < SEEK_CHAIN_MS
        val base = if (chained) tap.lastTarget else target.currentPosition()
        if (!chained) {
            seekTotalSeconds = 0
            tap.chainTaps = 0
        }
        // Faster the more one taps: 10 s, then 20 s, then 30 s a tap.
        val step = SEEK_STEP_MS * (++tap.chainTaps).coerceAtMost(3)
        val max = target.duration.value.takeIf { it > 0 } ?: Long.MAX_VALUE
        val to = (base + side * step).coerceIn(0L, max)
        target.seekTo(to)
        tap.lastTarget = to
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

    val seekSwipe = remember(target) { WakanSideSwipe.Seek(target) }
    val captions = rememberWakanCaptions(captionsVideoId)

    // The remote: on the picture itself, or on one of the buttons once inside the controls.
    val pictureFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    var focusInside by remember { mutableStateOf(false) }
    var pictureFocused by remember { mutableStateOf(false) }
    var heldOk by remember { mutableStateOf(false) }
    LaunchedEffect(pictureFocus) {
        // The screen being left hands its focus on at the end of the transition: take it until then.
        repeat(FOCUS_TRIES) {
            if (!pictureFocused && !focusInside) runCatching { pictureFocus.requestFocus() }
            delay(FOCUS_TRY_MS)
        }
    }
    // A menu or a dialog over the picture takes the window's focus; when it closes, the remote comes back here.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) {
        if (windowFocused && !focusInside) runCatching { pictureFocus.requestFocus() }
    }
    BackHandler(enabled = focusInside) {
        runCatching { pictureFocus.requestFocus() }
        controlsVisible = false
    }

    LaunchedEffect(controlsVisible, controlsShownAt, isPlaying, focusInside, windowFocused) {
        // They stay while the remote is on them (hiding them would leave the focus nowhere) and while one
        // of their menus is open.
        if (controlsVisible && isPlaying && !focusInside && windowFocused) {
            delay(CONTROLS_SHOWN_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(controlsVisible) {
        if (!controlsVisible && focusInside) runCatching { pictureFocus.requestFocus() }
    }

    Box(
        modifier =
            modifier
                .onFocusChanged {
                    pictureFocused = it.isFocused
                    focusInside = it.hasFocus && !it.isFocused
                }.focusRequester(pictureFocus)
                .focusable()
                .onPreviewKeyEvent { key ->
                    val event = key.nativeKeyEvent
                    val down = event.action == KeyEvent.ACTION_DOWN
                    val confirm = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_CAPTIONS -> {
                            val shortcut = onTimingShortcut ?: return@onPreviewKeyEvent false
                            if (!down) shortcut()
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            val wanted =
                                when (event.keyCode) {
                                    KeyEvent.KEYCODE_MEDIA_PLAY -> !target.wantsPlayback()
                                    KeyEvent.KEYCODE_MEDIA_PAUSE -> target.wantsPlayback()
                                    else -> true
                                }
                            if (down && event.repeatCount == 0 && wanted) target.togglePlayPause()
                            if (down) showControls(true)
                            return@onPreviewKeyEvent true
                        }

                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            if (down) seek(if (event.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) -1 else 1)
                            return@onPreviewKeyEvent true
                        }
                    }
                    if (focusInside) {
                        // On the buttons: the arrows move between them and OK presses them; they stay shown meanwhile.
                        if (down) controlsShownAt = SystemClock.uptimeMillis()
                        return@onPreviewKeyEvent false
                    }
                    when {
                        confirm -> {
                            when {
                                down && event.repeatCount == 0 -> {
                                    heldOk = false
                                }

                                // OK held down: the subtitle timing, when there is one. Without it, a slow
                                // press stays a press: play/pause when the key comes up.
                                down -> {
                                    if (onTimingShortcut != null) {
                                        if (!heldOk) onTimingShortcut()
                                        heldOk = true
                                    }
                                }

                                !heldOk -> {
                                    target.togglePlayPause()
                                    showControls(true)
                                }
                            }
                            true
                        }

                        event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (down) seek(if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)
                            true
                        }

                        event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (down) {
                                // The first press shows the controls, the next one goes into them.
                                if (controlsVisible) runCatching { playFocus.requestFocus() }
                                showControls(true)
                            }
                            true
                        }

                        else -> {
                            false
                        }
                    }
                }.wakanSwipes(swipes, seekSwipe)
                .pointerInput(target) {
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
                                        // A plain tap shows the controls (or hides them): pausing is their centre button's.
                                        showControls(!controlsVisible)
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

        WakanCaptionText(
            captions = captions,
            target = target,
            large = isFullscreen,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 24.dp, end = 24.dp, bottom = if (controlsVisible) 56.dp else 16.dp),
        )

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
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(controlsVisible) {
                        if (controlsVisible) return@pointerInput
                        // Fading out, they are already hidden: a tap only brings them back, never lands on a button.
                        awaitEachGesture {
                            awaitFirstDown(pass = PointerEventPass.Initial).consume()
                            val up = waitForUpOrCancellation(pass = PointerEventPass.Initial) ?: return@awaitEachGesture
                            up.consume()
                            showControls(true)
                        }
                    },
            ) {
                WakanControlsTopBar(
                    title = title.takeIf { isFullscreen },
                    subtitle = channelName,
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.TopStart).wakanSwipeExclusion(swipes),
                ) {
                    actions { showControls(true) }
                    WakanSleepTimerButton { showControls(true) }
                    VideoSettingsButton(
                        target = target,
                        captions = captions,
                        onUse = { showControls(true) },
                    )
                }
                val canPrevious by target.canPrevious.collectAsState()
                val canNext by target.canNext.collectAsState()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center).wakanSwipeExclusion(swipes),
                ) {
                    if (target.hasSkipButtons) {
                        WakanControlButton(
                            icon = MetrolistIcons.Rounded.SkipPrevious,
                            contentDescription = stringResource(Res.string.previous),
                            onClick = target::previous,
                            enabled = canPrevious,
                            iconSize = 32.dp,
                        )
                    }
                    IconButton(
                        onClick = {
                            target.togglePlayPause()
                            showControls(true)
                        },
                        modifier =
                            Modifier
                                .focusRequester(playFocus)
                                // Alone in its row (a film), the arrows would leave for the nearest button, the top
                                // bar's: they move through the video instead, as on the picture, and Play stays chosen.
                                .onPreviewKeyEvent { key ->
                                    val side =
                                        when (key.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_LEFT -> -1
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                                            else -> return@onPreviewKeyEvent false
                                        }
                                    if (target.hasSkipButtons) return@onPreviewKeyEvent false
                                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) seek(side)
                                    true
                                }.tvFocusHighlight(CircleShape)
                                .size(64.dp)
                                .background(Color.Black.copy(alpha = 0.35f), CircleShape),
                    ) {
                        Icon(
                            if (isPlaying) MetrolistIcons.Filled.Pause else MetrolistIcons.Filled.PlayArrow,
                            contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    if (target.hasSkipButtons) {
                        WakanControlButton(
                            icon = MetrolistIcons.Rounded.SkipNext,
                            contentDescription = stringResource(Res.string.next),
                            onClick = target::next,
                            enabled = canNext,
                            iconSize = 32.dp,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .wakanSwipeExclusion(swipes)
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
                            target.seekTo(dragValue.toLong())
                            dragging = false
                        },
                        enabled = duration > 0,
                        colors =
                            SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            ),
                        // The remote moves through the video with left/right on the picture, in 10 s steps.
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).focusProperties { canFocus = false },
                    )
                    if (onFullscreenClick != null) {
                        WakanControlButton(
                            icon = if (isFullscreen) MetrolistIcons.Filled.FullscreenExit else MetrolistIcons.Filled.Fullscreen,
                            contentDescription =
                                stringResource(
                                    if (isFullscreen) Res.string.exit_fullscreen else Res.string.enter_fullscreen,
                                ),
                            onClick = onFullscreenClick,
                        )
                    }
                }
            }
        }

        WakanSwipeIndicator(swipes, Modifier.align(Alignment.Center))
    }
}

/** A white button over the picture, as all of Wakan's players have them. */
@Composable
fun WakanControlButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 24.dp,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.tvFocusHighlight(CircleShape)) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.3f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** The top of every player's controls: back and the title on the left, the player's buttons on the right. */
@Composable
fun WakanControlsTopBar(
    title: String?,
    subtitle: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(verticalAlignment = Alignment.Top, modifier = modifier.fillMaxWidth().padding(4.dp)) {
        if (onBack != null) {
            WakanControlButton(
                icon = MetrolistIcons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.back),
                onClick = onBack,
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = if (onBack != null) 0.dp else 12.dp, top = 10.dp, end = 8.dp),
        ) {
            if (title != null) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.let {
                    Text(it, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
            }
        }
        actions()
    }
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** The equalizer, subtitles, speed and picture quality, as behind YouTube's gear button. */
@Composable
private fun VideoSettingsButton(
    target: WakanVideoTarget,
    captions: WakanCaptionsState,
    onUse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    // The subtitles have a page of their own in the menu: a video can have a dozen tracks.
    var subtitlesPage by remember { mutableStateOf(false) }
    var equalizer by remember { mutableStateOf(false) }
    if (equalizer) {
        DeviceSoundDialog(onDismiss = { equalizer = false })
    }
    val speed by target.speed.collectAsState()
    // 0,75× in French, 0.75× in English.
    val speedFormat = remember { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 } }
    Box(modifier) {
        WakanControlButton(
            icon = MetrolistIcons.Outlined.Settings,
            contentDescription = stringResource(Res.string.settings),
            onClick = {
                open = true
                subtitlesPage = false
                onUse()
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (subtitlesPage) {
                WakanCaptionChoices(captions) { open = false }
                return@DropdownMenu
            }
            // First, so the remote reaches it at once: the video plays on under it.
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.equalizer)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.BarChart, contentDescription = null) },
                onClick = {
                    open = false
                    equalizer = true
                },
            )
            if (captions.tracks.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.subtitles)) },
                    leadingIcon = { Icon(MetrolistIcons.Filled.ClosedCaption, contentDescription = null) },
                    trailingIcon = {
                        Text(
                            captions.chosen?.name ?: stringResource(Res.string.wakan_subtitles_off),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                    },
                    onClick = { subtitlesPage = true },
                )
            }
            HorizontalDivider()
            Text(
                stringResource(Res.string.playback_speed),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SPEEDS.forEach { value ->
                DropdownMenuItem(
                    text = { Text("${speedFormat.format(value)}×") },
                    onClick = {
                        target.setSpeed(value)
                        open = false
                    },
                    trailingIcon = { if (speed == value) Icon(MetrolistIcons.Filled.Check, contentDescription = null) },
                )
            }
            if (!target.hasQualities) return@DropdownMenu
            HorizontalDivider()
            Text(
                stringResource(Res.string.music_video_resolution),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val selected = Settings.shared.musicVideoQuality
            val resource by target.playbackResource.collectAsState()
            // Only the heights this video really has (a 1080p video offers no 4K), as in the music player's menu.
            val heights = resource?.availableVideoHeights.orEmpty()
            MusicVideoQuality.entries
                .filter { quality ->
                    heights.isEmpty() ||
                        quality.targetHeight == null ||
                        quality.targetHeight in heights ||
                        quality.targetHeight == resource?.videoHeight
                }.forEach { quality ->
                    DropdownMenuItem(
                        text = { Text(quality.displayName()) },
                        onClick = {
                            target.changeQuality(quality)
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
