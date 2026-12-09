/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.cast

import java.net.URI
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * What happens when Wakan sends something to a TV, step by step (what the TV is, what it was asked,
 * what it answered), kept in a file that survives the app being closed so a failure at home can be
 * read later over USB. The Android app sets [sink].
 */
object WakanCastLog {
    @Volatile var sink: ((String) -> Unit)? = null

    private val clock = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

    fun line(message: String) {
        val write = sink ?: return
        runCatching { write("${LocalDateTime.now().format(clock)} $message") }
    }

    /** A stream address without what could identify an account (IPTV codes sit in the path). */
    fun safe(url: String): String =
        runCatching {
            val uri = URI(url)
            "${uri.scheme}://${uri.host}${if (uri.port >= 0) ":${uri.port}" else ""}/…${uri.path.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }}"
        }.getOrDefault("?")
}
