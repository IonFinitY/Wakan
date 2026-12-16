/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import kotlin.math.log2

/**
 * The « Remaster auto » profiles he chooses by ear (16/12: several profiles rather than listening
 * sessions). Each one first brings the song toward the target ([RemasterCorrection], the productions he
 * likes), then adds its own colour: a tone curve in dB, scaled by the intensity, at the same loudness
 * (the module takes back what the curve adds).
 *
 * [full] corrects the whole gap to the target with wide limits; off, only what clearly lacks (the
 * prototype's weighted mode, which keeps more of the original's character).
 */
enum class RemasterProfile(
    val key: String,
    val full: Boolean,
    /** The colour's breakpoints: frequency in Hz to dB, joined straight in log frequency. */
    private val colour: List<Pair<Double, Double>>,
) {
    /** Only what really lacks: the song keeps its own character. */
    NATUREL("naturel", full = false, colour = emptyList()),

    /** The whole way to the target: what he has listened to since 14/12. */
    STUDIO("studio", full = true, colour = emptyList()),

    /** Warm and round: more body, less edge in the 2-6 kHz that tires, softer top. */
    VELOURS(
        "velours",
        full = true,
        colour =
            listOf(
                40.0 to 0.0,
                60.0 to 1.5,
                120.0 to 3.0,
                250.0 to 2.0,
                500.0 to 0.5,
                1000.0 to 0.0,
                2500.0 to -2.5,
                4000.0 to -3.0,
                6300.0 to -2.5,
                10000.0 to -1.0,
                16000.0 to -1.5,
            ),
    ),

    /** Punchy and bright: a kick that hits, less mud, voices forward, air on top. */
    ECLAT(
        "eclat",
        full = true,
        colour =
            listOf(
                25.0 to 0.0,
                40.0 to 2.5,
                50.0 to 4.0,
                80.0 to 3.0,
                125.0 to 0.5,
                250.0 to -1.5,
                400.0 to -1.5,
                800.0 to 0.0,
                2000.0 to 1.0,
                3150.0 to 2.5,
                5000.0 to 2.5,
                8000.0 to 2.0,
                12500.0 to 3.0,
                16000.0 to 3.0,
            ),
    ),

    /** Deep bass, as in a club, the voices left clear. */
    CLUB(
        "club",
        full = true,
        colour =
            listOf(
                25.0 to 0.0,
                31.5 to 3.0,
                40.0 to 6.0,
                63.0 to 6.0,
                100.0 to 3.0,
                160.0 to 1.0,
                315.0 to -1.5,
                630.0 to -0.5,
                1000.0 to 0.0,
                4000.0 to 0.5,
                10000.0 to 2.0,
                16000.0 to 2.0,
            ),
    ),
    ;

    /** The colour at the 31 third-octave centres of [RemasterCorrection.CENTRES], in dB. */
    val colourDb: DoubleArray by lazy {
        DoubleArray(RemasterCorrection.CENTRES.size) { i -> colourAt(RemasterCorrection.CENTRES[i]) }
    }

    /** True when the profile adds nothing to the matching. */
    val plain: Boolean get() = colour.isEmpty()

    private fun colourAt(frequency: Double): Double {
        if (colour.isEmpty()) return 0.0
        if (frequency <= colour.first().first) return colour.first().second
        if (frequency >= colour.last().first) return colour.last().second
        for (k in 1 until colour.size) {
            val (f1, d1) = colour[k]
            if (frequency <= f1) {
                val (f0, d0) = colour[k - 1]
                val t = (log2(frequency) - log2(f0)) / (log2(f1) - log2(f0))
                return d0 + t * (d1 - d0)
            }
        }
        return colour.last().second
    }

    companion object {
        val DEFAULT = STUDIO

        fun of(key: String?): RemasterProfile = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
