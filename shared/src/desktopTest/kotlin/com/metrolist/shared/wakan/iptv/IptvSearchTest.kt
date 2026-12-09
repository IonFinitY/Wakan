package com.metrolist.shared.wakan.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IptvSearchTest {
    private fun channel(name: String) = IptvChannel(name.uppercase(), name, "FR", null, IptvTheme.GENERAL, null, emptyList())

    private fun show(
        id: Long,
        title: String,
        series: Boolean = false,
        cast: String? = null,
    ) = IptvShow(id, title, null, null, null, "1", null, null, null, series, cast = cast)

    private val channels = listOf(channel("TF1"), channel("France 2"), channel("TF1 Séries Films"))
    private val films = listOf(show(1, "L'Empire contre-attaque", cast = "Mark Hamill, Harrison Ford"), show(2, "Les Films de ma vie"))
    private val series = listOf(show(3, "Lost", series = true), show(4, "Films d'hier", series = true))

    @Test
    fun findsChannelsFilmsAndSeriesWhateverTheAccents() {
        val found = IptvSearch.match(channels, films, series, "empire contre attaque")
        assertEquals(listOf(1L), found.films.map { it.id })
        assertTrue(found.channels.isEmpty() && found.series.isEmpty())

        val all = IptvSearch.match(channels, films, series, "films")
        assertEquals(listOf("TF1 Séries Films"), all.channels.map { it.name })
        assertEquals(listOf(2L), all.films.map { it.id })
        assertEquals(listOf(4L), all.series.map { it.id })
    }

    @Test
    fun aNameFromACastOffersTheActor() {
        val found = IptvSearch.match(channels, films, series, "Harrison Ford")
        assertEquals(listOf(1L), found.films.map { it.id })
        assertTrue(found.actorFound)
        assertFalse(IptvSearch.match(channels, films, series, "Lost").actorFound)
    }

    @Test
    fun nothingForBlankWords() {
        assertTrue(IptvSearch.match(channels, films, series, " - ").isEmpty)
    }

    @Test
    fun ligaturesAreFoundAsTyped() {
        val shows = listOf(show(5, "Cœur de pirate"), show(6, "Niño"))
        assertEquals(listOf(5L), IptvSearch.match(emptyList(), shows, emptyList(), "coeur").films.map { it.id })
        assertEquals(listOf(6L), IptvSearch.match(emptyList(), shows, emptyList(), "nino").films.map { it.id })
        // Channel keys keep their first folding: favourites stored by them still match.
        assertEquals("FR|COUR", IptvName("FR", "Cœur", IptvQuality.HD).key)
    }
}
