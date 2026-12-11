/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.room3.Room
import androidx.sqlite.execSQL
import com.metrolist.shared.db.JdbcSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DeviceSoundProfilesTest {
    private fun withDatabase(block: suspend (DeviceSoundDatabase) -> Unit) =
        runBlocking {
            val path = Files.createTempFile("wakan-eq", ".db")
            Files.delete(path)
            val db = Room.databaseBuilder<DeviceSoundDatabase>(name = path.toString()).setDriver(JdbcSQLiteDriver()).build()
            try {
                block(db)
            } finally {
                db.close()
                Files.deleteIfExists(path)
            }
        }

    private val air5 =
        DeviceSoundProfile(
            deviceId = DeviceSoundIds.bluetooth("aa:bb:cc:dd:ee:ff"),
            displayName = "SoundPEATS Air5",
            type = DeviceSoundType.SEMI_IN_EAR,
            filters =
                listOf(
                    SoundFilter(SoundFilterType.LOW_SHELF, 105.0, 6.7, 0.70),
                    SoundFilter(SoundFilterType.PEAK, 147.0, -6.5, 0.84),
                    SoundFilter(SoundFilterType.HIGH_PASS, 30.0),
                ),
            preampDb = -6.5,
            bass = 30,
            clarity = 10,
            space = 50,
            compressor = 20,
            makeupGainDb = 5.0,
            source = "autoeq:Regan Cipher/in-ear/SoundPEATS Air5",
        )

    @Test
    fun aVersion1DatabaseKeepsItsProfilesAndGetsFullCorrection() =
        runBlocking {
            val path = Files.createTempFile("wakan-eq-v1", ".db")
            Files.delete(path)
            JdbcSQLiteDriver().open(path.toString()).use { connection ->
                connection.execSQL(
                    "CREATE TABLE device_sound_profile (`deviceId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                        "`enabled` INTEGER NOT NULL, `filters` TEXT NOT NULL, `preampDb` REAL NOT NULL, `bass` INTEGER NOT NULL, " +
                        "`clarity` INTEGER NOT NULL, `space` INTEGER NOT NULL, `compressor` INTEGER NOT NULL, " +
                        "`makeupGainDb` REAL NOT NULL, " +
                        "`source` TEXT NOT NULL, PRIMARY KEY(`deviceId`))",
                )
                connection.execSQL(
                    "INSERT INTO device_sound_profile VALUES ('bt:AA', 'My VW 2158', 'CAR', 0, '[]', -2.0, 0, 0, 0, 0, 0.0, '')",
                )
                connection.execSQL("PRAGMA user_version = 1")
            }
            val db =
                Room
                    .databaseBuilder<DeviceSoundDatabase>(name = path.toString())
                    .setDriver(JdbcSQLiteDriver())
                    .addMigrations(*DEVICE_SOUND_MIGRATIONS)
                    .build()
            try {
                assertEquals(
                    DeviceSoundProfile("bt:AA", "My VW 2158", DeviceSoundType.CAR, enabled = false, preampDb = -2.0, correction = 100),
                    db.profiles().get("bt:AA"),
                )
            } finally {
                db.close()
                Files.deleteIfExists(path)
            }
        }

    @Test
    fun aProfileComesBackExactlyAsStored() =
        withDatabase { db ->
            db.profiles().put(air5)
            assertEquals(air5, db.profiles().get(air5.deviceId))
            assertEquals(listOf(air5), db.profiles().observeAll().first())
        }

    @Test
    fun aDeviceKnownByNameTakesItsAddressAndKeepsItsType() =
        withDatabase { db ->
            val dao = db.profiles()
            dao.put(DeviceSoundProfile(DeviceSoundIds.byName("UE BOOM"), "UE BOOM", DeviceSoundType.SPEAKER))
            val met = DeviceSoundProfiles.meet(dao, SoundOutput(DeviceSoundIds.bluetooth("11:22:33:44:55:66"), "UE BOOM"))
            assertEquals(DeviceSoundType.SPEAKER, met.type)
            assertNull(dao.get(DeviceSoundIds.byName("UE BOOM")))
            assertEquals(DeviceSoundType.SPEAKER, dao.get(DeviceSoundIds.bluetooth("11:22:33:44:55:66"))?.type)
            assertEquals(1, dao.all().size)
        }

    @Test
    fun meetingAKnownDeviceAgainKeepsItsSound() =
        withDatabase { db ->
            val dao = db.profiles()
            dao.put(air5.copy(enabled = false))
            DeviceSoundProfiles.meet(dao, SoundOutput(air5.deviceId, "Air5 renamed", DeviceSoundType.UNKNOWN))
            val stored = dao.get(air5.deviceId)!!
            assertEquals(air5.copy(enabled = false, displayName = "Air5 renamed"), stored)
        }

    @Test
    fun betterRulesRedoOnlyTheProfilesSetUpByThemselves() =
        withDatabase { db ->
            val dao = db.profiles()
            dao.put(air5)
            dao.put(air5.copy(deviceId = "bt:2", source = "preset:CAR"))
            dao.put(air5.copy(deviceId = "bt:3", source = DeviceSoundSetup.SOURCE_USER))
            dao.redoAutomatic()
            assertEquals(listOf("", "", DeviceSoundSetup.SOURCE_USER), listOf(air5.deviceId, "bt:2", "bt:3").map { dao.get(it)!!.source })
        }

    @Test
    fun aNewDeviceStartsNeutralAndWaitsForItsSetup() =
        withDatabase { db ->
            val met = DeviceSoundProfiles.meet(db.profiles(), SoundOutput(DeviceSoundIds.other(13), "Mystery", DeviceSoundType.UNKNOWN))
            assertEquals(DeviceSoundProfile(DeviceSoundIds.other(13), "Mystery", DeviceSoundType.UNKNOWN), met)
            assertTrue(met.filters.isEmpty() && met.source.isEmpty() && met.preampDb == 0.0 && met.makeupGainDb == 0.0)
            assertEquals(met, db.profiles().get(met.deviceId))
        }

    @Test
    fun onlyTheGeneralSwitchAndTheDeviceSwitchTogetherLetAProfilePlay() {
        assertSame(air5, DeviceSoundProfiles.activeProfile(true, air5))
        assertNull(DeviceSoundProfiles.activeProfile(false, air5))
        assertNull(DeviceSoundProfiles.activeProfile(true, air5.copy(enabled = false)))
        assertNull(DeviceSoundProfiles.activeProfile(true, null))
    }

    @Test
    fun theFormerDeviceListBringsNamesAndKindsButNoSound() {
        val stored =
            listOf(
                "SoundPEATS Air5\tautoeq:Regan Cipher/in-ear/SoundPEATS Air5 (ANC on)",
                "UE MEGABOOM 3\twakan:megaboom3",
                "VW BT 1234\twakan:car",
                "Mystery\tnone",
                "\twakan:car",
                "garbage line",
            ).joinToString("\n")
        val profiles = DeviceSoundImport.profiles(stored) { if (it == "VW BT 1234") "aa:00:00:00:00:01" else null }
        assertEquals(
            listOf(
                DeviceSoundProfile(DeviceSoundIds.byName("SoundPEATS Air5"), "SoundPEATS Air5", DeviceSoundType.IN_EAR),
                DeviceSoundProfile(DeviceSoundIds.byName("UE MEGABOOM 3"), "UE MEGABOOM 3", DeviceSoundType.SPEAKER),
                DeviceSoundProfile(DeviceSoundIds.bluetooth("AA:00:00:00:00:01"), "VW BT 1234", DeviceSoundType.CAR),
                DeviceSoundProfile(DeviceSoundIds.byName("Mystery"), "Mystery", DeviceSoundType.UNKNOWN),
            ),
            profiles,
        )
    }
}
