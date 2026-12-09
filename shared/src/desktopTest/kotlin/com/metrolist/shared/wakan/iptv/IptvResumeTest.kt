package com.metrolist.shared.wakan.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IptvResumeTest {
    @Test
    fun readsPlacesSavedByTheOlderVersion() {
        val entries = IptvResume.parse("m12=600000\ne34=120000")
        assertEquals(listOf(12L to false, 34L to true), entries.map { it.id to it.episode })
        assertEquals(600_000L, entries[0].positionMs)
        assertNull(entries[0].info)
    }

    @Test
    fun keepsWhatThePlayerNeedsToOpenItAgain() {
        val info = IptvResume.Info("Lost\t· Pilot\n", "mkv", "s:55:1:1:2004")
        val saved = IptvResume.updated(emptyList(), 9, true, 900_000, 2_700_000, info, 1234)
        val read = IptvResume.parse(IptvResume.format(saved)).single()
        assertEquals(900_000L, read.positionMs)
        assertEquals(2_700_000L, read.durationMs)
        assertEquals(1234L, read.updatedAt)
        assertEquals("mkv", read.info?.extension)
        assertEquals("s:55:1:1:2004", read.info?.subtitles)
        assertEquals("Lost · Pilot ", read.info?.title)
        assertEquals(55L, read.seriesId)
    }

    @Test
    fun theLatestComesFirstAndKeepsItsDetails() {
        val info = IptvResume.Info("Film", null, null)
        var entries = IptvResume.updated(emptyList(), 1, false, 120_000, 6_000_000, info, 1)
        entries = IptvResume.updated(entries, 2, false, 120_000, 6_000_000, info, 2)
        // Saved again without its details (from a TV), the first film keeps them.
        entries = IptvResume.updated(entries, 1, false, 240_000, 6_000_000, null, 3)
        assertEquals(listOf(1L, 2L), entries.map { it.id })
        assertEquals("Film", entries[0].info?.title)
    }

    @Test
    fun theStartAndTheEndAreNotKept() {
        val entries = IptvResume.updated(emptyList(), 1, false, 120_000, 6_000_000, null, 1)
        assertTrue(IptvResume.updated(entries, 1, false, 30_000, 6_000_000, null, 2).isEmpty())
        assertTrue(IptvResume.updated(entries, 1, false, 5_900_000, 6_000_000, null, 2).isEmpty())
    }

    @Test
    fun anOldPlaceIsDatedAndDescribedWithoutLosingIt() {
        val old = IptvResume.parse("m12=600000\ne34=1200000")
        val dated = IptvResume.dated(old, 5000)
        // Without details, the date is kept all the same.
        val read = IptvResume.parse(IptvResume.format(dated))
        assertEquals(listOf(5000L, 5000L), read.map { it.updatedAt })
        assertNull(read[1].info)

        val info = IptvResume.Info("Lost · Pilot", "mkv", "s:55:1:1:2004")
        val described = IptvResume.parse(IptvResume.format(IptvResume.described(read, 34, true, info, 9000)))
        assertEquals(1_200_000L, described[1].positionMs)
        assertEquals(9000L, described[1].updatedAt)
        assertEquals(55L, described[1].seriesId)
        assertNull(described[0].info)
    }
}
