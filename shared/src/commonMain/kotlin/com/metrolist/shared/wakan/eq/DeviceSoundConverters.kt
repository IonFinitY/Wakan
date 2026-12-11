/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.room3.ColumnTypeConverter
import kotlinx.serialization.json.Json

class DeviceSoundConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @ColumnTypeConverter
    fun filtersToJson(filters: List<SoundFilter>): String = json.encodeToString(filters)

    @ColumnTypeConverter
    fun filtersFromJson(value: String): List<SoundFilter> =
        runCatching { json.decodeFromString<List<SoundFilter>>(value) }.getOrDefault(emptyList())

    @ColumnTypeConverter
    fun typeToName(type: DeviceSoundType): String = type.name

    @ColumnTypeConverter
    fun typeFromName(value: String): DeviceSoundType = DeviceSoundType.entries.firstOrNull { it.name == value } ?: DeviceSoundType.UNKNOWN
}
