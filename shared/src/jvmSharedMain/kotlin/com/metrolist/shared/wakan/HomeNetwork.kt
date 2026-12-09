/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import java.net.Inet4Address
import java.net.NetworkInterface

// Mobile data, VPNs and other links no device of the home can reach, even with a private 10.x address.
private val NOT_HOME = listOf("rmnet", "ccmni", "pdp", "ppp", "tun", "wg", "clat", "v4-", "dummy", "ifb", "bt-pan", "p2p")

// Wi-Fi, the device's own hotspot and wired networks, preferred in this order.
private val HOME = listOf("wlan", "swlan", "ap", "eth", "en", "wl")

/**
 * The device's address on the home network, the one a computer, a phone or a TV of the house can reach;
 * null when it is on none.
 */
internal fun homeNetworkAddress(): Inet4Address? =
    NetworkInterface
        .getNetworkInterfaces()
        .toList()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.isPointToPoint }
        .filterNot { iface -> NOT_HOME.any { iface.name.startsWith(it) } }
        .sortedBy { iface -> HOME.indexOfFirst { iface.name.startsWith(it) }.let { if (it < 0) HOME.size else it } }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
