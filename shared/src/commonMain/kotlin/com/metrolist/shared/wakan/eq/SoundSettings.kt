/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/** The sound part of a profile: what a preset or a measurement gives. */
data class SoundSettings(
    val filters: List<SoundFilter> = emptyList(),
    val preampDb: Double = 0.0,
    val bass: Int = 0,
    val clarity: Int = 0,
    val space: Int = 0,
    val compressor: Int = 0,
    val makeupGainDb: Double = 0.0,
    val correction: Int = 100,
    val bassOn: Boolean = true,
    val spaceOn: Boolean = true,
    val compressorOn: Boolean = true,
) {
    companion object {
        /** How much of a measured (AutoEq) curve applies at first. */
        const val MEASURED_CORRECTION = 80
    }
}

fun DeviceSoundProfile.withSound(
    sound: SoundSettings,
    source: String,
): DeviceSoundProfile =
    copy(
        filters = sound.filters,
        preampDb = sound.preampDb,
        bass = sound.bass,
        clarity = sound.clarity,
        space = sound.space,
        compressor = sound.compressor,
        makeupGainDb = sound.makeupGainDb,
        correction = sound.correction,
        bassOn = sound.bassOn,
        spaceOn = sound.spaceOn,
        compressorOn = sound.compressorOn,
        source = source,
    )
