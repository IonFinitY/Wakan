/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.cast

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.concurrent.Volatile
import kotlin.time.Clock

/**
 * What happens when Wakan sends something to a TV, step by step (what the TV is, what it was asked,
 * what it answered), kept in a file that survives the app being closed so a failure at home can be
 * read later over USB. The Android app sets [sink]. In common code since Metrolist moved Google Cast
 * there (12/2026).
 */
object WakanCastLog {
    @Volatile var sink: ((String) -> Unit)? = null

    fun line(message: String) {
        val write = sink ?: return
        runCatching { write("${stamp()} $message") }
    }

    /** A stream address without what could identify an account (IPTV codes sit in the path). */
    fun safe(url: String): String {
        val scheme = url.substringBefore("://", "")
        if (scheme.isEmpty()) return "?"
        val rest = url.substringAfter("://")
        val authority = rest.substringBefore('/').substringAfterLast('@')
        if (authority.isEmpty()) return "?"
        val path = rest.substringAfter('/', "").substringBefore('?').substringBefore('#')
        val extension = path.substringAfterLast('/').substringAfterLast('.', "")
        return "$scheme://$authority/…${if (extension.isEmpty()) "" else ".$extension"}"
    }

    private fun stamp(): String {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        fun two(value: Int) = value.toString().padStart(2, '0')
        return "${two(now.month.ordinal + 1)}-${two(now.day)} ${two(now.hour)}:${two(now.minute)}:${two(now.second)}"
    }
}
