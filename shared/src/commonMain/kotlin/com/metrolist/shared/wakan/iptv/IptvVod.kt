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

/** A film or a series, with its name cleaned of the provider's tags. */
data class IptvShow(
    val id: Long,
    val title: String,
    val year: Int?,
    val country: String?,
    val poster: String?,
    val categoryId: String?,
    val rating: Double?,
    val added: Long?,
    val extension: String?,
    val isSeries: Boolean,
    val plot: String? = null,
    val cast: String? = null,
    val genre: String? = null,
) {
    companion object {
        // "Title (1966)", "Title [1966]", "Title - 1966": the release year the provider added.
        private val taggedYear = Regex("""\s*(?:\(\s*((?:19|20)\d{2})\s*\)|\[\s*((?:19|20)\d{2})\s*\]|\s-\s*((?:19|20)\d{2}))\s*$""")

        // A bare year often belongs to the title ("Blade Runner 2049", "Wonder Woman 1984"): taken off
        // only when it is the release year the provider gives.
        private val bareYear = Regex("""\s+((?:19|20)\d{2})\s*$""")

        internal fun of(
            id: Long,
            rawName: String,
            poster: String?,
            categoryId: String?,
            rating: Double?,
            added: Long?,
            extension: String?,
            isSeries: Boolean,
            plot: String? = null,
            cast: String? = null,
            genre: String? = null,
            year: Int? = null,
        ): IptvShow {
            val parsed = IptvNames.parse(rawName)
            val match =
                taggedYear.find(parsed.name)
                    ?: bareYear.find(parsed.name)?.takeIf { year != null && it.groupValues[1].toIntOrNull() == year }
            val matchedYear = match?.groupValues?.drop(1)?.firstNotNullOfOrNull { it.toIntOrNull() }
            val title = (if (match != null) parsed.name.substring(0, match.range.first) else parsed.name).trim().ifBlank { parsed.name }
            return IptvShow(
                id = id,
                title = title,
                year = matchedYear ?: year,
                country = parsed.country,
                poster = poster?.takeIf { it.startsWith("http") },
                categoryId = categoryId,
                rating = rating?.takeIf { it > 0 },
                added = added,
                extension = extension,
                isSeries = isSeries,
                plot = plot?.takeIf { it.isNotBlank() },
                cast = cast?.takeIf { it.isNotBlank() },
                genre = genre?.takeIf { it.isNotBlank() },
            )
        }
    }
}

/** Genres the way people look for them, gathered across the provider's many categories. */
enum class IptvGenre(
    internal val words: List<String>,
) {
    ACTION(listOf("action")),
    ADVENTURE(listOf("aventure", "adventure")),
    ANIMATION(listOf("animation", "anime", "dessinanime", "cartoon")),
    COMEDY(listOf("comedie", "comedy", "humour")),
    CRIME(listOf("policier", "crime", "polar", "gangster")),
    DOCUMENTARY(listOf("documentaire", "documentary", "docu")),
    DRAMA(listOf("drame", "drama")),
    FAMILY(listOf("famille", "family", "enfant", "kids", "jeunesse")),
    FANTASY(listOf("fantastique", "fantasy")),
    HORROR(listOf("horreur", "horror", "epouvante")),
    ROMANCE(listOf("romance", "romantique", "romantic")),
    SCIFI(listOf("sciencefiction", "scifi", "sf")),
    THRILLER(listOf("thriller", "suspense")),
    WAR(listOf("guerre", "war")),
    WESTERN(listOf("western")),
    ;

    companion object {
        fun of(text: String?): Set<IptvGenre> {
            if (text.isNullOrBlank()) return emptySet()
            // Each word apart, so "SF" is not found inside another word.
            val words = text.split(' ', ',', '/', '|', '-', '&').map { IptvNames.fold(it) }.filter { it.isNotEmpty() }
            val joined = IptvNames.fold(text)
            return entries.filterTo(mutableSetOf()) { genre ->
                genre.words.any { word -> word in words || (word.length > 4 && joined.contains(word)) }
            }
        }
    }
}

/** A provider category, its tags read: "|FR| WESTERN" is the French western shelf. */
data class IptvShelf(
    val id: String,
    val title: String,
    val country: String?,
    val genres: Set<IptvGenre>,
)

data class IptvVodCatalog(
    val shelves: List<IptvShelf>,
    val shows: List<IptvShow>,
) {
    val byShelf: Map<String, List<IptvShow>> by lazy { shows.groupBy { it.categoryId.orEmpty() } }
    val shelfById: Map<String, IptvShelf> by lazy { shelves.associateBy { it.id } }

    fun genresOf(show: IptvShow): Set<IptvGenre> = (show.categoryId?.let { shelfById[it]?.genres }.orEmpty()) + IptvGenre.of(show.genre)
}

object IptvVod {
    private val mutex = Mutex()

    // Reset by the background update outside the mutex: every reader must see it at once.
    @Volatile private var movies: Pair<IptvAccount, IptvVodCatalog>? = null

    @Volatile private var series: Pair<IptvAccount, IptvVodCatalog>? = null

    internal fun reset() {
        movies = null
        series = null
    }

    // Read and parsed off the main thread: a catalog runs to tens of thousands of films.
    suspend fun movies(account: IptvAccount): IptvVodCatalog =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                movies?.takeIf { it.first == account }?.second
                    ?: build(account, IptvSection.MOVIES) { IptvParse.movies(it) }.also { movies = account to it }
            }
        }

    suspend fun series(account: IptvAccount): IptvVodCatalog =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                series?.takeIf { it.first == account }?.second
                    ?: build(account, IptvSection.SERIES) { IptvParse.series(it) }.also { series = account to it }
            }
        }

    private suspend fun build(
        account: IptvAccount,
        section: IptvSection,
        parse: (String) -> List<IptvShow>,
    ): IptvVodCatalog {
        val (categories, streams) = IptvCatalogs.raw(account, section)
        val shelves =
            IptvParse.categories(categories).map { category ->
                val parsed = IptvNames.parse(category.name)
                IptvShelf(category.id, parsed.name, parsed.country, IptvGenre.of(parsed.name))
            }
        return IptvVodCatalog(shelves, parse(streams))
    }

    /**
     * Shelves in the user's languages: the chosen countries and the ones that speak the same language
     * (French films come tagged FR, QC, BE or CH), and shelves with no country at all.
     */
    fun visibleShelves(
        catalog: IptvVodCatalog,
        countries: Set<String>,
    ): List<IptvShelf> {
        if (countries.isEmpty()) return catalog.shelves
        val wanted = wanted(countries)
        return catalog.shelves.filter { shelf ->
            val country = shelf.country ?: languageOfTitle(shelf.title)
            if (country != null) return@filter country in wanted
            // A shelf with no tag ("NETFLIX", "4K"): kept when most of its tagged films are in the language.
            val tagged = catalog.byShelf[shelf.id].orEmpty().mapNotNull { it.country }
            tagged.isEmpty() || tagged.count { it in wanted } * 2 >= tagged.size
        }
    }

    fun visibleShows(
        catalog: IptvVodCatalog,
        shelves: List<IptvShelf>,
        countries: Set<String> = emptySet(),
    ): List<IptvShow> {
        val ids = shelves.mapTo(HashSet()) { it.id }
        val wanted = if (countries.isEmpty()) null else wanted(countries)
        // A film tagged with another country is left out even on a mixed shelf.
        return catalog.shows
            .filter { it.categoryId in ids && (wanted == null || it.country == null || it.country in wanted) }
            .sortedBy { languageRank(it.country) }
    }

    /** The countries chosen for films: the channels' ones unless the user picked others, empty for all. */
    fun chosenCountries(channelCountries: Set<String>): Set<String> =
        when (val chosen = Settings.shared.wakanIptvVodCountries) {
            "" -> channelCountries
            ALL_LANGUAGES -> emptySet()
            else -> chosen.split(',').filter { it.isNotBlank() }.toSet()
        }

    /** [countries] empty shows every language; null goes back to following the channels. */
    fun setChosenCountries(countries: Set<String>?) {
        Settings.shared.wakanIptvVodCountries =
            when {
                countries == null -> ""
                countries.isEmpty() -> ALL_LANGUAGES
                else -> countries.joinToString(",")
            }
    }

    /** The languages the shelves are in, one country per language, the best stocked first. */
    fun languages(catalog: IptvVodCatalog): List<String> =
        catalog.shelves
            .mapNotNull { shelf ->
                (shelf.country ?: languageOfTitle(shelf.title))?.let {
                    canonical(it) to
                        catalog.byShelf[shelf.id].orEmpty().size
                }
            }.groupBy({ it.first }, { it.second })
            .mapValues { it.value.sum() }
            .entries
            .sortedWith(compareBy<Map.Entry<String, Int>> { languageRank(it.key) }.thenByDescending { it.value })
            .map { it.key }

    private const val ALL_LANGUAGES = "*"

    fun wanted(countries: Set<String>) = countries.flatMap { sameLanguage[it] ?: setOf(it) }.toSet()

    fun canonical(country: String) = sameLanguage.entries.firstOrNull { country in it.value }?.key ?: country

    /**
     * The countries in the app's own language, from its content country (French for him: FR, QC, BE, CH);
     * empty when the country is left to the system.
     */
    fun ownLanguage(): Set<String> {
        val country = Settings.shared.contentCountry.uppercase()
        if (country.isBlank() || country == "SYSTEM") return emptySet()
        return sameLanguage[country] ?: setOf(country)
    }

    /** 0 in the app's own language, 1 untagged, 2 another language: the order lists are sorted in. */
    fun languageRank(country: String?): Int {
        if (country == null) return 1
        return if (country in ownLanguage()) 0 else 2
    }

    // Untagged shelves often say their language in words ("ENGLISH MOVIES", "FILMS ARABES").
    private val languageWords =
        listOf(
            "FR" to listOf("francais", "french", "vff", "truefrench"),
            "EN" to listOf("english", "anglais"),
            "AR" to listOf("arab", "arabic", "arabe"),
            "TR" to listOf("turk", "turkish", "turc"),
            "DE" to listOf("deutsch", "german", "allemand"),
            "ES" to listOf("espanol", "spanish", "espagnol", "latino"),
            "IT" to listOf("italian", "italiano", "italien"),
            "PT" to listOf("portugues", "portuguese", "brasil"),
            "IN" to listOf("hindi", "bollywood", "tamil", "telugu"),
            "NL" to listOf("dutch", "nederlands"),
            "PL" to listOf("polski", "polish"),
        )

    private fun languageOfTitle(title: String): String? {
        val words = title.split(' ', '|', '-', '/', '_', '(', ')', '[', ']').map { IptvNames.fold(it) }.filter { it.isNotEmpty() }
        return languageWords
            .firstOrNull { (_, keys) ->
                keys.any { key -> words.any { it == key || (key.length >= 5 && it.startsWith(key)) } }
            }?.first
    }

    fun recentlyAdded(
        shows: List<IptvShow>,
        count: Int = 40,
    ): List<IptvShow> =
        shows
            .filter { it.added != null }
            .sortedByDescending { it.added }
            .distinctBy { key(it) }
            .take(count)

    fun search(
        shows: List<IptvShow>,
        query: String,
    ): List<IptvShow> {
        val search = IptvNames.Search(query)
        val folded = search.folded
        if (folded.isEmpty()) return emptyList()
        // The title as typed first, then its words in any order, then with a typing mistake. A cast is read
        // without mistakes: among so many names a near miss finds too much.
        return shows
            .mapNotNull { show -> (search.rank(show.title) ?: show.cast?.let { search.rank(it, mistakes = false) })?.let { show to it } }
            .distinctBy { key(it.first) }
            .sortedWith(
                compareBy(
                    { it.second },
                    { languageRank(it.first.country) },
                    { if (IptvNames.fold(it.first.title).startsWith(folded)) 0 else 1 },
                ),
            ).take(200)
            .map { it.first }
    }

    private fun favoriteKey(show: IptvShow) = (if (show.isSeries) "s" else "m") + show.id

    private fun favoriteKeys(): List<String> =
        Settings.shared.wakanIptvVodFavorites
            .split('\n')
            .filter { it.isNotBlank() }

    fun isFavorite(show: IptvShow): Boolean = favoriteKey(show) in favoriteKeys()

    fun toggleFavorite(show: IptvShow) {
        val key = favoriteKey(show)
        val current = favoriteKeys()
        Settings.shared.wakanIptvVodFavorites = (if (key in current) current - key else listOf(key) + current).joinToString("\n")
    }

    /** The user's favourites among [shows], the last added first. */
    fun favorites(shows: List<IptvShow>): List<IptvShow> {
        val byKey = shows.associateBy { favoriteKey(it) }
        return favoriteKeys().mapNotNull { byKey[it] }
    }

    /** The same film is often listed in several shelves (genre, platform, year): shown once. */
    fun key(show: IptvShow): String = IptvNames.fold(show.title) + "|" + (show.year ?: "")

    private val sameLanguage =
        mapOf(
            "FR" to setOf("FR", "QC", "BE", "CH"),
            "EN" to setOf("EN", "UK", "US", "GB"),
            "UK" to setOf("EN", "UK", "US", "GB"),
            "US" to setOf("EN", "UK", "US", "GB"),
            "ES" to setOf("ES", "SP"),
        )
}
