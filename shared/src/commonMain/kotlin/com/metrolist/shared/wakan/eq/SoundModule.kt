/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/**
 * One audio module of the chain, between the equalizer and the limiter: bass, widening, compressor.
 * It works in place on one frame (one sample per channel, ±1 full scale) and keeps its own state;
 * each player's chain has its own instances. A module that is off is not built at all, so it cannot
 * change the sound.
 */
internal interface SoundModule {
    fun process(frame: DoubleArray)
}
