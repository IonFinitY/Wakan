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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.ui.LocalImmersiveContent
import com.metrolist.android.ui.player.MusicVideoSurface
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.wakan_local_music_desc
import com.metrolist.shared.generated.resources.wakan_local_music_empty
import com.metrolist.shared.generated.resources.wakan_local_music_folder_empty
import com.metrolist.shared.generated.resources.wakan_local_music_title
import com.metrolist.shared.generated.resources.wakan_local_play_all
import com.metrolist.shared.generated.resources.wakan_local_shuffle
import com.metrolist.shared.generated.resources.wakan_local_videos_add
import com.metrolist.shared.generated.resources.wakan_local_videos_desc
import com.metrolist.shared.generated.resources.wakan_local_videos_empty
import com.metrolist.shared.generated.resources.wakan_local_videos_folder_empty
import com.metrolist.shared.generated.resources.wakan_local_videos_remove
import com.metrolist.shared.generated.resources.wakan_local_videos_remove_confirm
import com.metrolist.shared.generated.resources.wakan_local_videos_title
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.screens.LibraryAutoPlaylist
import com.metrolist.shared.wakan.WakanVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    kind: WakanLocalKind = WakanLocalKind.VIDEO,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val bottomInset = LocalMiniPlayerBottomInset.current
    val music = kind == WakanLocalKind.MUSIC
    var revision by remember { mutableStateOf(0) }
    var folders by remember { mutableStateOf<List<WakanLocalFolder>?>(null) }
    var videos by remember { mutableStateOf<List<WakanLocalVideo>>(emptyList()) }
    val thumbnails = remember { mutableStateMapOf<String, WakanLocalDetails>() }
    var folderToRemove by remember { mutableStateOf<WakanLocalFolder?>(null) }

    fun songOf(file: WakanLocalVideo) = WakanLocalVideos.toSongItem(file, thumbnails[file.id])

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                WakanLocalVideos.addFolder(context, uri, kind)
                revision++
            }
        }

    LaunchedEffect(folder?.key, revision) {
        withContext(Dispatchers.IO) {
            if (folder == null) {
                folders = WakanLocalVideos.folders(context, kind)
                videos = emptyList()
            } else {
                val (subfolders, files) = WakanLocalVideos.list(context, folder, kind)
                folders = subfolders
                videos = files
            }
        }
        // Pictures, durations and tags come one by one so the list shows up at once.
        withContext(Dispatchers.IO) {
            videos.forEach { video ->
                if (video.id !in thumbnails) thumbnails[video.id] = WakanLocalVideos.details(context, video)
            }
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateBack) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(
                text =
                    folder?.name ?: stringResource(if (music) Res.string.wakan_local_music_title else Res.string.wakan_local_videos_title),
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
                    item {
                        WakanMessage(
                            stringResource(if (music) Res.string.wakan_local_music_empty else Res.string.wakan_local_videos_empty),
                        )
                    }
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
                item {
                    WakanMessage(
                        stringResource(
                            if (music) Res.string.wakan_local_music_folder_empty else Res.string.wakan_local_videos_folder_empty,
                        ),
                    )
                }
            } else if (music && videos.isNotEmpty()) {
                item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        FilledTonalButton(onClick = { playerConnection?.playLocalMusic(videos.map { songOf(it) }, 0, shuffle = false) }) {
                            Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.wakan_local_play_all))
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = {
                            val queue = videos.map { songOf(it) }
                            playerConnection?.playLocalMusic(queue, queue.indices.random(), shuffle = true)
                        }) {
                            Icon(MetrolistIcons.Rounded.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.wakan_local_shuffle))
                        }
                    }
                }
            }
            itemsIndexed(shownFolders, key = { _, it -> "folder-${it.key}" }) { _, item ->
                FolderRow(
                    folder = item,
                    music = music,
                    onClick = { onOpenFolder(item) },
                    onRemove = if (folder == null) ({ folderToRemove = item }) else null,
                )
            }
            itemsIndexed(videos, key = { _, it -> it.id }) { index, video ->
                val details = thumbnails[video.id]
                if (music) {
                    LocalSongRow(
                        song = songOf(video),
                        onClick = { playerConnection?.playLocalMusic(videos.map { songOf(it) }, index, shuffle = false) },
                    )
                    return@itemsIndexed
                }
                val thumbnail = details?.thumbnail
                val durationMs = details?.durationMs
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
                        val queue = videos.map { songOf(it) }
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
                        WakanLocalVideos.removeFolder(context, target, kind)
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
    music: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(
            if (music) MetrolistIcons.Rounded.MusicNote else MetrolistIcons.Filled.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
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
    // Kept across full screen and back: the brightness set by a swipe stays until the page closes.
    val swipes = rememberWakanSwipes()

    // A film or any wide video of the phone opens straight in full screen, once its picture size is known.
    val player = if (isConnected) playerConnection?.videoPlayer else null
    LaunchedEffect(player, currentSong?.id) {
        val video = player ?: return@LaunchedEffect
        val songId = currentSong?.id ?: return@LaunchedEffect
        val wide = withTimeoutOrNull(PICTURE_SIZE_TIMEOUT_MS) { video.widePictureOf(songId).first() } ?: return@LaunchedEffect
        if (wide && !fullscreen.isFullscreen) fullscreen.enter()
    }

    val surface: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            MusicVideoSurface(
                player = player,
                artworkUrl = currentSong?.thumbnail,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
                fillContainer = fullscreen.isFullscreen,
                cropVideoToFill = false,
                showControls = false,
            )
            if (playerConnection != null) {
                WakanVideoControls(
                    target = rememberConnectionVideoTarget(playerConnection, hasQualities = false),
                    swipes = swipes,
                    isFullscreen = fullscreen.isFullscreen,
                    onFullscreenClick = fullscreen::toggle,
                    title = currentSong?.title,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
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

private const val PICTURE_SIZE_TIMEOUT_MS = 10_000L

/**
 * Whether the item [mediaId] has a wide picture, once it is the player's current item and its tracks
 * are known: false for a file without picture. Never decided from a size the last item left behind.
 */
private fun Player.widePictureOf(mediaId: String): Flow<Boolean> =
    callbackFlow {
        fun fromTracks(): Boolean? {
            if (currentMediaItem?.mediaId != mediaId || currentTracks.isEmpty) return null
            val group = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return false
            val format = (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) ?: return null
            if (format.width <= 0 || format.height <= 0) return null
            return if (format.rotationDegrees % 180 != 0) format.height > format.width else format.width > format.height
        }
        val listener =
            object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    fromTracks()?.let { trySend(it) }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (currentMediaItem?.mediaId == mediaId && videoSize.width > 0 && videoSize.height > 0) {
                        trySend(videoSize.width * videoSize.pixelWidthHeightRatio > videoSize.height)
                    }
                }
            }
        fromTracks()?.let { trySend(it) }
        addListener(listener)
        awaitClose { removeListener(listener) }
    }

/** Plays the folder's songs from [startIndex] as music, without any YouTube radio after them. */
fun PlayerConnection.playLocalMusic(
    queue: List<SongItem>,
    startIndex: Int,
    shuffle: Boolean,
) {
    if (queue.isEmpty()) return
    playQueue(songs = queue, startIndex = startIndex.coerceIn(queue.indices), finite = true, shuffleModeEnabled = shuffle)
}

/** A song of the phone: its cover (or a note), title, artist and length. */
@Composable
private fun LocalSongRow(
    song: SongItem,
    onClick: () -> Unit,
) {
    val playing =
        LocalPlayerConnection.current
            ?.currentSong
            ?.collectAsState()
            ?.value
            ?.id == song.id
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (playing) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
        ) {
            if (song.thumbnail == null) {
                Icon(MetrolistIcons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                AsyncImage(
                    url = song.thumbnail,
                    contentDescription = song.title,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artists.joinToString { it.name },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song.duration?.let { seconds ->
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatClock(seconds * 1000),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The library tile that opens the phone's music. */
@Composable
fun wakanLocalMusicTile() =
    LibraryAutoPlaylist(
        WakanLocalVideos.MUSIC_LIBRARY_TILE,
        stringResource(Res.string.wakan_local_music_title),
        stringResource(Res.string.wakan_local_music_desc),
        MetrolistIcons.Rounded.MusicNote,
    )

/** The library tile that opens the phone's videos. */
@Composable
fun wakanLocalVideosTile() =
    LibraryAutoPlaylist(
        WakanLocalVideos.LIBRARY_TILE,
        stringResource(Res.string.wakan_local_videos_title),
        stringResource(Res.string.wakan_local_videos_desc),
        MetrolistIcons.Filled.Movie,
    )
