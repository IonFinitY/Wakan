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

/** What Android says of an output, turned into the id and plain kind Wakan keeps its profile under. */
object DeviceSoundOutputKinds {
    /** The id, name and plain kind of an output, from what Android says of it. */
    fun of(
        type: Int,
        address: String?,
        name: String,
    ): SoundOutput {
        val shownName = name.trim()
        return when (type) {
            in PHONE -> {
                SoundOutput(DeviceSoundIds.PHONE_SPEAKER, "", DeviceSoundType.PHONE_SPEAKER)
            }

            in BLUETOOTH -> {
                val kind = if (type == TYPE_BLE_SPEAKER) DeviceSoundType.SPEAKER else DeviceSoundType.UNKNOWN
                val id = address?.takeIf { it.isNotBlank() }?.let(DeviceSoundIds::bluetooth) ?: DeviceSoundIds.byName(shownName)
                SoundOutput(id, shownName, kind)
            }

            // Headphones on the jack or USB: earbuds or headphones, the same preset.
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> {
                SoundOutput(DeviceSoundIds.WIRED, shownName, DeviceSoundType.IN_EAR)
            }

            in WIRED -> {
                SoundOutput(DeviceSoundIds.WIRED, shownName)
            }

            AudioDeviceInfo.TYPE_USB_HEADSET -> {
                SoundOutput(DeviceSoundIds.usb(shownName), shownName, DeviceSoundType.IN_EAR)
            }

            in USB -> {
                SoundOutput(DeviceSoundIds.usb(shownName), shownName)
            }

            else -> {
                SoundOutput(DeviceSoundIds.other(type), shownName)
            }
        }
    }

    fun isBluetooth(type: Int): Boolean = type in BLUETOOTH

    /** A Bluetooth output that plays media: not the call link (SCO), which only carries calls. */
    fun isBluetoothMedia(type: Int): Boolean = type in BLUETOOTH_MEDIA

    fun isWiredOrUsb(type: Int): Boolean = type in WIRED || type in USB

    // Android's output kinds, as numbers: the newer ones do not exist on the oldest Android versions.
    private const val TYPE_BLE_HEADSET = 26
    private const val TYPE_BLE_SPEAKER = 27
    private const val TYPE_BLE_BROADCAST = 30
    private const val TYPE_BUILTIN_SPEAKER_SAFE = 24
    private const val TYPE_HEARING_AID = 23
    private val PHONE = setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_SPEAKER_SAFE)

    // Classic (A2DP), LE Audio (headset, speaker, broadcast) and hearing aids: all known by their address.
    private val BLUETOOTH_MEDIA =
        setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST, TYPE_HEARING_AID)

    // The same earbuds or car during a call: the same id, so the same profile.
    private val BLUETOOTH = BLUETOOTH_MEDIA + AudioDeviceInfo.TYPE_BLUETOOTH_SCO
    private val WIRED =
        setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_AUX_LINE,
        )
    private val USB = setOf(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY)
}
