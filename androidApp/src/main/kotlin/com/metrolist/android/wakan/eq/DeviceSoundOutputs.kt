/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaRouter
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.os.HandlerCompat
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.metrolist.android.playback.CAR_CONNECTION_PROJECTION
import com.metrolist.android.playback.androidAutoConnectionTypes
import com.metrolist.android.wakan.wakanIptvLog
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.eq.DEVICE_SOUND_MIGRATIONS
import com.metrolist.shared.wakan.eq.DeviceSoundDatabase
import com.metrolist.shared.wakan.eq.DeviceSoundIds
import com.metrolist.shared.wakan.eq.DeviceSoundImport
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles
import com.metrolist.shared.wakan.eq.DeviceSoundType
import com.metrolist.shared.wakan.eq.SoundCurve
import com.metrolist.shared.wakan.eq.SoundOutput
import com.metrolist.shared.wakan.eq.sound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The log shows the curve at the usual output rate; the players compute it at their own.
private const val CURVE_LOG_RATE = 48_000

// Android lists a new output before it sends the media there: it is looked at again a little later.
private val RECHECK_DELAYS_MS = longArrayOf(500, 1_500, 4_000)

/**
 * Opens Wakan's equalizer database, takes over the devices the former sound screen knew, and tells
 * [DeviceSoundProfiles] which output plays. Every output gets an id, so none is ever taken for
 * another: an output without a rule of its own is "unknown", never the phone's speaker.
 */
object DeviceSoundOutputs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    @Volatile private var projecting = false

    private lateinit var app: Context
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val recheckToken = Any()

    // What the last look found, so each change is written once; only touched on the main thread.
    private var lastSeen: String? = null

    private val mediaAttributes by lazy {
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        val database =
            Room
                .databaseBuilder<DeviceSoundDatabase>(
                    context = app,
                    name = app.getDatabasePath(DeviceSoundDatabase.FILE_NAME).absolutePath,
                ).setDriver(AndroidSQLiteDriver())
                .addMigrations(*DEVICE_SOUND_MIGRATIONS)
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
        scope.launch {
            if (!Settings.shared.wakanEqImported) {
                val addresses = pairedAddresses(app)
                val dao = database.profiles()
                DeviceSoundImport.profiles(Settings.shared.wakanSoundDevices) { addresses[it] }.forEach { dao.putIfAbsent(it) }
                Settings.shared.wakanEqImported = true
            }
            val known = database.profiles().all()
            val listed = known.joinToString { "${it.deviceId} '${it.displayName}' ${it.type}" }
            wakanIptvLog(app, "eq ${known.size} profiles: $listed")
            DeviceSoundProfiles.attach(database, scope)
            DeviceSoundAutoSetup.start(app, scope)
            DeviceSoundCapture.start(app, scope)
            scope.launch {
                DeviceSoundProfiles.active.collect { profile ->
                    val curve = profile?.let { SoundCurve.of(it.sound, CURVE_LOG_RATE) }
                    val shown =
                        curve?.let {
                            "${profile.deviceId} correction=${profile.correction}% peak=${SoundCurve.tenths(it.peakDb)} " +
                                "preamp=${SoundCurve.tenths(it.preampDb)} makeup=${SoundCurve.tenths(it.makeupDb)} " +
                                "1kHz=${SoundCurve.tenths(it.referenceLevelDb)} dB"
                        }
                    wakanIptvLog(app, "eq playing ${shown ?: "nothing (sound untouched)"}")
                }
            }
            DeviceSoundProfiles.current.distinctUntilChanged().collect { profile ->
                val shown = profile?.let { "${it.deviceId} ${it.type} on=${it.enabled}" }
                wakanIptvLog(app, "eq output ${DeviceSoundProfiles.output.value} profile=$shown")
            }
        }
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        // Android Auto plays through the car whatever Android says of the output.
        scope.launch {
            androidAutoConnectionTypes(app).collect { type ->
                projecting = type == CAR_CONNECTION_PROJECTION
                withContext(Dispatchers.Main) { check(audio, "android auto") }
            }
        }
        // An output that comes or goes: Android may move the media to it only a moment later.
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = devicesChanged(audio, "added", addedDevices)

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = devicesChanged(audio, "removed", removedDevices)
            },
            main,
        )
        // The media moved between outputs already there: another earbud picked in the output switcher,
        // a Bluetooth device becoming the active one. No output comes or goes then.
        app.getSystemService(MediaRouter::class.java)?.addCallback(
            MediaRouter.ROUTE_TYPE_LIVE_AUDIO,
            object : MediaRouter.SimpleCallback() {
                override fun onRouteSelected(
                    router: MediaRouter,
                    type: Int,
                    info: MediaRouter.RouteInfo,
                ) = settle(audio, "route selected")

                override fun onRouteChanged(
                    router: MediaRouter,
                    info: MediaRouter.RouteInfo,
                ) = settle(audio, "route changed")
            },
        )
        // A player starts or is moved: the moment that matters, and the one a sleeping app wakes for.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audio.registerAudioPlaybackCallback(
                object : AudioManager.AudioPlaybackCallback() {
                    override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = check(audio, "playback changed")
                },
                main,
            )
        }
        check(audio, "start")
    }

    /** Writes which outputs Android announced, even when the media stays where it was. Main thread. */
    private fun devicesChanged(
        audio: AudioManager,
        change: String,
        devices: Array<out AudioDeviceInfo>,
    ) {
        val sinks = devices.filter { it.isSink }
        if (sinks.isEmpty()) return
        val shown = sinks.joinToString { "${it.type} '${it.productName}' ${it.address}" }
        wakanIptvLog(app, "eq devices $change: $shown")
        settle(audio, "devices $change")
    }

    /** Looks now, then again while Android finishes moving the media. Main thread. */
    private fun settle(
        audio: AudioManager,
        reason: String,
    ) {
        check(audio, reason)
        main.removeCallbacksAndMessages(recheckToken)
        for (delay in RECHECK_DELAYS_MS) {
            HandlerCompat.postDelayed(main, { check(audio, "$reason +${delay}ms") }, recheckToken, delay)
        }
    }

    /** Main thread. */
    private fun check(
        audio: AudioManager,
        reason: String,
    ) {
        val device = mediaOutput(audio)
        val output =
            if (projecting) {
                SoundOutput(DeviceSoundIds.ANDROID_AUTO, "", DeviceSoundType.CAR)
            } else if (device == null) {
                SoundOutput(DeviceSoundIds.PHONE_SPEAKER, "", DeviceSoundType.PHONE_SPEAKER)
            } else {
                DeviceSoundOutputKinds.of(device.type, device.address, device.productName?.toString().orEmpty())
            }
        val seen = "${output.deviceId} '${output.displayName}' ${output.type} android type ${device?.type ?: "none"}" +
            if (projecting) " (projected)" else ""
        if (seen != lastSeen) {
            lastSeen = seen
            wakanIptvLog(app, "eq route $seen ($reason)")
        }
        DeviceSoundProfiles.outputChanged(output)
    }

    /** Where media plays now: Android says it from 13 on; before, the way Android picks it. */
    private fun mediaOutput(audio: AudioManager): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val routed = audio.getAudioDevicesForAttributes(mediaAttributes).firstOrNull()
            if (routed != null) {
                return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                    it.type == routed.type &&
                        it.address == routed.address
                }
                    ?: audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == routed.type }
            }
        }
        val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.firstOrNull { DeviceSoundOutputKinds.isBluetoothMedia(it.type) }
            ?: outputs.firstOrNull { DeviceSoundOutputKinds.isWiredOrUsb(it.type) }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    /** The paired Bluetooth devices' addresses by name; empty without the permission. */
    @SuppressLint("MissingPermission")
    private fun pairedAddresses(context: Context): Map<String, String> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return emptyMap()
        }
        return try {
            context
                .getSystemService(BluetoothManager::class.java)
                ?.adapter
                ?.bondedDevices
                .orEmpty()
                .mapNotNull { device ->
                    device.name
                        ?.trim()
                        ?.takeIf(String::isNotEmpty)
                        ?.let { it to device.address }
                }.toMap()
        } catch (e: SecurityException) {
            emptyMap()
        }
    }
}
