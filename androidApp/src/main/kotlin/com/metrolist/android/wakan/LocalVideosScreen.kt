/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.ui.LocalImmersiveContent
import com.metrolist.android.ui.player.MusicVideoSurface
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.wakan_local_videos_add
import com.metrolist.shared.generated.resources.wakan_local_videos_empty
import com.metrolist.shared.generated.resources.wakan_local_videos_folder_empty
import com.metrolist.shared.generated.resources.wakan_local_videos_remove
import com.metrolist.shared.generated.resources.wakan_local_videos_remove_confirm
import com.metrolist.shared.generated.resources.wakan_local_videos_title
import com.metrolist.shared.ui.screens.LibraryAutoPlaylist
import com.metrolist.shared.generated.resources.wakan_local_videos_desc
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** The local videos queued from a folder, kept for the watch screen's "up next" list. */
object WakanLocalSession {
    var queue: List<SongItem> = emptyList()
}

/**
 * The phone's videos in the library. With no [folder]: the folders the user chose, and a button to
 * add one. With a [folder]: its subfolders (a series is usually one) and its videos.
 */
@Composable
fun LocalVideosScreen(
    folder: WakanLocalFolder?,
    onNavigateBack: () -> Unit,
    onOpenFolder: (WakanLocalFolder) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val bottomInset = LocalMiniPlayerBottomInset.current
    var revision by remember { mutableStateOf(0) }
    var folders by remember { mutableStateOf<List<WakanLocalFolder>?>(null) }
    var videos by remember { mutableStateOf<List<WakanLocalVideo>>(emptyList()) }
    val thumbnails = remember { mutableStateMapOf<String, Pair<String?, Long?>>() }
    var folderToRemove by remember { mutableStateOf<WakanLocalFolder?>(null) }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                WakanLocalVideos.addFolder(context, uri)
                revision++
            }
        }

    LaunchedEffect(folder?.key, revision) {
        withContext(Dispatchers.IO) {
            if (folder == null) {
                folders = WakanLocalVideos.folders(context)
                videos = emptyList()
            } else {
                val (subfolders, files) = WakanLocalVideos.list(context, folder)
                folders = subfolders
                videos = files
            }
        }
        // Thumbnails and durations come one by one so the list shows up at once.
        withContext(Dispatchers.IO) {
            videos.forEach { video ->
                if (video.id !in thumbnails) thumbnails[video.id] = WakanLocalVideos.thumbnail(context, video)
            }
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateBack) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(
                text = folder?.name ?: stringResource(Res.string.wakan_local_videos_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val shownFolders = folders
        if (shownFolders == null) {
            WakanLoading()
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
        ) {
            if (folder == null) {
                if (shownFolders.isEmpty()) {
                    item { WakanMessage(stringResource(Res.string.wakan_local_videos_empty)) }
                }
                item {
                    FilledTonalButton(
                        onClick = { picker.launch(null) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Icon(MetrolistIcons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.wakan_local_videos_add))
                    }
                }
            } else if (shownFolders.isEmpty() && videos.isEmpty()) {
                item { WakanMessage(stringResource(Res.string.wakan_local_videos_folder_empty)) }
            }
            itemsIndexed(shownFolders, key = { _, it -> "folder-${it.key}" }) { _, item ->
                FolderRow(
                    folder = item,
                    onClick = { onOpenFolder(item) },
                    onRemove = if (folder == null) ({ folderToRemove = item }) else null,
                )
            }
            itemsIndexed(videos, key = { _, it -> it.id }) { index, video ->
                val (thumbnail, durationMs) = thumbnails[video.id] ?: (null to null)
                WakanVideoRow(
                    video =
                        WakanVideo(
                            id = video.id,
                            title = video.title,
                            thumbnail = thumbnail,
                            channelName = null,
                            channelId = null,
                            durationText = durationMs?.takeIf { it > 0 }?.let(::formatClock),
                            metadata = video.sizeBytes.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
                        ),
                    onClick = {
                        val queue =
                            videos.map { WakanLocalVideos.toSongItem(it, thumbnails[it.id]?.first, thumbnails[it.id]?.second) }
                        playerConnection?.playLocalVideos(queue, index)
                        onOpenPlayer()
                    },
                )
            }
        }
    }

    folderToRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { folderToRemove = null },
            text = { Text(stringResource(Res.string.wakan_local_videos_remove_confirm, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        WakanLocalVideos.removeFolder(context, target)
                        folderToRemove = null
                        revision++
                    },
                ) { Text(stringResource(Res.string.wakan_local_videos_remove)) }
            },
            dismissButton = { TextButton(onClick = { folderToRemove = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

@Composable
private fun FolderRow(
    folder: WakanLocalFolder,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(MetrolistIcons.Filled.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(
            text = folder.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    MetrolistIcons.Outlined.Delete,
                    contentDescription = stringResource(Res.string.wakan_local_videos_remove),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Plays the folder's videos from [startIndex], in video mode, without any YouTube radio after them. */
fun PlayerConnection.playLocalVideos(
    queue: List<SongItem>,
    startIndex: Int,
) {
    if (queue.isEmpty()) return
    WakanLocalSession.queue = queue
    playQueue(songs = queue, startIndex = startIndex.coerceIn(queue.indices), finite = true, startVideo = true)
}

/** The video playing, big, with the rest of its folder below; full screen turns with the phone. */
@Composable
fun LocalVideoWatchScreen(onNavigateBack: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current
    val isConnected by (playerConnection?.isConnected ?: remember { MutableStateFlow(false) }).collectAsState()
    val currentSong by (playerConnection?.currentSong ?: remember { MutableStateFlow<SongItem?>(null) }).collectAsState()
    val queue = WakanLocalSession.queue

    val immersiveContent = LocalImmersiveContent.current
    DisposableEffect(immersiveContent) {
        immersiveContent.value = true
        onDispose { immersiveContent.value = false }
    }
    val fullscreen = rememberWakanFullscreenState()
    BackHandler(enabled = fullscreen.isFullscreen) { fullscreen.exit() }

    val surface: @Composable (Modifier) -> Unit = { modifier ->
        MusicVideoSurface(
            player = if (isConnected) playerConnection?.videoPlayer else null,
            artworkUrl = currentSong?.thumbnail,
            modifier = modifier,
            cornerRadius = 0.dp,
            fillContainer = fullscreen.isFullscreen,
            cropVideoToFill = false,
            showControls = true,
            onFullscreenClick = fullscreen::toggle,
        )
    }
    if (fullscreen.isFullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { surface(Modifier.fillMaxSize()) }
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            surface(Modifier.fillMaxSize())
            IconButton(onClick = onNavigateBack, modifier = Modifier.align(Alignment.TopStart)) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back), tint = Color.White)
            }
        }
        Text(
            text = currentSong?.title.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(12.dp),
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(queue, key = { _, it -> "local-${it.id}" }) { index, song ->
                val playing = song.id == currentSong?.id
                WakanVideoRow(
                    video =
                        WakanVideo(
                            id = song.id,
                            title = song.title,
                            thumbnail = song.thumbnail,
                            channelName = null,
                            channelId = null,
                            durationText = song.duration?.let { formatClock(it * 1000) },
                        ),
                    onClick = { if (!playing) playerConnection?.playLocalVideos(queue, index) },
                    modifier = if (playing) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier,
                )
            }
        }
    }
}

/** The library tile that opens the phone's videos. */
@Composable
fun wakanLocalVideosTile() =
    LibraryAutoPlaylist(
        WakanLocalVideos.LIBRARY_TILE,
        stringResource(Res.string.wakan_local_videos_title),
        stringResource(Res.string.wakan_local_videos_desc),
        MetrolistIcons.Filled.Movie,
    )
