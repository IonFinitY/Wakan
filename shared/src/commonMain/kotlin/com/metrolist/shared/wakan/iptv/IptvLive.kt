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

/** The groups the live channels are shown in, whatever the provider's own categories are. */
enum class IptvTheme { GENERAL, NEWS, SPORT, CINEMA, KIDS, DOCS, MUSIC, OTHER }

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
    ): IptvLiveCatalog {
        val channels =
            streams
                .filter { it.parsed.name.isNotBlank() }
                .groupBy { it.parsed.key }
                .map { (key, versions) ->
                    val sorted = sortedByQuality(versions, quality)
                    val first = sorted.first()
                    val categoryNames = versions.mapNotNull { v -> v.categoryId?.let { categories[it]?.name } }
                    IptvChannel(
                        key = key,
                        name = first.parsed.name,
                        country = first.parsed.country,
                        logo = sorted.firstNotNullOfOrNull { it.icon },
                        theme = themeOf(first.parsed.name, categoryNames),
                        number = if (first.parsed.country == null || first.parsed.country == "FR") tntNumbers[IptvNames.fold(first.parsed.name)] else null,
                        versions = sorted,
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

    fun recents(): List<String> = Settings.shared.wakanIptvRecents.split('\n').filter { it.isNotBlank() }

    fun markWatched(channel: IptvChannel) {
        Settings.shared.wakanIptvRecents = (listOf(channel.key) + recents().filter { it != channel.key }).take(20).joinToString("\n")
    }

    fun search(
        channels: List<IptvChannel>,
        query: String,
    ): List<IptvChannel> {
        val folded = IptvNames.fold(query)
        if (folded.isEmpty()) return channels
        return channels
            .filter { IptvNames.fold(it.name).contains(folded) }
            .sortedWith(compareBy({ IptvVod.languageRank(it.country) }, { if (IptvNames.fold(it.name).startsWith(folded)) 0 else 1 }))
    }

    val PHONE_QUALITY = listOf(IptvQuality.FHD, IptvQuality.HD, IptvQuality.STANDARD, IptvQuality.RAW, IptvQuality.UHD, IptvQuality.LOW)
    // The order an Android TV asks a channel's versions in (see [versions]).
    val TV_QUALITY = listOf(IptvQuality.RAW, IptvQuality.FHD, IptvQuality.UHD, IptvQuality.HD, IptvQuality.STANDARD, IptvQuality.LOW)

    private fun themeOf(
        name: String,
        categories: List<String>,
    ): IptvTheme {
        val text = IptvNames.plain((listOf(name) + categories).joinToString(" ")).uppercase()
        val channel = IptvNames.fold(name)
        return when {
            newsChannels.any { channel.startsWith(it) } -> IptvTheme.NEWS
            tntNumbers.containsKey(channel) -> IptvTheme.GENERAL
            else -> themeWords.firstOrNull { (_, words) -> words.any { it in text } }?.first ?: IptvTheme.GENERAL
        }
    }

    private val themeWords =
        listOf(
            IptvTheme.KIDS to listOf("ENFANT", "KIDS", "JEUNESSE", "CARTOON", "DISNEY JUNIOR", "GULLI", "TIJI", "NICKELODEON"),
            IptvTheme.SPORT to listOf("SPORT", "BEIN", "DAZN", "LIGUE", "EUROSPORT", "EQUIPE", "SOCCER", "FOOT", "RMC SPORT", "GOLF", "TENNIS", "NBA", "UFC", "F1"),
            IptvTheme.CINEMA to listOf("CINE", "CINÉ", "FILM", "MOVIE", "PRIME", "NETFLIX", "OCS", "PARAMOUNT", "TCM", "MAX PPV", "SERIE"),
            IptvTheme.DOCS to listOf("DOCU", "DISCOVERY", "NATIONAL GEO", "HISTOIRE", "PLANETE", "PLANÈTE", "USHUAIA", "SCIENCE", "ANIMAUX"),
            IptvTheme.MUSIC to listOf("MUSIC", "MUSIQUE", "MCM", "MTV", "TRACE", "CONCERT", "MU|"),
            IptvTheme.NEWS to listOf("INFO", "NEWS", "ACTU"),
        )

    private val newsChannels = listOf("bfmtv", "bfm", "cnews", "lci", "franceinfo", "euronews", "france24", "lcp", "publicsenat")

    // Numbering of French terrestrial TV since the June 2025 renumbering.
    private val tntNumbers =
        mapOf(
            "tf1" to 1, "france2" to 2, "france3" to 3, "france4" to 4, "france5" to 5, "m6" to 6, "arte" to 7,
            "lcp" to 8, "w9" to 9, "tmc" to 10, "tfx" to 11, "gulli" to 12, "bfmtv" to 13, "cnews" to 14,
            "lci" to 15, "franceinfo" to 16, "cstar" to 17, "t18" to 18, "novo19" to 19, "tf1seriesfilms" to 20,
            "lequipe" to 21, "6ter" to 22, "rmcstory" to 23, "rmcdecouverte" to 24, "cherie25" to 25,
        )
}
