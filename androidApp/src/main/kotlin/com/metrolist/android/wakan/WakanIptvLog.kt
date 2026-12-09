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
import java.util.concurrent.Executors

private const val MAX_LOG_BYTES = 200_000L

// One thread, so the lines keep their order; callers are often on the main thread. The cast log uses it too.
internal val logWriter = Executors.newSingleThreadExecutor()

/**
 * Appends a line to Android/data/<package>/files/wakan-iptv-log.txt, readable over USB, to see why
 * a search or a list came out empty on the phone. Never give it a login, a password or the provider's address.
 */
fun wakanIptvLog(
    context: Context,
    line: String,
) {
    val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
    val app = context.applicationContext ?: context
    logWriter.execute {
        runCatching {
            val file = File(app.getExternalFilesDir(null) ?: return@execute, "wakan-iptv-log.txt")
            if (file.length() > MAX_LOG_BYTES) file.writeText("")
            file.appendText("$time $line\n")
        }
    }
}
