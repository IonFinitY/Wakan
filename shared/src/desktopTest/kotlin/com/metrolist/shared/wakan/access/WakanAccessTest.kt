/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.access

import com.metrolist.shared.deviceconnect.DeviceCrypto
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakanAccessTest {
    private class Relay : WakanAccessRelay {
        val topics = mutableMapOf<String, MutableList<WakanRelayMessage>>()
        var down = false
        private var count = 0

        override suspend fun send(
            topic: String,
            message: String,
        ) {
            check(!down) { "no network" }
            count++
            topics.getOrPut(topic) { mutableListOf() } += WakanRelayMessage("m$count", count.toLong(), "message", message)
        }

        override suspend fun read(
            topic: String,
            since: Long,
        ): List<WakanRelayMessage> {
            check(!down) { "no network" }
            return topics[topic].orEmpty().filter { it.time >= since }
        }
    }

    private val dir: File = Files.createTempDirectory("wakan-access").toFile()
    private val relay = Relay()
    private var time = 1_800_000_000_000L
    private val sign = keys()
    private val box = keys()
    private val authority = WakanAccessAuthority(sign.second, box.second, "requests")

    private fun keys() =
        DeviceCrypto.generateEcKeyPair().let {
            Base64.getEncoder().encodeToString(it.privateKeyPkcs8) to Base64.getEncoder().encodeToString(it.publicKeyUncompressed)
        }

    private fun admin(key: WakanAdminKey = WakanAdminKey(sign.first, box.first)) =
        WakanAccessAdmin(key, File(dir, "devices.json"), relay, authority) { time }

    private fun device(file: String = "phone.json") =
        WakanAccessClient(File(dir, file), WakanAccessRequest("", "", "Pixel", "Android", "1.0"), relay, authority) { time }

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun aDeviceOpensOnceAllowedAndStaysOpenAfterARestart() =
        runBlocking {
            val phone = device()
            assertEquals(WakanAccessStatus.NEW, phone.status())
            phone.ask("  Léo\n")
            phone.check()
            assertEquals(WakanAccessStatus.WAITING, phone.status())

            val admin = admin()
            admin.check()
            val asked = admin.devices.value.single()
            assertEquals("Léo", asked.name)
            assertEquals(WakanAccessDecision.PENDING, asked.decision)
            admin.decide(asked.id, allowed = true)

            phone.check()
            assertEquals(WakanAccessStatus.OPEN, phone.status())
            relay.down = true
            assertEquals(WakanAccessStatus.OPEN, device().status())
        }

    @Test
    fun theRelayNeverSeesTheName() =
        runBlocking {
            device().ask("Marguerite")
            assertFalse(relay.topics.values.flatten().any { "Marguerite" in it.message })
        }

    @Test
    fun anAuthorizationIsWorthNothingOnAnotherDevice() =
        runBlocking {
            val phone = device()
            phone.ask("Léo")
            admin().run {
                check()
                decide(devices.value.single().id, allowed = true)
            }
            phone.check()
            val other = device("other.json")
            val copied = accessJson.decodeFromString(WakanAccessState.serializer(), File(dir, "phone.json").readText()).answer
            val own = accessJson.decodeFromString(WakanAccessState.serializer(), File(dir, "other.json").readText())
            File(dir, "other.json").writeText(
                accessJson.encodeToString(WakanAccessState.serializer(), own.copy(name = "Copie", answer = copied)),
            )
            assertEquals(WakanAccessStatus.NEW, other.status())
            assertEquals(WakanAccessStatus.WAITING, device("other.json").status())
        }

    @Test
    fun onlyTheAdministratorsKeyOpens() =
        runBlocking {
            val phone = device()
            phone.ask("Léo")
            val forger = admin(WakanAdminKey(keys().first, box.first))
            forger.check()
            forger.decide(forger.devices.value.single().id, allowed = true)
            phone.check()
            assertEquals(WakanAccessStatus.WAITING, phone.status())
            assertFalse(WakanAdminKey(keys().first, box.first).matches(authority))
            assertFalse(WakanAdminKey(sign.first, keys().first).matches(authority))
            assertTrue(WakanAdminKey(sign.first, box.first).matches(authority))
        }

    @Test
    fun theAuthorizationRenewsItselfAndRunsOutWithoutTheAdministrator() =
        runBlocking {
            val phone = device()
            val admin = admin()
            phone.ask("Léo")
            admin.check()
            admin.decide(admin.devices.value.single().id, allowed = true)
            phone.check()
            repeat(3) {
                time += 20 * DAY_MS
                phone.check()
                admin.check()
                phone.check()
                assertEquals(WakanAccessStatus.OPEN, phone.status())
            }
            time += GRANT_MS + 1
            assertEquals(WakanAccessStatus.WAITING, phone.status())
        }

    @Test
    fun aRemovedDeviceClosesAndAnOldAnswerDoesNotReopenIt() =
        runBlocking {
            val phone = device()
            val admin = admin()
            phone.ask("Léo")
            admin.check()
            val id = admin.devices.value.single().id
            admin.decide(id, allowed = true)
            phone.check()
            val old = relay.topics.getValue(id).last().message
            time += 1000
            admin.decide(id, allowed = false)
            phone.check()
            assertEquals(WakanAccessStatus.REFUSED, phone.status())
            relay.send(id, old)
            phone.check()
            assertEquals(WakanAccessStatus.REFUSED, phone.status())
            // Asking again gives the same answer, without bothering the administrator.
            time += 1000
            phone.ask()
            admin.check()
            assertEquals(WakanAccessDecision.REFUSED, admin.devices.value.single().decision)
        }

    @Test
    fun aDecisionMadeWithoutNetworkLeavesLater() =
        runBlocking {
            val phone = device()
            val admin = admin()
            phone.ask("Léo")
            admin.check()
            relay.down = true
            admin.decide(admin.devices.value.single().id, allowed = true)
            assertTrue(admin.devices.value.single().unsent)
            relay.down = false
            admin.check()
            phone.check()
            assertEquals(WakanAccessStatus.OPEN, phone.status())
        }

    @Test
    fun anythingElseWrittenOnTheRelayIsIgnored() =
        runBlocking {
            relay.send("requests", "bonjour")
            relay.send("requests", "a.b")
            relay.send("requests", WakanAccessCodec.seal(box.second, "{}"))
            relay.send(
                "requests",
                WakanAccessCodec.seal(
                    box.second,
                    accessJson.encodeToString(WakanAccessRequest.serializer(), WakanAccessRequest("xx", "Faux", "", "", "")),
                ),
            )
            device().ask("Léo")
            val admin = admin()
            admin.check()
            assertEquals(listOf("Léo"), admin.devices.value.map { it.name })
        }
}
