/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.metrolist.android.backup.createFrameworkDatabaseSnapshot
import com.metrolist.shared.wakan.WakanResume
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.youtube.playback.AndroidContextProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/**
 * Wakan's own record of the YouTube videos watched from the Videos tab, kept apart from
 * Metrolist's music history so music statistics and Wrapped stay about music.
 *
 * It holds what each video is (title, channel), every watch (when and for how long) and where
 * each video was left, for "continue watching" and the videos Wrapped. [prepare], [queueStarted], [markPlaying],
 * [markShortSeen], [isPrepared], [isQueuedVideo], [isQueuedShort], [isChannelHidden], [hideChannel] and [unhideChannel]
 * are safe on the main thread; every other call does disk work: call it off the main thread.
 */
object WakanVideoHistory {
    internal const val DB_NAME = "wakan_video_history.db"
    internal const val DB_VERSION = 2

    /** A Short seen this recently is not offered again. */
    private const val SEEN_SHORT_DAYS = 30L

    /** A video counts as unfinished between these bounds, as on YouTube; its end is [WakanResume.isFinished]. */
    private const val MIN_RESUME_MS = 30_000L

    // The shortest end margin of WakanResume.isFinished: the database leaves out what is surely seen.
    private const val END_MARGIN_MS = 30_000L
    private const val MIN_RESUMABLE_DURATION_MS = 3 * 60_000L

    private val helper by lazy { Helper(AndroidContextProvider.applicationContext) }
    private val db: SQLiteDatabase get() = helper.writableDatabase

    // Writes run one at a time off the main thread, so the main-thread-safe calls can queue them from a click.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val sessionIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val storedIds: Set<String> by lazy {
        buildSet { db.rawQuery("SELECT id FROM video", null).use { c -> while (c.moveToNext()) add(c.getString(0)) } }
    }

    // Videos handed to the player since the last queue started: a queue starting at one of them is a
    // video queue. Queued "up next" ones may never play, and the same ID played later from the music
    // side must stay music, so a queue start hands them to [queued] or drops them (see [queueStarted]).
    private val prepared = ConcurrentHashMap<String, WakanVideo>()

    // The videos of the queue playing now, filed as Wakan videos once they really start.
    private val queued = ConcurrentHashMap<String, WakanVideo>()

    // Taken off the "Continue" list while playing: not saved again until another item plays.
    private val forgotten: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Copies the history, consistent even while it is written, to [destination] for a Wakan backup.
     * False when nothing was ever recorded (the database is not created just for that). Disk work.
     */
    fun snapshotTo(
        context: Context,
        destination: File,
    ): Boolean {
        val source = context.getDatabasePath(DB_NAME)
        if (!source.exists()) return false
        createFrameworkDatabaseSnapshot(db, source, destination)
        return true
    }

    /** Keeps what [video] is until it really starts playing (see [markPlaying]). */
    fun prepare(video: WakanVideo) {
        prepared[video.id] = video
    }

    /**
     * A queue starts (main thread, as the player is asked to): a video queue keeps the videos handed
     * over for it, any other queue forgets them all, so nothing seen once in Videos later counts as a
     * video when played from the music side.
     */
    fun queueStarted(asVideos: Boolean) {
        queued.clear()
        if (asVideos) queued.putAll(prepared)
        prepared.clear()
    }

    /**
     * Files [id] as a Wakan video once it has really started, if it was handed to the player as one,
     * so its plays go to this history and not to the music one.
     */
    fun markPlaying(id: String) {
        val video = prepared[id] ?: queued[id] ?: return
        sessionIds.add(id)
        writes.launch { runCatching { store(video) } }
    }

    private fun store(video: WakanVideo) {
        val values =
            ContentValues().apply {
                put("id", video.id)
                put("title", video.title)
                put("thumbnail", video.thumbnail)
                put("channel_name", video.channelName)
                put("channel_id", video.channelId)
                put("channel_avatar", video.channelAvatar)
                put("duration_sec", video.durationSeconds)
                put("is_short", if (video.isShort) 1 else 0)
            }
        // Keep what an earlier, richer listing knew when a later one lacks it (Shorts carry no channel,
        // a Short opened from a link carries no title).
        db
            .rawQuery(
                "SELECT channel_name, channel_id, channel_avatar, duration_sec, title, thumbnail FROM video WHERE id = ?",
                arrayOf(video.id),
            ).use { c ->
                if (c.moveToFirst()) {
                    if (video.channelName == null && !c.isNull(0)) values.put("channel_name", c.getString(0))
                    if (video.channelId == null && !c.isNull(1)) values.put("channel_id", c.getString(1))
                    if (video.channelAvatar == null && !c.isNull(2)) values.put("channel_avatar", c.getString(2))
                    if (video.durationSeconds == null && !c.isNull(3)) values.put("duration_sec", c.getLong(3))
                    if (video.title.isBlank() && !c.isNull(4)) values.put("title", c.getString(4))
                    if (video.thumbnail.isNullOrBlank() && !c.isNull(5)) values.put("thumbnail", c.getString(5))
                }
            }
        db.insertWithOnConflict("video", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun isWakanVideo(id: String): Boolean = id in sessionIds || id in storedIds

    /** Whether a queue starting at [id] starts as Wakan videos: it was just handed to the player as one (main-thread safe). */
    fun isPrepared(id: String): Boolean = prepared.containsKey(id)

    /** Whether [id] belongs to the Wakan videos of the queue playing now (main-thread safe). */
    fun isQueuedVideo(id: String): Boolean = queued.containsKey(id) || prepared.containsKey(id)

    /** Whether [id] was handed to the player as a Short (main-thread safe). */
    fun isQueuedShort(id: String): Boolean = (queued[id] ?: prepared[id])?.isShort == true

    /** Remembers that the Short [id] was shown, so the Shorts feed does not bring it back. */
    fun markShortSeen(id: String) {
        val now = System.currentTimeMillis()
        writes.launch {
            runCatching {
                db.insertWithOnConflict(
                    "seen_short",
                    null,
                    ContentValues().apply {
                        put("video_id", id)
                        put("seen_at", now)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
        }
    }

    fun seenShortIds(): Set<String> {
        val since = System.currentTimeMillis() - SEEN_SHORT_DAYS * 86_400_000L
        return buildSet {
            db.rawQuery("SELECT video_id FROM seen_short WHERE seen_at >= ?", arrayOf(since.toString())).use { c ->
                while (c.moveToNext()) add(c.getString(0))
            }
        }
    }

    /** When each Short of the last weeks was shown: the Shorts feed brings the oldest back first when nothing new is left. */
    fun seenShortTimes(): Map<String, Long> {
        val since = System.currentTimeMillis() - SEEN_SHORT_DAYS * 86_400_000L
        return buildMap {
            db.rawQuery("SELECT video_id, seen_at FROM seen_short WHERE seen_at >= ?", arrayOf(since.toString())).use { c ->
                while (c.moveToNext()) put(c.getString(0), c.getLong(1))
            }
        }
    }

    // Channels the user asked never to see again in the feeds and Shorts, read from disk in the
    // background as soon as this history is first used, so a click never waits for the database.
    private val hiddenChannels: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Changes each time a channel is hidden or shown again: lists already loaded filter again on it. */
    var hiddenChannelsChanges by mutableIntStateOf(0)
        private set

    init {
        writes.launch {
            runCatching {
                db.rawQuery("SELECT channel_id FROM hidden_channel", null).use { c ->
                    while (c.moveToNext()) {
                        hiddenChannels +=
                            c.getString(0)
                    }
                }
            }
            if (hiddenChannels.isNotEmpty()) hiddenChannelsChanges++
            // Neither table would otherwise ever shrink: a seen Short is kept out of the feed only for a
            // while, and short videos are never picked up where they were left (rows from older versions).
            runCatching {
                val seenSince = System.currentTimeMillis() - SEEN_SHORT_DAYS * 86_400_000L
                db.delete("seen_short", "seen_at < ?", arrayOf(seenSince.toString()))
                db.delete("progress", "duration_ms < ?", arrayOf(MIN_RESUMABLE_DURATION_MS.toString()))
            }
        }
    }

    fun isChannelHidden(channelId: String?): Boolean = channelId != null && channelId in hiddenChannels

    fun hideChannel(
        channelId: String,
        name: String?,
    ) {
        hiddenChannels += channelId
        hiddenChannelsChanges++
        val now = System.currentTimeMillis()
        writes.launch {
            runCatching {
                db.insertWithOnConflict(
                    "hidden_channel",
                    null,
                    ContentValues().apply {
                        put("channel_id", channelId)
                        put("name", name)
                        put("hidden_at", now)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
        }
    }

    private fun readHiddenChannels(): List<WakanHiddenChannel> =
        buildList {
            db.rawQuery("SELECT channel_id, name FROM hidden_channel ORDER BY hidden_at DESC", null).use { c ->
                while (c.moveToNext()) add(WakanHiddenChannel(c.getString(0), c.getString(1)))
            }
        }

    /**
     * The hidden channels, most recently hidden first, so the user can show them again. Read after the
     * hiding and showing again still being written.
     */
    suspend fun hiddenChannelList(): List<WakanHiddenChannel> =
        writes.async { runCatching { readHiddenChannels() }.getOrDefault(emptyList()) }.await()

    /** How many channels are hidden, counted after the hiding and showing again still being written. */
    suspend fun hiddenChannelCount(): Int = hiddenChannelList().size

    fun unhideChannel(channelId: String) {
        hiddenChannels -= channelId
        hiddenChannelsChanges++
        writes.launch {
            // Again here: the background read of the hidden channels may have run in between.
            hiddenChannels -= channelId
            runCatching { db.delete("hidden_channel", "channel_id = ?", arrayOf(channelId)) }
        }
    }

    /** Records a finished watch session. Returns false when [id] is not a Wakan video. */
    fun recordWatch(
        id: String,
        watchedMs: Long,
        atMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!isWakanVideo(id)) return false
        if (watchedMs <= 0) return true
        db.insert(
            "watch",
            null,
            ContentValues().apply {
                put("video_id", id)
                put("watched_at", atMs)
                put("watched_ms", watchedMs)
            },
        )
        return true
    }

    fun saveProgress(
        id: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        // Phone videos have no row in the video table: the "Continue" list reads them from their files.
        if (!isWakanVideo(id) && !WakanLocalVideos.isLocalVideoId(id)) return
        if (durationMs <= 0 || id in forgotten) return
        // Never picked up again (see isResumable): kept out, so the table does not grow with every Short.
        if (durationMs < MIN_RESUMABLE_DURATION_MS || isShort(id)) return
        db.insertWithOnConflict(
            "progress",
            null,
            ContentValues().apply {
                put("video_id", id)
                put("position_ms", positionMs)
                put("duration_ms", durationMs)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** Whether [id] is a Short, as handed to the player or as recorded. */
    fun isShort(id: String): Boolean =
        isQueuedShort(id) ||
            db.rawQuery("SELECT is_short FROM video WHERE id = ?", arrayOf(id)).use { c -> c.moveToFirst() && c.getInt(0) == 1 }

    /** Where to pick [id] up again, or null when it was barely started, finished or is short. */
    fun resumePositionMs(id: String): Long? =
        db.rawQuery("SELECT position_ms, duration_ms FROM progress WHERE video_id = ?", arrayOf(id)).use { c ->
            if (!c.moveToFirst()) return null
            c.getLong(0).takeIf { isResumable(it, c.getLong(1)) }
        }

    /** Takes [id] off the "Continue" list: it will start from the beginning next time. */
    fun forgetProgress(id: String) {
        forgotten += id
        db.delete("progress", "video_id = ?", arrayOf(id))
    }

    /** Called when another item starts playing: progress taken off the "Continue" list is saved again. */
    fun clearForgotten() {
        forgotten.clear()
    }

    /** YouTube videos left part way since [sinceMs], for the other TVs of the house. */
    fun startedSince(sinceMs: Long): List<WakanStartedVideo> = started(limit = 1000).filter { it.video != null && it.updatedAt >= sinceMs }

    /** Another TV went further in [id], or took it off its list ([video] null). */
    fun syncProgress(
        id: String,
        video: WakanVideo?,
        positionMs: Long,
        durationMs: Long,
        atMs: Long,
    ) {
        if (video == null) {
            db.delete("progress", "video_id = ?", arrayOf(id))
            return
        }
        store(video)
        sessionIds.add(id)
        db.insertWithOnConflict(
            "progress",
            null,
            ContentValues().apply {
                put("video_id", id)
                put("position_ms", positionMs)
                put("duration_ms", durationMs)
                put("updated_at", atMs)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /**
     * Videos left part way, most recently watched first: YouTube ones (not Shorts) with what they are,
     * phone ones by their id only.
     */
    fun started(limit: Int = 40): List<WakanStartedVideo> =
        db
            .rawQuery(
                """
                SELECT v.id, v.title, v.thumbnail, v.channel_name, v.channel_id, v.channel_avatar, v.duration_sec, v.is_short,
                       p.position_ms, p.duration_ms, p.updated_at, p.video_id
                FROM progress p LEFT JOIN video v ON v.id = p.video_id
                WHERE (v.id IS NULL OR v.is_short = 0) AND p.duration_ms >= $MIN_RESUMABLE_DURATION_MS
                      AND p.position_ms >= $MIN_RESUME_MS AND p.position_ms <= p.duration_ms - $END_MARGIN_MS
                ORDER BY p.updated_at DESC
                LIMIT ?
                """.trimIndent(),
                arrayOf(limit.toString()),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            WakanStartedVideo(
                                id = c.getString(11),
                                positionMs = c.getLong(8),
                                durationMs = c.getLong(9),
                                updatedAt = c.getLong(10),
                                video = if (c.isNull(0)) null else c.toVideo(),
                            ),
                        )
                    }
                }
            }

    /** Everything the videos Wrapped shows for [year], from this device's watches. */
    fun wrapped(year: Int): WakanVideoWrapped {
        val start =
            Calendar
                .getInstance()
                .apply {
                    clear()
                    set(year, Calendar.JANUARY, 1)
                }.timeInMillis
        val end =
            Calendar
                .getInstance()
                .apply {
                    clear()
                    set(year + 1, Calendar.JANUARY, 1)
                }.timeInMillis
        val range = arrayOf(start.toString(), end.toString())
        val totals =
            db
                .rawQuery(
                    """
                    SELECT COALESCE(SUM(w.watched_ms), 0),
                           COUNT(DISTINCT CASE WHEN v.is_short = 0 THEN w.video_id END),
                           COUNT(DISTINCT CASE WHEN v.is_short = 1 THEN w.video_id END),
                           COUNT(DISTINCT v.channel_id)
                    FROM watch w JOIN video v ON v.id = w.video_id
                    WHERE w.watched_at >= ? AND w.watched_at < ?
                    """.trimIndent(),
                    range,
                ).use { c ->
                    c.moveToFirst()
                    listOf(c.getLong(0), c.getLong(1), c.getLong(2), c.getLong(3))
                }
        val topChannels =
            db
                .rawQuery(
                    """
                    SELECT v.channel_name, MAX(v.channel_avatar), SUM(w.watched_ms) AS t, COUNT(DISTINCT w.video_id), MAX(v.channel_id)
                    FROM watch w JOIN video v ON v.id = w.video_id
                    WHERE w.watched_at >= ? AND w.watched_at < ? AND v.channel_name IS NOT NULL
                    GROUP BY COALESCE(v.channel_id, v.channel_name)
                    ORDER BY t DESC LIMIT 5
                    """.trimIndent(),
                    range,
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) add(WakanWrappedChannel(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3), c.getString(4)))
                    }
                }
        val topVideos =
            db
                .rawQuery(
                    """
                    SELECT v.id, v.title, v.thumbnail, v.channel_name, v.channel_id, v.channel_avatar, v.duration_sec, v.is_short,
                           COUNT(*) AS n, SUM(w.watched_ms) AS t
                    FROM watch w JOIN video v ON v.id = w.video_id
                    WHERE w.watched_at >= ? AND w.watched_at < ? AND v.is_short = 0
                    GROUP BY v.id ORDER BY t DESC LIMIT 5
                    """.trimIndent(),
                    range,
                ).use { c -> buildList { while (c.moveToNext()) add(WakanWrappedVideo(c.toVideo(), c.getInt(8), c.getLong(9))) } }
        // Per hour of day and per month, in the phone's time zone.
        val byHour = LongArray(24)
        val byMonth = LongArray(12)
        val calendar = Calendar.getInstance()
        db.rawQuery("SELECT watched_at, watched_ms FROM watch WHERE watched_at >= ? AND watched_at < ?", range).use { c ->
            while (c.moveToNext()) {
                calendar.timeInMillis = c.getLong(0)
                byHour[calendar.get(Calendar.HOUR_OF_DAY)] += c.getLong(1)
                byMonth[calendar.get(Calendar.MONTH)] += c.getLong(1)
            }
        }
        return WakanVideoWrapped(
            year = year,
            totalWatchedMs = totals[0],
            videoCount = totals[1].toInt(),
            shortCount = totals[2].toInt(),
            channelCount = totals[3].toInt(),
            topChannels = topChannels,
            topVideos = topVideos,
            peakHour = byHour.indices.maxByOrNull { byHour[it] }?.takeIf { byHour[it] > 0 },
            peakMonth = byMonth.indices.maxByOrNull { byMonth[it] }?.takeIf { byMonth[it] > 0 },
        )
    }

    private fun isResumable(
        positionMs: Long,
        durationMs: Long,
    ) = durationMs >= MIN_RESUMABLE_DURATION_MS && positionMs >= MIN_RESUME_MS && !WakanResume.isFinished(positionMs, durationMs)

    private fun Cursor.toVideo() =
        WakanVideo(
            id = getString(0),
            title = getString(1),
            thumbnail = getString(2),
            channelName = getString(3),
            channelId = getString(4),
            channelAvatar = getString(5),
            durationText = if (isNull(6)) null else formatDuration(getLong(6)),
            durationSeconds = if (isNull(6)) null else getLong(6),
            metadata = null,
            isShort = getInt(7) == 1,
            isLive = false,
        )

    private fun formatDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private class Helper(
        context: Context,
    ) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE video (
                    id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, thumbnail TEXT,
                    channel_name TEXT, channel_id TEXT, channel_avatar TEXT,
                    duration_sec INTEGER, is_short INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE TABLE watch (id INTEGER PRIMARY KEY AUTOINCREMENT, video_id TEXT NOT NULL, watched_at INTEGER NOT NULL, watched_ms INTEGER NOT NULL)",
            )
            db.execSQL("CREATE INDEX watch_at ON watch(watched_at)")
            db.execSQL(
                "CREATE TABLE progress (video_id TEXT PRIMARY KEY NOT NULL, position_ms INTEGER NOT NULL, duration_ms INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
            )
            createVersion2(db)
        }

        override fun onUpgrade(
            db: SQLiteDatabase,
            oldVersion: Int,
            newVersion: Int,
        ) {
            if (oldVersion < 2) createVersion2(db)
        }

        private fun createVersion2(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE seen_short (video_id TEXT PRIMARY KEY NOT NULL, seen_at INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE hidden_channel (channel_id TEXT PRIMARY KEY NOT NULL, name TEXT, hidden_at INTEGER NOT NULL)")
        }
    }
}

/** A video left part way; [video] is null for a phone video, which the history does not describe. */
data class WakanStartedVideo(
    val id: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val video: WakanVideo?,
)

data class WakanHiddenChannel(
    val id: String,
    val name: String?,
)

data class WakanWrappedChannel(
    val name: String,
    val avatar: String?,
    val watchedMs: Long,
    val videoCount: Int,
    /** Null for a channel only known by its name (older history): its row then opens nothing. */
    val id: String?,
)

data class WakanWrappedVideo(
    val video: WakanVideo,
    val watchCount: Int,
    val watchedMs: Long,
)

data class WakanVideoWrapped(
    val year: Int,
    val totalWatchedMs: Long,
    val videoCount: Int,
    val shortCount: Int,
    val channelCount: Int,
    val topChannels: List<WakanWrappedChannel>,
    val topVideos: List<WakanWrappedVideo>,
    val peakHour: Int?,
    val peakMonth: Int?,
)
