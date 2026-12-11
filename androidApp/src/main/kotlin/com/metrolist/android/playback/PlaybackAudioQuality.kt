package com.metrolist.android.playback

import com.metrolist.android.wakan.eq.carAudioQuality
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.shared.settings.Settings

// Wakan: in the car, always the highest quality.
internal fun playbackAudioQuality(): AudioQuality =
    carAudioQuality() ?: try {
        AudioQuality.valueOf(Settings.shared.audioQuality)
    } catch (_: IllegalArgumentException) {
        AudioQuality.AUTO
    }
