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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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
    fun earbudsAreKnownByTheirAddressWhateverTheBluetoothLink() {
        // The SOUNDPEATS Air5 are dual mode: classic A2DP, LE Audio, a call link, or a broadcast.
        val air5 = "bt:98:80:BB:41:9B:7D"
        val links =
            listOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            )
        for (type in links) {
            assertEquals(
                "android type $type",
                SoundOutput(air5, "SOUNDPEATS Air5"),
                DeviceSoundOutputKinds.of(type, "98:80:bb:41:9b:7d", "SOUNDPEATS Air5"),
            )
        }
        assertEquals(DeviceSoundType.SPEAKER, DeviceSoundOutputKinds.of(AudioDeviceInfo.TYPE_BLE_SPEAKER, "11:22:33:44:55:66", "Speaker").type)
    }

    @Test
    fun onlyMediaLinksArePreferredAsTheOutput() {
        val media =
            listOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID,
            )
        for (type in media) assertTrue("android type $type", DeviceSoundOutputKinds.isBluetoothMedia(type))
        // The call link carries no music: a car kit that only does calls is not where the media plays.
        assertFalse(DeviceSoundOutputKinds.isBluetoothMedia(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertTrue(DeviceSoundOutputKinds.isBluetooth(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertTrue(DeviceSoundOutputKinds.isWiredOrUsb(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertTrue(DeviceSoundOutputKinds.isWiredOrUsb(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertFalse(DeviceSoundOutputKinds.isWiredOrUsb(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
    }

    @Test
    fun anOutputWithoutARuleIsUnknownNeverThePhoneSpeaker() {
        val types =
            listOf(
                AudioDeviceInfo.TYPE_BUS,
                AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
                AudioDeviceInfo.TYPE_HDMI,
            )
        for (type in types) {
            val output = DeviceSoundOutputKinds.of(type, "", "Car")
            assertEquals(DeviceSoundType.UNKNOWN, output.type)
            assertNotEquals(DeviceSoundIds.PHONE_SPEAKER, output.deviceId)
        }
    }
}
