/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val MAX_LOG_BYTES = 200_000L

/**
 * Appends a line to Android/data/<package>/files/wakan-iptv-log.txt, readable over USB, to see why
 * a search or a list came out empty on the phone. Never give it a login, a password or the provider's address.
 */
fun wakanIptvLog(
    context: Context,
    line: String,
) {
    runCatching {
        val file = File(context.getExternalFilesDir(null) ?: return, "wakan-iptv-log.txt")
        if (file.length() > MAX_LOG_BYTES) file.writeText("")
        file.appendText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " " + line + "\n")
    }
}

/** How the IPTV players play: a film's sound, which asks the music player to stop. */
internal val wakanMovieAudio: androidx.media3.common.AudioAttributes =
    androidx.media3.common.AudioAttributes
        .Builder()
        .setUsage(androidx.media3.common.C.USAGE_MEDIA)
        .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()
