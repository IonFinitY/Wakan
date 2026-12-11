/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import com.metrolist.android.playback.MusicService
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What follows playback rather than a screen: started once with the app, so it goes on while the
 * activity is closed and the music service keeps playing (resume points, the computer's sound, smart
 * shuffle, autoplay, the videos' own speed).
 */
object WakanPlaybackFollowers {
    private var started = false

    fun start(
        context: Context,
        scope: CoroutineScope,
        playerConnection: () -> PlayerConnection,
    ) {
        if (started) return
        started = true
        val app = context.applicationContext
        // On the main thread, as the player is driven, but dispatched: a seek by hand is applied before
        // the progress follower reads the new position.
        scope.launch(Dispatchers.Main) {
            // Only once the service runs: the connection reads the saved playback state as it is created.
            MusicService.running.first { it }
            val connection = playerConnection()
            launch { followVideoProgress(app, connection) }
            launch { followVideoSpeed(connection) }
            launch { followSmartShuffle(app, connection) }
            launch { WakanVideoAutoplay.follow(connection) }
        }
        scope.launch(Dispatchers.Main) { followPc(playerConnection) }
    }
}

/**
 * YouTube and phone videos play in the music player, so their speed is kept apart from the music tempo
 * saved in the settings: a video after music starts at normal speed, the speed chosen lasts from video
 * to video, and music after a video gets its own tempo back. Decided by what plays, not by the screens,
 * so a talk left playing at 1.5× keeps its speed when the user goes elsewhere.
 */
private suspend fun followVideoSpeed(connection: PlayerConnection) {
    // Unknown at first: a video restored at start plays at the music tempo the player was given.
    var wasVideo: Boolean? = null
    connection.currentSong
        .map { song -> song?.let { withContext(Dispatchers.IO) { WakanPlaybackStart.isVideo(it) } } == true }
        .distinctUntilChanged()
        .collect { isVideo ->
            when {
                isVideo && wasVideo != true -> connection.setPlaybackSpeedFromRemote(1f)
                !isVideo && wasVideo == true -> connection.setPlaybackSpeedFromRemote(Settings.shared.playbackSpeed)
            }
            wasVideo = isVideo
        }
}
