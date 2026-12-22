/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.link

import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.iptv.IptvAccount
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvProfileList
import com.metrolist.shared.wakan.iptv.IptvProfiles
import com.metrolist.shared.wakan.sync.WakanSyncItem
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WakanTvSyncTest {
    private val house = IptvAccount("http://provider.example:8080", "maison", "secret")
    private val bedroom = WakanTvLinkPeer("bedroom-id", "Chambre")
    private val now = 1_800_000_000_000L

    @BeforeTest
    @AfterTest
    fun clear() {
        IptvAccounts.forget()
        with(Settings.shared) {
            wakanTvSync = ""
            wakanTvSyncVideos = ""
            wakanIptvFavorites = ""
            wakanIptvRecents = ""
            wakanIptvCountries = ""
            wakanTvProfiles = ""
        }
    }

    private fun sealed(
        state: WakanTvSyncState,
        type: String = WakanTvLinkTypes.TV_SYNC,
    ) = runBlocking {
        val body = WakanTvLinkCodec.json.encodeToJsonElement(WakanTvSyncState.serializer(), state)
        WakanTvLinkCodec.sealMessage(WakanTvLinkMessage(type, bedroom, body), assertNotNull(WakanTvSync.key()), WakanTvSync.GROUP)
    }

    private fun theirs(vararg favorites: String) =
        WakanTvSyncState(sections = mapOf("live.favorites" to favorites.associateWith { WakanSyncItem(now, "") }))

    @Test
    fun aTvOnTheSameSubscriptionSharesItsFavoritesBothWays() =
        runBlocking {
            IptvAccounts.save(house)
            Settings.shared.wakanIptvFavorites = "FR|TF1"
            val reply = assertNotNull(WakanTvSync.receive(sealed(theirs("FR|ARTE"))))
            assertEquals("FR|TF1\nFR|ARTE", Settings.shared.wakanIptvFavorites)
            val answer = WakanTvLinkCodec.json.decodeFromString(WakanTvLinkSealed.serializer(), reply)
            val body = assertNotNull(WakanTvLinkCodec.openReply(answer, assertNotNull(WakanTvSync.key()))?.body)
            val both = WakanTvLinkCodec.json.decodeFromJsonElement(WakanTvSyncState.serializer(), body)
            assertEquals(setOf("FR|TF1", "FR|ARTE"), both.sections.getValue("live.favorites").keys)
            assertEquals("Chambre", WakanTvSync.peers.value.getValue("bedroom-id").name)
        }

    @Test
    fun anotherSubscriptionIsNotHeard() =
        runBlocking {
            IptvAccounts.save(house.copy(password = "autre"))
            val stranger = sealed(theirs("FR|ARTE"))
            IptvAccounts.save(house)
            assertNull(WakanTvSync.receive(stranger))
            assertEquals("", Settings.shared.wakanIptvFavorites)
        }

    @Test
    fun theSharedKeyOpensNothingElse() =
        runBlocking {
            IptvAccounts.save(house)
            assertNull(WakanTvSync.receive(sealed(theirs("FR|ARTE"), type = WakanTvLinkTypes.SETUP)))
        }

    @Test
    fun eachProfileKeepsItsOwnFavorites() {
        IptvAccounts.save(house)
        Settings.shared.wakanIptvFavorites = "FR|TF1"
        val lea = assertNotNull(IptvProfiles.add(" Léa "))
        assertNull(IptvProfiles.add("lea"))
        IptvProfiles.switchTo(lea.id)
        assertEquals("", Settings.shared.wakanIptvFavorites)
        Settings.shared.wakanIptvFavorites = "FR|GULLI"
        IptvProfiles.switchTo(IptvProfiles.FAMILY)
        assertEquals("FR|TF1", Settings.shared.wakanIptvFavorites)
        assertEquals("FR|GULLI", IptvProfiles.read(lea.id, IptvProfileList.LIVE_FAVORITES))
        IptvProfiles.switchTo(lea.id)
        IptvProfiles.remove(lea.id)
        assertEquals("FR|TF1", Settings.shared.wakanIptvFavorites)
        assertEquals(1, IptvProfiles.all().size)
    }

    @Test
    fun aProfileAddedOnAnotherTvArrivesWithItsFavoritesAndLeavesWhenDeleted() =
        runBlocking {
            IptvAccounts.save(house)
            Settings.shared.wakanIptvFavorites = "FR|TF1"
            val id = IptvProfiles.idOf("Léa")
            val added =
                WakanTvSyncState(
                    sections = mapOf("profiles" to mapOf(id to WakanSyncItem(now, "Léa")), "$id/live.favorites" to mapOf("FR|GULLI" to WakanSyncItem(now, ""))),
                )
            assertNotNull(WakanTvSync.absorb(added, now))
            assertEquals(listOf("", "Léa"), IptvProfiles.all().map { it.name })
            assertEquals("FR|GULLI", IptvProfiles.read(id, IptvProfileList.LIVE_FAVORITES))
            assertEquals("FR|TF1", Settings.shared.wakanIptvFavorites)
            IptvProfiles.switchTo(id)
            assertNotNull(WakanTvSync.absorb(WakanTvSyncState(sections = mapOf("profiles" to mapOf(id to WakanSyncItem(now + 5_000)))), now + 6_000))
            assertEquals(1, IptvProfiles.all().size)
            assertEquals("FR|TF1", Settings.shared.wakanIptvFavorites)
        }

    @Test
    fun theSamePersonSpelledOtherwiseOnAnotherTvKeepsTheirFavorites() =
        runBlocking {
            IptvAccounts.save(house)
            val lea = assertNotNull(IptvProfiles.add("Lea"))
            IptvProfiles.switchTo(lea.id)
            Settings.shared.wakanIptvFavorites = "FR|TF1"
            assertNotNull(WakanTvSync.state(now))
            val other =
                WakanTvSyncState(
                    sections = mapOf("profiles" to mapOf(lea.id to WakanSyncItem(now + 1_000, "Léa")), "${lea.id}/live.favorites" to mapOf("FR|GULLI" to WakanSyncItem(now + 1_000, ""))),
                )
            assertNotNull(WakanTvSync.absorb(other, now + 2_000))
            assertEquals("Léa", IptvProfiles.active().name)
            assertEquals("FR|TF1\nFR|GULLI", Settings.shared.wakanIptvFavorites)
        }

    @Test
    fun removingTheSubscriptionHereRemovesNothingElsewhere() =
        runBlocking {
            IptvAccounts.save(house)
            Settings.shared.wakanIptvVodFavorites = "m12"
            assertNotNull(WakanTvSync.state(now))
            IptvAccounts.forget()
            assertNull(WakanTvSync.state(now + 1_000))
            IptvAccounts.save(house)
            val section = assertNotNull(WakanTvSync.state(now + 2_000)).sections.getValue("vod.favorites")
            assertEquals(emptyMap(), section)
        }
}
