/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlin.math.abs
import kotlin.math.roundToLong

/** One line of subtitles: when it shows, when it goes, what it says. */
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/**
 * Subtitles found on the internet are timed for one release of a film. The usual mismatch is speed: a
 * European DVD or TV copy runs at 25 images a second, 4 % faster than the cinema's 24 (23.976), so its
 * subtitles drift until they are minutes off at the end. This reads SubRip and WebVTT files, tells which
 * speed each was made for (stated by the catalog, or found by matching its lines against another file
 * of known speed), and rewrites them for the speed the film is played at.
 */
object IptvSubtitleTiming {
    const val FILM_FPS = 23.976
    const val PAL_FPS = 25.0
    const val CINEMA_FPS = 24.0

    /**
     * Whether a copy playing at [frameRate] images a second runs at the European speed: 25, or 50 with
     * every image doubled (European TV), both 4 % faster than the cinema.
     */
    fun isPalSpeed(frameRate: Float): Boolean = abs(frameRate - 25f) < 0.5f || abs(frameRate - 50f) < 0.5f

    private val timeLine =
        // WebVTT may leave the hours out ("01:02.500").
        Regex("""(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{1,3})""")

    fun parse(text: String): List<SubtitleCue> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val cues = ArrayList<SubtitleCue>()
        var i = 0
        while (i < lines.size) {
            val match = timeLine.find(lines[i])
            if (match == null) {
                i++
                continue
            }
            val g = match.groupValues
            val start = millis(g[1], g[2], g[3], g[4])
            val end = millis(g[5], g[6], g[7], g[8])
            val body = ArrayList<String>()
            i++
            while (i < lines.size && lines[i].isNotBlank()) {
                body += lines[i]
                i++
            }
            if (body.isNotEmpty() && end > start) cues += SubtitleCue(start, end, body.joinToString("\n"))
        }
        return cues.sortedBy { it.startMs }
    }

    private fun millis(
        h: String,
        m: String,
        s: String,
        fraction: String,
    ): Long = (((h.toLongOrNull() ?: 0) * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + fraction.padEnd(3, '0').take(3).toLong()

    /** The cues as a SubRip file, which every player reads. */
    fun toSrt(cues: List<SubtitleCue>): String =
        buildString {
            cues.forEachIndexed { index, cue ->
                append(index + 1).append('\n')
                append(clock(cue.startMs)).append(" --> ").append(clock(cue.endMs)).append('\n')
                append(cue.text).append("\n\n")
            }
        }

    private fun clock(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        val h = t / 3_600_000
        val m = t / 60_000 % 60
        val s = t / 1000 % 60
        val x = t % 1000
        return "${two(h)}:${two(m)}:${two(s)},${x.toString().padStart(3, '0')}"
    }

    private fun two(value: Long) = value.toString().padStart(2, '0')

    /** Cues made for a copy at [fromFps], for a film played at [toFps], then moved by [offsetMs]. */
    fun retime(
        cues: List<SubtitleCue>,
        fromFps: Double,
        toFps: Double,
        offsetMs: Long = 0,
    ): List<SubtitleCue> {
        val factor = fromFps / toFps
        return cues.mapNotNull { cue ->
            val start = (cue.startMs * factor).roundToLong() + offsetMs
            val end = (cue.endMs * factor).roundToLong() + offsetMs
            if (end <= 0) null else SubtitleCue(start.coerceAtLeast(0), end, cue.text)
        }
    }

    /**
     * How [other]'s times relate to [reference]'s, from the lines both files share word for word:
     * other ≈ speed × reference + offset. Null when too few lines match (another translation).
     */
    fun relation(
        reference: List<SubtitleCue>,
        other: List<SubtitleCue>,
    ): Pair<Double, Long>? {
        val byText = HashMap<String, MutableList<Long>>()
        other.forEach { cue -> key(cue.text)?.let { byText.getOrPut(it) { ArrayList() } += cue.startMs } }
        val pairs =
            reference.mapNotNull { cue ->
                val starts = key(cue.text)?.let(byText::get)
                if (starts?.size == 1) cue.startMs.toDouble() to starts[0].toDouble() else null
            }
        if (pairs.size < MIN_SHARED_LINES) return null
        val mx = pairs.sumOf { it.first } / pairs.size
        val my = pairs.sumOf { it.second } / pairs.size
        val spread = pairs.sumOf { (x, _) -> (x - mx) * (x - mx) }
        if (spread == 0.0) return null
        val speed = pairs.sumOf { (x, y) -> (x - mx) * (y - my) } / spread
        return speed to (my - speed * mx).roundToLong()
    }

    /** The speed [other] was made for, knowing [reference] was made for [referenceFps]. */
    fun inferredFps(
        reference: List<SubtitleCue>,
        referenceFps: Double,
        other: List<SubtitleCue>,
    ): Double? {
        val (speed, _) = relation(reference, other) ?: return null
        // A slower file (longer times) was made for a slower copy.
        val fps = referenceFps / speed
        return listOf(FILM_FPS, PAL_FPS).firstOrNull { abs(it - fps) / it < 0.01 }
    }

    /** A file covering only part of the film ("cd1", "cd2"): its times stop halfway. */
    fun isPart(fileName: String?): Boolean = fileName != null && partFile.containsMatchIn(fileName)

    private fun key(text: String): String? =
        text
            .lowercase()
            .replace(markup, "")
            .filter { it.isLetter() || it == ' ' || it == '\n' }
            .replace('\n', ' ')
            .split(' ')
            .filter(String::isNotEmpty)
            .joinToString(" ")
            .takeIf { it.length >= 18 }

    // Android's regex engine (ICU) wants every brace escaped, even inside a class.
    private val markup = Regex("""<[^>]+>|\{[^\}]+\}""")
    private val partFile = Regex("""(?i)\bcd\s?\d\b|[._ -]cd\d[._ -]""")

    private const val MIN_SHARED_LINES = 40
}
