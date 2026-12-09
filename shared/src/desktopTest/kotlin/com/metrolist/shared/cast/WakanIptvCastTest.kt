package com.metrolist.shared.cast

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WakanIptvCastTest {
    /** A DLNA TV that records what it is asked. */
    private fun fakeTv(
        calls: MutableList<Pair<String, String>>,
        refuseSeek: Boolean = false,
        slowPlayMs: Long = 0,
    ): HttpServer {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            val action =
                exchange.requestHeaders
                    .getFirst("SOAPAction")
                    .orEmpty()
                    .substringAfter('#')
                    .trim('"')
            val request = exchange.requestBody.use { String(it.readBytes()) }
            if (exchange.requestMethod != "GET") calls += action to request
            if (action == "Play") Thread.sleep(slowPlayMs)
            val body =
                when {
                    exchange.requestMethod == "GET" -> {
                        """<root><device><friendlyName>Télé Samsung</friendlyName><UDN>tv</UDN><serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/control</controlURL></service></serviceList></device></root>"""
                    }

                    else -> {
                        "<response/>"
                    }
                }
            exchange.sendResponseHeaders(if (refuseSeek && action == "Seek") 500 else 200, body.toByteArray().size.toLong())
            exchange.responseBody.use { it.write(body.toByteArray()) }
        }
        server.start()
        return server
    }

    private fun tv(server: HttpServer) =
        CastDevice(
            "tv",
            "Télé Samsung",
            CastProtocol.DLNA,
            "127.0.0.1",
            server.address.port,
            "http://127.0.0.1:${server.address.port}/device.xml",
        )

    @Test
    fun filmGoesToTheTvAsAVideoFromWhereItWas() =
        runBlocking {
            val calls = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val server = fakeTv(calls)
            try {
                val url = "http://provider.example.test/movie/demo/demo/77.mkv"
                val sent =
                    WakanIptvCast.start(
                        tv(server),
                        "vod:77",
                        url,
                        "video/x-matroska",
                        "Star Wars",
                        live = false,
                        positionMs = 61_000,
                        durationMs = 7_200_000,
                    )
                assertTrue(sent)
                val setUri = calls.first { it.first == "SetAVTransportURI" }.second
                assertTrue(url in setUri)
                assertTrue("object.item.videoItem" in setUri, setUri)
                assertTrue("video/x-matroska" in setUri, setUri)
                assertTrue(calls.any { it.first == "Seek" && "0:01:01" in it.second }, calls.toString())
                assertTrue(calls.any { it.first == "Play" })
                assertEquals("Télé Samsung", WakanIptvCast.state.value?.deviceName)
                assertEquals(false, WakanIptvCast.state.value?.failed)
                WakanIptvCast.stop()
                assertTrue(calls.any { it.first == "Stop" })
                assertEquals(null, WakanIptvCast.state.value)
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun channelStartsLiveWithoutSeeking() =
        runBlocking {
            val calls = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val server = fakeTv(calls)
            try {
                val sent =
                    WakanIptvCast.start(
                        tv(server),
                        "live:tf1",
                        "http://provider.example.test/live/demo/demo/1.ts",
                        "video/mp2t",
                        "TF1",
                        live = true,
                        positionMs = 0,
                    )
                assertTrue(sent)
                assertTrue("video/mp2t" in calls.first { it.first == "SetAVTransportURI" }.second)
                assertTrue(calls.none { it.first == "Seek" })
                assertTrue(calls.any { it.first == "Play" })
                WakanIptvCast.stop()
            } finally {
                server.stop(0)
            }
        }

    /**
     * A TV that behaves like Samsung's: it refuses the Matroska type under its usual name, and answers
     * "transition not available" (UPnP 701) while it opens the stream: to a seek before playing, and
     * to the first two Play.
     */
    private fun samsungLikeTv(calls: MutableList<Pair<String, String>>): HttpServer {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        var plays = 0
        server.createContext("/") { exchange ->
            val action =
                exchange.requestHeaders
                    .getFirst("SOAPAction")
                    .orEmpty()
                    .substringAfter('#')
                    .trim('"')
            val request = exchange.requestBody.use { String(it.readBytes()) }
            if (exchange.requestMethod != "GET") calls += action to request
            val busy = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><s:Fault><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>701</errorCode><errorDescription>Transition not available</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"""
            val illegalType = busy.replace("701", "714").replace("Transition not available", "Illegal MIME-type")
            val (status, body) =
                when {
                    exchange.requestMethod == "GET" -> {
                        200 to
                            """<root><device><friendlyName>[TV] Samsung</friendlyName><manufacturer>Samsung Electronics</manufacturer><modelName>UE55</modelName><UDN>tv</UDN><serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/dmr/control</controlURL></service></serviceList></device></root>"""
                    }

                    action == "SetAVTransportURI" && "video/x-matroska" in request -> {
                        500 to illegalType
                    }

                    action == "Play" && ++plays <= 2 -> {
                        500 to busy
                    }

                    action == "Seek" && plays <= 2 -> {
                        500 to busy
                    }

                    else -> {
                        200 to "<response/>"
                    }
                }
            exchange.sendResponseHeaders(status, body.toByteArray().size.toLong())
            exchange.responseBody.use { it.write(body.toByteArray()) }
        }
        server.start()
        return server
    }

    @Test
    fun aSamsungLikeTvStillPlaysTheFilmFromWhereItWas() =
        runBlocking {
            val calls = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val server = samsungLikeTv(calls)
            try {
                val sent =
                    WakanIptvCast.start(
                        tv(server),
                        "vod:77",
                        "http://provider.example.test/movie/demo/demo/77.mkv",
                        "video/x-matroska",
                        "Star Wars",
                        live = false,
                        positionMs = 61_000,
                        durationMs = 7_200_000,
                    )
                assertTrue(sent, calls.toString())
                assertTrue(
                    calls.any { it.first == "SetAVTransportURI" && "video/x-mkv" in it.second && "DLNA.ORG_OP=01" in it.second },
                    calls.toString(),
                )
                // The start position is applied once the TV plays.
                val lastPlay = calls.indexOfLast { it.first == "Play" }
                assertTrue(calls.drop(lastPlay).any { it.first == "Seek" && "0:01:01" in it.second }, calls.toString())
                assertEquals(false, WakanIptvCast.state.value?.failed)
                WakanIptvCast.stop()
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun aFilmStillPlaysOnATvThatRefusesToSeek() =
        runBlocking {
            val calls = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val server = fakeTv(calls, refuseSeek = true)
            try {
                val sent =
                    WakanIptvCast.start(
                        tv(server),
                        "vod:77",
                        "http://provider.example.test/movie/demo/demo/77.mp4",
                        "video/mp4",
                        "Star Wars",
                        live = false,
                        positionMs = 61_000,
                        durationMs = 7_200_000,
                    )
                assertTrue(sent, calls.toString())
                assertTrue(calls.any { it.first == "Seek" })
                assertTrue(calls.none { it.first == "Stop" }, calls.toString())
                assertEquals(false, WakanIptvCast.state.value?.failed)
                WakanIptvCast.stop()
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun choosingAnotherTvStopsTheFirstOne() =
        runBlocking {
            val first = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val second = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val firstTv = fakeTv(first)
            val secondTv = fakeTv(second)
            try {
                val channel = "http://provider.example.test/live/demo/demo/1.ts"
                assertTrue(WakanIptvCast.start(tv(firstTv), "live:tf1", channel, "video/mp2t", "TF1", live = true, positionMs = 0))
                val other = tv(secondTv).copy(id = "tv2")
                assertTrue(WakanIptvCast.start(other, "live:tf1", channel, "video/mp2t", "TF1", live = true, positionMs = 0))
                assertTrue(first.any { it.first == "Stop" }, first.toString())
                assertTrue(second.any { it.first == "Play" })
                // Zapping on the same TV does not stop the one chosen.
                val stopsBefore = second.count { it.first == "Stop" }
                assertTrue(WakanIptvCast.start(other, "live:f2", channel, "video/mp2t", "France 2", live = true, positionMs = 0))
                assertEquals(stopsBefore, second.count { it.first == "Stop" }, second.toString())
                WakanIptvCast.stop()
            } finally {
                firstTv.stop(0)
                secondTv.stop(0)
            }
        }

    @Test
    fun aTvThatDoesNotAnswerIsReportedFailed() =
        runBlocking {
            val device = CastDevice("gone", "Boîtier Android TV", CastProtocol.DLNA, "127.0.0.1", 9, "http://127.0.0.1:9/device.xml")
            val sent =
                WakanIptvCast.start(
                    device,
                    "live:tf1",
                    "http://provider.example.test/live/1.ts",
                    "video/mp2t",
                    "TF1",
                    live = true,
                    positionMs = 0,
                )
            assertEquals(false, sent)
            assertEquals(true, WakanIptvCast.state.value?.failed)
            WakanIptvCast.stop()
        }

    /** Sends a channel to a TV slow to play, and leaves while it loads; whether the TV is still wanted then. */
    private fun leaveWhileLoading(stillWanted: Boolean): List<Pair<String, String>> =
        runBlocking {
            val calls = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val server = fakeTv(calls, slowPlayMs = 1_500)
            try {
                val sending =
                    launch(Dispatchers.IO) {
                        WakanIptvCast.start(
                            tv(server),
                            "live:tf1",
                            "http://provider.example.test/live/demo/demo/1.ts",
                            "video/mp2t",
                            "TF1",
                            live = true,
                            positionMs = 0,
                            stillWanted = { stillWanted },
                        )
                    }
                withTimeout(10_000) { while (calls.none { it.first == "Play" }) delay(20) }
                sending.cancelAndJoin()
                delay(2_500)
                val seen = calls.toList()
                if (stillWanted) {
                    assertEquals("Télé Samsung", WakanIptvCast.state.value?.deviceName)
                    assertEquals(false, WakanIptvCast.state.value?.failed)
                } else {
                    assertEquals(null, WakanIptvCast.state.value)
                }
                WakanIptvCast.stop()
                seen
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun leavingTheScreenWhileTheTvLoadsLeavesItPlaying() {
        val calls = leaveWhileLoading(stillWanted = true)
        assertTrue(calls.none { it.first == "Stop" }, calls.toString())
    }

    @Test
    fun backToThePhoneWhileTheTvLoadsStopsIt() {
        val calls = leaveWhileLoading(stillWanted = false)
        assertTrue(calls.any { it.first == "Stop" }, calls.toString())
    }
}
