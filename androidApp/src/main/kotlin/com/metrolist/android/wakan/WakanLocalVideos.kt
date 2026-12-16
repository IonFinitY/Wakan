/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.youtube.playback.PlaybackResource
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** What a set of phone folders holds: the library has one tile for each. */
enum class WakanLocalKind(
    internal val idPrefix: String,
    internal val prefsKey: String,
    internal val extensions: Set<String>,
    internal val mimePrefix: String,
) {
    VIDEO("wakanlocal:", "folders", setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts"), "video/"),
    MUSIC("wakanlocalaudio:", "music_folders", setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma"), "audio/"),
}

/** What the file itself says: a picture (video frame or album art), duration, and for music its tags. */
data class WakanLocalDetails(
    val thumbnail: String?,
    val durationMs: Long?,
    val title: String? = null,
    val artist: String? = null,
)

/** A folder of the phone shown in Wakan's library: one the user picked, or a subfolder of it. */
data class WakanLocalFolder(
    val treeUri: String,
    val documentId: String,
    val name: String,
) {
    val key: String get() = "$treeUri|$documentId"
}

/** A video file of the phone. [id] is the queue id, which also carries the file's address. */
data class WakanLocalVideo(
    val id: String,
    val uri: String,
    val title: String,
    val folderName: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val kind: WakanLocalKind = WakanLocalKind.VIDEO,
)

/**
 * The phone's own videos: the folders the user chose (through Android's folder picker, so no
 * storage permission is needed), what they contain, thumbnails, and how the player reads them.
 */
object WakanLocalVideos {
    const val LIBRARY_TILE = "wakan_local_videos"
    const val MUSIC_LIBRARY_TILE = "wakan_local_music"
    private const val PREFS = "wakan_local_videos"

    /** Separates the fields of a cached details file; taken out of the tags before they are written. */
    private const val FIELD = "|~|"
    private val NOT_PLAYABLE_MIMES =
        setOf("audio/x-mpegurl", "audio/mpegurl", "audio/x-scpls", "audio/midi", "audio/x-midi", "audio/sp-midi")

    fun kindOf(id: String?): WakanLocalKind? = id?.let { value -> WakanLocalKind.entries.firstOrNull { value.startsWith(it.idPrefix) } }

    /** A phone video (not music): it resumes where it stopped and is played with its picture. */
    fun isLocalVideoId(id: String?): Boolean = kindOf(id) == WakanLocalKind.VIDEO

    /** Any phone file, video or music: never looked up on YouTube nor written to the watch history. */
    fun isLocalId(id: String?): Boolean = kindOf(id) != null

    fun idFor(
        uri: String,
        kind: WakanLocalKind = WakanLocalKind.VIDEO,
    ): String = kind.idPrefix + uri

    /** What the player plays for [id]: the file itself, picture and sound in one stream. */
    fun playbackResource(id: String): PlaybackResource? {
        val kind = kindOf(id) ?: return null
        val uri = id.removePrefix(kind.idPrefix)
        return PlaybackResource(
            videoId = id,
            url = uri,
            headers = emptyMap(),
            loudnessDb = null,
            expiresAt = null,
            requireBoundedRange = false,
            clientName = "wakan_local",
            profileId = "wakan_local",
            videoUrl = if (kind == WakanLocalKind.VIDEO) uri else null,
        )
    }

    fun folders(
        context: Context,
        kind: WakanLocalKind = WakanLocalKind.VIDEO,
    ): List<WakanLocalFolder> {
        val stored = stored(context, kind)
        val granted =
            context.contentResolver.persistedUriPermissions
                .map { it.uri.toString() }
                .toSet()
        return stored
            .filter { it in granted }
            .map { tree ->
                val uri = tree.toUri()
                val documentId = DocumentsContract.getTreeDocumentId(uri)
                WakanLocalFolder(tree, documentId, displayName(documentId))
            }.sortedBy { it.name.lowercase() }
    }

    /** Keeps [treeUri] in the library; false when the provider gave no lasting access to it. */
    fun addFolder(
        context: Context,
        treeUri: Uri,
        kind: WakanLocalKind = WakanLocalKind.VIDEO,
    ): Boolean {
        val granted = runCatching { context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        if (granted.isFailure) return false
        prefs(context).edit { putStringSet(kind.prefsKey, stored(context, kind) + treeUri.toString()) }
        return true
    }

    fun removeFolder(
        context: Context,
        folder: WakanLocalFolder,
        kind: WakanLocalKind = WakanLocalKind.VIDEO,
    ) {
        prefs(context).edit { putStringSet(kind.prefsKey, stored(context, kind) - folder.treeUri) }
        // The same folder may also be chosen for the other kind: keep the access it still needs.
        if (WakanLocalKind.entries.none { folder.treeUri in stored(context, it) }) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(folder.treeUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    /** The subfolders holding at least one file of [kind], and those files, of [folder]. Blocking: call off the main thread. */
    fun list(
        context: Context,
        folder: WakanLocalFolder,
        kind: WakanLocalKind = WakanLocalKind.VIDEO,
    ): Pair<List<WakanLocalFolder>, List<WakanLocalVideo>> {
        val folders = mutableListOf<WakanLocalFolder>()
        val videos = mutableListOf<WakanLocalVideo>()
        children(context, folder).forEach { child ->
            when {
                child.isDirectory -> {
                    val sub = WakanLocalFolder(folder.treeUri, child.documentId, child.name)
                    if (contains(context, sub, kind, depth = 3)) folders += sub
                }

                child.isOf(kind) -> {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(folder.treeUri.toUri(), child.documentId).toString()
                    videos +=
                        WakanLocalVideo(
                            id = idFor(uri, kind),
                            uri = uri,
                            title = child.name.substringBeforeLast('.'),
                            folderName = folder.name,
                            sizeBytes = child.size,
                            modifiedAt = child.modifiedAt,
                            kind = kind,
                        )
                }
            }
        }
        // Natural order, so "Episode 2" comes before "Episode 10".
        val natural = compareBy<String> { it.lowercase().replace(Regex("\\d+")) { m -> m.value.padStart(8, '0') } }
        return folders.sortedWith(compareBy(natural) { it.name }) to videos.sortedWith(compareBy(natural) { it.title })
    }

    /**
     * A picture (a frame of the video, or the album art of a song) cached as a small JPEG, with the
     * duration and, for music, the title and artist tags. Blocking: call off the main thread.
     */
    fun details(
        context: Context,
        file: WakanLocalVideo,
    ): WakanLocalDetails {
        val dir = File(context.cacheDir, "wakan-local-thumbs").apply { mkdirs() }
        // "2": thumbnails taken further in than the first ones, made again.
        val name = sha1("2" + file.uri + file.modifiedAt + file.sizeBytes)
        val image = File(dir, "$name.jpg")
        val info = File(dir, "$name.info")
        if (info.exists()) {
            val fields = info.readText().split(FIELD)
            return WakanLocalDetails(
                thumbnail = image.takeIf { it.exists() }?.let { "file://" + it.absolutePath },
                durationMs = fields.getOrNull(0)?.toLongOrNull()?.takeIf { it > 0 },
                title = fields.getOrNull(1)?.ifBlank { null },
                artist = fields.getOrNull(2)?.ifBlank { null },
            )
        }
        val music = file.kind == WakanLocalKind.MUSIC
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, file.uri.toUri())
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val picture: Bitmap? =
                if (music) {
                    retriever.embeddedPicture?.let { bytes ->
                        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bytes, 512) }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    }
                } else {
                    // A tenth in, up to ten minutes: a film's first minute is often still black, logos and credits.
                    val at = ((durationMs ?: 0L) / 10).coerceAtMost(600_000L) * 1000
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                    } else {
                        retriever.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frame ->
                            // Fitted inside 480×270 like getScaledFrameAtTime: a portrait video keeps its shape.
                            val scale = minOf(480f / frame.width, 270f / frame.height, 1f)
                            val width = (frame.width * scale).toInt().coerceAtLeast(1)
                            val height = (frame.height * scale).toInt().coerceAtLeast(1)
                            Bitmap.createScaledBitmap(frame, width, height, true).also { if (it !== frame) frame.recycle() }
                        }
                    }
                }
            picture?.let { bitmap -> image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
            val title = if (music) tag(retriever, MediaMetadataRetriever.METADATA_KEY_TITLE) else null
            val artist =
                if (music) {
                    tag(retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?: tag(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                } else {
                    null
                }
            info.writeText(listOf((durationMs ?: 0L).toString(), title.orEmpty(), artist.orEmpty()).joinToString(FIELD))
            WakanLocalDetails(
                thumbnail = if (picture != null) "file://" + image.absolutePath else null,
                durationMs = durationMs?.takeIf { it > 0 },
                title = title,
                artist = artist,
            )
        } catch (error: Exception) {
            WakanLocalDetails(null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun toSongItem(
        file: WakanLocalVideo,
        details: WakanLocalDetails?,
    ) = SongItem(
        id = file.id,
        title = details?.title ?: file.title,
        thumbnail = details?.thumbnail,
        artists = listOf(ArtistTiny(id = null, name = details?.artist ?: file.folderName)),
        album = null,
        duration = details?.durationMs?.div(1000),
        musicVideoType = if (file.kind == WakanLocalKind.VIDEO) MUSIC_VIDEO_TYPE_UGC else null,
        isLocal = true,
    )

    /** A tag of the file, the field separator taken out so the cache stays readable. */
    private fun tag(
        retriever: MediaMetadataRetriever,
        key: Int,
    ): String? =
        retriever
            .extractMetadata(key)
            ?.replace(FIELD, " ")
            ?.trim()
            ?.ifBlank { null }

    /** The power-of-two shrink that keeps a cover at least [target] pixels on each side. */
    private fun sampleSize(
        bytes: ByteArray,
        target: Int,
    ): Int {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        return sample
    }

    private class Child(
        val documentId: String,
        val name: String,
        val mime: String,
        val size: Long,
        val modifiedAt: Long,
    ) {
        val isDirectory get() = mime == DocumentsContract.Document.MIME_TYPE_DIR

        // Playlists (.m3u, .pls) and MIDI files carry an audio type but are no songs the player can read.
        fun isOf(kind: WakanLocalKind): Boolean =
            !isDirectory &&
                (
                    (mime.startsWith(kind.mimePrefix) && mime !in NOT_PLAYABLE_MIMES) ||
                        name.substringAfterLast('.', "").lowercase() in kind.extensions
                )
    }

    private fun children(
        context: Context,
        folder: WakanLocalFolder,
    ): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(folder.treeUri.toUri(), folder.documentId)
        val columns =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
        return runCatching {
            context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        if (name.startsWith(".")) continue
                        add(Child(cursor.getString(0), name, cursor.getString(2).orEmpty(), cursor.getLong(3), cursor.getLong(4)))
                    }
                }
            }
        }.getOrNull().orEmpty()
    }

    // Folders already found to hold files, so a big Music folder (one search per artist) opens at once
    // the next time. Only "yes" answers are kept: a folder rarely loses all its songs.
    private val known: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun contains(
        context: Context,
        folder: WakanLocalFolder,
        kind: WakanLocalKind,
        depth: Int,
    ): Boolean {
        val key = "${kind.name}|${folder.treeUri}|${folder.documentId}"
        if (key in known) return true
        val children = children(context, folder)
        val found =
            children.any { it.isOf(kind) } ||
                depth > 0 &&
                children.filter { it.isDirectory }.any {
                    contains(context, WakanLocalFolder(folder.treeUri, it.documentId, it.name), kind, depth - 1)
                }
        if (found) known += key
        return found
    }

    private fun stored(
        context: Context,
        kind: WakanLocalKind,
    ): Set<String> = prefs(context).getStringSet(kind.prefsKey, emptySet()).orEmpty()

    /** "primary:Movies/Series" → "Series". */
    private fun displayName(documentId: String): String = documentId.substringAfterLast('/').substringAfterLast(':').ifBlank { documentId }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
