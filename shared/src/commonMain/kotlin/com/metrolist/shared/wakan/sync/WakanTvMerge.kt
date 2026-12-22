/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.sync

import kotlinx.serialization.Serializable

/** One thing kept in step between the TVs: what it is, or null once removed, and when that was last changed. */
@Serializable
data class WakanSyncItem(
    val at: Long,
    val value: String? = null,
)

/** One list (the favourites, the films started…) by its items' keys. */
typealias WakanSyncSection = Map<String, WakanSyncItem>

/** How a list is kept on the device: its order says which item was added last. */
enum class WakanSyncOrder { NONE, NEWEST_FIRST, NEWEST_LAST }

/**
 * Two TVs never agree by one replacing the other: each item goes by its latest change, removals included. The
 * lists themselves hold no dates, so what changed is found by comparing them with what was [track]ed before.
 */
object WakanTvMerge {
    /** A removal is remembered this long, for a TV switched off meanwhile. */
    private const val REMOVED_KEPT_MS = 180L * 86_400_000L

    /**
     * [known] brought up to date with the list as it is now ([current], key to value, in its own order). Null
     * [known]: never compared before, so nothing in it is newer than what another TV did on purpose.
     */
    fun track(
        known: WakanSyncSection?,
        current: List<Pair<String, String>>,
        order: WakanSyncOrder,
        now: Long,
        /** The date an item carries itself, when it does. */
        dated: (String) -> Long? = { null },
    ): WakanSyncSection {
        val result = mutableMapOf<String, WakanSyncItem>()
        var last = 0L
        (if (order == WakanSyncOrder.NEWEST_FIRST) current.asReversed() else current).forEachIndexed { index, (key, value) ->
            val before = known?.get(key)
            val fresh = if (known == null) index + 1L else now + index
            val own = dated(value)
            var at = own ?: before?.takeIf { it.value == value }?.at ?: fresh
            // Back in the list after a removal: later than it.
            if (before != null && before.value == null && at <= before.at) at = maxOf(fresh, before.at + 1)
            // Further up than an item it was under: it was used again.
            if (own == null && order != WakanSyncOrder.NONE && at <= last) at = maxOf(fresh, last + 1)
            last = maxOf(last, at)
            result[key] = WakanSyncItem(at, value)
        }
        known?.forEach { (key, item) ->
            if (key in result) return@forEach
            val removed = if (item.value == null) item else WakanSyncItem(maxOf(now, item.at + 1))
            if (now - removed.at < REMOVED_KEPT_MS) result[key] = removed
        }
        return result
    }

    /** Both, each item by its latest change; the same whichever TV works it out. */
    fun merge(
        one: WakanSyncSection,
        other: WakanSyncSection,
    ): WakanSyncSection =
        (one.keys + other.keys).associateWith { key ->
            listOfNotNull(one[key], other[key]).maxWith(compareBy<WakanSyncItem> { it.at }.thenBy(nullsFirst()) { it.value })
        }

    /** The list to keep on the device, in its order, [limit] items at most: the latest ones. */
    fun shown(
        section: WakanSyncSection,
        order: WakanSyncOrder,
        limit: Int = Int.MAX_VALUE,
    ): List<Pair<String, String>> {
        val latest =
            section.entries
                .mapNotNull { (key, item) -> item.value?.let { Triple(key, it, item.at) } }
                .sortedWith(compareByDescending<Triple<String, String, Long>> { it.third }.thenBy { it.first })
                .take(limit)
                .map { it.first to it.second }
        return if (order == WakanSyncOrder.NEWEST_LAST) latest.asReversed() else latest
    }

    /** [section] without what [shown] left out for want of room: dropped is not removed. */
    fun kept(
        section: WakanSyncSection,
        shown: List<Pair<String, String>>,
    ): WakanSyncSection {
        val keys = shown.mapTo(mutableSetOf()) { it.first }
        return section.filter { (key, item) -> item.value == null || key in keys }
    }
}
