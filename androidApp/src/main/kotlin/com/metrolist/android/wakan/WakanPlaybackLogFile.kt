/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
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
    val dir = context.getExternalFilesDir(null) ?: return
    val file = File(dir, "wakan-playback-log.txt")
    scope.launch(Dispatchers.IO) {
        PlaybackEventLog.events.updates.debounce(3_000L).collect { events ->
            if (events.isNotEmpty()) runCatching { file.writeText(PlaybackEventLog.exportText()) }
        }
    }
}
