/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/**
 * The presets: two devices of the user's own, and one per type. Values from the 11/12/2026 brief
 * (fds.md). A curve that lifts the bass gets a 30 Hz high-pass, so the lift never reaches the
 * rumble below the music.
 */
object DeviceSoundPresets {
    const val AIR5 = "air5"
    const val MEGABOOM3 = "megaboom3"

    private fun pk(
        frequency: Double,
        gainDb: Double,
        q: Double = 1.0,
    ) = SoundFilter(SoundFilterType.PEAK, frequency, gainDb, q)

    private fun lowShelf(
        frequency: Double,
        gainDb: Double,
        q: Double = SoundFilter.DEFAULT_Q,
    ) = SoundFilter(SoundFilterType.LOW_SHELF, frequency, gainDb, q)

    private fun highShelf(
        frequency: Double,
        gainDb: Double,
        q: Double = SoundFilter.DEFAULT_Q,
    ) = SoundFilter(SoundFilterType.HIGH_SHELF, frequency, gainDb, q)

    private fun highPass(frequency: Double) = SoundFilter(SoundFilterType.HIGH_PASS, frequency)

    /** SoundPEATS Air5, AutoEq by Regan Cipher, app on "Classic", noise cancelling off. */
    private val air5 =
        SoundSettings(
            filters =
                guarded(
                    listOf(
                        lowShelf(105.0, 6.7, 0.70),
                        pk(147.0, -6.5, 0.84),
                        pk(473.0, 6.5, 1.05),
                        pk(1049.0, -4.3, 1.27),
                        pk(3520.0, 5.0, 3.03),
                        highShelf(10_000.0, 3.2, 0.70),
                        pk(10_000.0, 1.1, 1.93),
                        pk(1845.0, 1.9, 4.74),
                        pk(2347.0, -1.8, 5.27),
                        pk(4844.0, -1.5, 6.00),
                    ),
                ),
            preampDb = -6.5,
            bass = 30,
            space = 50,
            compressor = 20,
            makeupGainDb = 5.0,
            correction = SoundSettings.MEASURED_CORRECTION,
        )

    private val megaboom3 =
        SoundSettings(
            filters = listOf(highPass(70.0), pk(160.0, -3.0), pk(3500.0, 2.5), highShelf(6000.0, 4.0)),
            bass = 40,
            compressor = 40,
        )

    // The Audi A5 Bang & Olufsen values of the brief, used for every car: the car already looks
    // after the bass, the surround and the volume against road noise.
    private val car =
        SoundSettings(
            filters = listOf(pk(280.0, -2.0), pk(2800.0, 1.5), highShelf(10_000.0, 1.5)),
            preampDb = -2.0,
        )

    private val inEarAndHeadphones =
        SoundSettings(
            filters = guarded(listOf(lowShelf(90.0, 4.0), pk(300.0, -2.0), pk(3000.0, 2.0), highShelf(10_000.0, 3.0))),
            space = 50,
            compressor = 20,
        )

    private val semiInEar =
        SoundSettings(
            filters = listOf(lowShelf(120.0, 3.0), highPass(30.0), pk(300.0, -2.0), pk(3000.0, 2.0), highShelf(10_000.0, 3.0)),
            bass = 50,
            space = 50,
            compressor = 20,
        )

    private val speaker =
        SoundSettings(
            filters = listOf(highPass(55.0), pk(160.0, -3.0), pk(3500.0, 2.0), highShelf(6000.0, 3.0)),
            bass = 30,
            compressor = 40,
        )

    private val phoneSpeaker =
        SoundSettings(
            filters = listOf(highPass(150.0), pk(3000.0, 2.0)),
            bass = 80,
            compressor = 50,
        )

    fun forType(type: DeviceSoundType): SoundSettings =
        when (type) {
            DeviceSoundType.PHONE_SPEAKER -> phoneSpeaker
            DeviceSoundType.IN_EAR, DeviceSoundType.HEADPHONES -> inEarAndHeadphones
            DeviceSoundType.SEMI_IN_EAR -> semiInEar
            DeviceSoundType.CAR -> car
            DeviceSoundType.SPEAKER -> speaker
            DeviceSoundType.UNKNOWN -> SoundSettings()
        }

    /** A preset of its own for a device recognised by its name, with its type; null for any other. */
    fun named(name: String): Triple<String, DeviceSoundType, SoundSettings>? {
        val words = DeviceSoundClassifier.words(name)
        val joined = words.joinToString("")
        return when {
            "air5" in joined && "pro" !in words -> Triple(AIR5, DeviceSoundType.SEMI_IN_EAR, air5)

            // The Megaboom 3, or a Megaboom without its number; a Megaboom 4 gets the speaker preset.
            MEGABOOM_3.containsMatchIn(joined) -> Triple(MEGABOOM3, DeviceSoundType.SPEAKER, megaboom3)

            else -> null
        }
    }

    /** Whether a profile's source is one of the user's own devices' presets. */
    fun isOwnPreset(source: String): Boolean =
        source == DeviceSoundSetup.SOURCE_PRESET + AIR5 || source == DeviceSoundSetup.SOURCE_PRESET + MEGABOOM3

    fun byId(id: String): SoundSettings? =
        when (id) {
            AIR5 -> air5
            MEGABOOM3 -> megaboom3
            else -> DeviceSoundType.entries.firstOrNull { it.name == id }?.let(::forType)
        }

    /**
     * Adds a 30 Hz high-pass to a curve that lifts the bass and has none: below 30 Hz there is no
     * music, only rumble that would eat the headroom.
     */
    fun guarded(filters: List<SoundFilter>): List<SoundFilter> {
        if (filters.any { it.type == SoundFilterType.HIGH_PASS }) return filters
        val liftsBass =
            filters.any {
                it.gainDb > 0.0 &&
                    (
                        (it.type == SoundFilterType.LOW_SHELF && it.frequency <= BASS_LIMIT_HZ) ||
                            (it.type == SoundFilterType.PEAK && it.frequency <= BASS_LIMIT_HZ)
                    )
            }
        return if (liftsBass) filters + highPass(SUBSONIC_HZ) else filters
    }

    private val MEGABOOM_3 = Regex("megaboom(?:3|$|[^0-9])")

    const val SUBSONIC_HZ = 30.0
    private const val BASS_LIMIT_HZ = 250.0
}
