/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/** Ids of the phone's own music and videos ("wakanlocal:…", "wakanlocalaudio:…"): YouTube must never receive them. */
object WakanLocalIds {
    fun isLocal(id: String?): Boolean = id != null && id.startsWith("wakanlocal")

    fun <V> withoutLocal(votes: Map<String, V>): Map<String, V> = votes.filterKeys { !isLocal(it) }
}
