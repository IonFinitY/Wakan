/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.desktop.wakan

import com.metrolist.desktop.state.app.AppState
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_smart_shuffle_on
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isNonMusicalVideo
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.wakan.WakanLocalIds
import com.metrolist.shared.wakan.WakanSmartShuffle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/** One suggestion after this many of the user's own songs, as Spotify does. */
private const val OWN_SONGS_PER_SUGGESTION = 3
private const val RADIO_CANDIDATES = 15

/** Songs remembered as just played: enough for a few Previous, never a whole pass of a looping queue. */
private const val RECENT_SONGS = 10

/**
 * The PC's smart shuffle, as the phone's: while shuffle and smart shuffle are both on, puts a song recommended
 * from what is playing right after every few of the queue's own songs.
 */
internal suspend fun followSmartShuffle(controller: PlaybackController) {
    coroutineScope {
        launch {
            // Starts from the current state: only a change is announced.
            var wasOn = WakanSmartShuffle.enabled.value
            WakanSmartShuffle.enabled.collect { on ->
                if (on && !wasOn) AppState.snackbarHostState.showSnackbar(getString(Res.string.wakan_smart_shuffle_on))
                wasOn = on
            }
        }
        // Songs this session slipped in, so they never count as the user's own and are not suggested twice.
        val suggested = mutableSetOf<String>()
        val radioCache = mutableMapOf<String, List<SongItem>>()
        // Songs just counted: going back with Previous replays them, and a replay must neither count again nor
        // bring a suggestion, or suggestions bunch up. Only the last few: once the queue loops (repeat-all, a short
        // list), its songs count again and suggestions keep coming.
        val recentlyPlayed = ArrayDeque<String>()
        var ownSinceSuggestion = 0
        combine(WakanSmartShuffle.enabled, controller.state) { smart, state -> Triple(smart && state.isShuffled, state.currentSong, smart) }
            .distinctUntilChanged { old, new -> old.first == new.first && old.second?.id == new.second?.id }
            .collect { (active, song, smart) ->
                if (!active || song == null) {
                    // Shuffle turned off by any means ends smart shuffle too.
                    if (smart && !controller.state.value.isShuffled) WakanSmartShuffle.onShuffleTap(shuffleOn = false)
                    // A gap between two songs (song briefly null) must not bring the next suggestion forward.
                    if (!active) {
                        ownSinceSuggestion = OWN_SONGS_PER_SUGGESTION
                        recentlyPlayed.clear()
                    }
                    return@collect
                }
                // Shorter than the queue, so a song comes back as new on the next pass of the loop.
                val window = (controller.state.value.queue.size - 1).coerceIn(1, RECENT_SONGS)
                if (song.id in recentlyPlayed.takeLast(window)) return@collect
                recentlyPlayed.addLast(song.id)
                if (recentlyPlayed.size > RECENT_SONGS) recentlyPlayed.removeFirst()
                if (WakanLocalIds.isLocal(song.id) || song.id in suggested) {
                    ownSinceSuggestion = 0
                    return@collect
                }
                ownSinceSuggestion++
                if (ownSinceSuggestion < OWN_SONGS_PER_SUGGESTION) return@collect
                val queued = controller.state.value.queue.mapTo(mutableSetOf()) { it.id }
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
                if (pick != null && WakanSmartShuffle.enabled.value && controller.state.value.isShuffled) {
                    suggested += pick.id
                    controller.playNext(listOf(pick))
                    ownSinceSuggestion = 0
                }
            }
    }
}
