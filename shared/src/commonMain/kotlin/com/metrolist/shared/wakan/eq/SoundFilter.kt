/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlinx.serialization.Serializable

@Serializable
enum class SoundFilterType {
    PEAK,
    LOW_SHELF,
    HIGH_SHELF,
    HIGH_PASS,
}

/** One filter of a device's curve: [gainDb] is ignored by a high-pass. */
@Serializable
data class SoundFilter(
    val type: SoundFilterType,
    val frequency: Double,
    val gainDb: Double = 0.0,
    val q: Double = DEFAULT_Q,
) {
    companion object {
        const val DEFAULT_Q = 0.707
    }
}
