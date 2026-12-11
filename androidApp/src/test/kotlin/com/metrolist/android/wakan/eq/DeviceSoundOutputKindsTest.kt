/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import android.media.AudioDeviceInfo
import com.metrolist.shared.wakan.eq.DeviceSoundIds
import com.metrolist.shared.wakan.eq.DeviceSoundType
import com.metrolist.shared.wakan.eq.SoundOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DeviceSoundOutputKindsTest {
    @Test
    fun eachOutputGetsItsOwnId() {
        assertEquals(
            SoundOutput("bt:AA:BB:CC:DD:EE:FF", "VW BT 1234"),
            DeviceSoundOutputKinds.of(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "aa:bb:cc:dd:ee:ff", " VW BT 1234 "),
        )
        assertEquals(
            SoundOutput(DeviceSoundIds.PHONE_SPEAKER, "", DeviceSoundType.PHONE_SPEAKER),
            DeviceSoundOutputKinds.of(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "", "NX733J"),
        )
        assertEquals(
            SoundOutput(DeviceSoundIds.WIRED, "Headset", DeviceSoundType.IN_EAR),
            DeviceSoundOutputKinds.of(AudioDeviceInfo.TYPE_WIRED_HEADSET, "", "Headset"),
        )
        assertEquals(SoundOutput("usb:DAC", "DAC"), DeviceSoundOutputKinds.of(AudioDeviceInfo.TYPE_USB_DEVICE, "card=1", "DAC"))
        assertEquals(DeviceSoundType.SPEAKER, DeviceSoundOutputKinds.of(27, "11:22:33:44:55:66", "Speaker").type)
        // Without its address, a Bluetooth device is found by its name.
        assertEquals(DeviceSoundIds.byName("Air5"), DeviceSoundOutputKinds.of(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, null, "Air5").deviceId)
    }

    @Test
    fun anOutputWithoutARuleIsUnknownNeverThePhoneSpeaker() {
        val types =
            listOf(
                AudioDeviceInfo.TYPE_BUS,
                AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
                AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_HEARING_AID,
            )
        for (type in types) {
            val output = DeviceSoundOutputKinds.of(type, "", "Car")
            assertEquals(DeviceSoundType.UNKNOWN, output.type)
            assertNotEquals(DeviceSoundIds.PHONE_SPEAKER, output.deviceId)
        }
    }
}
