/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.unsubscribe
import com.metrolist.shared.generated.resources.wakan_live
import com.metrolist.shared.generated.resources.wakan_retry
import com.metrolist.shared.generated.resources.wakan_shorts
import com.metrolist.shared.generated.resources.wakan_unsubscribe_confirm
import com.metrolist.shared.generated.resources.wakan_unsubscribe_confirm_channel
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.WakanVideo
import org.jetbrains.compose.resources.stringResource

/** Full-width card like YouTube's home feed: 16:9 thumbnail, then avatar, title and details. */
@Composable
fun WakanVideoCard(
    video: WakanVideo,
    onClick: () -> Unit,
    onChannelClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    // With a remote the card is one stop: its channel is reached from the video's page, not through two more
    // stops inside each card.
    val channelFocusable = !LocalIsTv.current
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(bottom = 16.dp),
    ) {
        VideoThumbnail(video, Modifier.fillMaxWidth().padding(horizontal = 12.dp), badge)
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp)) {
            if (video.channelAvatar != null) {
                AsyncImage(
                    url = video.channelAvatar,
                    shape = CircleShape,
                    modifier =
                        Modifier
                            .size(36.dp)
                            .focusProperties { canFocus = channelFocusable }
                            .clickable(enabled = video.channelId != null && onChannelClick != null) {
                                video.channelId?.let { onChannelClick?.invoke(it) }
                            },
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(video.channelName, video.metadata).joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.focusProperties { canFocus = channelFocusable }.clickable(
                                enabled = video.channelId != null && onChannelClick != null,
                            ) {
                                video.channelId?.let { onChannelClick?.invoke(it) }
                            },
                    )
                }
            }
        }
    }
}

/** Compact row for "up next" lists: small thumbnail on the left, text on the right. */
@Composable
fun WakanVideoRow(
    video: WakanVideo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .tvFocusHighlight(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        VideoThumbnail(video, Modifier.width(168.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            listOfNotNull(video.channelName, video.metadata).forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VideoThumbnail(
    video: WakanVideo,
    modifier: Modifier = Modifier,
    typeBadge: String? = null,
) {
    Box(modifier.aspectRatio(16f / 9f)) {
        AsyncImage(
            url = video.thumbnail,
            contentDescription = video.title,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxSize(),
        )
        // What it is, in the app's search where music and TV are listed too.
        if (typeBadge != null) WakanTypeBadge(typeBadge, WakanBadgeTone.VIDEO, Modifier.align(Alignment.TopStart).padding(6.dp))
        val badge = if (video.isLive) stringResource(Res.string.wakan_live) else video.durationText
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(
                            if (video.isLive) Color(0xFFCC0000) else Color.Black.copy(alpha = 0.75f),
                            RoundedCornerShape(4.dp),
                        ).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

/** One Short as a vertical thumbnail with its title and view count. */
@Composable
fun WakanShortTile(
    short: WakanVideo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        AsyncImage(
            url = short.thumbnail,
            contentDescription = short.title,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().aspectRatio(9f / 16f),
        )
        Text(
            text = short.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        short.metadata?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Horizontal shelf of vertical Short thumbnails, as on YouTube's home page. */
fun LazyListScope.wakanShortsShelf(
    shorts: List<WakanVideo>,
    onShortClick: (WakanVideo) -> Unit,
) {
    if (shorts.isEmpty()) return
    item(key = "shorts-shelf-${shorts.first().id}") {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(
                text = stringResource(Res.string.wakan_shorts),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shorts, key = { it.id }) { short ->
                    WakanShortTile(short, onClick = { onShortClick(short) }, modifier = Modifier.width(150.dp))
                }
            }
        }
    }
}

@Composable
fun WakanLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun WakanMessage(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(50))) { Text(actionLabel) }
        }
    }
}

@Composable
fun WakanRetry(
    text: String,
    onRetry: () -> Unit,
) {
    WakanMessage(text = text, actionLabel = stringResource(Res.string.wakan_retry), onAction = onRetry)
}

@Composable
fun WakanSubscribeButton(
    subscribed: Boolean,
    subscribeLabel: String,
    subscribedLabel: String,
    /** Named in the question asked before unsubscribing: one tap on "Subscribed" must not drop the channel. */
    channelName: String?,
    onClick: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            text = {
                Text(
                    if (channelName.isNullOrBlank()) {
                        stringResource(Res.string.wakan_unsubscribe_confirm_channel)
                    } else {
                        stringResource(Res.string.wakan_unsubscribe_confirm, channelName)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onClick()
                }) { Text(stringResource(Res.string.unsubscribe)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    if (subscribed) {
        FilledTonalButton(onClick = { confirming = true }) { Text(subscribedLabel) }
    } else {
        Button(onClick = onClick) { Text(subscribeLabel) }
    }
}
