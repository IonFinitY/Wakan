/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.sync

import kotlin.test.Test
import kotlin.test.assertEquals

class WakanTvMergeTest {
    /** A TV with one list, sharing as the app does. */
    private class Tv(
        val order: WakanSyncOrder,
        var list: List<String>,
        val limit: Int = Int.MAX_VALUE,
    ) {
        var known: WakanSyncSection? = null

        fun look(now: Long): WakanSyncSection = WakanTvMerge.track(known, list.map { it to "" }, order, now).also { known = it }

        fun take(
            other: WakanSyncSection,
            now: Long,
        ): WakanSyncSection {
            val merged = WakanTvMerge.merge(look(now), other)
            val shown = WakanTvMerge.shown(merged, order, limit)
            list = shown.map { it.first }
            return WakanTvMerge.kept(merged, shown).also { known = it }
        }
    }

    private fun share(
        one: Tv,
        other: Tv,
        now: Long,
    ) {
        val _ = one.take(other.take(one.look(now), now), now)
    }

    private val now = 1_800_000_000_000L

    @Test
    fun theFirstTimeEachKeepsItsOwnAndGetsTheOthers() {
        val lounge = Tv(WakanSyncOrder.NEWEST_LAST, listOf("TF1", "ARTE"))
        val bedroom = Tv(WakanSyncOrder.NEWEST_LAST, listOf("M6", "TF1"))
        share(lounge, bedroom, now)
        assertEquals(setOf("TF1", "ARTE", "M6"), lounge.list.toSet())
        assertEquals(lounge.list, bedroom.list)
    }

    @Test
    fun aRemovalAndAnAdditionBothFollow() {
        val lounge = Tv(WakanSyncOrder.NEWEST_LAST, listOf("TF1", "ARTE"))
        val bedroom = Tv(WakanSyncOrder.NEWEST_LAST, emptyList())
        share(lounge, bedroom, now)
        lounge.list = listOf("ARTE")
        bedroom.list = bedroom.list + "W9"
        share(bedroom, lounge, now + 1_000)
        assertEquals(listOf("ARTE", "W9"), lounge.list)
        assertEquals(listOf("ARTE", "W9"), bedroom.list)
        // Put back later: it stays.
        lounge.list = lounge.list + "TF1"
        share(lounge, bedroom, now + 2_000)
        assertEquals(listOf("ARTE", "W9", "TF1"), bedroom.list)
    }

    @Test
    fun aTvThatNeverSharedDoesNotBringBackNorEraseAnything() {
        val lounge = Tv(WakanSyncOrder.NEWEST_LAST, listOf("TF1", "ARTE"))
        val _ = lounge.look(now)
        lounge.list = listOf("ARTE")
        val fresh = Tv(WakanSyncOrder.NEWEST_LAST, emptyList())
        share(fresh, lounge, now + 1_000)
        assertEquals(listOf("ARTE"), lounge.list)
        assertEquals(listOf("ARTE"), fresh.list)
    }

    @Test
    fun aChannelWatchedAgainGoesFirstEverywhereAndTheOldestLeave() {
        val lounge = Tv(WakanSyncOrder.NEWEST_FIRST, listOf("A", "B", "C"), limit = 3)
        val bedroom = Tv(WakanSyncOrder.NEWEST_FIRST, emptyList(), limit = 3)
        share(lounge, bedroom, now)
        assertEquals(listOf("A", "B", "C"), bedroom.list)
        bedroom.list = listOf("C", "A", "B")
        share(bedroom, lounge, now + 1_000)
        assertEquals(listOf("C", "A", "B"), lounge.list)
        lounge.list = listOf("D", "C", "A")
        share(lounge, bedroom, now + 2_000)
        assertEquals(listOf("D", "C", "A"), bedroom.list)
    }

    @Test
    fun nothingMovesOnceTheyAgree() {
        val lounge = Tv(WakanSyncOrder.NEWEST_FIRST, listOf("A", "B"))
        val bedroom = Tv(WakanSyncOrder.NEWEST_FIRST, listOf("C", "D"))
        share(lounge, bedroom, now)
        share(bedroom, lounge, now + 1_000)
        val settled = lounge.look(now + 2_000)
        share(lounge, bedroom, now + 3_000)
        assertEquals(settled, lounge.look(now + 4_000))
        assertEquals(settled, bedroom.look(now + 5_000))
    }

    @Test
    fun aFilmGoesByTheDateItCarries() {
        fun track(
            position: String,
            at: Long,
        ) = WakanTvMerge.track(null, listOf("m1" to "$position@$at"), WakanSyncOrder.NEWEST_FIRST, now) { it.substringAfter('@').toLong() }
        val merged = WakanTvMerge.merge(track("10", now - 5_000), track("55", now - 1_000))
        assertEquals("55@${now - 1_000}", merged.getValue("m1").value)
    }
}
