/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.metrolist.android.extensions.findActivity

/**
 * Asks for the screen's fastest refresh rate (90, 120 or 144 Hz) at its current resolution.
 *
 * Some phones keep an app at 60 Hz unless its window requests more, which makes scrolling and
 * screen transitions look choppy on a high-refresh screen.
 * Left alone on a TV and on 60 Hz screens: a TV box switches between 50 and 60 Hz to match the video
 * playing, and forcing 60 Hz would make a 25/50 fps channel judder and the TV resync on launch.
 */
fun Activity.requestHighestRefreshRate() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    if (packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return
    val display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null)
        ?: @Suppress("DEPRECATION") windowManager.defaultDisplay
        ?: return
    val current = display.mode
    val best =
        display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?.takeIf { it.refreshRate > 61f }
            ?: return
    window.attributes =
        window.attributes.also {
            it.preferredDisplayModeId = best.modeId
            it.preferredRefreshRate = best.refreshRate
        }
}

// Video surfaces on screen; while any shows, the window asks for no rate (see [WakanVideoFrameRate]).
private var videoSurfaces = 0

/**
 * While a video shows, the window drops its fast refresh-rate request: that request outranks the frame
 * rate Media3 gives the video surface, so a 25/50 fps channel would otherwise judder at 120 Hz, and the
 * panel would stay at its top rate (and battery cost) for hours of video. The request is made again after.
 */
@Composable
fun WakanVideoFrameRate() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        if (videoSurfaces++ == 0) activity.releaseRefreshRate()
        onDispose { if (--videoSurfaces == 0) activity.requestHighestRefreshRate() }
    }
}

/**
 * [WakanVideoFrameRate] for a video surface that may only be a thumbnail: claimed while it shows large
 * (a video screen, the expanded player, picture-in-picture), never by the mini player's small picture,
 * which would otherwise keep the whole app scrolling at 60 Hz.
 */
fun Modifier.wakanVideoFrameRate(active: Boolean): Modifier =
    composed {
        var large by remember { mutableStateOf(false) }
        if (active && large) WakanVideoFrameRate()
        val minPx = with(LocalDensity.current) { LARGE_VIDEO_MIN.roundToPx() }
        onSizeChanged { large = it.width >= minPx && it.height >= minPx / 2 }
    }

private val LARGE_VIDEO_MIN = 120.dp

private fun Activity.releaseRefreshRate() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val attributes = window.attributes
    if (attributes.preferredDisplayModeId == 0 && attributes.preferredRefreshRate == 0f) return
    window.attributes =
        attributes.also {
            it.preferredDisplayModeId = 0
            it.preferredRefreshRate = 0f
        }
}
