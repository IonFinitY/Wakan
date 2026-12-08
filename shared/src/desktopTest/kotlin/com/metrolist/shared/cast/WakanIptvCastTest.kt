package com.metrolist.shared.cast

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WakanIptvCastTest {
    /** A DLNA TV that records what it is asked. */
    private fun fakeTv(calls: MutableList<Pair<String, String>>): HttpServer {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            val action = exchange.requestHeaders.getFirst("SOAPAction").orEmpty().substringAfter('#').trim('"')
            val request = exchange.requestBody.use { String(it.readBytes()) }
            if (exchange.requestMethod != "GET") calls += action to request
            val body =
                when {
                    exchange.requestMethod == "GET" ->
                        """<root><device><friendlyName>Télé Samsung</friendlyName><UDN>tv</UDN><serviceList><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/control</controlURL></service></serviceList></device></root>"""
                    else -> "<response/>"
                }
            exchange.sendResponseHeaders(200, body.toByteArray().size.toLong())
            exchange.responseBody.use { it.write(body.toByteArray()) }
        }
        server.start()
        return server
    }

    private fun tv(server: HttpServer) =
        CastDevice("tv", "Télé Samsung", CastProtocol.DLNA, "127.0.0.1", server.address.port, "http://127.0.0.1:${server.address.port}/device.xml")

    @Test
    fun filmGoesToTheTvAsAVideoFromWhereItWas() =
        runBlocking {
            val calls = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
            val server = fakeTv(calls)
            try {
                val url = "http://provider.example.test/movie/demo/demo/77.mkv"
                val sent = WakanIptvCast.start(tv(server), "vod:77", url, "video/x-matroska", "Star Wars", live = false, positionMs = 61_000, durationMs = 7_200_000)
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
                val sent = WakanIptvCast.start(tv(server), "live:tf1", "http://provider.example.test/live/demo/demo/1.ts", "video/mp2t", "TF1", live = true, positionMs = 0)
                assertTrue(sent)
                assertTrue("video/mp2t" in calls.first { it.first == "SetAVTransportURI" }.second)
                assertTrue(calls.none { it.first == "Seek" })
                assertTrue(calls.any { it.first == "Play" })
                WakanIptvCast.stop()
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun aTvThatDoesNotAnswerIsReportedFailed() =
        runBlocking {
            val device = CastDevice("gone", "Boîtier Android TV", CastProtocol.DLNA, "127.0.0.1", 9, "http://127.0.0.1:9/device.xml")
            val sent = WakanIptvCast.start(device, "live:tf1", "http://provider.example.test/live/1.ts", "video/mp2t", "TF1", live = true, positionMs = 0)
            assertEquals(false, sent)
            assertEquals(true, WakanIptvCast.state.value?.failed)
            WakanIptvCast.stop()
        }
}
