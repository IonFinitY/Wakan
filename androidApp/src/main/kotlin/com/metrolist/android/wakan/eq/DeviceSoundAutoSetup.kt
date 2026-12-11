/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.metrolist.android.R
import com.metrolist.android.wakan.wakanIptvLog
import com.metrolist.shared.equalizer.AutoEqModel
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_eq_change_type
import com.metrolist.shared.generated.resources.wakan_eq_channel
import com.metrolist.shared.generated.resources.wakan_eq_channel_desc
import com.metrolist.shared.generated.resources.wakan_eq_from_autoeq
import com.metrolist.shared.generated.resources.wakan_eq_from_autoeq_anc_off
import com.metrolist.shared.generated.resources.wakan_eq_from_own_preset
import com.metrolist.shared.generated.resources.wakan_eq_from_preset
import com.metrolist.shared.generated.resources.wakan_eq_profile_created
import com.metrolist.shared.generated.resources.wakan_eq_variant_anc_on
import com.metrolist.shared.generated.resources.wakan_eq_variant_applied
import com.metrolist.shared.generated.resources.wakan_eq_variant_failed
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.eq.AutoEqAnswer
import com.metrolist.shared.wakan.eq.BluetoothFamily
import com.metrolist.shared.wakan.eq.DeviceSoundAutoEq
import com.metrolist.shared.wakan.eq.DeviceSoundIds
import com.metrolist.shared.wakan.eq.DeviceSoundPresets
import com.metrolist.shared.wakan.eq.DeviceSoundProfile
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles
import com.metrolist.shared.wakan.eq.DeviceSoundSetup
import com.metrolist.shared.wakan.eq.DeviceSoundType
import com.metrolist.shared.wakan.eq.OutputFacts
import com.metrolist.shared.wakan.eq.SetupResult
import com.metrolist.shared.wakan.eq.label
import com.metrolist.shared.wakan.eq.shownName
import com.metrolist.shared.wakan.eq.withSound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Gives each output its profile by itself, without a dialog (step 2 of the brief): a preset of the
 * user's own device, then AutoEq, then the type the output tells. The output in use gets a
 * notification saying what was chosen, with a button to change the type.
 */
object DeviceSoundAutoSetup {
    private const val CHANNEL_ID = "wakan_eq"
    private const val INDEX_FILE = "autoeq-index.md"
    private val INDEX_MAX_AGE_MS = TimeUnit.DAYS.toMillis(30)

    private lateinit var app: Context
    private lateinit var scope: CoroutineScope
    private val setups = Mutex()
    private val indexLock = Mutex()
    private var models: List<AutoEqModel>? = null

    fun start(
        context: Context,
        appScope: CoroutineScope,
    ) {
        app = context.applicationContext
        scope = appScope
        scope.launch {
            NotificationManagerCompat.from(app).createNotificationChannel(
                NotificationChannelCompat
                    .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(getString(Res.string.wakan_eq_channel))
                    .setDescription(getString(Res.string.wakan_eq_channel_desc))
                    .build(),
            )
            val dao = DeviceSoundProfiles.dao() ?: return@launch
            // Better rules since the profiles were set up: the automatic ones are set up again.
            if (Settings.shared.wakanEqSetupRules < DeviceSoundSetup.RULES_VERSION) {
                dao.redoAutomatic()
                Settings.shared.wakanEqSetupRules = DeviceSoundSetup.RULES_VERSION
            }
            // Every other known device, quietly. One known by its name only waits to be seen again:
            // only then is it known what it is.
            launch {
                dao
                    .all()
                    .filter { DeviceSoundSetup.waits(it) && !DeviceSoundIds.isByName(it.deviceId) }
                    .forEach { setUp(it.deviceId, announce = false) }
            }
            // The output in use, announced.
            DeviceSoundProfiles.current
                .filterNotNull()
                .distinctUntilChanged()
                .collect { if (DeviceSoundSetup.waits(it)) setUp(it.deviceId, announce = true) }
        }
    }

    private suspend fun setUp(
        deviceId: String,
        announce: Boolean,
    ) = setups.withLock {
        val dao = DeviceSoundProfiles.dao() ?: return@withLock
        val profile = dao.get(deviceId)?.takeIf(DeviceSoundSetup::waits) ?: return@withLock
        val result = DeviceSoundSetup.setUp(profile, facts(profile), ::askAutoEq)
        dao.put(result.profile)
        wakanIptvLog(app, "eq setup ${profile.deviceId} '${profile.displayName}' -> ${result.profile.type} ${result.profile.source}")
        if (announce && DeviceSoundProfiles.output.value?.deviceId == deviceId) notify(result)
    }

    /** What is known of a device: from the output in use when it is the one, else from its id. */
    private fun facts(profile: DeviceSoundProfile): OutputFacts {
        val id = profile.deviceId
        val current = DeviceSoundProfiles.output.value?.takeIf { it.deviceId == id }
        val output =
            current?.type ?: when (id) {
                DeviceSoundIds.PHONE_SPEAKER -> DeviceSoundType.PHONE_SPEAKER
                DeviceSoundIds.WIRED -> DeviceSoundType.IN_EAR
                DeviceSoundIds.ANDROID_AUTO -> DeviceSoundType.CAR
                else -> DeviceSoundType.UNKNOWN
            }
        return OutputFacts(
            name = current?.displayName?.ifEmpty { null } ?: profile.displayName,
            output = output,
            bluetooth = bluetoothFamily(id, profile.displayName),
            androidAuto = id == DeviceSoundIds.ANDROID_AUTO,
            measurable = DeviceSoundIds.isMeasurable(id),
        )
    }

    /** What a paired device says it is; null without the permission or when it is not paired. */
    @SuppressLint("MissingPermission")
    private fun bluetoothFamily(
        deviceId: String,
        name: String,
    ): BluetoothFamily? {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null
        val address = DeviceSoundIds.bluetoothAddress(deviceId)
        val bluetoothClass =
            try {
                app
                    .getSystemService(BluetoothManager::class.java)
                    ?.adapter
                    ?.bondedDevices
                    ?.firstOrNull { if (address != null) it.address.equals(address, ignoreCase = true) else it.name?.trim() == name }
                    ?.bluetoothClass
            } catch (e: SecurityException) {
                null
            } ?: return null
        if (bluetoothClass.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER) return BluetoothFamily.COMPUTER
        return when (bluetoothClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> {
                BluetoothFamily.CAR
            }

            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            -> {
                BluetoothFamily.SPEAKER
            }

            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            -> {
                BluetoothFamily.HEADPHONES
            }

            // "Hands-free" is a headset as well as a car kit: the name decides.
            else -> {
                BluetoothFamily.OTHER
            }
        }
    }

    private suspend fun askAutoEq(name: String): AutoEqAnswer {
        val choice = DeviceSoundAutoEq.choose(models(), name) ?: return AutoEqAnswer.NotFound
        val sound = DeviceSoundAutoEq.downloadCurve(choice.entry) ?: return AutoEqAnswer.NotFound
        return AutoEqAnswer.Found(choice, sound)
    }

    /** AutoEq's index, kept on the phone and fetched again once a month; the old copy when offline. */
    private suspend fun models(): List<AutoEqModel> =
        indexLock.withLock {
            models?.let { return@withLock it }
            val file = File(app.filesDir, "wakan-eq/$INDEX_FILE")
            val fresh = file.isFile && System.currentTimeMillis() - file.lastModified() < INDEX_MAX_AGE_MS
            val text =
                if (fresh) {
                    withContext(Dispatchers.IO) { file.readText() }
                } else {
                    try {
                        DeviceSoundAutoEq.downloadIndex().also { downloaded ->
                            withContext(Dispatchers.IO) {
                                file.parentFile?.mkdirs()
                                file.writeText(downloaded)
                            }
                        }
                    } catch (e: Exception) {
                        if (!file.isFile) throw e
                        withContext(Dispatchers.IO) { file.readText() }
                    }
                }
            DeviceSoundAutoEq.models(text).also { models = it }
        }

    private suspend fun notify(result: SetupResult) {
        val profile = result.profile
        val name = profile.shownName()
        val title = getString(Res.string.wakan_eq_profile_created, name, getString(profile.type.label))
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) {
            // Notifications turned off for Wakan: the news at least, without the buttons.
            withContext(Dispatchers.Main) { Toast.makeText(app, title, Toast.LENGTH_LONG).show() }
            return
        }
        val detail =
            when {
                profile.source.startsWith(DeviceSoundSetup.SOURCE_AUTOEQ) && result.alternative != null -> {
                    getString(Res.string.wakan_eq_from_autoeq_anc_off)
                }

                profile.source.startsWith(DeviceSoundSetup.SOURCE_AUTOEQ) -> {
                    getString(Res.string.wakan_eq_from_autoeq)
                }

                DeviceSoundPresets.isOwnPreset(profile.source) -> {
                    getString(Res.string.wakan_eq_from_own_preset)
                }

                else -> {
                    getString(Res.string.wakan_eq_from_preset)
                }
            }
        val builder =
            NotificationCompat
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(detail)
                .setAutoCancel(true)
                .addAction(0, getString(Res.string.wakan_eq_change_type), DeviceSoundTypeActivity.intent(app, profile.deviceId, null))
        result.alternative?.let { alternative ->
            builder.addAction(
                0,
                getString(Res.string.wakan_eq_variant_anc_on),
                DeviceSoundTypeActivity.intent(app, profile.deviceId, alternative.path),
            )
        }
        try {
            NotificationManagerCompat.from(app).notify(notificationId(profile.deviceId), builder.build())
        } catch (e: SecurityException) {
            wakanIptvLog(app, "eq notification refused")
        }
    }

    fun notificationId(deviceId: String): Int = ("wakan-eq:$deviceId").hashCode()

    /** The user says what the device is. */
    fun changeType(
        deviceId: String,
        type: DeviceSoundType,
    ) {
        scope.launch {
            DeviceSoundProfiles.update(deviceId) { DeviceSoundSetup.changeType(it, type) }
            wakanIptvLog(app, "eq type $deviceId -> $type")
        }
    }

    /** The other AutoEq measurement of the same model (noise cancelling on). */
    fun applyVariant(
        deviceId: String,
        path: String,
    ) {
        scope.launch {
            val entry = runCatching { models().flatMap { it.entries }.firstOrNull { it.path == path } }.getOrNull()
            val sound = entry?.let { runCatching { DeviceSoundAutoEq.downloadCurve(it) }.getOrNull() }
            val applied =
                sound != null &&
                    DeviceSoundProfiles.update(deviceId) {
                        it
                            .copy(type = DeviceSoundAutoEq.typeOf(entry).takeIf { type -> type != DeviceSoundType.UNKNOWN } ?: it.type)
                            .withSound(sound, DeviceSoundSetup.SOURCE_AUTOEQ + path)
                    }
            val name = DeviceSoundProfiles.dao()?.get(deviceId)?.shownName() ?: deviceId
            val message =
                if (applied) {
                    getString(
                        Res.string.wakan_eq_variant_applied,
                        name,
                    )
                } else {
                    getString(Res.string.wakan_eq_variant_failed)
                }
            withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
            wakanIptvLog(app, "eq variant $deviceId $path applied=$applied")
        }
    }
}
