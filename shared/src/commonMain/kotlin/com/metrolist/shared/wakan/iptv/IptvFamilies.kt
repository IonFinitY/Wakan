/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

/** A line of the guide: a channel, or a whole family ("DISNEY+ 1" to "DISNEY+ 33") on one line. */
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
        /** What it opens on: its channels, or smaller families ("LUXPLAY ACTION" in "LUXPLAY"). */
        val lines: List<IptvGuideLine>,
        /** Set when it has no name of its own and the screen gives it one. */
        val shelf: IptvChannelShelf? = null,
    ) : IptvGuideLine {
        val channels: List<IptvChannel> =
            lines.flatMap {
                when (it) {
                    is Single -> listOf(it.channel)
                    is Family -> it.channels
                }
            }
        val logo: String? get() = channels.firstNotNullOfOrNull { it.logo }
        val events: List<String> get() = channels.mapNotNull { it.event }

        /** This family or one inside it, with the ones it is opened from before it. */
        fun path(key: String): List<Family> {
            if (this.key == key) return listOf(this)
            return lines.filterIsInstance<Family>().firstNotNullOfOrNull { inner -> inner.path(key).takeIf { it.isNotEmpty() } }?.let { listOf(this) + it }.orEmpty()
        }
    }
}

/**
 * Providers sell dozens of channels under one name ("LUXPLAY ACTION 1" to "43", "SOCCER PPV 1" to "200"): one line
 * each, they bury everything after them. They are put together from [MINIMUM] on, by brand, then by number.
 */
object IptvFamilies {
    private const val MINIMUM = 3

    internal class Brand(
        val name: String,
        val theme: IptvTheme?,
        pattern: String,
    ) {
        val regex = Regex("^(?:$pattern)")
    }

    // Matched against the name in capitals without accents, the first one wins.
    private val brands =
        listOf(
            Brand("LUXPLAY", IptvTheme.CINEMA, "LUXPLAY"),
            Brand("DISNEY+", IptvTheme.KIDS, """DISNEY\+ ENFANTS"""),
            Brand("DISNEY+", IptvTheme.CINEMA, """DISNEY\+ FILMS"""),
            Brand("DISNEY+", IptvTheme.SPORT, """DISNEY\+ """),
            Brand("NETFLIX", IptvTheme.KIDS, "NETFLIX (ENFANTS|KIDS)"),
            Brand("NETFLIX", IptvTheme.CINEMA, "NETFLIX"),
            Brand("MARVEL", IptvTheme.CINEMA, "MARVEL"),
            Brand("AMAZON PRIME", IptvTheme.CINEMA, "AMAZON PRIME"),
            Brand("BEIN SPORTS", IptvTheme.SPORT, "BEIN SPORTS?"),
            Brand("BEIN ENFANTS", IptvTheme.KIDS, "BEIN (ANIME|KDS|KIDS|OD ENFANTS)"),
            Brand("BEIN CINEMA", IptvTheme.CINEMA, "BEIN (CINEMA|OD|ACTION|DOCUMENTARY)"),
            Brand("RMC SPORT", IptvTheme.SPORT, "RMC (TALK )?SPORT"),
            Brand("LIGUE 1+", IptvTheme.SPORT, "LIGUE ?1"),
            Brand("DAZN", IptvTheme.SPORT, "DAZN"),
            Brand("SKY SPORTS", IptvTheme.SPORT, "SKY SPORTS?"),
            Brand("L'ÉQUIPE LIVE", IptvTheme.SPORT, "L'EQUIPE LIVE"),
            Brand("EQUIDIA RACING", IptvTheme.SPORT, "EQUIDIA RACING"),
            Brand("CANAL PLAY", IptvTheme.CINEMA, "CANAL ?PLAY"),
            Brand("ORANGE CINEMA", IptvTheme.CINEMA, "ORANGE CINEMA"),
            Brand("FRANCE 3 RÉGIONS", IptvTheme.GENERAL, """(F3|FRANCE 3) [^\d]"""),
            Brand("BFM RÉGIONS", IptvTheme.NEWS, "BFM ?(ALSACE|PARIS|LYON|LILLE|MARSEILLE|DICI|GRAND LI|NICE|NORMANDIE|TOULON)"),
            Brand("POKEMON", IptvTheme.KIDS, "POKEMON"),
            Brand("CHRISTMAS", IptvTheme.CINEMA, "CHRISTMAS|XMAS"),
            Brand("RELAX", IptvTheme.OTHER, "RELAX"),
            Brand("STINGRAY", IptvTheme.MUSIC, "STINGRAY"),
            Brand("VEVO", IptvTheme.MUSIC, "VEVO"),
            Brand("MTV", IptvTheme.MUSIC, """MTV\b"""),
            Brand("MUSIC CHOICE", IptvTheme.MUSIC, "MC[- ]"),
        )

    internal fun brand(name: String): Brand? {
        val text = IptvNames.unaccented(name).uppercase() + " "
        return brands.firstOrNull { it.regex.containsMatchIn(text) }
    }

    // "LES SIMPSONS 4", "TELETOON+1" stays a channel of its own: the number stands apart.
    private val numbered = Regex("""^(.*?[^\s\d].*?)\s+#?\d{1,3}$""")

    fun lines(channels: List<IptvChannel>): List<IptvGuideLine> {
        val placed = mutableMapOf<String, IptvGuideLine.Family>()
        // A channel saying no country goes with the others of its name: "KARAOKE 4" with the French "KARAOKE 1".
        val main = channels.mapNotNull { it.country }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()

        fun gather(
            of: (IptvChannel) -> Pair<String, String>?,
            shelf: IptvChannelShelf? = null,
            inside: (List<IptvChannel>) -> List<IptvGuideLine>,
        ) {
            channels
                // The national channels (TF1, FRANCE 2) keep their own line.
                .filter { it.number == null && it.key !in placed && (shelf == null || it.shelf == shelf) }
                .groupBy { of(it)?.first }
                .forEach { (key, members) ->
                    if (key == null || members.size < MINIMUM) return@forEach
                    val name = of(members.first())!!.second
                    val lines = inside(members)
                    // "RELAX" holding only "RELAX 1" to "15" opens on them at once.
                    val opened = (lines.singleOrNull() as? IptvGuideLine.Family)?.lines ?: lines
                    val line = IptvGuideLine.Family(key, name, opened, shelf)
                    members.forEach { placed[it.key] = line }
                }
        }
        gather({ channel -> brand(channel.name)?.let { "brand|${channel.country ?: main}|${it.name}" to it.name } }) { byNumber(it, main) }
        gather({ numberedFamily(it, main) }) { announcedFirst(it) }
        IptvChannelShelf.entries.forEach { shelf -> gather({ "shelf|$shelf" to shelf.name }, shelf) { members -> members.map { IptvGuideLine.Single(it) } } }

        val all = channels.map { placed[it.key] ?: IptvGuideLine.Single(it) }.distinctBy { it.key }
        // The shelves hold no channel people look for by its name: after everything else.
        return all.sortedBy { (it as? IptvGuideLine.Family)?.shelf?.ordinal ?: -1 }
    }

    private fun byNumber(
        channels: List<IptvChannel>,
        main: String,
    ): List<IptvGuideLine> {
        val families = channels.groupBy { numberedFamily(it, main)?.first }.filter { it.key != null && it.value.size >= MINIMUM }
        return channels
            .map { channel ->
                val key = numberedFamily(channel, main)?.first
                families[key]?.let { IptvGuideLine.Family(key!!, numberedFamily(it.first(), main)!!.second, announcedFirst(it)) } ?: IptvGuideLine.Single(channel)
            }.distinctBy { it.key }
    }

    private fun announcedFirst(channels: List<IptvChannel>) = channels.sortedBy { if (it.event == null) 1 else 0 }.map { IptvGuideLine.Single(it) }

    /** Compares numbers as numbers: 2 comes before 10. */
    fun naturalKey(name: String): String = digits.replace(IptvNames.fold(name)) { it.value.padStart(NUMBER_WIDTH, '0') }

    private fun numberedFamily(
        channel: IptvChannel,
        main: String,
    ): Pair<String, String>? {
        val name = numbered.find(channel.name)?.groupValues?.get(1) ?: return null
        return "family|${channel.country ?: main}|${IptvNames.fold(name)}" to name
    }

    private val digits = Regex("\\d+")
    private const val NUMBER_WIDTH = 8
}
