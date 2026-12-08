/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import androidx.core.content.edit
import com.metrolist.shared.settings.MusicVideoQuality
import com.metrolist.shared.settings.Settings

/**
 * Wakan's own starting choices, applied once per install so a later change in the settings sticks.
 *
 * Audio goes to HIGH: the highest-bitrate stream YouTube serves (Opus around 160 kbps, up to
 * 256 kbps on Premium accounts), where AUTO may settle for a lower one.
 * Canvas (the looping video behind the player) comes on, in sharp 1080p.
 * SponsorBlock comes on, so the sponsor reads in videos and podcasts are skipped.
 */
object WakanDefaults {
    private const val PREFS = "wakan_defaults"
    private const val APPLIED_VERSION_KEY = "applied_version"
    private const val VERSION = 3

    fun applyOnce(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val applied = prefs.getInt(APPLIED_VERSION_KEY, 0)
        if (applied >= VERSION) return
        if (applied < 1) Settings.shared.audioQuality = "HIGH"
        if (applied < 2) {
            Settings.shared.playerCanvasEnabled = true
            Settings.shared.youtubeCanvasQuality = MusicVideoQuality.P1080
        }
        if (applied < 3) Settings.shared.sponsorBlockEnabled = true
        prefs.edit { putInt(APPLIED_VERSION_KEY, VERSION) }
    }
}
