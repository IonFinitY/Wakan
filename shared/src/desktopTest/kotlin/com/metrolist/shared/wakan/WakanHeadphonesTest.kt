package com.metrolist.shared.wakan

import com.metrolist.shared.equalizer.groupAutoEqModels
import com.metrolist.shared.equalizer.parseAutoEqIndex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WakanHeadphonesTest {
    // Lines of AutoEQ's results/INDEX.md, as fetched.
    private val models =
        groupAutoEqModels(
            parseAutoEqIndex(
                """
            - [Apple AirPods Pro](./crinacle/711%20in-ear/Apple%20AirPods%20Pro) by crinacle on 711
            - [Apple AirPods Pro 2 (ANC mode)](./crinacle/711%20in-ear/Apple%20AirPods%20Pro%202%20(ANC%20mode)) by crinacle on 711
            - [Apple AirPods Pro 2 (passive mode)](./crinacle/711%20in-ear/Apple%20AirPods%20Pro%202%20(passive%20mode)) by crinacle on 711
            - [Apple AirPods Pro 2 (transparency mode)](./crinacle/711%20in-ear/Apple%20AirPods%20Pro%202%20(transparency%20mode)) by crinacle on 711
            - [Oppo Enco Air3](./Regan%20Cipher/earbud/Oppo%20Enco%20Air3) by Regan Cipher
            - [realme Buds Air 5 Pro](./Regan%20Cipher/in-ear/realme%20Buds%20Air%205%20Pro) by Regan Cipher
            - [realme Buds Air 5 Pro (ANC on)](./Regan%20Cipher/in-ear/realme%20Buds%20Air%205%20Pro%20(ANC%20on)) by Regan Cipher
            - [SoundPeats Air3](./Regan%20Cipher/in-ear/SoundPeats%20Air3) by Regan Cipher
            - [SoundPeats Air3 Deluxe HS](./Regan%20Cipher/in-ear/SoundPeats%20Air3%20Deluxe%20HS) by Regan Cipher
            - [SoundPeats Air4 (ANC off)](./Regan%20Cipher/in-ear/SoundPeats%20Air4%20(ANC%20off)) by Regan Cipher
            - [SoundPeats Air4 (ANC on)](./Regan%20Cipher/in-ear/SoundPeats%20Air4%20(ANC%20on)) by Regan Cipher
            - [SoundPeats Air4 Pro](./Regan%20Cipher/in-ear/SoundPeats%20Air4%20Pro) by Regan Cipher
            - [SoundPeats Air4 Pro (ANC Off)](./DHRME/in-ear/SoundPeats%20Air4%20Pro%20(ANC%20Off)) by DHRME
            - [SoundPeats Air4 Pro (ANC on)](./DHRME/in-ear/SoundPeats%20Air4%20Pro%20(ANC%20on)) by DHRME
            - [SoundPeats Air4 Pro (ANC on, SoundPEATS Classic)](./Regan%20Cipher/in-ear/SoundPeats%20Air4%20Pro%20(ANC%20on,%20SoundPEATS%20Classic)) by Regan Cipher
            - [SoundPeats Air5 (ANC off, SoundPEATS Classic)](./Regan%20Cipher/in-ear/SoundPeats%20Air5%20(ANC%20off,%20SoundPEATS%20Classic)) by Regan Cipher
            - [SoundPeats Air5 (ANC on, SoundPEATS Classic)](./Regan%20Cipher/in-ear/SoundPeats%20Air5%20(ANC%20on,%20SoundPEATS%20Classic)) by Regan Cipher
            - [SoundPeats Air5 Pro](./Kazi/in-ear/SoundPeats%20Air5%20Pro) by Kazi
            - [SoundPeats Air5 Pro (ANC off, SoundPEATS Classic)](./Regan%20Cipher/in-ear/SoundPeats%20Air5%20Pro%20(ANC%20off,%20SoundPEATS%20Classic)) by Regan Cipher
            - [SoundPeats Air5 Pro (ANC on, SoundPEATS Classic)](./Regan%20Cipher/in-ear/SoundPeats%20Air5%20Pro%20(ANC%20on,%20SoundPEATS%20Classic)) by Regan Cipher
            - [SoundPeats Mini Pro](./DHRME/in-ear/SoundPeats%20Mini%20Pro) by DHRME
            - [SoundPeats Mini Pro HS](./Regan%20Cipher/in-ear/SoundPeats%20Mini%20Pro%20HS) by Regan Cipher
            - [SoundPeats Mini Pro HS (ANC off)](./kr0mka/in-ear/SoundPeats%20Mini%20Pro%20HS%20(ANC%20off)) by kr0mka
            - [SoundPeats Mini Pro HS (ANC on)](./kr0mka/in-ear/SoundPeats%20Mini%20Pro%20HS%20(ANC%20on)) by kr0mka
                """.trimIndent(),
            ),
        )

    private fun model(name: String) = WakanHeadphones.model(models, name)?.name

    @Test
    fun findsTheAir5WhateverItsBluetoothName() {
        listOf("SOUNDPEATS Air5", "Soundpeats Air5 HS", "Air5", "Air5 HS", "SoundPEATS-Air5", "Air5-L", "LE-SOUNDPEATS Air5").forEach {
            assertEquals("SoundPeats Air5", model(it), it)
        }
    }

    @Test
    fun findsTheAir3DeluxeHs() {
        listOf("SOUNDPEATS Air3 Deluxe HS", "Air3 Deluxe HS", "Air3DeluxeHS", "Air3 Deluxe").forEach {
            assertEquals("SoundPeats Air3 Deluxe HS", model(it), it)
        }
    }

    @Test
    fun neverTakesAnotherModel() {
        assertEquals("SoundPeats Air5 Pro", model("SoundPeats Air5 Pro"))
        assertEquals("SoundPeats Air3", model("SOUNDPEATS Air3"))
        assertEquals("SoundPeats Mini Pro", model("SoundPeats Mini Pro"))
        assertEquals("Apple AirPods Pro", model("AirPods Pro"))
        assertEquals("Apple AirPods Pro", model("Nicolas's AirPods Pro"))
        // "Air3" alone is also an Oppo: no guess.
        assertNull(model("Air3"))
        assertNull(model("SoundPeats"))
        assertNull(model("Pro"))
        assertNull(model("JBL Tune 510BT"))
    }

    @Test
    fun prefersNoiseCancellingOn() {
        val air5 = WakanHeadphones.model(models, "SOUNDPEATS Air5")!!
        assertEquals("SoundPeats Air5 (ANC on, SoundPEATS Classic)", WakanHeadphones.entry(air5).name)
    }
}
