/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import com.metrolist.shared.BuildConfig
import com.metrolist.shared.cast.WakanCastLog
import com.metrolist.shared.cast.WakanIptvCast
import com.metrolist.shared.youtube.playback.PlaybackEventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import java.io.File

/**
 * Mirrors the in-memory playback log (stalls, network loss, recoveries, quality changes) to
 * Android/data/<package>/files/wakan-playback-log.txt, so cuts can be diagnosed over USB with
 * `adb shell cat` even on the optimized build, and the log survives the app being closed.
 */
@OptIn(FlowPreview::class)
fun installWakanPlaybackLogFile(
    context: Context,
    scope: CoroutineScope,
) {
    // What FCast TVs are told along with the app's name; set even when there is nowhere to keep the logs.
    WakanIptvCast.appVersion = BuildConfig.APP_VERSION
    val dir = context.getExternalFilesDir(null) ?: return
    val file = File(dir, "wakan-playback-log.txt")
    // What happened each time something was sent to a TV, kept across restarts (the log above is not).
    val castLog = File(dir, "wakan-cast-log.txt")
    // Written on the IPTV log's thread, in order: lines often come from the main thread.
    WakanCastLog.sink = { line ->
        logWriter.execute {
            runCatching {
                if (castLog.length() > 256_000) castLog.writeText(castLog.readText().takeLast(128_000))
                castLog.appendText(line + "\n")
            }
        }
    }
    scope.launch(Dispatchers.IO) {
        PlaybackEventLog.events.updates.debounce(3_000L).collect { events ->
            if (events.isNotEmpty()) runCatching { file.writeText(PlaybackEventLog.exportText()) }
        }
    }
}
