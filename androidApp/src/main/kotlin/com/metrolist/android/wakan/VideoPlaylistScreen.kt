/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_play_all
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanVideoRepository
import org.jetbrains.compose.resources.stringResource

class VideoPlaylistViewModel(
    playlistId: String,
) : ViewModel() {
    // A playlist's own videos stay listed, even from a channel hidden in the feeds.
    val feed = WakanFeedLoader(viewModelScope, skipHiddenChannels = false) { WakanVideoRepository.playlist(playlistId, it) }
}

/** One of the account's playlists (or Watch later, or the liked videos), played in its own order. */
@Composable
fun VideoPlaylistScreen(
    playlistId: String,
    title: String,
    onNavigateBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenShorts: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    viewModel: VideoPlaylistViewModel = viewModel(key = "wakan-playlist-$playlistId") { VideoPlaylistViewModel(playlistId) },
) {
    val playerConnection = LocalPlayerConnection.current
    LaunchedEffect(viewModel) { viewModel.feed.loadIfNeeded() }

    // From the tapped video on, the playlist's videos follow in its order, as on YouTube, pages not
    // loaded yet included.
    fun playFrom(index: Int) {
        val videos = viewModel.feed.videos
        val video = videos.getOrNull(index) ?: return
        playerConnection?.playVideos(videos, index, viewModel.feed.continuation?.let { WakanPlaylistPages(playlistId, it) })
        onOpenVideo(video.id)
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The remote has its own Back: on a TV, OK on a first-focused arrow would just close the page.
            val onTv = LocalIsTv.current
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusProperties { canFocus = !onTv }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        WakanFeedList(
            loader = viewModel.feed,
            onVideoClick = { video -> playFrom(viewModel.feed.videos.indexOfFirst { it.id == video.id }) },
            onShortClick = { short ->
                WakanShortsSession.shorts = viewModel.feed.shorts
                onOpenShorts(short.id)
            },
            onChannelClick = onOpenChannel,
            header = {
                if (viewModel.feed.videos.isNotEmpty()) {
                    item(key = "play-all") {
                        Button(onClick = { playFrom(0) }, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Icon(MetrolistIcons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.wakan_play_all))
                        }
                    }
                }
            },
        )
    }
}
