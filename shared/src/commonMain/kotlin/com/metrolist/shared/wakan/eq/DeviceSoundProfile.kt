/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

/**
 * The sound of one output: its curve and its four controls. [deviceId] is built by [DeviceSoundIds].
 * The 0–100 controls and [makeupGainDb] start at their neutral value. [source] says where the sound
 * came from: "" while the profile is still waiting for its automatic setup, "autoeq:<path>" for a
 * measured model, "preset:<id>" for a preset, "user" once changed by hand.
 */
@Entity(tableName = "device_sound_profile")
data class DeviceSoundProfile(
    @PrimaryKey val deviceId: String,
    val displayName: String,
    val type: DeviceSoundType,
    val enabled: Boolean = true,
    val filters: List<SoundFilter> = emptyList(),
    val preampDb: Double = 0.0,
    val bass: Int = 0,
    val clarity: Int = 0,
    val space: Int = 0,
    val compressor: Int = 0,
    val makeupGainDb: Double = 0.0,
    val source: String = "",
    /** How much of the measured curve is applied, 0–100 %: AutoEq curves start at 80 %. */
    @ColumnInfo(defaultValue = "100") val correction: Int = 100,
    /** Each module's own switch; its amount (bass, space, compressor) is kept while it is off. */
    @ColumnInfo(defaultValue = "1") val bassOn: Boolean = true,
    @ColumnInfo(defaultValue = "1") val spaceOn: Boolean = true,
    @ColumnInfo(defaultValue = "1") val compressorOn: Boolean = true,
)
