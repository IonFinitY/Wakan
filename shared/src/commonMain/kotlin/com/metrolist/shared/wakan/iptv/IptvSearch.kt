/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the subscription has for a search: channels, films and series. */
data class IptvSearchResults(
    val channels: List<IptvChannel> = emptyList(),
    val films: List<IptvShow> = emptyList(),
    val series: List<IptvShow> = emptyList(),
    /** The words are an actor's name in some film's cast: their page is worth offering. */
    val actorFound: Boolean = false,
    /** A list on the device could not be read: what it holds is missing, not absent. */
    val failed: Boolean = false,
    /** None of the lists is on the device (the first update failed or never ran): nothing could be found. */
    val missing: Boolean = false,
) {
    val isEmpty: Boolean get() = channels.isEmpty() && films.isEmpty() && series.isEmpty()
}

/** The app's search, on the TV side: only the lists already on the device, never the provider. */
object IptvSearch {
    suspend fun find(
        account: IptvAccount,
        query: String,
    ): IptvSearchResults =
        withContext(Dispatchers.Default) {
            if (IptvNames.fold(query).isEmpty()) return@withContext IptvSearchResults()
            val live = if (IptvCatalogs.has(IptvSection.LIVE)) orNull { IptvLive.catalog(account) } else null
            val movies = if (IptvCatalogs.has(IptvSection.MOVIES)) orNull { IptvVod.movies(account) } else null
            val series = if (IptvCatalogs.has(IptvSection.SERIES)) orNull { IptvVod.series(account) } else null
            // The same languages as the TV tab shows.
            val countries = IptvVod.chosenCountries(live?.let(IptvLive::chosenCountries).orEmpty())
            val failed =
                (live == null && IptvCatalogs.has(IptvSection.LIVE)) ||
                    (movies == null && IptvCatalogs.has(IptvSection.MOVIES)) ||
                    (series == null && IptvCatalogs.has(IptvSection.SERIES))
            match(
                channels = live?.let(IptvLive::visible).orEmpty(),
                films = movies?.let { IptvVod.visibleShows(it, IptvVod.visibleShelves(it, countries), countries) }.orEmpty(),
                series = series?.let { IptvVod.visibleShows(it, IptvVod.visibleShelves(it, countries), countries) }.orEmpty(),
                query = query,
            ).copy(failed = failed, missing = IptvSection.entries.none { IptvCatalogs.has(it) })
        }

    fun match(
        channels: List<IptvChannel>,
        films: List<IptvShow>,
        series: List<IptvShow>,
        query: String,
    ): IptvSearchResults {
        val folded = IptvNames.fold(query)
        if (folded.isEmpty()) return IptvSearchResults()
        val foundFilms = IptvVod.search(films, query)
        val foundSeries = IptvVod.search(series, query)
        return IptvSearchResults(
            channels = IptvLive.search(channels, query),
            films = foundFilms,
            series = foundSeries,
            // Someone's name in a cast, or after the title the way providers add the star ("Le Gendarme de
            // St-Tropez (1964) - LOUIS DE FUNES"): their page finds the films the titles alone miss.
            actorFound =
                (foundFilms + foundSeries).any { show ->
                    (show.cast != null && IptvNames.fold(show.cast).contains(folded) && !IptvNames.fold(show.title).contains(folded)) ||
                        show.title.split(" - ").drop(1).any { IptvNames.fold(it).contains(folded) }
                },
        )
    }

    private suspend fun <T> orNull(load: suspend () -> T): T? =
        try {
            load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
}
