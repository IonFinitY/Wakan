/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.Activity
import android.os.Build

/**
 * Asks for the screen's fastest refresh rate (90, 120 or 144 Hz) at its current resolution.
 *
 * Some phones keep an app at 60 Hz unless its window requests more, which makes scrolling and
 * screen transitions look choppy on a high-refresh screen.
 */
fun Activity.requestHighestRefreshRate() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null)
        ?: @Suppress("DEPRECATION") windowManager.defaultDisplay
        ?: return
    val current = display.mode
    val best =
        display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?: return
    window.attributes =
        window.attributes.also {
            it.preferredDisplayModeId = best.modeId
            it.preferredRefreshRate = best.refreshRate
        }
}
