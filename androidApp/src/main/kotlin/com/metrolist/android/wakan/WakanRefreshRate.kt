/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build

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
