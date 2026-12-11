/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

/**
 * How an output is told apart from the others. A Bluetooth device by its address, which stays the
 * same when it is renamed; the phone's own speaker, the headphone jack and Android Auto by a fixed
 * id; a USB device by its name, the only thing Android gives for it.
 */
object DeviceSoundIds {
    const val PHONE_SPEAKER = "speaker"
    const val WIRED = "wired"
    const val ANDROID_AUTO = "android-auto"

    private const val BLUETOOTH = "bt:"
    private const val USB = "usb:"
    private const val NAME = "name:"
    private const val OTHER = "other:"

    fun bluetooth(address: String): String = BLUETOOTH + address.trim().uppercase()

    fun usb(name: String): String = USB + name.trim()

    /** An output Wakan has no rule for, by its kind: it gets the neutral profile. */
    fun other(kind: Int): String = OTHER + kind

    /**
     * A device the former sound screen knew by its name only. It becomes [bluetooth] the first time
     * it is seen with its address.
     */
    fun byName(name: String): String = NAME + name.trim()

    fun isByName(id: String): Boolean = id.startsWith(NAME)

    /** The Bluetooth address in an id; null for any other output. */
    fun bluetoothAddress(id: String): String? = id.takeIf { it.startsWith(BLUETOOTH) }?.removePrefix(BLUETOOTH)

    /** Whether the id names a product AutoEq may have measured: a Bluetooth or USB device. */
    fun isMeasurable(id: String): Boolean = id.startsWith(BLUETOOTH) || id.startsWith(USB) || id.startsWith(NAME)
}
