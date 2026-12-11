/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/**
 * Keeps what is watched in the Videos tab out of the music side, even when it is music: YouTube
 * Music's account history also lists those videos, and its sync must not bring them back in.
 * The Android app plugs in its video history at startup.
 */
object WakanMusicSeparation {
    var isVideoOnly: (String) -> Boolean = { false }

    /** Whether an item of the queue playing now was handed to the player from the Videos part. */
    var isPlayedAsVideo: (String) -> Boolean = { false }
}
