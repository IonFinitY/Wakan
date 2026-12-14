/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.utils.formatDuration
import kotlinx.coroutines.delay
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a sideways swipe over the picture does. */
sealed interface WakanSideSwipe {
    /** Moves through the video, showing where it will land; applied when the finger lifts. */
    class Seek(
        val target: WakanVideoTarget,
    ) : WakanSideSwipe

    /** Live TV: one swipe, one channel; [onStep] gets 1 for a swipe to the left, -1 to the right. */
    class Step(
        val onStep: (Int) -> Unit,
    ) : WakanSideSwipe
}

/**
 * The swipes over a playing picture, as in most video players: up and down along the right edge set the
 * sound, along the left edge the screen's brightness (given back when the screen closes). Only from the
 * outer strips and after a clear drag, never from a button: a sound change must never happen by accident.
 */
@Stable
class WakanSwipes internal constructor(
    private val audio: AudioManager?,
    private val window: Window?,
    private val systemBrightness: () -> Float?,
) {
    /** What the indicator shows, while a swipe goes on and a moment after. */
    var shown by mutableStateOf<Shown?>(null)
        internal set

    /** A finger is on the picture, moving something. */
    var active by mutableStateOf(false)
        internal set

    sealed interface Shown {
        data class Volume(
            val level: Float,
        ) : Shown

        data class Brightness(
            val level: Float,
        ) : Shown

        data class Seek(
            val positionMs: Long,
            val deltaMs: Long,
            val durationMs: Long,
        ) : Shown
    }

    // Where the system's own swipes start (back from the sides, the bars from the top and bottom), in pixels.
    internal var zoneLeft = 0
    internal var zoneTop = 0
    internal var zoneRight = 0
    internal var zoneBottom = 0
    internal var origin = Offset.Zero
    internal var rootSize = IntSize.Zero

    // The controls shown over the picture, in root coordinates: a swipe starting on one is not followed.
    internal val controls = mutableMapOf<Any, Rect>()

    internal fun onControl(local: Offset): Boolean {
        val point = origin + local
        return controls.values.any { it.contains(point) }
    }

    private var brightnessBefore: Float? = null

    internal fun inSystemZone(local: Offset): Boolean {
        val x = origin.x + local.x
        val y = origin.y + local.y
        return x < zoneLeft || y < zoneTop || x > rootSize.width - zoneRight || y > rootSize.height - zoneBottom
    }

    internal fun volume(): Float? {
        val manager = audio?.takeUnless { it.isVolumeFixed } ?: return null
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: return null
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    internal fun setVolume(level: Float) {
        val manager = audio ?: return
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val steps = (level.coerceIn(0f, 1f) * max).roundToInt()
        // No system slider on top of ours.
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, steps, 0)
        shown = Shown.Volume(steps.toFloat() / max)
    }

    internal fun brightness(): Float? {
        val attributes = window?.attributes ?: return null
        return attributes.screenBrightness.takeIf { it >= 0f } ?: systemBrightness() ?: 0.5f
    }

    internal fun setBrightness(level: Float) {
        val window = window ?: return
        val value = level.coerceIn(MIN_BRIGHTNESS, 1f)
        if (brightnessBefore == null) brightnessBefore = window.attributes.screenBrightness
        window.attributes = window.attributes.apply { screenBrightness = value }
        shown = Shown.Brightness(value)
    }

    internal fun restoreBrightness() {
        val before = brightnessBefore ?: return
        brightnessBefore = null
        window?.let { it.attributes = it.attributes.apply { screenBrightness = before } }
    }
}

/** Without [volume], up and down on the right edge do nothing: the phone's own keys set the sound. */
@Composable
fun rememberWakanSwipes(volume: Boolean = true): WakanSwipes {
    val context = LocalContext.current
    val window = LocalActivity.current?.window
    val swipes =
        remember(window, volume) {
            WakanSwipes(
                audio = if (volume) context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager else null,
                window = window,
                systemBrightness = {
                    runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrNull()
                },
            )
        }
    val zones = WindowInsets.systemGestures
    val density = LocalDensity.current
    swipes.zoneLeft = zones.getLeft(density, LayoutDirection.Ltr)
    swipes.zoneTop = zones.getTop(density)
    swipes.zoneRight = zones.getRight(density, LayoutDirection.Ltr)
    swipes.zoneBottom = zones.getBottom(density)
    DisposableEffect(swipes) { onDispose { swipes.restoreBrightness() } }
    return swipes
}

private enum class SwipeKind { SIDE, VOLUME, BRIGHTNESS }

/** Marks a control over the picture: a swipe that starts on it stays the control's (see [wakanSwipes]). */
@Composable
fun Modifier.wakanSwipeExclusion(swipes: WakanSwipes): Modifier {
    val key = remember { Any() }
    DisposableEffect(swipes, key) { onDispose { swipes.controls.remove(key) } }
    return onGloballyPositioned { swipes.controls[key] = it.boundsInRoot() }
}

/**
 * Swipes over the picture: sideways as [side] says (nothing when null), up and down for brightness (outer
 * left strip) and sound (outer right strip), only once the finger has clearly moved. A tap stays a tap, a
 * swipe started where the system has its own (back, bars) or on a control is left to it, and one a child
 * already took (the progress bar) is not followed.
 */
fun Modifier.wakanSwipes(
    swipes: WakanSwipes,
    side: WakanSideSwipe?,
): Modifier =
    onGloballyPositioned {
        swipes.origin = it.positionInRoot()
        swipes.rootSize = it.findRootCoordinates().size
    }.pointerInput(swipes, side) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (swipes.inSystemZone(down.position) || swipes.onControl(down.position)) return@awaitEachGesture
            // A little more than the usual slop: a tap with a wobbly finger must stay a tap.
            val slop = viewConfiguration.touchSlop * 2
            var kind: SwipeKind? = null
            var moved = Offset.Zero
            var startLevel = 0f
            // Where the finger was when the swipe was recognised: the level moves from there, not with a jump.
            var startY = 0f
            var startPosition = 0L
            var seekTo = -1L
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                // A second finger (a pinch) or a lifted one ends it.
                if (!change.pressed || event.changes.count { it.pressed } > 1) break
                if (kind == null && change.isConsumed) break
                moved += change.positionChange()
                if (kind == null) {
                    if (moved.getDistance() < slop) continue
                    val sideways = abs(moved.x) > abs(moved.y)
                    // Up and down: only along the edges, and only after a deliberate drag.
                    if (!sideways && abs(moved.y) < LEVEL_THRESHOLD_DP.dp.toPx()) continue
                    kind =
                        when {
                            sideways -> SwipeKind.SIDE.takeIf { side != null }
                            down.position.x < size.width * LEVEL_EDGE -> SwipeKind.BRIGHTNESS
                            down.position.x > size.width * (1f - LEVEL_EDGE) -> SwipeKind.VOLUME
                            else -> null
                        }
                    startY = moved.y
                    when (kind) {
                        SwipeKind.VOLUME -> {
                            startLevel = swipes.volume() ?: break
                        }

                        SwipeKind.BRIGHTNESS -> {
                            startLevel = swipes.brightness() ?: break
                        }

                        SwipeKind.SIDE -> {
                            if (side is WakanSideSwipe.Seek) {
                                if (side.target.duration.value <= 0) break
                                startPosition = side.target.currentPosition()
                            }
                        }

                        null -> {
                            break
                        }
                    }
                    swipes.active = true
                }
                change.consume()
                when (kind) {
                    SwipeKind.VOLUME -> {
                        swipes.setVolume(startLevel - (moved.y - startY) / (size.height * LEVEL_SPAN))
                    }

                    SwipeKind.BRIGHTNESS -> {
                        swipes.setBrightness(startLevel - (moved.y - startY) / (size.height * LEVEL_SPAN))
                    }

                    SwipeKind.SIDE -> {
                        if (side is WakanSideSwipe.Seek) {
                            val duration = side.target.duration.value
                            val span = (duration / SEEK_SPAN_DIVIDER).coerceIn(SEEK_SPAN_MIN_MS, SEEK_SPAN_MAX_MS)
                            seekTo = (startPosition + (moved.x / size.width * span).toLong()).coerceIn(0L, duration)
                            swipes.shown = WakanSwipes.Shown.Seek(seekTo, seekTo - startPosition, duration)
                        }
                    }
                }
            }
            when {
                kind == SwipeKind.SIDE && side is WakanSideSwipe.Seek && seekTo >= 0 -> {
                    side.target.seekTo(seekTo)
                }

                kind == SwipeKind.SIDE && side is WakanSideSwipe.Step && abs(moved.x) >= STEP_MIN_DP.dp.toPx() -> {
                    side.onStep(if (moved.x < 0) 1 else -1)
                }
            }
            swipes.active = false
        }
    }

/** Shows what a swipe changes (sound, brightness, or where the video will go), in the middle of the picture. */
@Composable
fun WakanSwipeIndicator(
    swipes: WakanSwipes,
    modifier: Modifier = Modifier,
) {
    val shown = swipes.shown ?: return
    LaunchedEffect(shown, swipes.active) {
        if (!swipes.active) {
            delay(INDICATOR_LINGER_MS)
            swipes.shown = null
        }
    }
    val box = modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 14.dp)
    when (shown) {
        is WakanSwipes.Shown.Seek -> {
            Column(box, horizontalAlignment = Alignment.CenterHorizontally) {
                val sign = if (shown.deltaMs < 0) "−" else "+"
                Text(
                    "$sign${formatDuration(abs(shown.deltaMs))}",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${formatDuration(shown.positionMs)} / ${formatDuration(shown.durationMs)}",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        is WakanSwipes.Shown.Volume -> {
            val icon = if (shown.level <= 0f) MetrolistIcons.AutoMirrored.Filled.VolumeOff else MetrolistIcons.AutoMirrored.Filled.VolumeUp
            LevelIndicator(icon, shown.level, box)
        }

        is WakanSwipes.Shown.Brightness -> {
            LevelIndicator(MetrolistIcons.Outlined.LightMode, shown.level, box)
        }
    }
}

@Composable
private fun LevelIndicator(
    icon: ImageVector,
    level: Float,
    modifier: Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        LinearProgressIndicator(
            progress = { level },
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.3f),
            drawStopIndicator = {},
            modifier = Modifier.width(140.dp).height(6.dp),
        )
        Text(NumberFormat.getPercentInstance().format(level.toDouble()), color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

private const val LEVEL_SPAN = 0.8f

// The outer share of the width where up and down set the brightness (left) or the sound (right).
private const val LEVEL_EDGE = 0.3f
private const val LEVEL_THRESHOLD_DP = 48
private const val MIN_BRIGHTNESS = 0.01f
private const val SEEK_SPAN_DIVIDER = 8
private const val SEEK_SPAN_MIN_MS = 60_000L
private const val SEEK_SPAN_MAX_MS = 240_000L
private const val INDICATOR_LINGER_MS = 700L
private const val STEP_MIN_DP = 48
