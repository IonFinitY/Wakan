/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/** What a Bluetooth device says it is (its class), in plain words; null when it cannot be read. */
enum class BluetoothFamily {
    CAR,
    SPEAKER,
    HEADPHONES,
    COMPUTER,
    OTHER,
}

/**
 * The type of an output AutoEq does not know, in the brief's order: what Android says of the output,
 * then the Bluetooth class, then words in the name. Android Auto is a car whatever else is said.
 * Nothing tells it: "unknown", which leaves the sound untouched.
 */
object DeviceSoundClassifier {
    fun classify(
        name: String,
        output: DeviceSoundType,
        bluetooth: BluetoothFamily?,
        androidAuto: Boolean = false,
    ): DeviceSoundType {
        if (androidAuto) return DeviceSoundType.CAR
        if (output != DeviceSoundType.UNKNOWN) return output
        val fromName = fromName(name)
        return when (bluetooth) {
            BluetoothFamily.CAR -> DeviceSoundType.CAR

            BluetoothFamily.SPEAKER, BluetoothFamily.COMPUTER -> DeviceSoundType.SPEAKER

            // Headphones, but which: the name tells earbuds from over-ears, and a car name wins over a
            // class some car kits give; most are earbuds today.
            BluetoothFamily.HEADPHONES -> fromName ?: DeviceSoundType.IN_EAR

            BluetoothFamily.OTHER, null -> fromName ?: DeviceSoundType.UNKNOWN
        }
    }

    /** The type the name alone tells; null when it tells none. */
    fun fromName(name: String): DeviceSoundType? {
        val lower = name.lowercase()
        val words = words(name)
        if (words.isEmpty()) return null
        val speakerWord = SPEAKER_WORDS.any { it in lower } || words.any { it in BIG_SPEAKER_WORDS } || "barre de son" in lower
        return when {
            words.any { it in CAR_WORDS } || lower.startsWith("my car") -> DeviceSoundType.CAR

            // "MINI Cooper" or "SEAT Leon" start with the brand; "Soundcore Mini" and "SoundLink Mini" are speakers.
            !speakerWord && words.first() in SHARED_CAR_WORDS -> DeviceSoundType.CAR

            speakerWord || words.any { it in PC_WORDS } || PC_PREFIXES.any { lower.startsWith(it) } -> DeviceSoundType.SPEAKER

            // Sony names its headphones "WH-…" and its earbuds "WF-…".
            words.any { it in OVER_EAR_WORDS } || "wh" in words -> DeviceSoundType.HEADPHONES

            isSemiInEar(words) -> DeviceSoundType.SEMI_IN_EAR

            words.any { word -> IN_EAR_WORDS.any { word.contains(it) } } || "wf" in words -> DeviceSoundType.IN_EAR

            else -> null
        }
    }

    fun words(text: String): List<String> = text.lowercase().split(NOT_WORD).filter { it.isNotEmpty() }

    // Open earbuds that rest in the ear: AirPods (not Pro), SoundPEATS Air, FreeBuds (not Pro).
    private fun isSemiInEar(words: List<String>): Boolean {
        if ("pro" in words) return false
        return words.any { it == "airpods" || it == "freebuds" || SEMI_MODEL.matches(it) } ||
            (words.contains("air") && words.any { it.all(Char::isDigit) })
    }

    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")

    private val SEMI_MODEL = Regex("""air\d+""")

    // Windows names computers "DESKTOP-…" or "LAPTOP-…" by itself.
    private val PC_PREFIXES = listOf("desktop-", "laptop-")

    private val PC_WORDS = setOf("pc", "computer", "ordinateur", "macbook", "imac", "windows")

    private val CAR_WORDS =
        setOf(
            "vw",
            "volkswagen",
            "audi",
            "mmi",
            "car",
            "carplay",
            "peugeot",
            "renault",
            "citroen",
            "dacia",
            "toyota",
            "mercedes",
            "bmw",
            "skoda",
            "cupra",
            "ford",
            "kia",
            "hyundai",
            "tesla",
            "volvo",
            "opel",
            "fiat",
            "nissan",
            "mazda",
            "honda",
            "porsche",
            "uconnect",
            "mbux",
        )

    // Car brands and systems that are also words in speakers' and earbuds' names.
    private val SHARED_CAR_WORDS = setOf("mini", "seat", "sync")

    private val SPEAKER_WORDS = listOf("boom", "speaker", "flip", "charge", "jbl go", "soundlink", "enceinte", "beosound", "sonos")

    private val BIG_SPEAKER_WORDS = setOf("soundbar", "bar", "partybox", "boombox", "homepod")

    private val OVER_EAR_WORDS = setOf("headphones", "headphone", "casque", "max", "qc", "momentum", "overear", "over")

    private val IN_EAR_WORDS = listOf("buds", "pods", "earbud", "earphone", "ecouteur", "écouteur", "tws", "inear")
}
