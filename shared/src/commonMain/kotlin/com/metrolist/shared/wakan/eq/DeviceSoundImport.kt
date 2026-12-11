/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/**
 * The devices the former sound screen already knew, taken over once: their name and what they are,
 * never their sound. Each starts neutral and waits for its automatic setup.
 */
object DeviceSoundImport {
    /**
     * [stored] is the former list, one "name<TAB>correction" per line. [addressOf] gives a paired
     * Bluetooth device's address from its name, null when unknown.
     */
    fun profiles(
        stored: String,
        addressOf: (String) -> String?,
    ): List<DeviceSoundProfile> =
        stored
            .lineSequence()
            .mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) return@mapNotNull null
                val name = line.substring(0, tab).trim()
                if (name.isEmpty()) return@mapNotNull null
                val id = addressOf(name)?.let(DeviceSoundIds::bluetooth) ?: DeviceSoundIds.byName(name)
                DeviceSoundProfile(id, name, typeOf(line.substring(tab + 1).trim()))
            }.distinctBy { it.deviceId }
            .toList()

    /** What the former correction says the device is. */
    fun typeOf(correction: String): DeviceSoundType =
        when {
            correction.startsWith("autoeq:") -> {
                when {
                    "/in-ear/" in correction -> DeviceSoundType.IN_EAR
                    "/earbud/" in correction -> DeviceSoundType.SEMI_IN_EAR
                    "/over-ear/" in correction -> DeviceSoundType.HEADPHONES
                    else -> DeviceSoundType.UNKNOWN
                }
            }

            else -> {
                FORMER_TYPES[correction] ?: DeviceSoundType.UNKNOWN
            }
        }

    private val FORMER_TYPES =
        mapOf(
            "wakan:phone" to DeviceSoundType.PHONE_SPEAKER,
            "wakan:in_ear" to DeviceSoundType.IN_EAR,
            "wakan:earbuds_open" to DeviceSoundType.SEMI_IN_EAR,
            "wakan:air3_deluxe_hs" to DeviceSoundType.SEMI_IN_EAR,
            "wakan:headphones_closed" to DeviceSoundType.HEADPHONES,
            "wakan:headphones_open" to DeviceSoundType.HEADPHONES,
            "wakan:speaker_small" to DeviceSoundType.SPEAKER,
            "wakan:speaker_big" to DeviceSoundType.SPEAKER,
            "wakan:speaker_pc" to DeviceSoundType.SPEAKER,
            "wakan:megaboom3" to DeviceSoundType.SPEAKER,
            "wakan:car" to DeviceSoundType.CAR,
            "wakan:car_hifi" to DeviceSoundType.CAR,
            "wakan:car_bo" to DeviceSoundType.CAR,
        )
}
