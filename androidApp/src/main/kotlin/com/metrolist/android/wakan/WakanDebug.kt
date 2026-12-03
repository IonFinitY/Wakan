/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import com.metrolist.android.BuildConfig
import com.metrolist.shared.wakan.WakanVideoRepository
import java.io.File

/**
 * Debug builds only: keeps the last raw YouTube response of each kind in the app's private
 * files (files/wakan-debug/), readable over USB with `adb exec-out run-as … cat`.
 */
fun installWakanDebugSink(context: Context) {
    if (!BuildConfig.DEBUG || WakanVideoRepository.debugResponseSink != null) return
    val dir = File(context.filesDir, "wakan-debug")
    WakanVideoRepository.debugResponseSink = { kind, body ->
        runCatching {
            dir.mkdirs()
            File(dir, "$kind.json").writeText(body)
        }
    }
}
