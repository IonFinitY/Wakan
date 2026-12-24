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
    fun findsATitleFromSomeOfItsWordsOrWithATypingMistake() {
        val shows =
            listOf(
                show(10, "Spider-Man: Far From Home (2019)"),
                show(11, "Gladiator"),
                show(12, "Le Seigneur des anneaux : Le Retour du roi"),
                show(13, "Homeland"),
            )

        fun found(query: String) = IptvSearch.match(emptyList(), shows, emptyList(), query).films.map { it.id }
        assertEquals(listOf(10L), found("spiderman home"))
        assertEquals(listOf(10L), found("far from home spider man"))
        assertEquals(listOf(12L), found("seigneur anneaux retour"))
        assertEquals(listOf(11L), found("gladiatuer"))
        assertEquals(listOf(11L), found("gladiater"))
        assertEquals(listOf(12L), found("seigneur des aneaux"))
        // The title as typed comes before the one only its words find.
        assertEquals(listOf(13L, 10L), found("home"))
        // A short word must be exact.
        assertTrue(found("roy").isEmpty())
        assertTrue(found("gladiator batman").isEmpty())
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
