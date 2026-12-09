/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/**
 * Whether a "play" that comes from outside the app (earbuds, a car, the lock screen, the notification,
 * the system) may bring back a Wakan video, music aside.
 *
 * What must never happen: a video watched in the morning starting again by itself at noon, as sound
 * in the music player, because earbuds connected or the system resumed the last thing played. What
 * must keep working: a user listening to a video with the screen off who pauses it from the earbuds
 * and resumes it a moment later.
 */
object WakanOutsidePlay {
    enum class Source {
        /** A play key or button: earbuds, car, lock screen, notification, watch. */
        PLAY,

        /** The system bringing back the last thing played, the app having been closed. */
        RESUMPTION,

        /** Metrolist's "resume when Bluetooth audio connects". */
        BLUETOOTH_CONNECT,
    }

    /** A video paused for longer is no longer being listened to. */
    const val RECENT_PAUSE_MS = 10 * 60_000L

    /**
     * [video]: the player is on a Wakan video. [pictureShown]: its picture is on screen (a video screen,
     * the expanded player, picture-in-picture). [sincePauseMs]: how long ago it was paused, 0 while it
     * plays, null when it has not played since the app started.
     */
    fun allows(
        video: Boolean,
        source: Source,
        pictureShown: Boolean,
        sincePauseMs: Long?,
    ): Boolean =
        when {
            !video -> true
            source != Source.PLAY -> false
            pictureShown -> true
            else -> sincePauseMs != null && sincePauseMs in 0..RECENT_PAUSE_MS
        }
}
