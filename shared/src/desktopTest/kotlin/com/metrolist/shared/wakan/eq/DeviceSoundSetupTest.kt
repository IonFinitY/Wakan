/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import com.metrolist.shared.equalizer.AutoEqEntry
import com.metrolist.shared.equalizer.groupAutoEqModels
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class DeviceSoundSetupTest {
    @Test
    fun fictionalDevicesGetTheRightType() {
        val cases =
            listOf(
                Triple("My VW 2158", null, DeviceSoundType.CAR),
                Triple("VW PHONE", BluetoothFamily.CAR, DeviceSoundType.CAR),
                Triple("MIB Discover Media", BluetoothFamily.CAR, DeviceSoundType.CAR),
                Triple("Audi MMI 6915", null, DeviceSoundType.CAR),
                // Car kits that call themselves headphones or hands-free: the name wins.
                Triple("Audi MMI 6915", BluetoothFamily.HEADPHONES, DeviceSoundType.CAR),
                Triple("VW PHONE", BluetoothFamily.OTHER, DeviceSoundType.CAR),
                Triple("SEAT Leon", null, DeviceSoundType.CAR),
                // "Mini" is a car only as the first word; Soundcore makes earbuds too, so only its class tells.
                Triple("Soundcore Mini", null, DeviceSoundType.UNKNOWN),
                Triple("Soundcore Mini", BluetoothFamily.SPEAKER, DeviceSoundType.SPEAKER),
                Triple("JBL Flip 6", null, DeviceSoundType.SPEAKER),
                Triple("Living room", BluetoothFamily.SPEAKER, DeviceSoundType.SPEAKER),
                Triple("DESKTOP-4F2K", null, DeviceSoundType.SPEAKER),
                Triple("Sony WH-1000XM5", BluetoothFamily.HEADPHONES, DeviceSoundType.HEADPHONES),
                Triple("AirPods Max", null, DeviceSoundType.HEADPHONES),
                Triple("AirPods", BluetoothFamily.HEADPHONES, DeviceSoundType.SEMI_IN_EAR),
                Triple("AirPods Pro", BluetoothFamily.HEADPHONES, DeviceSoundType.IN_EAR),
                Triple("SOUNDPEATS Air3 Deluxe HS", BluetoothFamily.HEADPHONES, DeviceSoundType.SEMI_IN_EAR),
                Triple("Galaxy Buds2 Pro", null, DeviceSoundType.IN_EAR),
                Triple("Nico's WF-1000XM4", null, DeviceSoundType.IN_EAR),
                Triple("XYZ-1234", BluetoothFamily.HEADPHONES, DeviceSoundType.IN_EAR),
                Triple("XYZ-1234", BluetoothFamily.OTHER, DeviceSoundType.UNKNOWN),
                Triple("XYZ-1234", null, DeviceSoundType.UNKNOWN),
            )
        for ((name, family, expected) in cases) {
            assertEquals(expected, DeviceSoundClassifier.classify(name, DeviceSoundType.UNKNOWN, family), "$name / $family")
        }
        // What Android says of the output first, and Android Auto always a car.
        assertEquals(DeviceSoundType.PHONE_SPEAKER, DeviceSoundClassifier.classify("", DeviceSoundType.PHONE_SPEAKER, null))
        assertEquals(DeviceSoundType.CAR, DeviceSoundClassifier.classify("", DeviceSoundType.UNKNOWN, null, androidAuto = true))
    }

    private val air5Off =
        AutoEqEntry("SoundPeats Air5 (ANC off, SoundPEATS Classic)", "Regan Cipher", null, "in-ear", "Regan%20Cipher/in-ear/Air5-off")
    private val air5On =
        AutoEqEntry("SoundPeats Air5 (ANC on, SoundPEATS Classic)", "Regan Cipher", null, "in-ear", "Regan%20Cipher/in-ear/Air5-on")
    private val air5Pro = AutoEqEntry("SoundPeats Air5 Pro", "Regan Cipher", null, "in-ear", "Regan%20Cipher/in-ear/Air5Pro")
    private val sonyBuds = AutoEqEntry("Sony WF-1000XM4", "oratory1990", null, "in-ear", "oratory1990/in-ear/WF-1000XM4")
    private val models = groupAutoEqModels(listOf(air5On, air5Off, air5Pro, sonyBuds))

    @Test
    fun autoEqTakesNoiseCancellingOffAndOffersTheOther() {
        val choice = DeviceSoundAutoEq.choose(models, "SOUNDPEATS Air5") ?: fail("no model")
        assertEquals(air5Off, choice.entry)
        assertEquals(air5On, choice.alternative)
        assertEquals(sonyBuds, DeviceSoundAutoEq.choose(models, "WF-1000XM4 Nico")?.entry)
        assertNull(DeviceSoundAutoEq.choose(models, "VW PHONE"))
    }

    @Test
    fun anAutoEqCurveKeepsItsFiltersWithNothingOnTopButTheSubsonicGuard() {
        val text =
            """
            Preamp: -6.4 dB
            Filter 1: ON LSC Fc 105 Hz Gain 6.6 dB Q 0.70
            Filter 2: ON PK Fc 496 Hz Gain 7.4 dB Q 0.99
            Filter 3: ON HSC Fc 10000 Hz Gain 2.9 dB Q 0.70
            """.trimIndent()
        val sound = DeviceSoundAutoEq.curve(text) ?: fail("not read")
        assertEquals(-6.4, sound.preampDb)
        assertEquals(
            listOf(
                SoundFilter(SoundFilterType.LOW_SHELF, 105.0, 6.6, 0.70),
                SoundFilter(SoundFilterType.PEAK, 496.0, 7.4, 0.99),
                SoundFilter(SoundFilterType.HIGH_SHELF, 10_000.0, 2.9, 0.70),
                SoundFilter(SoundFilterType.HIGH_PASS, DeviceSoundPresets.SUBSONIC_HZ),
            ),
            sound.filters,
        )
    }

    private fun waiting(
        id: String,
        name: String,
    ) = DeviceSoundProfile(id, name, DeviceSoundType.UNKNOWN)

    @Test
    fun theUsersOwnDevicesGetTheirPresetBeforeAutoEq() =
        runBlocking {
            val air5 =
                DeviceSoundSetup
                    .setUp(
                        waiting("bt:1", "SOUNDPEATS Air5"),
                        OutputFacts("SOUNDPEATS Air5", DeviceSoundType.UNKNOWN, measurable = true),
                    ) {
                        fail("AutoEq asked for the Air5")
                    }.profile
            assertEquals(DeviceSoundType.SEMI_IN_EAR, air5.type)
            assertEquals("preset:air5", air5.source)
            assertEquals(-6.5, air5.preampDb)
            assertEquals(5.0, air5.makeupGainDb)
            assertTrue(air5.filters.any { it.type == SoundFilterType.HIGH_PASS && it.frequency == 30.0 })
            val megaboom =
                DeviceSoundSetup
                    .setUp(
                        waiting("bt:2", "MEGABOOM 3"),
                        OutputFacts("MEGABOOM 3", DeviceSoundType.UNKNOWN, measurable = true),
                    ) {
                        fail("AutoEq asked for the Megaboom")
                    }.profile
            assertEquals("preset:megaboom3", megaboom.source)
            assertEquals(40, megaboom.bass)
        }

    @Test
    fun aMeasuredModelGetsItsAutoEqCurveAndTheOtherVariantOnOffer() =
        runBlocking {
            val curve = SoundSettings(listOf(SoundFilter(SoundFilterType.PEAK, 1000.0, -2.0, 1.0)), preampDb = -1.0)
            val result =
                DeviceSoundSetup.setUp(
                    waiting("bt:3", "Air5 Pro Nico"),
                    OutputFacts("Air5 Pro Nico", DeviceSoundType.UNKNOWN, measurable = true),
                ) {
                    AutoEqAnswer.Found(AutoEqChoice(air5Pro, air5On), curve)
                }
            assertEquals(DeviceSoundType.IN_EAR, result.profile.type)
            assertEquals("autoeq:" + air5Pro.path, result.profile.source)
            assertEquals(curve.filters, result.profile.filters)
            assertEquals(air5On, result.alternative)
            assertEquals(0, result.profile.bass)
            val air3 =
                DeviceSoundSetup
                    .setUp(
                        waiting("bt:7", "SOUNDPEATS Air3 Deluxe HS"),
                        OutputFacts("SOUNDPEATS Air3 Deluxe HS", DeviceSoundType.UNKNOWN, measurable = true),
                    ) {
                        AutoEqAnswer.Found(AutoEqChoice(air5Pro.copy(name = "SoundPeats Air3 Deluxe HS")), curve)
                    }.profile
            assertEquals(DeviceSoundType.SEMI_IN_EAR, air3.type)
        }

    @Test
    fun anUnmeasuredDeviceGetsItsTypePresetAndAnUnreachableAutoEqIsAskedAgain() =
        runBlocking {
            val car =
                DeviceSoundSetup
                    .setUp(
                        waiting("bt:4", "My VW 2158"),
                        OutputFacts("My VW 2158", DeviceSoundType.UNKNOWN, BluetoothFamily.CAR, measurable = true),
                    ) {
                        AutoEqAnswer.NotFound
                    }.profile
            assertEquals(DeviceSoundType.CAR, car.type)
            assertEquals("preset:CAR", car.source)
            assertEquals(DeviceSoundPresets.forType(DeviceSoundType.CAR).filters, car.filters)
            assertTrue(!DeviceSoundSetup.waits(car))
            val offline =
                DeviceSoundSetup
                    .setUp(
                        waiting("bt:5", "XYZ-1234"),
                        OutputFacts("XYZ-1234", DeviceSoundType.UNKNOWN, BluetoothFamily.HEADPHONES, measurable = true),
                    ) {
                        error("no network")
                    }.profile
            assertEquals(DeviceSoundType.IN_EAR, offline.type)
            assertTrue(DeviceSoundSetup.waits(offline))
        }

    @Test
    fun androidAutoAndUnknownOutputsNeverGetThePhoneSpeakerPreset() =
        runBlocking {
            val androidAuto =
                DeviceSoundSetup
                    .setUp(waiting(DeviceSoundIds.ANDROID_AUTO, ""), OutputFacts("", DeviceSoundType.CAR, androidAuto = true)) {
                        fail("AutoEq asked for Android Auto")
                    }.profile
            assertEquals(DeviceSoundType.CAR, androidAuto.type)
            val unknown =
                DeviceSoundSetup
                    .setUp(waiting(DeviceSoundIds.other(13), ""), OutputFacts("", DeviceSoundType.UNKNOWN)) {
                        fail("AutoEq asked for an unnamed output")
                    }.profile
            assertEquals(DeviceSoundType.UNKNOWN, unknown.type)
            assertEquals(SoundSettings(), DeviceSoundPresets.forType(DeviceSoundType.UNKNOWN))
            assertTrue(unknown.filters.isEmpty())
        }

    @Test
    fun aProfileSetUpOrChangedByHandIsLeftAlone() =
        runBlocking {
            val byHand = waiting("bt:6", "SOUNDPEATS Air5").copy(source = DeviceSoundSetup.SOURCE_USER, bass = 77)
            val result =
                DeviceSoundSetup.setUp(
                    byHand,
                    OutputFacts("SOUNDPEATS Air5", DeviceSoundType.UNKNOWN, measurable = true),
                ) { fail("asked") }
            assertEquals(byHand, result.profile)
            val changed = DeviceSoundSetup.changeType(waiting("bt:8", "Box"), DeviceSoundType.SPEAKER)
            assertEquals(DeviceSoundType.SPEAKER, changed.type)
            assertEquals(DeviceSoundPresets.forType(DeviceSoundType.SPEAKER).filters, changed.filters)
            assertTrue(!DeviceSoundSetup.waits(changed) && !DeviceSoundSetup.isAutomatic(changed))
        }
}
