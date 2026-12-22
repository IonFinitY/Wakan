/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

/** A line of the guide: a channel, or a whole numbered family ("DISNEY+ 1" to "DISNEY+ 33") on one line. */
sealed interface IptvGuideLine {
    val key: String

    data class Single(
        val channel: IptvChannel,
    ) : IptvGuideLine {
        override val key: String get() = channel.key
    }

    data class Family(
        override val key: String,
        val name: String,
        /** In the order of their numbers, those announcing a match or a programme in their name first. */
        val channels: List<IptvChannel>,
    ) : IptvGuideLine {
        val logo: String? get() = channels.firstNotNullOfOrNull { it.logo }
    }
}

/**
 * Providers sell dozens of numbered channels under one name ("LUXPLAY ACTION 1" to "34"): one line each, they
 * bury everything after them. They are put together from [MINIMUM] on.
 */
object IptvFamilies {
    private const val MINIMUM = 3

    // "DISNEY+ 12 -", "DISNEY+ 2 - Atlético vs Osasuna 2026-09-16": the name, the number, what is on.
    private val numbered = Regex("""^(.*?[^\s\d].*?)\s+#?(\d{1,3})(?:\s*[-:|]\s*(.*))?$""")

    // "FRANCE 3 ALSACE": the regional versions of a national channel.
    private val regional = Regex("""^(FRANCE 3)\s+(?!\d)(.+)$""", RegexOption.IGNORE_CASE)

    fun lines(channels: List<IptvChannel>): List<IptvGuideLine> {
        val members = channels.groupBy { familyKey(it) }
        val shown = mutableSetOf<String>()
        return channels.mapNotNull { channel ->
            val key = familyKey(channel)
            val family = key?.let { members.getValue(it) }.orEmpty()
            when {
                key == null || family.size < MINIMUM -> IptvGuideLine.Single(channel)
                shown.add(key) -> IptvGuideLine.Family(key, familyName(channel.name).orEmpty(), family.sortedBy { if (event(it.name) == null) 1 else 0 })
                else -> null
            }
        }
    }

    /** What a numbered channel says it shows ("Atlético de Madrid vs CA Osasuna"), or null. */
    fun event(name: String): String? =
        numbered
            .find(name.trim())
            ?.groupValues
            ?.get(3)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    /** Compares numbers as numbers: 2 comes before 10. */
    fun naturalKey(name: String): String = digits.replace(IptvNames.fold(name)) { it.value.padStart(NUMBER_WIDTH, '0') }

    private fun familyKey(channel: IptvChannel): String? {
        // The national channels (TF1, FRANCE 2) keep their own line.
        if (channel.number != null) return null
        return familyName(channel.name)?.let { "family|" + channel.country.orEmpty() + "|" + IptvNames.fold(it) }
    }

    private fun familyName(name: String): String? {
        val text = name.trim()
        return (numbered.find(text) ?: regional.find(text))?.groupValues?.get(1)?.trim()
    }

    private val digits = Regex("\\d+")
    private const val NUMBER_WIDTH = 8
}
