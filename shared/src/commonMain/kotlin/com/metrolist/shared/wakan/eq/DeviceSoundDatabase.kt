/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.room3.ColumnTypeConverters
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Wakan's own database, apart from Metrolist's: a Metrolist update that changes its own schema
 * version cannot clash with this one.
 */
@Database(entities = [DeviceSoundProfile::class], version = DEVICE_SOUND_DATABASE_VERSION, exportSchema = true)
@ColumnTypeConverters(DeviceSoundConverters::class)
@ConstructedBy(DeviceSoundDatabaseConstructor::class)
abstract class DeviceSoundDatabase : RoomDatabase() {
    abstract fun profiles(): DeviceSoundDao

    companion object {
        const val FILE_NAME = "wakan_eq.db"
    }
}

const val DEVICE_SOUND_DATABASE_VERSION = 3

/** 1 → 2: the "Correction" control (how much of the measured curve applies). */
val DEVICE_SOUND_MIGRATION_1_2 =
    object : Migration(1, 2) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE device_sound_profile ADD COLUMN correction INTEGER NOT NULL DEFAULT 100")
        }
    }

// Version 3: a switch for each audio module.
val DEVICE_SOUND_MIGRATION_2_3 =
    object : Migration(2, 3) {
        override suspend fun migrate(connection: SQLiteConnection) {
            for (column in listOf("bassOn", "spaceOn", "compressorOn")) {
                connection.execSQL("ALTER TABLE device_sound_profile ADD COLUMN $column INTEGER NOT NULL DEFAULT 1")
            }
        }
    }

val DEVICE_SOUND_MIGRATIONS = arrayOf(DEVICE_SOUND_MIGRATION_1_2, DEVICE_SOUND_MIGRATION_2_3)

@Suppress("KotlinNoActualForExpect")
expect object DeviceSoundDatabaseConstructor : RoomDatabaseConstructor<DeviceSoundDatabase> {
    override fun initialize(): DeviceSoundDatabase
}
