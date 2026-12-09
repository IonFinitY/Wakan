/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.metrolist.shared.backup.BackupArchiveLimits
import timber.log.Timber
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Wakan backups also carry the video side ([WakanVideoHistory]: watched videos, the videos Wrapped,
 * "Continue" positions and hidden channels), which lives in its own database next to the music one.
 *
 * Restoring follows the music database: the file is read into the cache, set aside with the pending
 * restore, and put in place at the next start, before anything opens it. A backup without it (older
 * Wakan or Metrolist) leaves the current video history as it is.
 */
internal object WakanVideoHistoryBackup {
    const val ENTRY = WakanVideoHistory.DB_NAME

    /** Where the restore reads the entry. */
    fun stagingFile(context: Context) = File(context.cacheDir, "restore-$ENTRY")

    private fun pendingFile(context: Context) = File(context.noBackupFilesDir, "pending-restore-$ENTRY")

    fun write(
        context: Context,
        zip: ZipOutputStream,
        staging: File,
    ) {
        val snapshot = File(staging, ENTRY)
        if (!WakanVideoHistory.snapshotTo(context, snapshot)) return
        check(snapshot.length() <= BackupArchiveLimits.DATABASE_BYTES) { "Video history is too large" }
        zip.putNextEntry(ZipEntry(ENTRY))
        snapshot.inputStream().buffered().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    /** Before reading a backup: nothing left from an earlier, unfinished restore. */
    fun reset(context: Context) {
        stagingFile(context).delete()
        pendingFile(context).delete()
    }

    /** Once the restore is pending: keeps the read history for the next start, if it is a usable one. */
    fun commitStaged(context: Context) {
        val staged = stagingFile(context)
        if (!staged.exists()) return
        if (!isUsable(staged)) {
            Timber.tag("WakanBackup").w("Video history in the backup is unreadable; the current one is kept")
            staged.delete()
            return
        }
        val pending = pendingFile(context)
        if (!staged.renameTo(pending)) {
            staged.copyTo(pending, overwrite = true)
            staged.delete()
        }
    }

    fun discardStaged(context: Context) {
        stagingFile(context).delete()
    }

    /** At start, while the pending restore is applied and before [WakanVideoHistory] is first used. */
    fun install(context: Context) {
        val pending = pendingFile(context)
        if (!pending.exists()) return
        runCatching {
            val live = context.getDatabasePath(ENTRY)
            live.parentFile?.mkdirs()
            val temporary = File(live.parentFile, ".$ENTRY.restore")
            pending.copyTo(temporary, overwrite = true)
            listOf("-wal", "-shm", "-journal").forEach { File(live.path + it).delete() }
            check(temporary.renameTo(live)) { "Could not install the video history" }
        }.onFailure { Timber.tag("WakanBackup").w(it, "Video history not restored") }
        pending.delete()
    }

    private fun isUsable(file: File): Boolean =
        runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
                val version = db.version
                val hasVideos =
                    db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'video'", null).use { it.moveToFirst() }
                val intact = db.rawQuery("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                version in 1..WakanVideoHistory.DB_VERSION && hasVideos && intact
            }
        }.getOrDefault(false)
}
