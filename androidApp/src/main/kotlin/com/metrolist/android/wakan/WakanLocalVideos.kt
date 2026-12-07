/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.youtube.playback.PlaybackResource
import java.io.File
import java.security.MessageDigest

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
)

/**
 * The phone's own videos: the folders the user chose (through Android's folder picker, so no
 * storage permission is needed), what they contain, thumbnails, and how the player reads them.
 */
object WakanLocalVideos {
    const val LIBRARY_TILE = "wakan_local_videos"
    private const val ID_PREFIX = "wakanlocal:"
    private const val PREFS = "wakan_local_videos"
    private const val KEY_FOLDERS = "folders"
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts")

    fun isLocalVideoId(id: String?): Boolean = id?.startsWith(ID_PREFIX) == true

    fun idFor(uri: String): String = ID_PREFIX + uri

    /** What the player plays for [id]: the file itself, picture and sound in one stream. */
    fun playbackResource(id: String): PlaybackResource? {
        if (!isLocalVideoId(id)) return null
        val uri = id.removePrefix(ID_PREFIX)
        return PlaybackResource(
            videoId = id,
            url = uri,
            headers = emptyMap(),
            loudnessDb = null,
            expiresAt = null,
            requireBoundedRange = false,
            clientName = "wakan_local",
            profileId = "wakan_local",
            videoUrl = uri,
        )
    }

    fun folders(context: Context): List<WakanLocalFolder> {
        val stored = prefs(context).getStringSet(KEY_FOLDERS, emptySet()).orEmpty()
        val granted = context.contentResolver.persistedUriPermissions.map { it.uri.toString() }.toSet()
        return stored
            .filter { it in granted }
            .map { tree ->
                val uri = tree.toUri()
                val documentId = DocumentsContract.getTreeDocumentId(uri)
                WakanLocalFolder(tree, documentId, displayName(documentId))
            }.sortedBy { it.name.lowercase() }
    }

    fun addFolder(
        context: Context,
        treeUri: Uri,
    ) {
        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val prefs = prefs(context)
        val current = prefs.getStringSet(KEY_FOLDERS, emptySet()).orEmpty()
        prefs.edit { putStringSet(KEY_FOLDERS, current + treeUri.toString()) }
    }

    fun removeFolder(
        context: Context,
        folder: WakanLocalFolder,
    ) {
        val prefs = prefs(context)
        val current = prefs.getStringSet(KEY_FOLDERS, emptySet()).orEmpty()
        prefs.edit { putStringSet(KEY_FOLDERS, current - folder.treeUri) }
        runCatching {
            context.contentResolver.releasePersistableUriPermission(folder.treeUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** The subfolders holding at least one video, and the videos, of [folder]. Blocking: call off the main thread. */
    fun list(
        context: Context,
        folder: WakanLocalFolder,
    ): Pair<List<WakanLocalFolder>, List<WakanLocalVideo>> {
        val folders = mutableListOf<WakanLocalFolder>()
        val videos = mutableListOf<WakanLocalVideo>()
        children(context, folder).forEach { child ->
            when {
                child.isDirectory -> {
                    val sub = WakanLocalFolder(folder.treeUri, child.documentId, child.name)
                    if (containsVideo(context, sub, depth = 3)) folders += sub
                }

                child.isVideo -> {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(folder.treeUri.toUri(), child.documentId).toString()
                    videos +=
                        WakanLocalVideo(
                            id = idFor(uri),
                            uri = uri,
                            title = child.name.substringBeforeLast('.'),
                            folderName = folder.name,
                            sizeBytes = child.size,
                            modifiedAt = child.modifiedAt,
                        )
                }
            }
        }
        // Natural order, so "Episode 2" comes before "Episode 10".
        val natural = compareBy<String> { it.lowercase().replace(Regex("\\d+")) { m -> m.value.padStart(8, '0') } }
        return folders.sortedWith(compareBy(natural) { it.name }) to videos.sortedWith(compareBy(natural) { it.title })
    }

    /** A frame from the video, cached as a small JPEG; its path serves as the thumbnail everywhere. */
    fun thumbnail(
        context: Context,
        video: WakanLocalVideo,
    ): Pair<String?, Long?> {
        val dir = File(context.cacheDir, "wakan-local-thumbs").apply { mkdirs() }
        val name = sha1(video.uri + video.modifiedAt + video.sizeBytes)
        val image = File(dir, "$name.jpg")
        val duration = File(dir, "$name.duration")
        if (image.exists() && duration.exists()) {
            return image.absolutePath to duration.readText().toLongOrNull()
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, video.uri.toUri())
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val at = ((durationMs ?: 0L) / 10).coerceAtMost(60_000L) * 1000
            val frame = retriever.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
            frame?.let { bitmap -> image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
            duration.writeText((durationMs ?: 0L).toString())
            (if (frame != null) image.absolutePath else null) to durationMs
        } catch (error: Exception) {
            null to null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun toSongItem(
        video: WakanLocalVideo,
        thumbnail: String?,
        durationMs: Long?,
    ) = SongItem(
        id = video.id,
        title = video.title,
        thumbnail = thumbnail,
        artists = listOf(ArtistTiny(id = null, name = video.folderName)),
        album = null,
        duration = durationMs?.takeIf { it > 0 }?.div(1000),
        musicVideoType = MUSIC_VIDEO_TYPE_UGC,
        isLocal = true,
    )

    private class Child(
        val documentId: String,
        val name: String,
        val mime: String,
        val size: Long,
        val modifiedAt: Long,
    ) {
        val isDirectory get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
        val isVideo get() = mime.startsWith("video/") || name.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS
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

    private fun containsVideo(
        context: Context,
        folder: WakanLocalFolder,
        depth: Int,
    ): Boolean {
        val children = children(context, folder)
        if (children.any { it.isVideo }) return true
        if (depth <= 0) return false
        return children.filter { it.isDirectory }.any {
            containsVideo(context, WakanLocalFolder(folder.treeUri, it.documentId, it.name), depth - 1)
        }
    }

    /** "primary:Movies/Series" → "Series". */
    private fun displayName(documentId: String): String =
        documentId.substringAfterLast('/').substringAfterLast(':').ifBlank { documentId }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
