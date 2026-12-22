/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The names are those of a real subscription, December 2026. */
class IptvFamiliesTest {
    private val now = Instant.parse("2026-12-22T09:00:00Z")

    private fun channels(names: List<Pair<String, String>>): List<IptvChannel> {
        val categories = names.map { it.first }.distinct()
        val streams =
            names.mapIndexed { index, (category, name) ->
                IptvParse.live("""[{"stream_id":$index,"category_id":"${categories.indexOf(category)}","name":${JsonPrimitive(name)}}]""").single()
            }
        val byId = categories.mapIndexed { index, name -> "$index" to IptvCategory("$index", name) }.toMap()
        return IptvLive.build(streams, byId, IptvLive.PHONE_QUALITY, now).channels
    }

    private fun show(
        line: IptvGuideLine,
        depth: Int = 1,
    ): String =
        when (line) {
            is IptvGuideLine.Single -> line.channel.name + line.channel.event?.let { " <$it>" }.orEmpty()
            is IptvGuideLine.Family ->
                "${line.name} x${line.channels.size}" + if (depth > 0) line.lines.joinToString(", ", " [", "]") { show(it, depth - 1) } else ""
        }

    private fun guide(
        category: String,
        vararg names: String,
    ) = IptvFamilies.lines(channels(names.map { category to it })).map { show(it) }

    @Test
    fun numberedChannelsShareOneLineInTheOrderOfTheirNumbers() {
        assertEquals(
            listOf("FRANCE 2", "FRANCE 3", "CLUBBING TV", "KARAOKE x4 [KARAOKE 1, KARAOKE 2, KARAOKE 10, KARAOKE 11]", "LUXE TV"),
            guide("FR| X", "FR| KARAOKE 1", "FR| KARAOKE 10", "FR| KARAOKE 11", "FR| KARAOKE 2", "FR| LUXE TV", "FR| CLUBBING TV", "FR| FRANCE 3 HD", "FR| FRANCE 2 HD"),
        )
    }

    @Test
    fun aBrandHoldsItsOwnFamilies() {
        assertEquals(
            listOf("LUXPLAY x6 [LUXPLAY ACTION x3, LUXPLAY HORREUR x3]"),
            guide("FR| LUXPLAY VIP", "FR| LUXPLAY ACTION 1", "FR| LUXPLAY HORREUR 1", "FR| LUXPLAY ACTION 2", "FR| LUXPLAY ACTION 3", "FR| LUXPLAY HORREUR 2", "FR| LUXPLAY HORREUR 3"),
        )
    }

    @Test
    fun aSlotNamedAfterItsMatchJoinsItsFamilyAndTheMatchToComeIsFirst() {
        val lines =
            IptvFamilies.lines(
                channels(
                    listOf(
                        "NO EVENT STREAMING NOW - | 8K EXCLUSIVE | FR: DAZN PPV 1",
                        "End | Alta Badia | Slalom | all | 21-12-2026 | 00:00 (GMT) | 8K EXCLUSIVE | FR: DAZN PPV 2",
                        "Next | Inter vs. Lazio | Supercoupe d'Italie | 2026-12-22 | 20:00 (GMT) | 8K EXCLUSIVE | FR: DAZN PPV 10",
                    ).map { "FR| DAZN PPV" to it },
                ),
            )
        val family = lines.single() as IptvGuideLine.Family
        assertEquals(listOf("DAZN PPV 10", "DAZN PPV 1", "DAZN PPV 2"), family.channels.map { it.name })
        assertTrue(family.events.single().startsWith("Inter vs. Lazio · 2"), family.events.toString())
        assertEquals(setOf(IptvTheme.SPORT), family.channels.map { it.theme }.toSet())
    }

    @Test
    fun aMatchPlayedMonthsAgoIsNotAnnounced() {
        assertEquals(
            listOf("DISNEY+ x3 [DISNEY+ 1, DISNEY+ 2, DISNEY+ 10]", "MAX PPV x3 [MAX PPV 3 <Tennis: B vs C @ Dec 22 17:00 PM>, MAX PPV 1, MAX PPV 2]"),
            guide(
                "FR| MAX PPV", "FR| DISNEY+ 1", "FR| DISNEY+ 10 -", "FR| DISNEY+ 2 - Atlético de Madrid vs CA Osasuna Spanish LALIGA 2026-09-16 18:40",
                "Tennis: Mensik vs Tien @ Sep 6 04:03 AM :MAX FR  01", ":MAX FR  02", "Tennis: B vs C @ Dec 22 17:00 PM :MAX FR  03",
            ),
        )
    }

    @Test
    fun oneChannelUnderSeveralTagsIsOneChannelAndTheHeadingsAreNotChannels() {
        val found =
            channels(
                listOf(
                    "FR| SPORTS HD" to "##### SPORTS HD #####", "FR| SPORTS HD" to "SP| EUROSPORT 1 HD", "FR| FRANCE HD" to "FR| EUROSPORT 1 FHD",
                    "FR| PRIME ᴿᴬᵂ" to "PRIME| EUROSPORT 1 ᴿᴬᵂ", "FR| PRIME ᴿᴬᵂ" to "PRIME| SYFY ᴿᴬᵂ", "FR| FRANCE HD" to "FR| SYFY HD",
                    "4K UHD 3840P" to "4k| TF1 HDR/UHD/4K", "FR| FRANCE HD" to "FR| TF1 HD",
                ),
            )
        assertEquals(listOf("TF1" to 2, "EUROSPORT 1" to 3, "SYFY" to 2), found.map { it.name to it.versions.size })
        assertEquals(listOf("FR|TF1", "FR|EUROSPORT1", "FR|SYFY"), found.map { it.key })
    }

    @Test
    fun aChannelWithoutACountryJoinsTheOthersOfItsName() {
        assertEquals(
            listOf("KARAOKE x4 [KARAOKE 1, KARAOKE 2, KARAOKE 4, KARAOKE 5]"),
            guide("", "FR| KARAOKE 1", "FR| KARAOKE 2", "MU| KARAOKE 4", "MU| KARAOKE 5"),
        )
    }

    @Test
    fun theRegionsShareOneLineBesideTheNationalChannel() {
        assertEquals(
            listOf("FRANCE 3", "FRANCE 3 RÉGIONS x3 [F3 ALPES, F3 CORSE, FRANCE 3 ALSACE]"),
            guide("FR| X", "FR| FRANCE 3", "FR| F3 ALPES HD", "FR| FRANCE 3 ALSACE", "FR| F3 CORSE HD"),
        )
    }

    @Test
    fun filmsOnALoopComeLastOnOneLine() {
        assertEquals(
            listOf("ZOUK TV", "LOOPS x3 [CLINT EASTWOOD, LOST, RAMBO]"),
            IptvFamilies
                .lines(channels(listOf("CLINT EASTWOOD", "RAMBO", "LOST FHD").map { "FR| PREMIUM PLAY" to "FR| $it" } + ("FR| CARIBBEAN" to "FR| ZOUK TV")))
                .map { show(it) },
        )
    }
}
