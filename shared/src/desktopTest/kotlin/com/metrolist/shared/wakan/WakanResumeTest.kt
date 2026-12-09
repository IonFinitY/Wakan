package com.metrolist.shared.wakan

import kotlin.test.Test
import kotlin.test.assertEquals

class WakanResumeTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000

    private fun item(
        kind: WakanResumeKind,
        id: String,
        position: Long,
        duration: Long,
        updatedAt: Long,
    ) = WakanResumeItem(kind, id, id, null, null, position, duration, updatedAt)

    @Test
    fun mixesEveryKindLatestFirst() {
        val merged =
            WakanResume.merge(
                listOf(
                    item(WakanResumeKind.VIDEO, "yt", 60_000, 600_000, now - 3 * day),
                    item(WakanResumeKind.TV_FILM, "1", 600_000, 6_000_000, now - day),
                    item(WakanResumeKind.PHONE, "wakanlocal:a", 300_000, 1_200_000, now - 2 * day),
                    item(WakanResumeKind.TV_EPISODE, "2", 120_000, 2_400_000, now - 4 * day),
                ),
                now,
            )
        assertEquals(listOf("1", "wakanlocal:a", "yt", "2"), merged.map { it.id })
    }

    @Test
    fun dropsFinishedAndMonthOldItems() {
        val merged =
            WakanResume.merge(
                listOf(
                    item(WakanResumeKind.VIDEO, "seen", 970_000, 1_000_000, now - day),
                    item(WakanResumeKind.VIDEO, "old", 100_000, 1_000_000, now - 31 * day),
                    item(WakanResumeKind.VIDEO, "kept", 100_000, 1_000_000, now - 29 * day),
                ),
                now,
            )
        assertEquals(listOf("kept"), merged.map { it.id })
    }

    @Test
    fun keepsAnOldFilmWhoseLengthAndDateAreUnknownLast() {
        val merged =
            WakanResume.merge(
                listOf(
                    item(WakanResumeKind.TV_FILM, "old-format", 1_800_000, 0, 0),
                    item(WakanResumeKind.VIDEO, "yt", 60_000, 600_000, now - day),
                ),
                now,
            )
        assertEquals(listOf("yt", "old-format"), merged.map { it.id })
    }

    @Test
    fun aFilmAndAnEpisodeWithTheSameNumberAreTwoItems() {
        val merged =
            WakanResume.merge(
                listOf(
                    item(WakanResumeKind.TV_FILM, "7", 100_000, 1_000_000, now - day),
                    item(WakanResumeKind.TV_EPISODE, "7", 100_000, 1_000_000, now - day),
                ),
                now,
            )
        assertEquals(2, merged.size)
    }

    @Test
    fun seenMeansTheEndCreditsWhateverTheLength() {
        // A two-hour film: its last 3 minutes; a short video: its last 30 seconds.
        assertEquals(false, WakanResume.isFinished(7_200_000 - 200_000, 7_200_000))
        assertEquals(true, WakanResume.isFinished(7_200_000 - 170_000, 7_200_000))
        assertEquals(false, WakanResume.isFinished(240_000 - 40_000, 240_000))
        assertEquals(true, WakanResume.isFinished(240_000 - 20_000, 240_000))
        assertEquals(false, WakanResume.isFinished(1_800_000, 0))
    }
}
