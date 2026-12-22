/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_continue_watching_remove
import com.metrolist.shared.generated.resources.wakan_resume
import com.metrolist.shared.generated.resources.wakan_resume_left_hours
import com.metrolist.shared.generated.resources.wakan_resume_left_minutes
import com.metrolist.shared.generated.resources.wakan_type_phone
import com.metrolist.shared.generated.resources.wakan_type_tv_episode
import com.metrolist.shared.generated.resources.wakan_type_tv_film
import com.metrolist.shared.generated.resources.wakan_type_video
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.LocalNavigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.link.WakanTvSync
import com.metrolist.shared.wakan.WakanResume
import com.metrolist.shared.wakan.WakanResumeItem
import com.metrolist.shared.wakan.WakanResumeKind
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvResume
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvUpdater
import com.metrolist.shared.wakan.iptv.IptvVod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** Gathers what was started everywhere in the app: YouTube videos, phone videos, IPTV films and episodes. */
object WakanResumeSource {
    /** Blocking work on disk and in the IPTV lists: call off the main thread. */
    suspend fun load(context: Context): List<WakanResumeItem> {
        val started = WakanVideoHistory.started()
        val items =
            started.mapNotNull { row ->
                when {
                    row.video != null -> {
                        WakanResumeItem(
                            kind = WakanResumeKind.VIDEO,
                            id = row.id,
                            title = row.video.title,
                            subtitle = row.video.channelName,
                            image = row.video.thumbnail,
                            positionMs = row.positionMs,
                            durationMs = row.durationMs,
                            updatedAt = row.updatedAt,
                            video = row.video,
                        )
                    }

                    WakanLocalVideos.isLocalVideoId(row.id) -> {
                        phoneItem(context, row)
                    }

                    else -> {
                        null
                    }
                }
            } + tvItems()
        return WakanResume.merge(items, System.currentTimeMillis())
    }

    /** A video of the phone, if its file can still be read; a folder taken away or a file deleted hides it. */
    private fun phoneItem(
        context: Context,
        row: WakanStartedVideo,
    ): WakanResumeItem? =
        try {
            val uri = row.id.removePrefix(WakanLocalKind.VIDEO.idPrefix)
            val columns =
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                )
            context.contentResolver.query(uri.toUri(), columns, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val file =
                    WakanLocalVideo(
                        id = row.id,
                        uri = uri,
                        title = c.getString(0).orEmpty().substringBeforeLast('.'),
                        folderName = "",
                        sizeBytes = if (c.isNull(1)) 0 else c.getLong(1),
                        modifiedAt = if (c.isNull(2)) 0 else c.getLong(2),
                    )
                WakanResumeItem(
                    kind = WakanResumeKind.PHONE,
                    id = row.id,
                    title = file.title,
                    subtitle = null,
                    image = WakanLocalVideos.details(context, file).thumbnail,
                    positionMs = row.positionMs,
                    durationMs = row.durationMs,
                    updatedAt = row.updatedAt,
                )
            }
        } catch (_: Exception) {
            null
        }

    /** IPTV films and episodes, their posters from the lists already on the device (never downloaded for this). */
    private suspend fun tvItems(): List<WakanResumeItem> {
        val account = IptvAccounts.current() ?: return emptyList()
        IptvResume.dateUndated()
        val entries = IptvResume.entries()
        if (entries.isEmpty()) return emptyList()

        suspend fun posters(section: IptvSection): Map<Long, IptvShow> {
            val wanted = entries.any { it.episode == (section == IptvSection.SERIES) }
            if (!wanted || !IptvCatalogs.has(section)) return emptyMap()
            return try {
                val catalog = if (section == IptvSection.SERIES) IptvVod.series(account) else IptvVod.movies(account)
                catalog.shows.associateBy { it.id }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyMap()
            }
        }
        val films = posters(IptvSection.MOVIES)
        val series = posters(IptvSection.SERIES)
        return entries.mapNotNull { entry ->
            if (entry.episode) {
                // An episode saved by an older version kept nothing to show it by, until its series' sheet opens.
                val info = entry.info ?: return@mapNotNull null
                val show = entry.seriesId?.let { series[it] }
                WakanResumeItem(
                    kind = WakanResumeKind.TV_EPISODE,
                    id = entry.id.toString(),
                    title = info.title,
                    subtitle = null,
                    image = show?.poster,
                    positionMs = entry.positionMs,
                    durationMs = entry.durationMs,
                    updatedAt = entry.updatedAt,
                    extension = info.extension,
                    subtitles = info.subtitles,
                )
            } else {
                val show = films[entry.id]
                WakanResumeItem(
                    kind = WakanResumeKind.TV_FILM,
                    id = entry.id.toString(),
                    title = entry.info?.title ?: show?.title ?: return@mapNotNull null,
                    subtitle = show?.year?.toString(),
                    image = show?.poster,
                    positionMs = entry.positionMs,
                    durationMs = entry.durationMs,
                    updatedAt = entry.updatedAt,
                    extension = entry.info?.extension ?: show?.extension,
                    subtitles = entry.info?.subtitles,
                )
            }
        }
    }

    /** Takes [item] off the list: it starts from the beginning next time. Blocking. */
    fun forget(item: WakanResumeItem) {
        when (item.kind) {
            WakanResumeKind.VIDEO, WakanResumeKind.PHONE -> {
                WakanVideoHistory.forgetProgress(item.id)
            }

            WakanResumeKind.TV_FILM, WakanResumeKind.TV_EPISODE -> {
                item.id.toLongOrNull()?.let {
                    IptvResume.forget(
                        it,
                        item.kind == WakanResumeKind.TV_EPISODE,
                    )
                }
            }
        }
    }
}

/** The "Continue" list as a screen shows it: read again whenever something else plays or an item is taken off. */
@Stable
class WakanResumeState {
    var items by mutableStateOf<List<WakanResumeItem>>(emptyList())
        internal set
    internal var version by mutableIntStateOf(0)
}

/** Which part a "Continue" list belongs to: each part only takes up what it plays. */
enum class WakanResumePart(
    val kinds: Set<WakanResumeKind>,
) {
    VIDEOS(setOf(WakanResumeKind.VIDEO, WakanResumeKind.PHONE)),
    TV(setOf(WakanResumeKind.TV_FILM, WakanResumeKind.TV_EPISODE)),
    TV_FILMS(setOf(WakanResumeKind.TV_FILM)),
    TV_SERIES(setOf(WakanResumeKind.TV_EPISODE)),
}

@Composable
fun rememberWakanResume(part: WakanResumePart): WakanResumeState {
    val state = remember { WakanResumeState() }
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val currentId =
        playerConnection
            ?.currentSong
            ?.collectAsState()
            ?.value
            ?.id
    val iptvVersion by IptvUpdater.version.collectAsState()
    val shared by WakanTvSync.changes.collectAsState()
    LaunchedEffect(currentId, iptvVersion, state.version, shared) {
        state.items = withContext(Dispatchers.IO) { WakanResumeSource.load(context.applicationContext) }.filter { it.kind in part.kinds }
    }
    return state
}

/**
 * What this part started: a tap goes on from where it was left, the cross takes it off. The same row
 * on the Videos home and in the TV tab, each with its own things.
 */
fun LazyListScope.wakanResumeShelf(state: WakanResumeState) {
    if (state.items.isEmpty()) return
    item(key = "wakan-resume") { WakanResumeRow(state) }
}

@Composable
private fun WakanResumeRow(state: WakanResumeState) {
    val navigator = LocalNavigator.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val phoneLabel = stringResource(Res.string.wakan_type_phone)

    fun open(item: WakanResumeItem) {
        // Still the player's current item (only paused): queuing it again would start it over.
        val current = playerConnection?.resumeIfCurrent(item.id) == true
        when (item.kind) {
            // The player picks each video up where it was left (see followVideoProgress).
            WakanResumeKind.VIDEO -> {
                val video = item.video ?: return
                if (!current) playerConnection?.playVideos(listOf(video))
                navigator.navigate(Screen.VideoWatch(video.id))
            }

            WakanResumeKind.PHONE -> {
                if (!current) {
                    val file = WakanLocalVideo(item.id, item.id.removePrefix(WakanLocalKind.VIDEO.idPrefix), item.title, phoneLabel, 0, 0)
                    playerConnection?.playLocalVideos(
                        listOf(WakanLocalVideos.toSongItem(file, WakanLocalDetails(item.image, item.durationMs))),
                        0,
                    )
                }
                navigator.navigate(Screen.LocalVideoWatch)
            }

            WakanResumeKind.TV_FILM, WakanResumeKind.TV_EPISODE -> {
                val id = item.id.toLongOrNull() ?: return
                navigator.navigate(
                    Screen.TvVodPlayer(id, item.kind == WakanResumeKind.TV_EPISODE, item.extension, item.title, item.subtitles),
                )
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(
            text = stringResource(Res.string.wakan_resume),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.items, key = { it.key }) { item ->
                WakanResumeCard(
                    item = item,
                    onClick = { open(item) },
                    onRemove = {
                        state.items = state.items - item
                        scope.launch {
                            withContext(Dispatchers.IO) { WakanResumeSource.forget(item) }
                            state.version++
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun WakanResumeCard(
    item: WakanResumeItem,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val badge =
        stringResource(
            when (item.kind) {
                WakanResumeKind.VIDEO -> Res.string.wakan_type_video
                WakanResumeKind.PHONE -> Res.string.wakan_type_phone
                WakanResumeKind.TV_FILM -> Res.string.wakan_type_tv_film
                WakanResumeKind.TV_EPISODE -> Res.string.wakan_type_tv_episode
            },
        )
    // The cross sits on the card but is not inside it: with a remote, Up from the card goes to it, Down comes back.
    val cardFocus = remember { FocusRequester() }
    val removeFocus = remember { FocusRequester() }
    Box(Modifier.width(200.dp)) {
        WakanResumeCardBody(item, badge, onClick, Modifier.focusRequester(cardFocus).focusProperties { up = removeFocus })
        IconButton(
            onClick = onRemove,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(32.dp)
                    .focusRequester(removeFocus)
                    .focusProperties { down = cardFocus }
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .tvFocusHighlight(CircleShape),
        ) {
            Icon(
                MetrolistIcons.Filled.Close,
                contentDescription = stringResource(Res.string.wakan_continue_watching_remove),
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun WakanResumeCardBody(
    item: WakanResumeItem,
    badge: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .tvFocusHighlight(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(Color.Black),
        ) {
            when (item.kind) {
                // Posters stand upright: shown whole on black rather than cut to a strip.
                WakanResumeKind.TV_FILM, WakanResumeKind.TV_EPISODE -> {
                    if (item.image != null) {
                        TvImage(url = item.image, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(
                            item.title,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 3,
                            modifier = Modifier.align(Alignment.Center).padding(8.dp),
                        )
                    }
                }

                else -> {
                    AsyncImage(url = item.image, contentDescription = item.title, modifier = Modifier.fillMaxSize())
                }
            }
            WakanTypeBadge(badge, item.kind.tone, Modifier.align(Alignment.TopStart).padding(6.dp))
        }
        if (item.durationMs > 0) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
        }
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            // Off the card's rounded corners and the remote's outline, which are drawn over its edges.
            modifier = Modifier.padding(start = 8.dp, top = 6.dp, end = 8.dp),
        )
        val details = listOfNotNull(item.subtitle, item.durationMs.takeIf { it > 0 }?.let { remaining(item.remainingMs) })
        if (details.isNotEmpty()) {
            Text(
                details.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun remaining(ms: Long): String {
    val minutes = ((ms + 30_000) / 60_000).coerceAtLeast(1)
    return if (minutes >= 60) {
        stringResource(Res.string.wakan_resume_left_hours, (minutes / 60).toString(), (minutes % 60).toString().padStart(2, '0'))
    } else {
        stringResource(Res.string.wakan_resume_left_minutes, minutes.toString())
    }
}

private val WakanResumeKind.tone: WakanBadgeTone
    get() =
        when (this) {
            WakanResumeKind.VIDEO -> WakanBadgeTone.VIDEO
            WakanResumeKind.PHONE -> WakanBadgeTone.PHONE
            WakanResumeKind.TV_FILM, WakanResumeKind.TV_EPISODE -> WakanBadgeTone.TV
        }
