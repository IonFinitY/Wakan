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
import com.metrolist.shared.state.GlobalYouTube
import com.metrolist.shared.wakan.WakanAudio
import com.metrolist.shared.wakan.WakanDeviceProfiles

/**
 * Wakan's own starting choices, applied once per install so a later change in the settings sticks.
 *
 * Audio goes to HIGH: the highest-bitrate stream YouTube serves (Opus around 160 kbps, up to
 * 256 kbps on Premium accounts), where AUTO may settle for a lower one.
 * Canvas (the looping video behind the player) comes on, in sharp 1080p.
 * SponsorBlock comes on, so the sponsor reads in videos and podcasts are skipped.
 * YouTube is asked in French, for France, even on a phone set to English: otherwise it translates
 * French titles into English. A language or country already picked in the settings is kept.
 * Every track at the same loudness (YouTube's own loudness measure), so none is much louder than the next.
 * SoundPEATS Air3 Deluxe HS already met get Wakan's own correction for them instead of AutoEQ's.
 * Metrolist's "support the developers" prompt never shows: its links go to Metrolist's team. That one is
 * checked at every start, so restoring an older backup cannot bring it back.
 */
object WakanDefaults {
    private const val PREFS = "wakan_defaults"
    private const val APPLIED_VERSION_KEY = "applied_version"
    private const val VERSION = 6

    fun applyOnce(context: Context) {
        if (!Settings.shared.supportPromptDismissed) Settings.shared.supportPromptDismissed = true
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val applied = prefs.getInt(APPLIED_VERSION_KEY, 0)
        if (applied >= VERSION) return
        if (applied < 1) Settings.shared.audioQuality = "HIGH"
        if (applied < 2) {
            Settings.shared.playerCanvasEnabled = true
            Settings.shared.youtubeCanvasQuality = MusicVideoQuality.P1080
        }
        if (applied < 3) Settings.shared.sponsorBlockEnabled = true
        if (applied < 4) {
            if (Settings.shared.contentLanguage == GlobalYouTube.SYSTEM) Settings.shared.contentLanguage = "fr"
            if (Settings.shared.contentCountry == GlobalYouTube.SYSTEM) Settings.shared.contentCountry = "FR"
        }
        if (applied < 5) Settings.shared.audioNormalization = true
        if (applied < 6) {
            // Air3 Deluxe HS met before had the sealed-coupler AutoEQ correction (thin and nasal).
            WakanAudio.devices().keys.filter { WakanDeviceProfiles.guess(it) == WakanDeviceProfiles.AIR3_DELUXE_HS }.forEach {
                WakanAudio.setCorrection(it, WakanDeviceProfiles.AIR3_DELUXE_HS)
            }
        }
        prefs.edit { putInt(APPLIED_VERSION_KEY, VERSION) }
    }
}
