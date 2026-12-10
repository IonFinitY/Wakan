/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings.System
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.metrolist.shared.equalizer.AutoEqCatalog
import com.metrolist.shared.equalizer.AutoEqModel
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_eq_headphones
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.WakanAudio
import com.metrolist.shared.wakan.WakanDeviceKind
import com.metrolist.shared.wakan.WakanDeviceProfiles
import com.metrolist.shared.wakan.WakanHeadphones
import com.metrolist.shared.wakan.WakanSound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/**
 * Wakan's sound follows the device it comes out of ([WakanAudio.output]) and the phone's volume
 * ([WakanAudio.volume]). Each device gets its correction once, the first time it is met (or found
 * among the phone's paired Bluetooth devices): Wakan's own for the phone, cars and the speakers it
 * knows, otherwise the AutoEQ measurement of its model, found by its name, and when AutoEQ never
 * measured it, the type of device it is (earbuds, speaker, computer, car…). The user can change it in
 * the sound screen; nothing else changes when a device comes or goes, so whatever was in use before
 * it is back as soon as it leaves.
 */
object WakanHeadphoneEq {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val bluetoothOutputs =
        setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )
    private val wiredOutputs =
        setOf(
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
        )

    // The output seen last: "" is the phone itself; null until the first look.
    private val seen = MutableStateFlow<String?>(null)

    /** The output's name, "" for the phone itself; null until known. */
    val headphones: StateFlow<String?> = seen.asStateFlow()

    private val lookups = Mutex()
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        migrate()
        scope.launch {
            seen.filterNotNull().collect { name ->
                WakanAudio.output = name
                WakanHeadphones.name.value = name
                WakanHeadphones.noProfile.value = false
                wakanIptvLog(app, "output '$name' correction=${WakanAudio.correctionFor(name)}")
                if (name.isNotEmpty() && name !in WakanAudio.devices()) meet(app, name, announce = true)
            }
        }
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = check(audio)

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = check(audio)
            },
            Handler(Looper.getMainLooper()),
        )
        followVolume(app, audio)
        WakanHeadphones.rememberPairedRequest = {
            val launcher =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    if (granted) findPaired(app)
                }
            ({ launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) })
        }
        findPaired(app)
    }

    /** Gives each paired device its correction, once the app may see them. */
    fun findPaired(context: Context) {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        WakanHeadphones.pairedHidden.value = !allowed
        if (allowed) scope.launch { meetPaired(context) }
    }

    private fun check(audio: AudioManager) {
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val device = outputs.firstOrNull { it.type in bluetoothOutputs } ?: outputs.firstOrNull { it.type in wiredOutputs }
        seen.value = device?.productName?.toString()?.trim().orEmpty()
    }

    private fun followVolume(
        context: Context,
        audio: AudioManager,
    ) {
        fun read() {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            WakanAudio.volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / max
        }
        read()
        context.contentResolver.registerContentObserver(
            System.CONTENT_URI,
            true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = read()
            },
        )
    }

    /** The paired Bluetooth speakers, headphones and cars, so each has its correction before it connects. */
    @SuppressLint("MissingPermission")
    private suspend fun meetPaired(context: Context) {
        val names =
            try {
                context
                    .getSystemService(BluetoothManager::class.java)
                    ?.adapter
                    ?.bondedDevices
                    .orEmpty()
                    .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO }
                    .mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }
            } catch (e: SecurityException) {
                return
            }
        for (name in names) if (name !in WakanAudio.devices()) meet(context, name, announce = false)
    }

    /** Gives a device met for the first time its correction. */
    private suspend fun meet(
        context: Context,
        name: String,
        announce: Boolean,
    ) = lookups.withLock {
        if (name in WakanAudio.devices()) return@withLock
        WakanDeviceProfiles.guess(name)?.let {
            WakanAudio.setCorrection(name, it)
            WakanHeadphones.changes.value++
            return@withLock
        }
        try {
            val model = withContext(Dispatchers.Default) { WakanHeadphones.model(AutoEqCatalog.models(), name) }
            if (model == null) {
                // No measurement of this model: the type of device it is, so nobody has to know what to pick.
                WakanAudio.setCorrection(name, bluetoothType(context, name))
                WakanHeadphones.changes.value++
                if (name == seen.value) WakanHeadphones.noProfile.value = true
                return@withLock
            }
            val id = store(model)
            WakanAudio.setCorrection(name, id)
            WakanHeadphones.changes.value++
            if (announce) {
                val profileName = EqualizerProfiles.profiles.firstOrNull { it.id == id }?.name ?: model.name
                Toast.makeText(context, getString(Res.string.wakan_eq_headphones, profileName), Toast.LENGTH_LONG).show()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Tried again next time it connects (or the app starts): AutoEQ could not be reached.
            wakanIptvLog(context, "output '$name' AutoEQ lookup failed: ${e::class.simpleName}")
        }
    }

    /** The type of a device AutoEQ does not know: what it says it is over Bluetooth, and its name. */
    private fun bluetoothType(
        context: Context,
        name: String,
    ): String {
        val bluetoothClass = bluetoothClass(context, name)
        // A computer the phone plays through: its speakers.
        if (bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER) return WakanDeviceProfiles.SPEAKER_PC
        val kind =
            when (bluetoothClass?.deviceClass) {
                BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> WakanDeviceKind.CAR
                BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
                BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
                BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
                -> WakanDeviceKind.SPEAKER
                BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
                BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
                -> WakanDeviceKind.HEADPHONES
                else -> null
            }
        return WakanDeviceProfiles.typeFor(name, kind)
    }

    /** What a paired Bluetooth device says it is; null when it cannot be read. */
    @SuppressLint("MissingPermission")
    private fun bluetoothClass(
        context: Context,
        name: String,
    ): BluetoothClass? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null
        val device =
            try {
                context
                    .getSystemService(BluetoothManager::class.java)
                    ?.adapter
                    ?.bondedDevices
                    ?.firstOrNull { it.name?.trim() == name }
            } catch (e: SecurityException) {
                null
            }
        return device?.bluetoothClass
    }

    /** The AutoEQ correction of a model, kept with the equalizer's profiles; its id. */
    private suspend fun store(model: AutoEqModel): String {
        val entry = WakanHeadphones.entry(model)
        val id = "autoeq:${entry.path}"
        if (EqualizerProfiles.profiles.none { it.id == id }) EqualizerProfiles.add(AutoEqCatalog.load(entry))
        return id
    }

    /**
     * The headphones Wakan met before its one sound kept their AutoEQ correction (with the old "Wakan
     * sound" on top, now the music ambiance): they keep the correction alone. Cars and the phone get
     * theirs from their name.
     */
    private fun migrate() {
        val old = Settings.shared.wakanHeadphoneEq
        if (old.isEmpty()) return
        val devices = WakanAudio.devices()
        for (line in old.lines()) {
            val parts = line.split('\t')
            if (parts.size != 3) continue
            val name = parts[0]
            if (name.isEmpty() || name in devices) continue
            val id = parts[1]
            if (!id.startsWith("autoeq:")) {
                // A car or a speaker met before: listed, with the correction its name calls for.
                WakanDeviceProfiles.guess(name)?.let { WakanAudio.setCorrection(name, it) }
                continue
            }
            val plain = id.removeSuffix("#wakan")
            val profiles = EqualizerProfiles.profiles
            if (profiles.none { it.id == plain }) {
                val tuned = profiles.firstOrNull { it.id == id } ?: continue
                EqualizerProfiles.add(WakanSound.untune(tuned))
            }
            WakanAudio.setCorrection(name, plain)
        }
        Settings.shared.wakanHeadphoneEq = ""
    }
}
