/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Instant

/** The groups the live channels are shown in, whatever the provider's own categories are. */
enum class IptvTheme { GENERAL, NEWS, SPORT, CINEMA, KIDS, DOCS, MUSIC, OTHER }

/** Channels nobody looks for one by one in the guide: films and series on a loop, foreign channels in 4K. */
enum class IptvChannelShelf { LOOPS, WORLD_4K }

/** One channel, all its versions together: "TF1" stands for TF1 HD, TF1 FHD, TF1 RAW… */
data class IptvChannel(
    val key: String,
    val name: String,
    val country: String?,
    val logo: String?,
    val theme: IptvTheme,
    /** Its number on French terrestrial TV (1 = TF1), when it has one. */
    val number: Int?,
    /** Best first for this device; the player falls back down the list when one fails. */
    val versions: List<IptvStream>,
    /** The match or programme the provider announces in the channel's name. */
    val event: String? = null,
    val shelf: IptvChannelShelf? = null,
) {
    val epgStream: IptvStream get() = versions.firstOrNull { it.epgId != null } ?: versions.first()
}

data class IptvLiveCatalog(
    val channels: List<IptvChannel>,
    /** Countries found, the most common first, with how many channels each has. */
    val countries: List<Pair<String, Int>>,
)

object IptvLive {
    private val mutex = Mutex()
    // Reset by the background update outside the mutex: every reader must see it at once.
    @Volatile private var cached: Pair<IptvAccount, IptvLiveCatalog>? = null
    private var loadedAtMs = 0L
    private const val MAX_AGE_MS = 6 * 60 * 60 * 1000L

    internal fun reset() {
        cached = null
    }

    /**
     * The channel list, fetched once and kept for a few hours. Versions come in [PHONE_QUALITY] order;
     * [versions] gives them in another device's order. Read and parsed off the main thread: the list is big.
     */
    suspend fun catalog(
        account: IptvAccount,
        refresh: Boolean = false,
    ): IptvLiveCatalog =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val now = Clock.System.now().toEpochMilliseconds()
                cached?.takeIf { !refresh && it.first == account && now - loadedAtMs < MAX_AGE_MS }?.let { return@withLock it.second }
                val (categoriesText, streamsText) = IptvCatalogs.raw(account, IptvSection.LIVE)
                val categories = IptvParse.categories(categoriesText).associateBy { it.id }
                val streams = IptvParse.live(streamsText)
                build(streams, categories, PHONE_QUALITY).also {
                    keepSaved(it.channels)
                    cached = account to it
                    loadedAtMs = now
                }
            }
        }

    /** [channel]'s versions, best first for a device that prefers [quality]. */
    fun versions(
        channel: IptvChannel,
        quality: List<IptvQuality>,
    ): List<IptvStream> = sortedByQuality(channel.versions, quality)

    private fun sortedByQuality(
        versions: List<IptvStream>,
        quality: List<IptvQuality>,
    ) = versions.sortedBy { quality.indexOf(it.parsed.quality).let { i -> if (i < 0) quality.size else i } }

    fun build(
        streams: List<IptvStream>,
        categories: Map<String, IptvCategory>,
        quality: List<IptvQuality>,
        now: Instant = Clock.System.now(),
    ): IptvLiveCatalog {
        var heading = ""
        val entries =
            streams.mapNotNull { stream ->
                IptvTidy.heading(stream.rawName)?.let {
                    heading = it.uppercase()
                    return@mapNotNull null
                }
                val category = stream.categoryId?.let { categories[it]?.name }?.let { IptvNames.plain(it).uppercase() }
                val tidied = IptvTidy.tidy(stream.rawName, category, now)
                if (tidied.name.isBlank()) null else Entry(stream, tidied, category, heading)
            }
        // "4K| TF1" or "MU| TRACE URBAN" say no country: they are the channel most of the list is about, when it has it.
        val main = entries.mapNotNull { it.tidied.country }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val known = entries.filter { it.tidied.country == main }.mapTo(mutableSetOf()) { it.tidied.identity }
        val channels =
            entries
                .groupBy { (it.tidied.country ?: main?.takeIf { _ -> it.tidied.identity in known }).orEmpty() + "|" + it.tidied.identity.uppercase() }
                .map { (key, versions) ->
                    val sorted = sortedByQuality(versions.map { it.stream }, quality)
                    val first = versions.first { it.stream === sorted.first() }.tidied
                    val country = key.substringBefore('|').ifEmpty { null }
                    val number = if (country == null || country == "FR") tntNumbers[first.identity] else null
                    val shelf = shelfOf(versions, country).takeIf { number == null }
                    IptvChannel(
                        key = key,
                        name = first.name,
                        country = country,
                        logo = sorted.firstNotNullOfOrNull { it.icon },
                        theme = if (number != null) IptvTheme.GENERAL else themeOf(versions, first.name, shelf),
                        number = number,
                        versions = sorted,
                        event = versions.firstNotNullOfOrNull { it.tidied.event },
                        shelf = shelf,
                    )
                }.sortedWith(compareBy<IptvChannel>({ it.number ?: Int.MAX_VALUE }, { IptvFamilies.naturalKey(it.name) }))
        val countries =
            channels.groupingBy { it.country ?: "" }.eachCount()
                .filterKeys { it.isNotBlank() }
                .toList()
                .sortedByDescending { it.second }
        return IptvLiveCatalog(channels, countries)
    }

    /**
     * The countries the user keeps (ALL_COUNTRIES for every one); by default the app's own language when the
     * provider has it (French: FR, QC, BE, CH), otherwise the one the provider has most channels for.
     */
    fun chosenCountries(catalog: IptvLiveCatalog): Set<String> {
        val saved = Settings.shared.wakanIptvCountries
        if (saved == ALL_COUNTRIES) return emptySet()
        saved.split(',').filter { it.isNotBlank() }.toSet().takeIf { it.isNotEmpty() }?.let { return it }
        val own = IptvVod.ownLanguage()
        val present = catalog.countries.map { it.first }.filter { it in own }.toSet()
        return present.ifEmpty { setOfNotNull(catalog.countries.firstOrNull()?.first) }
    }

    /** [countries] empty shows every country; null goes back to the default. */
    fun setChosenCountries(countries: Set<String>?) {
        Settings.shared.wakanIptvCountries =
            when {
                countries == null -> ""
                countries.isEmpty() -> ALL_COUNTRIES
                else -> countries.joinToString(",")
            }
    }

    private const val ALL_COUNTRIES = "*"

    /** The languages the channels are in, one country per language: the app's own first, then the best stocked. */
    fun languages(catalog: IptvLiveCatalog): List<String> =
        catalog.countries
            .groupBy({ IptvVod.canonical(it.first) }, { it.second })
            .mapValues { it.value.sum() }
            .entries
            .sortedWith(compareBy<Map.Entry<String, Int>> { IptvVod.languageRank(it.key) }.thenByDescending { it.value })
            .map { it.key }

    /** True when the user picked the countries (or every one), false while they follow the default. */
    fun countriesChosenByUser(): Boolean = Settings.shared.wakanIptvCountries.isNotEmpty()

    fun visible(catalog: IptvLiveCatalog): List<IptvChannel> {
        val countries = chosenCountries(catalog)
        if (countries.isEmpty()) return catalog.channels.sortedBy { if (it.number != null) 0 else IptvVod.languageRank(it.country) }
        val wanted = IptvVod.wanted(countries)
        return catalog.channels
            .filter { it.country == null || it.country in wanted }
            // The national channels (numbered) keep their place at the top, then the own language first.
            .sortedBy { if (it.number != null) 0 else IptvVod.languageRank(it.country) }
    }

    fun favorites(): List<String> = Settings.shared.wakanIptvFavorites.split('\n').filter { it.isNotBlank() }

    fun isFavorite(channel: IptvChannel): Boolean = channel.key in favorites()

    fun toggleFavorite(channel: IptvChannel) {
        val current = favorites()
        Settings.shared.wakanIptvFavorites = (if (channel.key in current) current - channel.key else current + channel.key).joinToString("\n")
    }

    /** Favourites and recents saved before several spellings became one channel follow it to its key. */
    private fun keepSaved(channels: List<IptvChannel>) {
        val keys = channels.mapTo(mutableSetOf()) { it.key }
        val moved = channels.flatMap { channel -> channel.versions.map { it.parsed.key to channel.key } }.toMap()

        fun follow(saved: List<String>) = saved.map { if (it in keys) it else moved[it] ?: it }.distinct()
        favorites().let { saved -> follow(saved).takeIf { it != saved }?.let { Settings.shared.wakanIptvFavorites = it.joinToString("\n") } }
        recents().let { saved -> follow(saved).takeIf { it != saved }?.let { Settings.shared.wakanIptvRecents = it.joinToString("\n") } }
    }

    fun recents(): List<String> = Settings.shared.wakanIptvRecents.split('\n').filter { it.isNotBlank() }

    fun markWatched(channel: IptvChannel) {
        Settings.shared.wakanIptvRecents = (listOf(channel.key) + recents().filter { it != channel.key }).take(20).joinToString("\n")
    }

    fun search(
        channels: List<IptvChannel>,
        query: String,
    ): List<IptvChannel> {
        val search = IptvNames.Search(query)
        val folded = search.folded
        if (folded.isEmpty()) return channels
        return channels
            .mapNotNull { channel -> search.rank(channel.name + " " + channel.event.orEmpty())?.let { channel to it } }
            .sortedWith(
                compareBy(
                    { it.second },
                    { IptvVod.languageRank(it.first.country) },
                    { if (IptvNames.fold(it.first.name).startsWith(folded)) 0 else 1 },
                ),
            ).map { it.first }
    }

    val PHONE_QUALITY = listOf(IptvQuality.FHD, IptvQuality.HD, IptvQuality.STANDARD, IptvQuality.RAW, IptvQuality.UHD, IptvQuality.LOW)
    // The order an Android TV asks a channel's versions in (see [versions]).
    val TV_QUALITY = listOf(IptvQuality.RAW, IptvQuality.FHD, IptvQuality.UHD, IptvQuality.HD, IptvQuality.STANDARD, IptvQuality.LOW)

    private class Entry(
        val stream: IptvStream,
        val tidied: IptvTidied,
        val category: String?,
        /** The provider's heading over it in the list ("HIGHLIGHTS DISNEY+ ENF"). */
        val heading: String,
    )

    private val loopCategories = Regex("""\bPREMIUM PLAY\b|LUXPLAY|24/7|24/24|\bVOD\b""")
    private val kidsHeadings = Regex("""\bENF\b|ENFANT|KIDS|ANIMATION|CARTOON""")

    private fun shelfOf(
        versions: List<Entry>,
        country: String?,
    ): IptvChannelShelf? =
        when {
            versions.all { it.category != null && loopCategories.containsMatchIn(it.category) } -> IptvChannelShelf.LOOPS
            country == null && versions.all { it.category?.startsWith("4K") == true } -> IptvChannelShelf.WORLD_4K
            else -> null
        }

    private fun themeOf(
        versions: List<Entry>,
        name: String,
        shelf: IptvChannelShelf?,
    ): IptvTheme {
        val channel = IptvNames.fold(name)
        IptvFamilies.brand(name)?.theme?.let { return it }
        if (newsChannels.any { channel.startsWith(it) }) return IptvTheme.NEWS
        if (versions.any { it.tidied.eventSlot }) return IptvTheme.SPORT
        // "FR| PRIME 60FPS" is a source holding every kind of channel, not films.
        val categories = versions.mapNotNull { it.category }.filterNot { "PRIME" in it }

        fun find(text: String) = themeWords.firstOrNull { (_, words) -> words.any { it in text } }?.first
        find(IptvNames.plain(name).uppercase())?.let { return it }
        return when (shelf) {
            IptvChannelShelf.LOOPS -> if (versions.any { kidsHeadings.containsMatchIn(it.heading) }) IptvTheme.KIDS else IptvTheme.CINEMA
            IptvChannelShelf.WORLD_4K -> IptvTheme.OTHER
            null -> find(categories.joinToString(" ")) ?: IptvTheme.GENERAL
        }
    }

    private val themeWords =
        listOf(
            IptvTheme.KIDS to listOf("ENFANT", "KIDS", "JEUNESSE", "CARTOON", "DISNEY JUNIOR", "DISNEY CHANNEL", "TELETOON", "TOONAMI", "DREAM WORKS", "DREAMWORKS", "PITCHOUN", "GULLI", "TIJI", "NICKELODEON"),
            IptvTheme.SPORT to listOf("SPORT", "BEIN", "DAZN", "LIGUE", "EUROSPORT", "EQUIPE", "SOCCER", "FOOT", "RMC SPORT", "GOLF", "TENNIS", "NBA", "NFL", "UFC", "FORMULE", "FORMULA", "RED BULL"),
            IptvTheme.CINEMA to listOf("CINE", "CINÉ", "FILM", "MOVIE", "PRIME", "NETFLIX", "OCS", "PARAMOUNT", "TCM", "MAX PPV", "SERIE"),
            IptvTheme.DOCS to listOf("DOCU", "DISCOVERY", "NATIONAL GEO", "HISTOIRE", "PLANETE", "PLANÈTE", "USHUAIA", "SCIENCE", "ANIMAUX"),
            IptvTheme.MUSIC to listOf("MUSIC", "MUSIQUE", "MCM", "MTV", "TRACE", "CONCERT", "MU|"),
            IptvTheme.NEWS to listOf("INFO", "NEWS", "ACTU"),
        )

    private val newsChannels =
        listOf("bfmtv", "bfm", "cnews", "lci", "franceinfo", "euronews", "france24", "lcp", "publicsenat",
            "cnn", "cnbc", "aljazeera", "i24", "bloomberg", "nhkworld", "tv5mondeinfo", "africa24", "monacoinfo", "lachainemeteo")

    // Numbering of French terrestrial TV since the June 2025 renumbering.
    private val tntNumbers =
        mapOf(
            "tf1" to 1, "france2" to 2, "france3" to 3, "france4" to 4, "france5" to 5, "m6" to 6, "arte" to 7,
            "lcp" to 8, "w9" to 9, "tmc" to 10, "tfx" to 11, "gulli" to 12, "bfmtv" to 13, "cnews" to 14,
            "lci" to 15, "franceinfo" to 16, "cstar" to 17, "t18" to 18, "novo19" to 19, "tf1seriesfilms" to 20,
            "lequipe" to 21, "6ter" to 22, "rmcstory" to 23, "rmcdecouverte" to 24, "cherie25" to 25,
        )
}
