/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.time.Instant

/** A line of the provider's list, cleaned: "End | Inter vs. Lazio | … | FR: DAZN PPV 10" is "DAZN PPV 10". */
internal data class IptvTidied(
    val country: String?,
    val name: String,
    /** The match or programme the provider announces on it, unless it is over. */
    val event: String?,
    /** An on-air slot for matches ("SOCCER PPV 8"), whatever it announces today. */
    val eventSlot: Boolean = false,
) {
    /** Same for every spelling of one channel: "SP| EUROSPORT 1", "PRIME| EUROSPORT 1" and "EUROSPORT 1 HD". */
    val identity: String get() = IptvTidy.identity(name)
}

internal object IptvTidy {
    // "##### SPORTS HD #####": the provider's own headings, not channels.
    private val heading = Regex("""^#{2,}\s*(.*?)\s*#{2,}$""")

    // "Next | Inter vs. Lazio | Supercoupe | 2026-12-22 | 20:00 (GMT) | 8K EXCLUSIVE | FR: DAZN PPV 10".
    private val eventFirst = Regex("""^(.*)\|\s*([A-Z]{2}):\s*([^|:]+?\s\d{1,3})\s*$""")

    // "Tennis: Mensik vs Tien @ Sep 6 04:03 AM :MAX FR  01".
    private val eventThenBrand = Regex("""^(.*):\s*([A-Z][A-Z0-9+]{1,12})\s+([A-Z]{2})\s+0*(\d{1,3})\s*$""")

    // "DISNEY+ 12 -", "DISNEY+ 2 - Atlético vs Osasuna 2026-09-16".
    private val eventLast = Regex("""^(.*?[^\s\d].*?\s\d{1,3})\s+-\s*(.*)$""")

    // "PRIME| SYFY": a tag for the source, not the channel's name.
    private val sourceTag = Regex("""^\s*[A-Za-z0-9+]{4,6}\s*\|\s*""")
    private val strayTag = Regex("""^FRI\s+|\s*\(PRIME\)""")
    private val ultraHd = Regex("""\b(HDR/)?UHD/4K\+?""", RegexOption.IGNORE_CASE)
    private val categoryCountry = Regex("""^\s*([A-Z]{2})\s*\|""")
    private val leadingZeros = Regex("""\b0+(?=\d)""")

    fun heading(raw: String): String? = heading.find(IptvNames.plain(raw).trim())?.groupValues?.get(1)

    fun tidy(
        raw: String,
        category: String?,
        now: Instant,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): IptvTidied {
        val text = IptvNames.plain(raw).trim()
        eventFirst.find(text)?.let { match ->
            val (announced, country, name) = match.destructured
            return IptvTidied(country, spaced(name), announced(announced, now, zone), eventSlot = true)
        }
        eventThenBrand.find(text)?.let { match ->
            val (announced, brand, country, number) = match.destructured
            val name = if (category?.contains("$brand PPV") == true) "$brand PPV" else brand
            return IptvTidied(country, "$name $number", current(announced, now, zone), eventSlot = true)
        }
        val parsed = IptvNames.parse(text.replace(sourceTag, "").replace(ultraHd, "UHD"))
        val country = parsed.country ?: category?.let { categoryCountry.find(IptvNames.plain(it))?.groupValues?.get(1) }?.takeIf { it !in IptvNames.themeTags }
        val name = spaced(parsed.name.replace(strayTag, ""))
        val match = eventLast.find("$name ") ?: return IptvTidied(country, name, null)
        return IptvTidied(country, match.groupValues[1], current(match.groupValues[2], now, zone), eventSlot = true)
    }

    private fun spaced(text: String) = text.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    fun identity(name: String): String = IptvNames.fold(name.replace(leadingZeros, "")).let { sameChannel[it] ?: it }

    /** "Next | Inter vs. Lazio | Supercoupe | 2026-12-22 | 20:00 (GMT)" → "Inter vs. Lazio · 22/12 21:00". */
    private fun announced(
        text: String,
        now: Instant,
        zone: TimeZone,
    ): String? {
        val parts = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val status = parts.firstOrNull()?.lowercase() ?: return null
        if (status == "end" || status.startsWith("no event")) return null
        val title = (if (status in setOf("next", "live", "now")) parts.getOrNull(1) else parts.first()) ?: return null
        val start =
            date(text, now, zone)?.let { day ->
                gmtTime.find(text)?.let { runCatching { LocalDateTime(day.year, day.month.number, day.day, it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.getOrNull() }
            }?.toInstant(TimeZone.UTC)
        if (start == null) return current(text, now, zone)?.let { title }
        if (now - start > OVER_AFTER) return null
        val local = start.toLocalDateTime(zone)
        fun two(value: Int) = value.toString().padStart(2, '0')
        return "$title · ${two(local.day)}/${two(local.month.number)} ${two(local.hour)}:${two(local.minute)}"
    }

    /** [text] unless the day it gives is past: providers leave September's matches on until the next season. */
    private fun current(
        text: String,
        now: Instant,
        zone: TimeZone,
    ): String? {
        val today = now.toLocalDateTime(zone).date
        val day = date(text, now, zone)
        return text.trim(' ', '-', '|', '@').takeIf { it.isNotEmpty() && (day == null || today.toEpochDays() - day.toEpochDays() <= 1) }
    }

    private fun date(
        text: String,
        now: Instant,
        zone: TimeZone,
    ): LocalDate? =
        runCatching {
            yearFirst.find(text)?.let { return@runCatching LocalDate(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
            yearLast.find(text)?.let { return@runCatching LocalDate(it.groupValues[3].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt()) }
            monthName.find(text)?.let { match ->
                // No year given: the nearest one.
                val today = now.toLocalDateTime(zone).date
                val month = months.indexOf(match.groupValues[1]) + 1
                (-1..1).map { LocalDate(today.year + it, month, match.groupValues[2].toInt()) }.minBy { abs((it.toEpochDays() - today.toEpochDays()).toLong()) }
            }
        }.getOrNull()

    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val yearFirst = Regex("""\b(20\d\d)-(\d\d)-(\d\d)\b""")
    private val yearLast = Regex("""\b(\d\d)-(\d\d)-(20\d\d)\b""")
    private val monthName = Regex("""@\s*(${months.joinToString("|")})[a-z]*\s+(\d{1,2})\b""")
    private val gmtTime = Regex("""\b(\d{1,2}):(\d\d)\s*\(GMT\)""")
    private val OVER_AFTER = kotlin.time.Duration.parse("4h")

    // One channel under two names, as [IptvNames.fold] writes them.
    private val sameChannel =
        mapOf(
            "novelastv" to "novelas", "ushuaia" to "ushuaiatv", "tf1series" to "tf1seriesfilms", "cnnnews" to "cnn",
            "nickelodeonjr" to "nickelodeonjunior", "nickelodeon4teen" to "nickelodeonteen", "paramountchannel" to "paramount",
            "rmcalertesecurs" to "rmcalertesecours", "rtsun" to "rts1", "rtsdeux" to "rts2", "cinefamilly" to "cinefamily",
            "planetecrime" to "planeteci", "nationalgeographic" to "nationalgeo", "discoveryinvestigation" to "discoveryid",
            "histoire" to "histoiretv", "scienceetvietv" to "scienceetvie", "sciencevie" to "scienceetvie",
            "chassepeche" to "chasseetpeche", "automotolachaine" to "automoto", "lcp100" to "lcp", "lequipe21" to "lequipe",
            "lachaineequipe" to "lequipe", "bblackcaribbean" to "blackcaribbean", "guadloupepremiere" to "guadeloupe1ere",
            "canalcinemas" to "canalcinema", "canalpremierleague" to "canalpl", "canalformula1" to "canalformule1",
            "canalsports" to "canalsport", "canalsport360" to "canal360", "tracesports" to "tracesportstars", "es1channel" to "es1", "monacotv" to "tvmonaco",
            "bfmlyonmetropole" to "bfmlyon", "bfmmarseilleprovence" to "bfmmarseille", "bfmlille" to "bfmgrandlille",
            "business" to "bfmbusiness", "nautical" to "nauticalchannel", "euronewsendirect" to "euronews",
            "cstarhitsfrance" to "cstarhits", "foot2424" to "foot", "mtvfrance" to "mtv",
        )
}
