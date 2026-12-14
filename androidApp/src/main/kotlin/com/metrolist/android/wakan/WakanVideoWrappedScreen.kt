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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_duration_hours_minutes
import com.metrolist.shared.generated.resources.wakan_duration_minutes
import com.metrolist.shared.generated.resources.wakan_video_wrapped_channel_videos
import com.metrolist.shared.generated.resources.wakan_video_wrapped_channels
import com.metrolist.shared.generated.resources.wakan_video_wrapped_empty
import com.metrolist.shared.generated.resources.wakan_video_wrapped_entry
import com.metrolist.shared.generated.resources.wakan_video_wrapped_entry_desc
import com.metrolist.shared.generated.resources.wakan_video_wrapped_note
import com.metrolist.shared.generated.resources.wakan_video_wrapped_peak_hour
import com.metrolist.shared.generated.resources.wakan_video_wrapped_peak_month
import com.metrolist.shared.generated.resources.wakan_video_wrapped_shorts
import com.metrolist.shared.generated.resources.wakan_video_wrapped_title
import com.metrolist.shared.generated.resources.wakan_video_wrapped_top_channels
import com.metrolist.shared.generated.resources.wakan_video_wrapped_top_videos
import com.metrolist.shared.generated.resources.wakan_video_wrapped_videos
import com.metrolist.shared.generated.resources.wakan_video_wrapped_watch_count
import com.metrolist.shared.generated.resources.wakan_video_wrapped_watch_time
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.WakanVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import java.time.Month
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

/** Wakan's colors, as in the app icon: violet, pink, orange. */
private val WakanGradient = Brush.linearGradient(listOf(Color(0xFF5C21B5), Color(0xFFDB2678), Color(0xFFFA9E0A)))

private fun currentYear() = Calendar.getInstance().get(Calendar.YEAR)

/** The entry card on the Videos home tab. */
@Composable
fun WakanVideoWrappedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(WakanGradient, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Column {
            Text(
                stringResource(Res.string.wakan_video_wrapped_entry, currentYear().toString()),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(Res.string.wakan_video_wrapped_entry_desc),
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** The videos Wrapped: this year's watch time, top channels and videos, kept apart from the music one. */
@Composable
fun WakanVideoWrappedScreen(
    onNavigateBack: () -> Unit,
    onOpenVideo: (WakanVideo) -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val year = currentYear()
    val wrapped by produceState<WakanVideoWrapped?>(null, year) {
        value = withContext(Dispatchers.IO) { WakanVideoHistory.wrapped(year) }
    }
    val bottomInset = LocalMiniPlayerBottomInset.current

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The remote has its own Back: on a TV, OK on a first-focused arrow would just close the page.
            val onTv = LocalIsTv.current
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusProperties { canFocus = !onTv }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
        }
        val data = wrapped
        when {
            data == null -> {
                WakanLoading()
            }

            data.totalWatchedMs <= 0 -> {
                WakanHero(year, null)
                WakanMessage(stringResource(Res.string.wakan_video_wrapped_empty))
            }

            else -> {
                LazyColumn(contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
                    item { WakanHero(year, data) }
                    item { WakanCounts(data) }
                    if (data.topChannels.isNotEmpty()) {
                        item { WakanSectionTitle(stringResource(Res.string.wakan_video_wrapped_top_channels)) }
                        itemsIndexed(data.topChannels) { index, channel ->
                            WakanRankRow(
                                rank = index + 1,
                                image = channel.avatar,
                                imageShape = CircleShape,
                                title = channel.name,
                                subtitle =
                                    formatWatchTime(channel.watchedMs) + " • " +
                                        pluralStringResource(Res.plurals.wakan_video_wrapped_channel_videos, channel.videoCount, channel.videoCount),
                                onClick = channel.id?.let { id -> { onOpenChannel(id) } },
                            )
                        }
                    }
                    if (data.topVideos.isNotEmpty()) {
                        item { WakanSectionTitle(stringResource(Res.string.wakan_video_wrapped_top_videos)) }
                        itemsIndexed(data.topVideos) { index, entry ->
                            WakanRankRow(
                                rank = index + 1,
                                image = entry.video.thumbnail,
                                imageShape = RoundedCornerShape(8.dp),
                                wideImage = true,
                                title = entry.video.title,
                                subtitle =
                                    listOfNotNull(
                                        entry.video.channelName,
                                        pluralStringResource(Res.plurals.wakan_video_wrapped_watch_count, entry.watchCount, entry.watchCount),
                                    ).joinToString(" • "),
                                onClick = { onOpenVideo(entry.video) },
                            )
                        }
                    }
                    item { WakanMoments(data) }
                    item {
                        Text(
                            stringResource(Res.string.wakan_video_wrapped_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WakanHero(
    year: Int,
    data: WakanVideoWrapped?,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .background(WakanGradient, RoundedCornerShape(28.dp))
            .padding(24.dp),
    ) {
        Text(
            stringResource(Res.string.wakan_video_wrapped_title, year.toString()),
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        if (data != null) {
            Spacer(Modifier.height(20.dp))
            Text(
                formatWatchTime(data.totalWatchedMs),
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.Black,
            )
            Text(
                stringResource(Res.string.wakan_video_wrapped_watch_time),
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun WakanCounts(data: WakanVideoWrapped) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WakanCount(data.videoCount, stringResource(Res.string.wakan_video_wrapped_videos), Modifier.weight(1f))
        WakanCount(data.shortCount, stringResource(Res.string.wakan_video_wrapped_shorts), Modifier.weight(1f))
        WakanCount(data.channelCount, stringResource(Res.string.wakan_video_wrapped_channels), Modifier.weight(1f))
    }
}

@Composable
private fun WakanCount(
    value: Int,
    label: String,
    modifier: Modifier,
) {
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WakanSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun WakanRankRow(
    rank: Int,
    image: String?,
    imageShape: Shape,
    title: String,
    subtitle: String,
    wideImage: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            rank.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(32.dp),
        )
        AsyncImage(
            url = image,
            shape = imageShape,
            modifier = if (wideImage) Modifier.width(96.dp).aspectRatio(16f / 9f) else Modifier.size(56.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WakanMoments(data: WakanVideoWrapped) {
    val lines =
        listOfNotNull(
            data.peakHour?.let { stringResource(Res.string.wakan_video_wrapped_peak_hour, it) },
            data.peakMonth?.let { month ->
                val name = Month.of(month + 1).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
                stringResource(Res.string.wakan_video_wrapped_peak_month, name)
            },
        )
    if (lines.isEmpty()) return
    Surface(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 24.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            lines.forEach { Text(it, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun formatWatchTime(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) {
        stringResource(Res.string.wakan_duration_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    } else {
        stringResource(Res.string.wakan_duration_minutes, minutes.toInt())
    }
}
