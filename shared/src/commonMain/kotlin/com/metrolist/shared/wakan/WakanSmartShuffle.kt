/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Smart shuffle, as on Spotify: the shuffle button cycles off → shuffle → smart shuffle → off.
 * In smart shuffle, the Android player slips a recommended song in after every few of the user's own.
 */
object WakanSmartShuffle {
    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()

    /**
     * Call on a tap of the shuffle button, before toggling shuffle. Returns true when the tap was
     * spent turning smart shuffle on (shuffle stays on), false when shuffle should toggle as usual.
     */
    fun onShuffleTap(shuffleOn: Boolean): Boolean {
        if (shuffleOn && !mutableEnabled.value) {
            mutableEnabled.value = true
            return true
        }
        mutableEnabled.value = false
        return false
    }
}

/** The shuffle button's icon: sparkles while smart shuffle is on. */
@Composable
fun wakanShuffleIcon(isShuffled: Boolean): ImageVector {
    val smart by WakanSmartShuffle.enabled.collectAsState()
    return if (isShuffled && smart) MetrolistIcons.Outlined.AutoAwesome else MetrolistIcons.Rounded.Shuffle
}
