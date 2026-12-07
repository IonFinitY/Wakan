/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import com.metrolist.shared.wakan.iptv.IptvAccounts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A short IPTV diagnostic file beside the playback log, with the user's codes masked. */
object WakanTvLog {
    private var file: File? = null

    fun install(context: Context) {
        file = context.getExternalFilesDir(null)?.let { File(it, "wakan-iptv-log.txt") }
    }

    fun log(message: String) {
        val target = file ?: return
        var text = message
        IptvAccounts.current()?.let { account ->
            text = text.replace(account.username, "<user>").replace(account.password, "<pass>")
        }
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        runCatching {
            if (target.length() > 200_000) target.writeText("")
            target.appendText("$time $text\n")
        }
    }
}
