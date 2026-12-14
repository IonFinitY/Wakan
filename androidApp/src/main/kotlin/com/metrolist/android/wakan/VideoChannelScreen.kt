/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_action_failed
import com.metrolist.shared.generated.resources.wakan_channel_hidden
import com.metrolist.shared.generated.resources.wakan_channel_shown
import com.metrolist.shared.generated.resources.wakan_hide_channel
import com.metrolist.shared.generated.resources.wakan_show_channel
import com.metrolist.shared.generated.resources.wakan_subscribe
import com.metrolist.shared.generated.resources.wakan_subscribed
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanChannelPage
import com.metrolist.shared.wakan.WakanVideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

class VideoChannelViewModel(
    private val channelId: String,
) : ViewModel() {
    var header by mutableStateOf<WakanChannelPage?>(null)
        private set

    /** Whether the user hid this channel from the feeds; its own page always lists its videos. */
    var hidden by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch { hidden = withContext(Dispatchers.IO) { WakanVideoHistory.isChannelHidden(channelId) } }
    }

    fun changeHidden(hide: Boolean) {
        hidden = hide
        if (hide) WakanVideoHistory.hideChannel(channelId, header?.title) else WakanVideoHistory.unhideChannel(channelId)
    }

    val feed =
        WakanFeedLoader(viewModelScope, skipHiddenChannels = false) { continuation ->
            if (continuation == null) {
                WakanVideoRepository.channel(channelId).also { header = it }.page
            } else {
                WakanVideoRepository.channelContinuation(continuation)
            }
        }

    fun setSubscribed(
        subscribed: Boolean,
        onFailure: () -> Unit,
    ) {
        val before = header ?: return
        header = before.copy(subscribed = subscribed)
        viewModelScope.launch {
            if (!WakanVideoRepository.setSubscribed(channelId, subscribed)) {
                header = before
                onFailure()
            }
        }
    }
}

@Composable
fun VideoChannelScreen(
    channelId: String,
    onNavigateBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenShorts: (String) -> Unit,
    viewModel: VideoChannelViewModel = viewModel(key = "wakan-channel-$channelId") { VideoChannelViewModel(channelId) },
) {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    val actionFailed = stringResource(Res.string.wakan_action_failed)
    LaunchedEffect(viewModel) { viewModel.feed.loadIfNeeded() }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The remote has its own Back: on a TV, OK on a first-focused arrow would just close the page.
            val onTv = LocalIsTv.current
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusProperties { canFocus = !onTv }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(
                text = viewModel.header?.title.orEmpty(),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        WakanFeedList(
            loader = viewModel.feed,
            onVideoClick = { video ->
                playerConnection?.playVideos(listOf(video))
                onOpenVideo(video.id)
            },
            onShortClick = { short ->
                WakanShortsSession.shorts = viewModel.feed.shorts
                onOpenShorts(short.id)
            },
            onChannelClick = {},
            header = {
                val header = viewModel.header ?: return@WakanFeedList
                item(key = "channel-header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    ) {
                        AsyncImage(url = header.avatar, shape = CircleShape, modifier = Modifier.size(72.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = header.title.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            header.subtitle?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        val subscribed = header.subscribed
                        if (subscribed != null) {
                            WakanSubscribeButton(
                                subscribed = subscribed,
                                subscribeLabel = stringResource(Res.string.wakan_subscribe),
                                subscribedLabel = stringResource(Res.string.wakan_subscribed),
                                channelName = header.title,
                                onClick = {
                                    viewModel.setSubscribed(!subscribed) {
                                        Toast.makeText(context, actionFailed, Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        }
                    }
                }
                item(key = "channel-hide") {
                    val hidden = viewModel.hidden
                    val message = stringResource(if (hidden) Res.string.wakan_channel_shown else Res.string.wakan_channel_hidden)
                    TextButton(
                        onClick = {
                            viewModel.changeHidden(!hidden)
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Icon(MetrolistIcons.Outlined.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (hidden) Res.string.wakan_show_channel else Res.string.wakan_hide_channel))
                    }
                }
            },
        )
    }
}
