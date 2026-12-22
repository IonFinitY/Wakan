/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IptvFamiliesTest {
    private fun guide(vararg names: String): List<String> {
        val streams = names.mapIndexed { index, name -> IptvParse.live("""[{"stream_id":$index,"name":"$name"}]""").single() }
        return IptvFamilies.lines(IptvLive.build(streams, emptyMap(), IptvLive.PHONE_QUALITY).channels).map {
            when (it) {
                is IptvGuideLine.Single -> it.channel.name
                is IptvGuideLine.Family -> "${it.name} x${it.channels.size}: " + it.channels.joinToString { c -> c.name }
            }
        }
    }

    @Test
    fun numberedChannelsShareOneLineInTheOrderOfTheirNumbers() {
        assertEquals(
            listOf("FRANCE 2", "FRANCE 3", "CLUBBING TV", "LUXE TV", "LUXPLAY ACTION x4: LUXPLAY ACTION 1, LUXPLAY ACTION 2, LUXPLAY ACTION 10, LUXPLAY ACTION 11"),
            guide(
                "FR| LUXPLAY ACTION 1", "FR| LUXPLAY ACTION 10", "FR| LUXPLAY ACTION 11", "FR| LUXPLAY ACTION 2",
                "FR| LUXE TV", "FR| CLUBBING TV", "FR| FRANCE 3 HD", "FR| FRANCE 2 HD",
            ),
        )
    }

    @Test
    fun aChannelAnnouncingAMatchComesFirstInItsFamily() {
        assertEquals(
            listOf("DISNEY+ x3: DISNEY+ 2 - Atlético de Madrid vs CA Osasuna, DISNEY+ 1, DISNEY+ 10 -", "DISNEY+ EVENTS 5", "DISNEY+ EVENTS 6"),
            guide(
                "FR| DISNEY+ 1", "FR| DISNEY+ 10 -", "FR| DISNEY+ 2 - Atlético de Madrid vs CA Osasuna",
                "FR| DISNEY+ EVENTS 5", "FR| DISNEY+ EVENTS 6",
            ),
        )
        assertNull(IptvFamilies.event("DISNEY+ 10 -"))
    }

    @Test
    fun theRegionsOfFrance3ShareOneLine() {
        assertEquals(
            listOf("FRANCE 3", "FRANCE 3 x3: FRANCE 3 ALSACE, FRANCE 3 CORSE, FRANCE 3 LORRAINE"),
            guide("FR| FRANCE 3", "FR| FRANCE 3 ALSACE", "FR| FRANCE 3 LORRAINE", "FR| FRANCE 3 CORSE"),
        )
    }
}
