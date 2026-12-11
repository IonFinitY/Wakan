/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.compose.runtime.snapshotFlow
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** An output as the platform sees it: [type] is only what the output itself tells. */
data class SoundOutput(
    val deviceId: String,
    val displayName: String,
    val type: DeviceSoundType = DeviceSoundType.UNKNOWN,
)

/**
 * The profile of each output, and the one that plays: the profile of the output in use, when the
 * general switch and the output's own switch are both on. Otherwise nothing touches the sound.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object DeviceSoundProfiles {
    private val database = MutableStateFlow<DeviceSoundDatabase?>(null)
    private val _output = MutableStateFlow<SoundOutput?>(null)
    private val _active = MutableStateFlow<DeviceSoundProfile?>(null)

    @Volatile private var currentType: DeviceSoundType? = null

    /** The output in use; null until the platform has looked. */
    val output: StateFlow<SoundOutput?> = _output.asStateFlow()

    private val _comparing = MutableStateFlow(false)

    /**
     * True while the equalizer screen compares: the profile playing is heard without its
     * processing, at the same level at 1 kHz. Read on the audio thread.
     */
    val comparing: StateFlow<Boolean> = _comparing.asStateFlow()

    fun setComparing(on: Boolean) {
        _comparing.value = on
    }

    /** The profile that plays, null when the sound is left untouched. Read on the audio thread. */
    val active: StateFlow<DeviceSoundProfile?> = _active.asStateFlow()

    val profiles: Flow<List<DeviceSoundProfile>> = database.filterNotNull().flatMapLatest { it.profiles().observeAll() }

    /** The profile of the output in use, switched on or not. */
    val current: Flow<DeviceSoundProfile?> =
        combine(database, _output) { db, output -> db to output }.flatMapLatest { (db, output) ->
            if (db == null || output == null) flowOf(null) else db.profiles().observe(output.deviceId)
        }

    fun attach(
        db: DeviceSoundDatabase,
        scope: CoroutineScope,
    ) {
        if (database.value != null) return
        database.value = db
        scope.launch {
            combine(snapshotFlow { Settings.shared.wakanEqOn }, current, ::activeProfile).collect { _active.value = it }
        }
        scope.launch {
            _output.filterNotNull().collect { meet(db.profiles(), it) }
        }
        scope.launch {
            current.collect { currentType = it?.type }
        }
    }

    /** The profiles' storage, once the platform has opened it. */
    fun dao(): DeviceSoundDao? = database.value?.profiles()

    /** Changes one profile; false when it does not exist. */
    suspend fun update(
        deviceId: String,
        change: (DeviceSoundProfile) -> DeviceSoundProfile,
    ): Boolean {
        val dao = dao() ?: return false
        val profile = dao.get(deviceId) ?: return false
        dao.put(change(profile))
        return true
    }

    /** Whether the sound goes to a car now: its profile says so, or Android Auto plays. */
    val inCar: Boolean
        get() = _output.value?.deviceId == DeviceSoundIds.ANDROID_AUTO || currentType == DeviceSoundType.CAR

    /** Called by the platform each time the output in use changes. */
    fun outputChanged(output: SoundOutput) {
        _output.value = output
    }

    fun activeProfile(
        generalSwitch: Boolean,
        profile: DeviceSoundProfile?,
    ): DeviceSoundProfile? = profile?.takeIf { generalSwitch && it.enabled }

    /**
     * Makes sure the output has its profile. A device the former sound screen knew by its name gets
     * its address now; a new one starts neutral, waiting for its automatic setup.
     */
    suspend fun meet(
        dao: DeviceSoundDao,
        output: SoundOutput,
    ): DeviceSoundProfile {
        dao.get(output.deviceId)?.let { known ->
            if (output.displayName.isEmpty() || known.displayName == output.displayName) return known
            return known.copy(displayName = output.displayName).also { dao.put(it) }
        }
        if (output.displayName.isNotEmpty()) {
            dao.get(DeviceSoundIds.byName(output.displayName))?.let { named ->
                dao.move(named, output.deviceId, output.displayName)
                return named.copy(deviceId = output.deviceId)
            }
        }
        return DeviceSoundProfile(output.deviceId, output.displayName, output.type).also { dao.putIfAbsent(it) }
    }
}
