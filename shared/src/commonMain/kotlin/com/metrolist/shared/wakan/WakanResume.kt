/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/** Where a started item comes from: it decides its label and which player opens it. */
enum class WakanResumeKind { VIDEO, PHONE, TV_FILM, TV_EPISODE }

/**
 * Something started and not finished: a YouTube video, a video of the phone, an IPTV film or episode.
 * [id] is the video id, the phone file's queue id, or the IPTV stream number.
 */
data class WakanResumeItem(
    val kind: WakanResumeKind,
    val id: String,
    val title: String,
    /** A second line: the channel, the folder, the series. */
    val subtitle: String?,
    val image: String?,
    val positionMs: Long,
    val durationMs: Long,
    /** When it was last watched; 0 when unknown (an IPTV film saved by an older version, which also lacks its length). */
    val updatedAt: Long,
    /** The YouTube video itself, for the player. */
    val video: WakanVideo? = null,
    /** IPTV only: the file type and the subtitle reference the player needs. */
    val extension: String? = null,
    val subtitles: String? = null,
) {
    val key: String get() = "${kind.name}:$id"

    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val remainingMs: Long get() = (durationMs - positionMs).coerceAtLeast(0)
}

/** The one "Continue" list: everything started, the latest first, without what is seen or a month old. */
object WakanResume {
    const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * Seen: in its last 5 %, the end credits, never less than 30 s nor more than 3 min. The list and
     * every player's "start again from there" share this one rule.
     */
    fun isFinished(
        positionMs: Long,
        durationMs: Long,
    ): Boolean = durationMs > 0 && positionMs >= durationMs - (durationMs / 20).coerceIn(30_000L, 3 * 60_000L)

    fun merge(
        items: List<WakanResumeItem>,
        nowMs: Long,
        limit: Int = 20,
    ): List<WakanResumeItem> =
        items
            .asSequence()
            .filter { it.positionMs > 0 && !isFinished(it.positionMs, it.durationMs) }
            .filter { it.updatedAt <= 0 || nowMs - it.updatedAt <= MAX_AGE_MS }
            .sortedByDescending { it.updatedAt }
            .distinctBy { it.key }
            .take(limit)
            .toList()
}
