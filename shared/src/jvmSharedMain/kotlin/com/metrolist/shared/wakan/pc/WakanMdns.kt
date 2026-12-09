/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.pc

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import kotlin.concurrent.thread

/**
 * Answers "who is [host].local?" on the local network (multicast DNS), as computers ask it themselves.
 * YouTube refuses its player in a page served from a bare IP address; under a name it accepts it, and a
 * name is easier to type too. Windows 10 and later and Linux desktops resolve ".local" names natively.
 */
class WakanMdns(
    private val host: String,
    private val address: Inet4Address,
) {
    private val name = "$host.local"
    private val group = InetAddress.getByName("224.0.0.251")

    @Volatile private var socket: MulticastSocket? = null

    fun start() {
        val created = MulticastSocket(null)
        try {
            created.apply {
                reuseAddress = true
                bind(InetSocketAddress(PORT))
                timeToLive = 255
                NetworkInterface.getByInetAddress(address)?.let { networkInterface = it }
                joinGroup(InetSocketAddress(group, PORT), NetworkInterface.getByInetAddress(address))
            }
        } catch (e: Exception) {
            // Not left holding port 5353: the next start, on the next network, needs it.
            created.close()
            throw e
        }
        socket = created
        thread(isDaemon = true, name = "wakan-mdns") {
            // Announced once on start, as a new device does.
            val announce = answer(0, null)
            runCatching { created.send(DatagramPacket(announce, announce.size, group, PORT)) }
            val buffer = ByteArray(1500)
            while (!created.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    created.receive(packet)
                    reply(created, packet)
                } catch (_: Exception) {
                    // A closed socket ends the loop; a malformed question is ignored.
                }
            }
        }
    }

    /** Says goodbye first, so computers forget the name now rather than in two minutes. */
    fun stop() {
        val closing = socket ?: return
        socket = null
        val goodbye = answer(0, null, ttl = 0)
        runCatching { closing.send(DatagramPacket(goodbye, goodbye.size, group, PORT)) }
        closing.close()
    }

    private fun reply(
        socket: MulticastSocket,
        packet: DatagramPacket,
    ) {
        val data = packet.data.copyOf(packet.length)
        if (data.size < 12) return
        val flags = u16(data, 2)
        if (flags and 0x8000 != 0) return // A response, not a question.
        val questions = u16(data, 4)
        var offset = 12
        repeat(questions) {
            val (qname, end) = readName(data, offset) ?: return
            if (end + 4 > data.size) return
            val type = u16(data, end)
            val unicastWanted = u16(data, end + 2) and 0x8000 != 0
            offset = end + 4
            if (!qname.equals(name, ignoreCase = true) || (type != TYPE_A && type != TYPE_ANY)) return@repeat
            // A one-shot asker (not on port 5353) wants its own ID and question back, to its own port.
            val legacy = packet.port != PORT
            val response = answer(if (legacy) u16(data, 0) else 0, if (legacy) data.copyOfRange(12, end + 4) else null)
            if (legacy || unicastWanted) {
                socket.send(DatagramPacket(response, response.size, packet.address, packet.port))
            } else {
                socket.send(DatagramPacket(response, response.size, group, PORT))
            }
            return
        }
    }

    private fun answer(
        id: Int,
        question: ByteArray?,
        ttl: Int = 120,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(value: Int) {
            out.write(value shr 8 and 0xff)
            out.write(value and 0xff)
        }
        u16(id)
        u16(0x8400) // Response, authoritative.
        u16(if (question != null) 1 else 0)
        u16(1)
        u16(0)
        u16(0)
        question?.let { out.write(it) }
        name.split('.').forEach { label ->
            val bytes = label.toByteArray()
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        u16(TYPE_A)
        u16(if (question != null) 1 else 0x8001) // IN, and "this is the whole answer" on the multicast one.
        u16(0)
        u16(ttl) // Seconds a computer may remember it; none on leaving.
        u16(4)
        out.write(address.address)
        return out.toByteArray()
    }

    private fun u16(
        data: ByteArray,
        at: Int,
    ) = (data[at].toInt() and 0xff shl 8) or (data[at + 1].toInt() and 0xff)

    /** A name at [start], following compression pointers; returns it and where the record goes on. */
    private fun readName(
        data: ByteArray,
        start: Int,
    ): Pair<String, Int>? {
        val labels = mutableListOf<String>()
        var at = start
        var end = -1
        var jumps = 0
        while (true) {
            if (at >= data.size) return null
            val length = data[at].toInt() and 0xff
            when {
                length == 0 -> {
                    if (end < 0) end = at + 1
                    break
                }
                length and 0xc0 == 0xc0 -> {
                    if (at + 1 >= data.size || ++jumps > 10) return null
                    if (end < 0) end = at + 2
                    at = (length and 0x3f shl 8) or (data[at + 1].toInt() and 0xff)
                }
                else -> {
                    if (at + 1 + length > data.size) return null
                    labels += String(data, at + 1, length)
                    at += 1 + length
                }
            }
        }
        return labels.joinToString(".") to end
    }

    private companion object {
        const val PORT = 5353
        const val TYPE_A = 1
        const val TYPE_ANY = 255
    }
}
