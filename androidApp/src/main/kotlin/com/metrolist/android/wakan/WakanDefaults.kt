/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import androidx.core.content.edit
import com.metrolist.shared.settings.Settings

/**
 * Wakan's own starting choices, applied once per install so a later change in the settings sticks.
 *
 * Audio goes to HIGH: the highest-bitrate stream YouTube serves (Opus around 160 kbps, up to
 * 256 kbps on Premium accounts), where AUTO may settle for a lower one.
 */
object WakanDefaults {
    private const val PREFS = "wakan_defaults"
    private const val APPLIED_VERSION_KEY = "applied_version"
    private const val VERSION = 1

    fun applyOnce(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(APPLIED_VERSION_KEY, 0) >= VERSION) return
        Settings.shared.audioQuality = "HIGH"
        prefs.edit { putInt(APPLIED_VERSION_KEY, VERSION) }
    }
}
