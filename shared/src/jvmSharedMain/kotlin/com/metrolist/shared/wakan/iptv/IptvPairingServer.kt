/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

/** The page a phone without Wakan opens from the QR code, in the user's language. */
data class IptvPairingPage(
    val title: String,
    val hint: String,
    val send: String,
    val done: String,
)

/**
 * Lets a phone hand the subscription to this device (a TV) over the home network: the TV shows a QR
 * code with this address. Wakan on the phone posts the account straight away; any other phone opens
 * a page to paste the provider's message in. Only for the time the setup screen is open, and only
 * with the secret the QR code carries.
 */
class IptvPairingServer {
    private var engine: EmbeddedServer<*, *>? = null
    private val token = ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** Starts listening; returns the address to put in the QR code, or null without a home network. */
    fun start(
        page: IptvPairingPage,
        onReceived: (String) -> Unit,
    ): String? {
        val address = localAddress() ?: return null
        val server =
            embeddedServer(
                CIO,
                serverConfig {
                    developmentMode = false
                    watchPaths = emptyList()
                    module {
                        routing {
                            get("/") {
                                if (call.request.queryParameters["t"] != token) return@get call.respond(HttpStatusCode.NotFound)
                                call.respondText(form(page), ContentType.Text.Html)
                            }
                            post("/pair") {
                                val params = call.receiveParameters()
                                if (params["t"] != token) return@post call.respond(HttpStatusCode.NotFound)
                                val text = params["text"].orEmpty().take(20_000)
                                if (text.isNotBlank()) onReceived(text)
                                call.respondText(done(page), ContentType.Text.Html)
                            }
                        }
                    }
                },
            ) {
                connector {
                    host = "0.0.0.0"
                    port = 0
                }
            }
        server.start(wait = false)
        engine = server
        val port =
            runBlocking { server.engine.resolvedConnectors().first().port }
        return "http://${address.hostAddress}:$port/?t=$token"
    }

    fun stop() {
        engine?.stop(200, 500)
        engine = null
    }

    private fun localAddress(): Inet4Address? =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun shell(
        title: String,
        body: String,
    ) = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${escape(title)}</title><style>body{font-family:sans-serif;background:#1c0d10;color:#f4dde1;margin:0;padding:24px}
textarea{width:100%;height:40vh;font-size:16px;border-radius:12px;padding:12px;box-sizing:border-box}
button{margin-top:16px;width:100%;padding:16px;font-size:18px;border:0;border-radius:24px;background:#ff8a80;color:#3b0a0a}</style></head>
<body><h2>${escape(title)}</h2>$body</body></html>"""

    private fun form(page: IptvPairingPage) =
        shell(
            page.title,
            """<form method="post" action="/pair"><input type="hidden" name="t" value="$token">
<textarea name="text" placeholder="${escape(page.hint)}"></textarea><button type="submit">${escape(page.send)}</button></form>""",
        )

    private fun done(page: IptvPairingPage) = shell(page.title, "<p>${escape(page.done)}</p>")
}
