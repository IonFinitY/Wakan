/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.media3.exoplayer.DefaultLoadControl

/**
 * Wakan streams on the move with unlimited data: keep a long head start so a few seconds without
 * signal (a tunnel, a cell change) never stop the music or the video.
 */
object WakanBuffering {
    /** Streamed media: start topping up below this much ahead... */
    const val MIN_BUFFER_MS = 30_000

    /** ...and keep loading up to this much (a good part of a video; memory may stop it earlier). */
    const val MAX_BUFFER_MS = 300_000

    /** After a stall, wait for this much before playing again, so it does not stop again at once. */
    const val BUFFER_AFTER_REBUFFER_MS = 8_000

    /** Audio alone loads in bursts: refill when less than this is left... */
    const val AUDIO_REFILL_BELOW_US = 90_000_000L

    /** ...up to this much (15 minutes: in practice the whole song)... */
    const val AUDIO_FILL_UP_TO_US = 900_000_000L

    /** ...within this memory (15 minutes of 256 kbps audio fit). Freed once the song is over. */
    const val AUDIO_BUFFER_BYTES = 32 * 1024 * 1024

    /**
     * Memory for video: what Media3 gives streamed video by default, but never more than a quarter
     * of the memory the app may use, so 4K never runs the app out of memory.
     */
    val videoBufferBytes: Int =
        minOf(
            (DefaultLoadControl.DEFAULT_VIDEO_BUFFER_SIZE + DefaultLoadControl.DEFAULT_AUDIO_BUFFER_SIZE).toLong(),
            Runtime.getRuntime().maxMemory() / 4,
        ).toInt()
}
