/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

/** Reduced from an answer of youtubei/v1/reel/reel_watch_sequence recorded on 2026-12-22. */
class WakanShortsSequenceTest {
    @Test
    fun aPageGivesItsShortsWithoutTheAdvertisementAndTheNextPage() {
        val page =
            WakanVideoParser.parseShortsSequence(
                Json
                    .parseToJsonElement(
                        """
                        {"entries":[
                          {"command":{"reelWatchEndpoint":{"videoId":"uai5FjvcNJY","unserializedPrefetchData":{"playerResponse":
                            {"videoDetails":{"title":"Ranking","author":"Unspoken","channelId":"UCCjXuxYDyWK9KBdS4zIUidA"}}}}}},
                          {"command":{"reelWatchEndpoint":{"videoId":"adadadadada","adClientParams":{"isAd":true}}}},
                          {"command":{"reelWatchEndpoint":{"videoId":"FQIw6dZXKp4"}}}],
                         "continuationEndpoint":{"continuationCommand":{"token":"NEXT"}}}
                        """,
                    ).jsonObject,
            )
        assertEquals(listOf("uai5FjvcNJY", "FQIw6dZXKp4"), page.shorts.map { it.id })
        assertEquals("UCCjXuxYDyWK9KBdS4zIUidA", page.shorts.first().channelId)
        assertEquals("NEXT", page.continuation)
    }
}
