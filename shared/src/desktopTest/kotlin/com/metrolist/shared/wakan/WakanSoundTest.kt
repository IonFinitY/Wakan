package com.metrolist.shared.wakan

import com.metrolist.shared.equalizer.EqualizerProfile
import com.metrolist.shared.equalizer.parseParametricEq
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakanSoundTest {
    // AutoEQ's ParametricEQ.txt for both of the owner's headphones, as fetched.
    private val air5 =
        profile(
            "SoundPeats Air5 (ANC on, SoundPEATS Classic)",
            """
            Preamp: -6.4 dB
            Filter 1: ON LSC Fc 105 Hz Gain 6.6 dB Q 0.70
            Filter 2: ON PK Fc 496 Hz Gain 7.4 dB Q 0.99
            Filter 3: ON PK Fc 155 Hz Gain -5.7 dB Q 0.99
            Filter 4: ON PK Fc 1052 Hz Gain -4.5 dB Q 0.91
            Filter 5: ON PK Fc 3509 Hz Gain 4.6 dB Q 3.92
            Filter 6: ON HSC Fc 10000 Hz Gain 2.9 dB Q 0.70
            Filter 7: ON PK Fc 10000 Hz Gain 0.3 dB Q 2.38
            Filter 8: ON PK Fc 4893 Hz Gain -1.8 dB Q 6.00
            Filter 9: ON PK Fc 2363 Hz Gain -2.1 dB Q 5.70
            Filter 10: ON PK Fc 1860 Hz Gain 1.6 dB Q 4.74
            """,
        )
    private val air3 =
        profile(
            "SoundPeats Air3 Deluxe HS",
            """
            Preamp: -7.0 dB
            Filter 1: ON LSC Fc 105 Hz Gain 9.1 dB Q 0.70
            Filter 2: ON PK Fc 81 Hz Gain -8.8 dB Q 0.56
            Filter 3: ON PK Fc 2902 Hz Gain 7.8 dB Q 0.32
            Filter 4: ON PK Fc 271 Hz Gain -4.3 dB Q 0.23
            Filter 5: ON PK Fc 8660 Hz Gain -9.7 dB Q 1.30
            Filter 6: ON HSC Fc 10000 Hz Gain -0.8 dB Q 0.70
            Filter 7: ON PK Fc 877 Hz Gain -0.5 dB Q 1.55
            Filter 8: ON PK Fc 1641 Hz Gain 1.3 dB Q 4.57
            Filter 9: ON PK Fc 2684 Hz Gain -0.5 dB Q 2.37
            Filter 10: ON PK Fc 507 Hz Gain 0.4 dB Q 1.75
            """,
        )

    private fun profile(
        name: String,
        text: String,
    ): EqualizerProfile {
        val (preamp, bands) = parseParametricEq(text.trimIndent())!!
        return EqualizerProfile(id = "autoeq:x/$name", name = name, bands = bands, preamp = preamp)
    }

    private val frequencies = (0..1000).map { 20.0 * 1000.0.pow(it / 1000.0) }

    private fun extraDb(
        plain: EqualizerProfile,
        frequency: Double,
    ) = WakanSound.responseDb(WakanSound.tune(plain).bands, frequency) - WakanSound.responseDb(plain.bands, frequency)

    @Test
    fun neverClips() {
        listOf(air5, air3).forEach { plain ->
            val tuned = WakanSound.tune(plain)
            assertTrue(tuned.preamp <= plain.preamp)
            frequencies.forEach { assertTrue(WakanSound.responseDb(tuned.bands, it) + tuned.preamp <= 0.05, "${plain.name} at $it Hz") }
        }
    }

    @Test
    fun addsModestBassAndNoTreble() {
        listOf(air5, air3).forEach { plain ->
            frequencies.forEach { frequency ->
                val extra = extraDb(plain, frequency)
                assertTrue(extra in -0.01..2.01, "${plain.name} +$extra dB at $frequency Hz")
                // Above 8 kHz, only the far edge of the 3 kHz lift: inaudible.
                if (frequency >= 8_000) assertTrue(extra < 0.2, "${plain.name} +$extra dB at $frequency Hz")
            }
            assertTrue(extraDb(plain, 30.0) > 1.8)
        }
    }

    @Test
    fun claritySkippedWhereTheCorrectionAlreadyLiftsThePresence() {
        assertTrue(extraDb(air5, 3_000.0) > 0.9)
        assertTrue(extraDb(air3, 3_000.0) < 0.1)
    }

    @Test
    fun namedAfterTheModelAndUndone() {
        val tuned = WakanSound.tune(air5)
        assertEquals("SoundPeats Air5 · Wakan", tuned.name)
        assertTrue(WakanSound.isTuned(tuned.id))
        val back = WakanSound.untune(tuned)
        assertEquals(air5.id, back.id)
        assertEquals(air5.bands, back.bands)
    }

    @Test
    fun upgradesOnlyTheUntouchedCorrectionWakanPutOn() {
        val stored = air5.copy(outputGainDb = 0.0, addedTimestamp = 1L)
        fun upgrades(
            profileId: String = air5.id,
            enabled: Boolean = true,
            wakanSoundOn: Boolean = true,
            plainId: String = air5.id,
            saved: EqualizerProfile? = stored,
        ) = WakanSound.upgradesToWakanSound(profileId, enabled, wakanSoundOn, plainId, saved, air5)

        assertTrue(upgrades())
        // Picked in the AutoEQ wizard, edited and saved, turned off, or the Wakan sound refused: kept.
        assertFalse(upgrades(profileId = "custom_1", plainId = "custom_1"))
        assertFalse(upgrades(saved = stored.copy(bands = stored.bands.dropLast(1))))
        assertFalse(upgrades(saved = stored.copy(preamp = -3.0)))
        assertFalse(upgrades(enabled = false))
        assertFalse(upgrades(wakanSoundOn = false))
        // Another model's correction, a profile gone, or already the Wakan version: left alone.
        assertFalse(upgrades(plainId = air3.id))
        assertFalse(upgrades(saved = null))
        assertFalse(upgrades(profileId = WakanSound.tunedId(air5.id), plainId = WakanSound.tunedId(air5.id)))
    }
}
