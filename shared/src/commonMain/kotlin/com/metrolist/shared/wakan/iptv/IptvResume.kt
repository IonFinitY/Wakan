/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.WakanResume
import kotlin.time.Clock

/** Where each film or episode was left, to start again from there. */
object IptvResume {
    /** What the player needs to open it again, and the "Continue" list to show it. */
    data class Info(
        val title: String,
        val extension: String?,
        /** The subtitle reference (see [IptvSubtitles.Ref]); for an episode it also names the series. */
        val subtitles: String?,
    )

    data class Entry(
        val id: Long,
        val episode: Boolean,
        val positionMs: Long,
        /** 0 for a place saved by an older version, which kept nothing else. */
        val durationMs: Long = 0,
        val updatedAt: Long = 0,
        val info: Info? = null,
    ) {
        /** The series an episode belongs to, read from its subtitle reference ("s:<series>:…"). */
        val seriesId: Long?
            get() =
                info
                    ?.subtitles
                    ?.split(':')
                    ?.takeIf { episode && it.firstOrNull() == "s" }
                    ?.getOrNull(1)
                    ?.toLongOrNull()
    }

    private const val FIELD = '\t'

    private fun key(
        id: Long,
        episode: Boolean,
    ) = (if (episode) "e" else "m") + id

    // One line per item: "m123=positionMs", then, tab-separated, duration, date, extension, subtitles, title.
    internal fun parse(text: String): List<Entry> =
        text.split('\n').mapNotNull { line ->
            val key = line.substringBefore('=', "")
            val fields = line.substringAfter('=', "").split(FIELD)
            val position = fields[0].toLongOrNull()
            val id = key.drop(1).toLongOrNull()
            if (key.isBlank() || position == null || id == null || key[0] !in "em") return@mapNotNull null
            val title = fields.getOrNull(5)?.takeIf { it.isNotBlank() }
            Entry(
                id = id,
                episode = key[0] == 'e',
                positionMs = position,
                durationMs = fields.getOrNull(1)?.toLongOrNull() ?: 0,
                updatedAt = fields.getOrNull(2)?.toLongOrNull() ?: 0,
                info = title?.let { Info(it, fields[3].ifBlank { null }, fields[4].ifBlank { null }) },
            )
        }

    internal fun format(entries: List<Entry>): String =
        entries.joinToString("\n") { entry ->
            val head = key(entry.id, entry.episode) + "=" + entry.positionMs
            val info = entry.info
            if (info == null && entry.updatedAt == 0L) return@joinToString head
            // Without details (saved by an older version) the title stays empty, and the date is still kept.
            listOf(
                head,
                entry.durationMs.toString(),
                entry.updatedAt.toString(),
                info?.extension.orEmpty(),
                info?.subtitles.orEmpty(),
                info?.title.orEmpty(),
            ).joinToString(FIELD.toString()) { it.replace('\n', ' ').replace(FIELD, ' ') }
        }

    /** Everything left part way, the latest first. */
    fun entries(): List<Entry> = parse(Settings.shared.wakanIptvResume)

    fun position(
        id: Long,
        episode: Boolean,
    ): Long = entries().firstOrNull { it.id == id && it.episode == episode }?.positionMs ?: 0L

    /** Kept unless it is the very start or the very end: then it starts over next time. */
    fun save(
        id: Long,
        episode: Boolean,
        positionMs: Long,
        durationMs: Long,
        info: Info? = null,
    ) {
        Settings.shared.wakanIptvResume =
            format(updated(entries(), id, episode, positionMs, durationMs, info, Clock.System.now().toEpochMilliseconds()))
    }

    /** Taken off the "Continue" list: it will start from the beginning next time. */
    fun forget(
        id: Long,
        episode: Boolean,
    ) {
        Settings.shared.wakanIptvResume = format(entries().filterNot { it.id == id && it.episode == episode })
    }

    /**
     * Places saved by an older version: dated now, so they leave the list after a month like the
     * rest; and an episode, whose series is unknown, gets [describe]d when its series' sheet opens.
     */
    fun dateUndated(nowMs: Long = Clock.System.now().toEpochMilliseconds()) {
        val entries = entries()
        if (entries.none { it.updatedAt == 0L }) return
        Settings.shared.wakanIptvResume = format(dated(entries, nowMs))
    }

    internal fun dated(
        entries: List<Entry>,
        nowMs: Long,
    ): List<Entry> = entries.map { if (it.updatedAt == 0L) it.copy(updatedAt = nowMs) else it }

    /** Gives an entry saved without details what the "Continue" list needs to show it; its place is kept. */
    fun describe(
        id: Long,
        episode: Boolean,
        info: Info,
        nowMs: Long = Clock.System.now().toEpochMilliseconds(),
    ) {
        val entries = entries()
        val described = described(entries, id, episode, info, nowMs)
        if (described != entries) Settings.shared.wakanIptvResume = format(described)
    }

    internal fun described(
        entries: List<Entry>,
        id: Long,
        episode: Boolean,
        info: Info,
        nowMs: Long,
    ): List<Entry> =
        entries.map {
            if (it.id == id && it.episode == episode && it.info == null) it.copy(info = info, updatedAt = nowMs) else it
        }

    internal fun updated(
        entries: List<Entry>,
        id: Long,
        episode: Boolean,
        positionMs: Long,
        durationMs: Long,
        info: Info?,
        nowMs: Long,
    ): List<Entry> {
        val previous = entries.firstOrNull { it.id == id && it.episode == episode }
        val kept = entries.filterNot { it.id == id && it.episode == episode }
        if (positionMs < 60 * 1000L || WakanResume.isFinished(positionMs, durationMs)) return kept
        val entry = Entry(id, episode, positionMs, durationMs, nowMs, info ?: previous?.info)
        return (listOf(entry) + kept).take(100)
    }
}
