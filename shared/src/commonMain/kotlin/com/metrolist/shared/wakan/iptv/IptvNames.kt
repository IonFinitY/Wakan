/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

/** How good a version of a channel is, as the provider writes it in the name ("HD", "FHD", "RAW"…). */
enum class IptvQuality(
    internal val tokens: Set<String>,
) {
    UHD(setOf("4K", "UHD", "2160P", "3840P")),
    RAW(setOf("RAW")),
    FHD(setOf("FHD", "1080P", "1920P")),
    HD(setOf("HD", "720P")),
    STANDARD(emptySet()),
    LOW(setOf("SD", "LQ", "LOW")),
}

/** A provider name taken apart: "FR| TF1 HD ᴿᴬᵂ" → country FR, name "TF1", quality RAW. */
data class IptvName(
    val country: String?,
    val name: String,
    val quality: IptvQuality,
) {
    /** Same for every version of one channel: "TF1 HD" and "TF1 FHD" share it. */
    val key: String get() = (country.orEmpty() + "|" + IptvNames.keyFold(name)).uppercase()
}

object IptvNames {
    // Providers write tags in superscript ("ᴿᴬᵂ", "ⱽᴵᴾ", "⁶⁰ᶠᵖˢ"): read them as ordinary letters.
    private val superscripts =
        mapOf(
            'ᴬ' to 'A', 'ᴮ' to 'B', 'ᴰ' to 'D', 'ᴱ' to 'E', 'ᴳ' to 'G', 'ᴴ' to 'H', 'ᴵ' to 'I', 'ᴶ' to 'J',
            'ᴷ' to 'K', 'ᴸ' to 'L', 'ᴹ' to 'M', 'ᴺ' to 'N', 'ᴼ' to 'O', 'ᴾ' to 'P', 'ᴿ' to 'R', 'ᵀ' to 'T',
            'ᵁ' to 'U', 'ⱽ' to 'V', 'ᵂ' to 'W', 'ᵃ' to 'a', 'ᵇ' to 'b', 'ᶜ' to 'c', 'ᵈ' to 'd', 'ᵉ' to 'e',
            'ᶠ' to 'f', 'ᵍ' to 'g', 'ʰ' to 'h', 'ⁱ' to 'i', 'ʲ' to 'j', 'ᵏ' to 'k', 'ˡ' to 'l', 'ᵐ' to 'm',
            'ⁿ' to 'n', 'ᵒ' to 'o', 'ᵖ' to 'p', 'ʳ' to 'r', 'ˢ' to 's', 'ᵗ' to 't', 'ᵘ' to 'u', 'ᵛ' to 'v',
            'ʷ' to 'w', 'ˣ' to 'x', 'ʸ' to 'y', 'ᶻ' to 'z', '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3',
            '⁴' to '4', '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9',
        )

    // "FR| ", "|FR| ", "FR: ", "[FR] ", "FR - ".
    private val countryPrefix = Regex("""^\s*[|\[(]?\s*([A-Za-z]{2,3})\s*[|\]):]\s*-?\s*""")
    private val countryDash = Regex("""^\s*([A-Z]{2})\s+-\s+""")

    // A language written after the title, as film and series names do: "Dune (FR)", "Dune [EN] (2021)".
    private val countryTag = Regex("""\s*[(\[]\s*([A-Z]{2})\s*[)\]]""")

    internal val themeTags = setOf("MU", "SP", "VO", "TV", "HD", "4K")

    // Words that only tell the version apart and never belong to the channel's name.
    private val noise = setOf("VIP", "HEVC", "H265", "H264", "60FPS", "50FPS", "25FPS", "FPS", "BACKUP", "MULTI", "VF", "VFF", "VOSTFR")

    /** Without its accents, the rest as written: "L'ÉQUIPE" → "L'EQUIPE". */
    internal fun unaccented(text: String): String =
        buildString {
            text.forEach { c ->
                val base = if (c.isLetter() && c.code > 127) fold(c.toString()) else ""
                append(if (base.isEmpty()) c.toString() else if (c.isUpperCase()) base.uppercase() else base)
            }
        }

    fun plain(text: String): String = buildString { text.forEach { append(superscripts[it] ?: it) } }

    fun parse(raw: String): IptvName {
        var text = plain(raw).trim()
        var country: String? = null
        (countryPrefix.find(text) ?: countryDash.find(text))?.let { match ->
            // Providers also tag themes this way ("MU|" music, "ENF|" kids): only two letters name a country.
            country = match.groupValues[1].uppercase().takeIf { it.length == 2 && it !in themeTags }
            text = text.substring(match.range.last + 1)
        }
        if (country == null) {
            countryTag.findAll(text).firstOrNull { it.groupValues[1] !in themeTags && it.groupValues[1] !in noise }?.let { match ->
                country = match.groupValues[1]
                text = text.removeRange(match.range).trim()
            }
        }
        var quality = IptvQuality.STANDARD
        val kept = mutableListOf<String>()
        text.split(' ', '|', '_').filter { it.isNotBlank() }.forEach { word ->
            val upper = word.uppercase().trim('(', ')', '[', ']', '-')
            val found = IptvQuality.entries.firstOrNull { upper in it.tokens }
            when {
                found != null -> if (found.ordinal < quality.ordinal || quality == IptvQuality.STANDARD) quality = found
                upper in noise -> Unit
                else -> kept += word
            }
        }
        val name = kept.joinToString(" ").trim().ifBlank { text.trim() }
        return IptvName(country, name, quality)
    }

    /**
     * Lower case, no accents, letters and digits only: what search and grouping compare. Ligatures are
     * spelled out as typed on a keyboard: "Cœur" is found by "coeur".
     */
    fun fold(text: String): String = fold(text, spellLigatures = true)

    /**
     * The folding the channel keys were first made with ("œ" read as "o", "ñ" and "ß" kept): the
     * favourite and recent channels are stored by those keys, so they must not change.
     */
    internal fun keyFold(text: String): String = fold(text, spellLigatures = false)

    private fun fold(
        text: String,
        spellLigatures: Boolean,
    ): String =
        buildString {
            plain(text).lowercase().forEach { c ->
                val spelled =
                    when {
                        !spellLigatures -> null
                        c == 'œ' -> "oe"
                        c == 'æ' -> "ae"
                        c == 'ß' -> "ss"
                        c == 'ñ' -> "n"
                        c == 'ÿ' -> "y"
                        else -> null
                    }
                if (spelled != null) {
                    append(spelled)
                    return@forEach
                }
                val base =
                    when (c) {
                        'à', 'â', 'ä', 'á', 'ã' -> 'a'
                        'é', 'è', 'ê', 'ë' -> 'e'
                        'î', 'ï', 'í' -> 'i'
                        'ô', 'ö', 'ó', 'õ' -> 'o'
                        'ù', 'û', 'ü', 'ú' -> 'u'
                        'ç' -> 'c'
                        'œ' -> 'o'
                        else -> c
                    }
                if (base.isLetterOrDigit()) append(base)
            }
        }
}
