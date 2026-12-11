/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceSoundDao {
    @Query("SELECT * FROM device_sound_profile ORDER BY displayName COLLATE NOCASE, deviceId")
    fun observeAll(): Flow<List<DeviceSoundProfile>>

    @Query("SELECT * FROM device_sound_profile ORDER BY displayName COLLATE NOCASE, deviceId")
    suspend fun all(): List<DeviceSoundProfile>

    @Query("SELECT * FROM device_sound_profile WHERE deviceId = :deviceId")
    fun observe(deviceId: String): Flow<DeviceSoundProfile?>

    @Query("SELECT * FROM device_sound_profile WHERE deviceId = :deviceId")
    suspend fun get(deviceId: String): DeviceSoundProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(profile: DeviceSoundProfile)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun putIfAbsent(profile: DeviceSoundProfile)

    @Query("UPDATE device_sound_profile SET enabled = :enabled WHERE deviceId = :deviceId")
    suspend fun setEnabled(
        deviceId: String,
        enabled: Boolean,
    )

    /** Sends the profiles set up by themselves back to their automatic setup. */
    @Query("UPDATE device_sound_profile SET source = '' WHERE source LIKE 'preset:%' OR source LIKE 'autoeq:%'")
    suspend fun redoAutomatic()

    @Query("DELETE FROM device_sound_profile WHERE deviceId = :deviceId")
    suspend fun delete(deviceId: String)

    /** Moves a profile to another id, keeping everything else. */
    @Transaction
    suspend fun move(
        from: DeviceSoundProfile,
        toId: String,
        displayName: String,
    ) {
        delete(from.deviceId)
        put(from.copy(deviceId = toId, displayName = displayName))
    }
}
