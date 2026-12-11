/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_eq_device_android_auto
import com.metrolist.shared.generated.resources.wakan_eq_device_phone
import com.metrolist.shared.generated.resources.wakan_eq_device_wired
import com.metrolist.shared.generated.resources.wakan_eq_type_car
import com.metrolist.shared.generated.resources.wakan_eq_type_headphones
import com.metrolist.shared.generated.resources.wakan_eq_type_in_ear
import com.metrolist.shared.generated.resources.wakan_eq_type_phone_speaker
import com.metrolist.shared.generated.resources.wakan_eq_type_semi_in_ear
import com.metrolist.shared.generated.resources.wakan_eq_type_speaker
import com.metrolist.shared.generated.resources.wakan_eq_type_unknown
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

val DeviceSoundType.label: StringResource
    get() =
        when (this) {
            DeviceSoundType.PHONE_SPEAKER -> Res.string.wakan_eq_type_phone_speaker
            DeviceSoundType.IN_EAR -> Res.string.wakan_eq_type_in_ear
            DeviceSoundType.SEMI_IN_EAR -> Res.string.wakan_eq_type_semi_in_ear
            DeviceSoundType.HEADPHONES -> Res.string.wakan_eq_type_headphones
            DeviceSoundType.CAR -> Res.string.wakan_eq_type_car
            DeviceSoundType.SPEAKER -> Res.string.wakan_eq_type_speaker
            DeviceSoundType.UNKNOWN -> Res.string.wakan_eq_type_unknown
        }

/** The name shown for an output with a fixed id; null for one shown by its own name. */
fun fixedName(deviceId: String): StringResource? =
    when (deviceId) {
        DeviceSoundIds.PHONE_SPEAKER -> Res.string.wakan_eq_device_phone
        DeviceSoundIds.WIRED -> Res.string.wakan_eq_device_wired
        DeviceSoundIds.ANDROID_AUTO -> Res.string.wakan_eq_device_android_auto
        else -> null
    }

suspend fun DeviceSoundProfile.shownName(): String = fixedName(deviceId)?.let { getString(it) } ?: displayName.ifEmpty { deviceId }
