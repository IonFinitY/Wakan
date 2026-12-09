/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_smart_shuffle_on
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isNonMusicalVideo
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.wakan.WakanLocalIds
import com.metrolist.shared.wakan.WakanSmartShuffle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/** One suggestion after this many of the user's own songs, as Spotify does. */
private const val OWN_SONGS_PER_SUGGESTION = 3
private const val RADIO_CANDIDATES = 15

/**
 * Runs smart shuffle for as long as the app is open: while shuffle and smart shuffle are both on,
 * puts a song recommended from what is playing right after every few of the queue's own songs.
 */
@Composable
fun WakanSmartShuffleEffect(playerConnection: PlayerConnection) {
    val context = LocalContext.current
    LaunchedEffect(playerConnection) {
        launch {
            // Starts from the current state: a recreated activity must not announce it again.
            var wasOn = WakanSmartShuffle.enabled.value
            WakanSmartShuffle.enabled.collect { on ->
                if (on && !wasOn) Toast.makeText(context, getString(Res.string.wakan_smart_shuffle_on), Toast.LENGTH_LONG).show()
                wasOn = on
            }
        }
        // Songs this session slipped in, so they never count as the user's own and are not suggested twice.
        val suggested = mutableSetOf<String>()
        val radioCache = mutableMapOf<String, List<SongItem>>()
        var ownSinceSuggestion = 0
        combine(
            WakanSmartShuffle.enabled,
            playerConnection.shuffleModeEnabled,
            playerConnection.currentSong,
        ) { smart, shuffled, song -> Triple(smart && shuffled, song, smart) }
            .distinctUntilChanged { old, new -> old.first == new.first && old.second?.id == new.second?.id }
            .collect { (active, song, smart) ->
                if (!active || song == null) {
                    // Shuffle turned off by any means ends smart shuffle too.
                    if (smart && !playerConnection.shuffleModeEnabled.value) WakanSmartShuffle.onShuffleTap(shuffleOn = false)
                    ownSinceSuggestion = OWN_SONGS_PER_SUGGESTION
                    return@collect
                }
                // The phone's own songs have nothing YouTube can suggest from, and their address must never reach it.
                if (WakanLocalIds.isLocal(song.id)) {
                    ownSinceSuggestion = 0
                    return@collect
                }
                if (song.id in suggested || withContext(Dispatchers.IO) { WakanVideoHistory.isWakanVideo(song.id) }) {
                    ownSinceSuggestion = 0
                    return@collect
                }
                ownSinceSuggestion++
                if (ownSinceSuggestion < OWN_SONGS_PER_SUGGESTION) return@collect
                val queued = playerConnection.queueSnapshot.value.displayedItems.mapTo(mutableSetOf()) { it.id }
                val pick =
                    try {
                        val radio =
                            radioCache.getOrPut(song.id) {
                                withContext(Dispatchers.IO) { GlobalYouTubeRepository.instance.startRadio(song.id) }
                                    .filter { !it.isNonMusicalVideo && !it.isPodcast && !it.isUnavailable }
                                    .take(RADIO_CANDIDATES)
                            }
                        radio.filter { it.id != song.id && it.id !in queued && it.id !in suggested }.randomOrNull()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                if (pick != null && WakanSmartShuffle.enabled.value && playerConnection.shuffleModeEnabled.value) {
                    suggested += pick.id
                    playerConnection.playNext(pick)
                    ownSinceSuggestion = 0
                }
            }
    }
}
