/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.db.daos.DatabaseDao
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_daylist_afternoon
import com.metrolist.shared.generated.resources.wakan_daylist_desc
import com.metrolist.shared.generated.resources.wakan_daylist_empty
import com.metrolist.shared.generated.resources.wakan_daylist_evening
import com.metrolist.shared.generated.resources.wakan_daylist_morning
import com.metrolist.shared.generated.resources.wakan_daylist_night
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isNonMusicalVideo
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.GlobalContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.LocalTime

/** Parts of the day, by local hour; the playlist follows the one the user is in now. */
enum class WakanDayPart(
    val label: StringResource,
    val hours: IntRange,
) {
    MORNING(Res.string.wakan_daylist_morning, 5..11),
    AFTERNOON(Res.string.wakan_daylist_afternoon, 12..17),
    EVENING(Res.string.wakan_daylist_evening, 18..22),
    NIGHT(Res.string.wakan_daylist_night, 23..23),
    ;

    fun contains(hour: Int) = if (this == NIGHT) hour >= 23 || hour < 5 else hour in hours

    companion object {
        fun of(hour: Int) = entries.first { it.contains(hour) }
    }
}

/**
 * Builds the "playlist of the moment", like Spotify's daylist: the songs the user plays at this
 * time of day (weekdays and weekends apart when there is enough history), mixed with a few
 * discoveries recommended from them.
 */
object WakanDaylist {
    private const val HISTORY_DAYS = 90L
    private const val FAVORITES = 25
    private const val MIN_FAVORITES = 5
    private const val SEEDS = 3
    private const val DISCOVERIES_PER_SEED = 5

    suspend fun build(now: Instant = Instant.now()): List<SongItem> =
        withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val local = now.atZone(zone)
            val part = WakanDayPart.of(local.hour)
            val weekend = local.dayOfWeek.isWeekend()
            val since = now.minusSeconds(HISTORY_DAYS * 86_400)
            val dao = GlobalContext.get().get<DatabaseDao>()
            val plays =
                dao
                    .events()
                    .first()
                    .filter { it.song.song.isEpisode.not() && !WakanVideoHistory.isWakanVideo(it.event.songId) }
                    .mapNotNull { entry ->
                        val at = Instant.ofEpochMilli(entry.event.timestamp.toInstant(TimeZone.UTC).toEpochMilliseconds())
                        if (at.isBefore(since)) return@mapNotNull null
                        val played = at.atZone(zone)
                        // Plays synced from the YouTube account only carry the day they were made on
                        // (its start, at midnight): their hour says nothing, so only local plays count for
                        // the time of day; all of them still count for the overall fallback below.
                        val hourKnown = entry.event.source == "LOCAL"
                        Triple(entry, hourKnown && part.contains(played.hour), played.dayOfWeek.isWeekend() == weekend)
                    }
            // Plays at this time of day, those on the same kind of day weighing more.
            val scores = mutableMapOf<String, Double>()
            val songs = mutableMapOf<String, SongItem>()
            plays.filter { it.second }.forEach { (entry, _, sameKindOfDay) ->
                val id = entry.event.songId
                scores[id] = (scores[id] ?: 0.0) + if (sameKindOfDay) 1.5 else 1.0
                songs.getOrPut(id) { entry.song.toSongItem() }
            }
            if (scores.size < MIN_FAVORITES) {
                // Too little history at this hour: fall back to the most played songs overall.
                plays.forEach { (entry, _, _) ->
                    val id = entry.event.songId
                    scores[id] = (scores[id] ?: 0.0) + 0.5
                    songs.getOrPut(id) { entry.song.toSongItem() }
                }
            }
            val favorites =
                scores.entries
                    .sortedByDescending { it.value }
                    .take(FAVORITES)
                    .mapNotNull { songs[it.key] }
                    .filter { !it.isUnavailable }
            if (favorites.isEmpty()) return@withContext emptyList()
            val known = favorites.mapTo(mutableSetOf()) { it.id }
            val discoveries =
                favorites.take(SEEDS).flatMap { seed ->
                    try {
                        GlobalYouTubeRepository.instance
                            .startRadio(seed.id)
                            .filter { !it.isNonMusicalVideo && !it.isPodcast && !it.isUnavailable && known.add(it.id) }
                            .take(DISCOVERIES_PER_SEED)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            // Two favorites, then one discovery, all in a fresh order each time.
            val own = favorites.shuffled().toMutableList()
            val found = discoveries.shuffled().toMutableList()
            buildList {
                while (own.isNotEmpty() || found.isNotEmpty()) {
                    repeat(2) { own.removeFirstOrNull()?.let(::add) }
                    found.removeFirstOrNull()?.let(::add)
                }
            }
        }

    private fun DayOfWeek.isWeekend() = this == DayOfWeek.SATURDAY || this == DayOfWeek.SUNDAY
}

/** The card at the top of the music home: tap to play the playlist of the moment. */
fun LazyListScope.wakanDaylistCard() {
    item(key = "wakan-daylist") { WakanDaylistCard() }
}

private val DaylistGradient = Brush.linearGradient(listOf(Color(0xFFDB2678), Color(0xFFFA9E0A)))

@Composable
private fun WakanDaylistCard() {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    // The card can stay on screen across hours: the part of the day is read again at each tap.
    var part by remember { mutableStateOf(WakanDayPart.of(LocalTime.now().hour)) }
    val title = stringResource(part.label)
    val empty = stringResource(Res.string.wakan_daylist_empty)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .tvFocusHighlight(RoundedCornerShape(24.dp))
            .background(DaylistGradient, RoundedCornerShape(24.dp))
            .clickable(enabled = !loading && playerConnection != null) {
                loading = true
                val now = Instant.now()
                val partNow = WakanDayPart.of(now.atZone(ZoneId.systemDefault()).hour)
                part = partNow
                scope.launch {
                    val songs =
                        try {
                            WakanDaylist.build(now)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                    loading = false
                    if (songs.isEmpty()) {
                        Toast.makeText(context, empty, Toast.LENGTH_LONG).show()
                    } else {
                        playerConnection?.playQueue(songs, queueTitle = getString(partNow.label))
                    }
                }
            }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                stringResource(Res.string.wakan_daylist_desc),
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.width(12.dp))
        if (loading) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
        } else {
            Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
    }
}
