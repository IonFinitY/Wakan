/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles

/** In the car, always YouTube's highest-bitrate audio, whatever the setting says; null elsewhere. */
fun carAudioQuality(): AudioQuality? = if (DeviceSoundProfiles.inCar) AudioQuality.HIGH else null
