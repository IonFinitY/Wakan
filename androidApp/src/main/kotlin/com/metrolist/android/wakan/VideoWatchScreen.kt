/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.ui.player.MusicVideoSurface
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.enter_fullscreen
import com.metrolist.shared.generated.resources.share
import com.metrolist.shared.generated.resources.wakan_action_failed
import com.metrolist.shared.generated.resources.wakan_channel_hidden
import com.metrolist.shared.generated.resources.wakan_dislike
import com.metrolist.shared.generated.resources.wakan_hide_channel
import com.metrolist.shared.generated.resources.wakan_like
import com.metrolist.shared.generated.resources.wakan_load_error
import com.metrolist.shared.generated.resources.wakan_show_less
import com.metrolist.shared.generated.resources.wakan_show_more
import com.metrolist.shared.generated.resources.wakan_subscribe
import com.metrolist.shared.generated.resources.wakan_subscribed
import com.metrolist.shared.generated.resources.wakan_up_next
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.LocalWakanTvFocusMemory
import com.metrolist.shared.wakan.WakanLikeStatus
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.WakanVideoDetails
import com.metrolist.shared.wakan.WakanVideoRepository
import com.metrolist.shared.wakan.wakanTvFocusMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import timber.log.Timber

class VideoWatchViewModel : ViewModel() {
    val details = mutableStateMapOf<String, WakanVideoDetails>()
    val failed = mutableStateMapOf<String, Boolean>()
    private val loading = HashSet<String>()

    fun load(
        videoId: String,
        force: Boolean = false,
    ) {
        if (!force && (videoId in details || videoId in loading)) return
        loading += videoId
        failed.remove(videoId)
        viewModelScope.launch {
            try {
                for (attempt in 1..LOAD_ATTEMPTS) {
                    try {
                        details[videoId] = WakanVideoRepository.details(videoId)
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.tag("WakanVideos").w(e, "Watch page load failed, attempt $attempt")
                        // Quick swipes through the Shorts lose some requests that go through a moment later.
                        if (attempt == LOAD_ATTEMPTS) failed[videoId] = true else delay(attempt * RETRY_DELAY_MS)
                    }
                }
            } finally {
                loading -= videoId
            }
        }
    }

    /** Applies the change locally first, then reverts it if YouTube refuses. */
    fun setLikeStatus(
        videoId: String,
        status: WakanLikeStatus,
        onFailure: () -> Unit,
    ) {
        val before = details[videoId] ?: return
        details[videoId] = before.copy(likeStatus = status)
        viewModelScope.launch {
            if (!WakanVideoRepository.setLikeStatus(videoId, status)) {
                details[videoId] = before
                onFailure()
            }
        }
    }

    fun setSubscribed(
        videoId: String,
        subscribed: Boolean,
        onFailure: () -> Unit,
    ) {
        val before = details[videoId] ?: return
        val channelId = before.channelId ?: return
        details[videoId] = before.copy(subscribed = subscribed)
        viewModelScope.launch {
            if (!WakanVideoRepository.setSubscribed(channelId, subscribed)) {
                details[videoId] = before
                onFailure()
            }
        }
    }

    private companion object {
        const val LOAD_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 800L
    }
}

@Composable
fun VideoWatchScreen(
    videoId: String,
    onNavigateBack: () -> Unit,
    onOpenChannel: (String) -> Unit,
    viewModel: VideoWatchViewModel = viewModel { VideoWatchViewModel() },
) {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    val actionFailed = stringResource(Res.string.wakan_action_failed)
    val isConnected by (playerConnection?.isConnected ?: remember { MutableStateFlow(false) }).collectAsState()
    val currentSong by (playerConnection?.currentSong ?: remember { MutableStateFlow<SongItem?>(null) }).collectAsState()

    // The page follows the video actually playing, so autoplay and "up next" taps update it in place.
    val shownId = currentSong?.takeIf { it.isVideoSong }?.id ?: videoId
    LaunchedEffect(shownId) { viewModel.load(shownId) }
    val details = viewModel.details[shownId]

    WakanImmersiveScreen()
    WakanVideoScreenScope()

    val isTv = LocalIsTv.current
    val fullscreen = rememberWakanFullscreenState()
    BackHandler(enabled = fullscreen.isFullscreen) { fullscreen.exit() }
    // Kept across full screen and back: the brightness set by a swipe stays until the page closes.
    val swipes = rememberWakanSwipes()

    val surfaceContent: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            MusicVideoSurface(
                player = if (isConnected) playerConnection?.videoPlayer else null,
                artworkUrl = currentSong?.thumbnail,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
                fillContainer = fullscreen.isFullscreen,
                cropVideoToFill = false,
                showControls = false,
            )
            // On a TV's page the picture is a single stop that opens full screen: the controls are full screen's.
            if (playerConnection != null && (!isTv || fullscreen.isFullscreen)) {
                WakanVideoControls(
                    target = rememberConnectionVideoTarget(playerConnection),
                    swipes = swipes,
                    isFullscreen = fullscreen.isFullscreen,
                    onFullscreenClick = fullscreen::toggle,
                    title = details?.title ?: currentSong?.title,
                    channelName = details?.channelName,
                    modifier = Modifier.fillMaxSize(),
                    captionsVideoId = shownId,
                )
            }
        }
    }
    // One picture moved between the page and full screen, not a new one: no black flash, and the
    // controls keep their state.
    val latestSurface by rememberUpdatedState(surfaceContent)
    val surface = remember { movableContentOf { modifier: Modifier -> latestSurface(modifier) } }

    if (fullscreen.isFullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            surface(Modifier.fillMaxSize())
        }
        return
    }

    val onLike: (WakanVideoDetails, WakanLikeStatus) -> Unit = { shown, status ->
        viewModel.setLikeStatus(shown.videoId, status) { Toast.makeText(context, actionFailed, Toast.LENGTH_SHORT).show() }
    }
    val onSubscribe: (WakanVideoDetails, Boolean) -> Unit = { shown, subscribed ->
        viewModel.setSubscribed(shown.videoId, subscribed) { Toast.makeText(context, actionFailed, Toast.LENGTH_SHORT).show() }
    }

    if (isTv) {
        WakanTvWatchPage(
            details = details,
            failed = viewModel.failed[shownId] == true,
            onRetry = { viewModel.load(shownId, force = true) },
            surface = surface,
            onFullscreen = fullscreen::enter,
            onChannelClick = onOpenChannel,
            onLike = onLike,
            onSubscribe = onSubscribe,
            onPlay = { video ->
                playerConnection?.playVideos(listOf(video))
                fullscreen.enter()
            },
        )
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
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            when {
                details != null -> {
                    item(key = "info-$shownId") {
                        VideoInfo(
                            details = details,
                            onChannelClick = onOpenChannel,
                            onLike = { onLike(details, it) },
                            onSubscribe = { onSubscribe(details, it) },
                        )
                    }
                    if (details.related.isNotEmpty()) {
                        item(key = "up-next") {
                            Text(
                                text = stringResource(Res.string.wakan_up_next),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    items(details.related, key = { "related-${it.id}" }) { video ->
                        WakanVideoRow(
                            video = video,
                            onClick = { playerConnection?.playVideos(listOf(video)) },
                        )
                    }
                }

                viewModel.failed[shownId] == true -> {
                    item { WakanRetry(stringResource(Res.string.wakan_load_error)) { viewModel.load(shownId, force = true) } }
                }

                else -> {
                    item { WakanLoading() }
                }
            }
        }
    }
}

/**
 * The page under full screen, on a TV: the picture and what is known of the video on the left, what comes next on
 * the right, all within the screen. The picture is one stop: OK puts it back to full screen. Back leaves.
 */
@Composable
private fun WakanTvWatchPage(
    details: WakanVideoDetails?,
    failed: Boolean,
    onRetry: () -> Unit,
    surface: @Composable (Modifier) -> Unit,
    onFullscreen: () -> Unit,
    onChannelClick: (String) -> Unit,
    onLike: (WakanVideoDetails, WakanLikeStatus) -> Unit,
    onSubscribe: (WakanVideoDetails, Boolean) -> Unit,
    onPlay: (WakanVideo) -> Unit,
) {
    // Back from full screen, the remote lands on the picture, where it was.
    val pictureFocus = remember { FocusRequester() }
    val focusMemory = LocalWakanTvFocusMemory.current
    LaunchedEffect(pictureFocus) {
        // Back from a page opened here (the channel), the button that opened it takes the focus again.
        if (focusMemory?.restoring == true) {
            snapshotFlow { focusMemory.restoring }.first { !it }
            if (!focusMemory.missed) return@LaunchedEffect
        }
        repeat(TV_PICTURE_FOCUS_TRIES) {
            if (runCatching { pictureFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(TV_PICTURE_FOCUS_TRY_MS)
        }
    }
    Row(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 24.dp, top = 24.dp, end = 12.dp),
    ) {
        Column(Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .focusRequester(pictureFocus)
                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .clickable(onClick = onFullscreen),
            ) {
                surface(Modifier.fillMaxSize())
                Icon(
                    MetrolistIcons.Filled.Fullscreen,
                    contentDescription = stringResource(Res.string.enter_fullscreen),
                    tint = Color.White,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .padding(6.dp),
                )
            }
            when {
                details != null -> {
                    VideoInfo(
                        details = details,
                        onChannelClick = onChannelClick,
                        onLike = { onLike(details, it) },
                        onSubscribe = { onSubscribe(details, it) },
                    )
                }

                failed -> {
                    WakanRetry(stringResource(Res.string.wakan_load_error), onRetry = onRetry)
                }

                else -> {
                    WakanLoading()
                }
            }
        }
        LazyColumn(Modifier.weight(0.4f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 24.dp)) {
            val related = details?.related.orEmpty()
            if (related.isNotEmpty()) {
                item(key = "up-next") {
                    Text(
                        text = stringResource(Res.string.wakan_up_next),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    )
                }
            }
            items(related, key = { "related-${it.id}" }) { video -> WakanVideoRow(video = video, onClick = { onPlay(video) }) }
        }
    }
}

private const val TV_PICTURE_FOCUS_TRIES = 10
private const val TV_PICTURE_FOCUS_TRY_MS = 100L

@Composable
private fun VideoInfo(
    details: WakanVideoDetails,
    onChannelClick: (String) -> Unit,
    onLike: (WakanLikeStatus) -> Unit,
    onSubscribe: (Boolean) -> Unit,
) {
    var descriptionExpanded by rememberSaveable(details.videoId) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Text(
            text = details.title.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        val meta = listOfNotNull(details.viewCountText, details.dateText).joinToString(" • ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .weight(1f)
                        .wakanTvFocusMemory()
                        .clickable(enabled = details.channelId != null) { details.channelId?.let(onChannelClick) },
            ) {
                AsyncImage(url = details.channelAvatar, shape = CircleShape, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = details.channelName.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    details.subscriberCountText?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val subscribed = details.subscribed
            if (details.channelId != null && subscribed != null) {
                WakanSubscribeButton(
                    subscribed = subscribed,
                    subscribeLabel = stringResource(Res.string.wakan_subscribe),
                    subscribedLabel = stringResource(Res.string.wakan_subscribed),
                    channelName = details.channelName,
                    onClick = { onSubscribe(!subscribed) },
                )
            }
        }

        // Wrapped onto a second line when the screen is narrow: a chip cut at the edge looked broken.
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Like and dislike need a signed-in account; sharing and hiding a channel do not.
            if (details.likeStatus != null) {
                val liked = details.likeStatus == WakanLikeStatus.LIKE
                val disliked = details.likeStatus == WakanLikeStatus.DISLIKE
                FilterChip(
                    selected = liked,
                    onClick = { onLike(if (liked) WakanLikeStatus.INDIFFERENT else WakanLikeStatus.LIKE) },
                    // YouTube's own word ("J'aime") when it gives no count: the app's, in the app's language.
                    label = {
                        Text(details.likeCountText?.takeIf { text -> text.any(Char::isDigit) } ?: stringResource(Res.string.wakan_like))
                    },
                    leadingIcon = {
                        // No thumb-up glyph ships with Metrolist: the thumb-down one turned upside down.
                        Icon(
                            if (liked) MetrolistIcons.Filled.ThumbDown else MetrolistIcons.Outlined.ThumbDown,
                            contentDescription = stringResource(Res.string.wakan_like),
                            modifier = Modifier.rotate(180f),
                        )
                    },
                )
                FilterChip(
                    selected = disliked,
                    onClick = { onLike(if (disliked) WakanLikeStatus.INDIFFERENT else WakanLikeStatus.DISLIKE) },
                    label = { Text(stringResource(Res.string.wakan_dislike)) },
                    leadingIcon = {
                        Icon(
                            if (disliked) MetrolistIcons.Filled.ThumbDown else MetrolistIcons.Outlined.ThumbDown,
                            contentDescription = stringResource(Res.string.wakan_dislike),
                        )
                    },
                )
            }
            val context = LocalContext.current
            FilterChip(
                selected = false,
                onClick = { shareWakanVideo(context, details.videoId) },
                label = { Text(stringResource(Res.string.share)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.Share, contentDescription = null) },
            )
            val channelId = details.channelId
            if (channelId != null) {
                val hiddenMessage = stringResource(Res.string.wakan_channel_hidden)
                FilterChip(
                    selected = false,
                    onClick = {
                        WakanVideoHistory.hideChannel(channelId, details.channelName)
                        Toast.makeText(context, hiddenMessage, Toast.LENGTH_SHORT).show()
                    },
                    label = { Text(stringResource(Res.string.wakan_hide_channel)) },
                    leadingIcon = { Icon(MetrolistIcons.Outlined.Block, contentDescription = null) },
                )
            }
        }

        details.description?.takeIf { it.isNotBlank() }?.let { description ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
                    .clickable { descriptionExpanded = !descriptionExpanded }
                    .padding(12.dp),
            ) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(if (descriptionExpanded) Res.string.wakan_show_less else Res.string.wakan_show_more),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp))
    }
}
