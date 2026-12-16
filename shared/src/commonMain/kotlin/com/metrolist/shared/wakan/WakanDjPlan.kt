/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/**
 * How the party's DJ mixes one song into the next, as a club DJ does: the next song brought in on the beats of
 * the one playing ([beatMatch]: same tempo, beats laid on beats), its bass held back until the middle of the mix
 * and swapped there ([bassSwap]), over [beats] beats. [outBpm] and [inBpm] are the tempos known of the two songs
 * (0 when unknown), to settle between a tempo and its double or half.
 */
/** Where the beats of the song playing fall: [periodMs] apart, one at [anchorMs], both in ms of the song. */
data class WakanBeat(
    val periodMs: Double,
    val anchorMs: Double,
)

data class WakanDjPlan(
    val beats: Int,
    val beatMatch: Boolean,
    val bassSwap: Boolean,
    val outBpm: Double,
    val inBpm: Double,
    /** Where in the song playing the mix is heard from, in ms of the song; the beats are matched before it. */
    val startAtMs: Long,
)
