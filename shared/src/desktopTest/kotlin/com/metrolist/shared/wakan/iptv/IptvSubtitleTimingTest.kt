package com.metrolist.shared.wakan.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IptvSubtitleTimingTest {
    @Test
    fun aEuropeanCopyAt25Or50ImagesRunsAtPalSpeed() {
        assertTrue(IptvSubtitleTiming.isPalSpeed(25f))
        assertTrue(IptvSubtitleTiming.isPalSpeed(50f))
        assertTrue(IptvSubtitleTiming.isPalSpeed(49.95f))
        assertFalse(IptvSubtitleTiming.isPalSpeed(23.976f))
        assertFalse(IptvSubtitleTiming.isPalSpeed(24f))
        assertFalse(IptvSubtitleTiming.isPalSpeed(29.97f))
        assertFalse(IptvSubtitleTiming.isPalSpeed(59.94f))
    }

    @Test
    fun cinemaSubtitlesOnAPalCopyComeEarlier() {
        val cues = listOf(SubtitleCue(100_000, 102_000, "Bonjour"))
        val retimed = IptvSubtitleTiming.retime(cues, IptvSubtitleTiming.FILM_FPS, IptvSubtitleTiming.PAL_FPS, offsetMs = 1_500)
        assertEquals(95_904L + 1_500, retimed.single().startMs)
    }

    @Test
    fun theUsersTimingIsKeptPerFilmAndBounded() {
        var shifts = IptvSubtitleShifts.updated(emptyList(), 12, episode = false, shiftMs = 1_500)
        shifts = IptvSubtitleShifts.updated(shifts, 12, episode = true, shiftMs = -500)
        val read = IptvSubtitleShifts.parse(IptvSubtitleShifts.format(shifts))
        assertEquals(listOf("m12" to 1_500L, "e12" to -500L), read)
        // Back to 0: forgotten.
        assertEquals(listOf("e12" to -500L), IptvSubtitleShifts.updated(read, 12, episode = false, shiftMs = 0))
        val many = (1L..150L).fold(emptyList<Pair<String, Long>>()) { list, id -> IptvSubtitleShifts.updated(list, id, false, 500) }
        assertEquals(IptvSubtitleShifts.MAX_KEPT, many.size)
        assertEquals("m150", many.last().first)
        assertEquals(emptyList(), IptvSubtitleShifts.parse("garbage,x1=2,m=3,m5=oops"))
    }
}
