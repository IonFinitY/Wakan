/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import com.metrolist.shared.settings.Settings
import kotlin.concurrent.Volatile

/** The « Remaster auto » settings as the players read them. */
object RemasterSetting {
    /** The intensity asked (1 = 100 %), 0 when off. Cheap: read once per audio buffer. */
    fun intensity(): Double {
        val settings = Settings.shared
        if (!settings.wakanRemasterOn) return 0.0
        return (settings.wakanRemasterIntensity / 100.0).coerceIn(0.0, Remaster.MAX_INTENSITY)
    }

    @Volatile private var lastKey: String? = null

    @Volatile private var lastProfile = RemasterProfile.DEFAULT

    /** The profile chosen. Cheap: read once per audio buffer, looked up only when the key changes. */
    fun profile(): RemasterProfile {
        val key = Settings.shared.wakanRemasterProfile
        if (key != lastKey) {
            lastProfile = RemasterProfile.of(key)
            lastKey = key
        }
        return lastProfile
    }
}
