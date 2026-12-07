/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
        // "Title (1966)", "Title - 1966", "Title [1966]".
        private val trailingYear = Regex("""\s*[-(\[]?\s*((?:19|20)\d{2})\s*[)\]]?\s*$""")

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
            val match = trailingYear.find(parsed.name)
            val title = (if (match != null) parsed.name.substring(0, match.range.first) else parsed.name).trim().ifBlank { parsed.name }
            return IptvShow(
                id = id,
                title = title,
                year = match?.groupValues?.get(1)?.toIntOrNull() ?: year,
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
    private var movies: Pair<IptvAccount, IptvVodCatalog>? = null
    private var series: Pair<IptvAccount, IptvVodCatalog>? = null

    internal fun reset() {
        movies = null
        series = null
    }

    suspend fun movies(account: IptvAccount): IptvVodCatalog =
        mutex.withLock {
            movies?.takeIf { it.first == account }?.second
                ?: build(account, IptvSection.MOVIES) { IptvParse.movies(it) }.also { movies = account to it }
        }

    suspend fun series(account: IptvAccount): IptvVodCatalog =
        mutex.withLock {
            series?.takeIf { it.first == account }?.second
                ?: build(account, IptvSection.SERIES) { IptvParse.series(it) }.also { series = account to it }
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
        val wanted = countries.flatMap { sameLanguage[it] ?: setOf(it) }.toSet()
        return catalog.shelves.filter { it.country == null || it.country in wanted }
    }

    fun visibleShows(
        catalog: IptvVodCatalog,
        shelves: List<IptvShelf>,
    ): List<IptvShow> {
        val ids = shelves.mapTo(HashSet()) { it.id }
        return catalog.shows.filter { it.categoryId in ids }
    }

    fun recentlyAdded(
        shows: List<IptvShow>,
        count: Int = 40,
    ): List<IptvShow> = shows.filter { it.added != null }.sortedByDescending { it.added }.distinctBy { key(it) }.take(count)

    fun search(
        shows: List<IptvShow>,
        query: String,
    ): List<IptvShow> {
        val folded = IptvNames.fold(query)
        if (folded.isEmpty()) return emptyList()
        return shows
            .filter { IptvNames.fold(it.title).contains(folded) || (it.cast != null && IptvNames.fold(it.cast).contains(folded)) }
            .distinctBy { key(it) }
            .sortedBy { if (IptvNames.fold(it.title).startsWith(folded)) 0 else 1 }
            .take(200)
    }

    private fun favoriteKey(show: IptvShow) = (if (show.isSeries) "s" else "m") + show.id

    private fun favoriteKeys(): List<String> = Settings.shared.wakanIptvVodFavorites.split('\n').filter { it.isNotBlank() }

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

    /** Films stopped part way, to go on with. */
    fun inProgress(shows: List<IptvShow>): List<IptvShow> {
        val started = IptvResume.started(episode = false)
        if (started.isEmpty()) return emptyList()
        val byId = shows.filter { !it.isSeries }.associateBy { it.id }
        return started.mapNotNull { byId[it] }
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
