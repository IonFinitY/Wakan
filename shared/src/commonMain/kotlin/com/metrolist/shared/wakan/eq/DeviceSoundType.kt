/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/** What a sound output is, which decides its starting preset when nothing better is known about it. */
enum class DeviceSoundType {
    PHONE_SPEAKER,
    IN_EAR,
    SEMI_IN_EAR,
    HEADPHONES,
    CAR,
    SPEAKER,
    UNKNOWN,
}
