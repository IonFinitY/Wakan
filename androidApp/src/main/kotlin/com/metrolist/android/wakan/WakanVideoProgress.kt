/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_resumed_at
import com.metrolist.shared.utils.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

private const val TICK_MS = 2_000L
private const val SAVE_EVERY_TICKS = 3

/** Only a video still near its start is moved to where it was left. */
private const val RESUME_ONLY_BEFORE_MS = 10_000L
private const val RESUME_TICK_MS = 500L
private const val RESUME_TOLERANCE_MS = 3_000L
private const val MAX_RESUME_ATTEMPTS = 6

/** When the user last moved through a video by hand, so a resume never fights them. */
internal object WakanUserSeek {
    private val last = MutableStateFlow(0L)

    /** Changes with each move by hand, so where the video was left is saved at once. */
    val moves: StateFlow<Long> = last.asStateFlow()

    val atMs: Long get() = last.value

    fun record() {
        last.value = SystemClock.elapsedRealtime()
    }
}

/**
 * Follows whatever plays, for as long as playback lives (see [WakanPlaybackFollowers]): remembers
 * where each Wakan video was left, and when one starts again, picks it up from there (like YouTube).
 */
internal suspend fun followVideoProgress(
    context: Context,
    playerConnection: PlayerConnection,
) {
    var lastId: String? = null
    var lastPositionMs = 0L
    var lastDurationMs = 0L
    var resumeChecked = false
    // Where the video must go back to, until the player has really got there.
    var resumeTarget: Long? = null
    var resumeAttempts = 0
    var resumeStartedAt = 0L
    var ticks = 0
    var wasPlaying = false
    var seenSeek = WakanUserSeek.atMs
    while (true) {
        val id = playerConnection.currentSong.value?.id
        if (id != lastId) {
            val previous = lastId
            if (previous != null && lastDurationMs > 0) {
                val (position, duration) = lastPositionMs to lastDurationMs
                withContext(Dispatchers.IO) { WakanVideoHistory.saveProgress(previous, position, duration) }
            }
            WakanVideoHistory.clearForgotten()
            lastId = id
            lastPositionMs = 0L
            lastDurationMs = 0L
            resumeChecked = false
            resumeTarget = null
            resumeAttempts = 0
            wasPlaying = false
            // Filed as a Wakan video only now that it plays, not when it was merely queued.
            val song = playerConnection.currentSong.value
            if (id != null && song?.isWakanVideo == true) WakanVideoHistory.markPlaying(id)
        }
        val isVideo =
            id != null && (WakanLocalVideos.isLocalVideoId(id) || withContext(Dispatchers.IO) { WakanVideoHistory.isWakanVideo(id) })
        val durationMs = playerConnection.duration.value
        val playing = playerConnection.isPlaying.value
        val seekMoved = WakanUserSeek.atMs != seenSeek
        seenSeek = WakanUserSeek.atMs
        // Only once the new video really plays: before that, the duration may still be the last
        // song's and a seek is lost when the player starts the stream from zero.
        if (isVideo && id != null && durationMs > 0 && playing) {
            val positionMs = playerConnection.currentPositionMs()
            val target = resumeTarget
            when {
                !resumeChecked -> {
                    resumeChecked = true
                    val resumeAt = withContext(Dispatchers.IO) { WakanVideoHistory.resumePositionMs(id) }
                    if (resumeAt != null && positionMs < RESUME_ONLY_BEFORE_MS && resumeAt < durationMs) {
                        resumeTarget = resumeAt
                        resumeStartedAt = SystemClock.elapsedRealtime()
                        playerConnection.seekTo(resumeAt)
                        Toast
                            .makeText(
                                context,
                                getString(Res.string.wakan_resumed_at, formatDuration(resumeAt)),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                }

                target != null -> {
                    // A lost seek leaves the video near its start; anywhere else, the user moved it.
                    val userMoved = WakanUserSeek.atMs > resumeStartedAt || positionMs > RESUME_ONLY_BEFORE_MS + RESUME_TOLERANCE_MS
                    if (positionMs >= target - RESUME_TOLERANCE_MS || userMoved || resumeAttempts >= MAX_RESUME_ATTEMPTS) {
                        resumeTarget = null
                    } else {
                        resumeAttempts++
                        playerConnection.seekTo(target)
                    }
                }

                else -> {
                    lastPositionMs = positionMs
                    lastDurationMs = durationMs
                    if (++ticks % SAVE_EVERY_TICKS == 0 || seekMoved) {
                        withContext(Dispatchers.IO) { WakanVideoHistory.saveProgress(id, positionMs, durationMs) }
                    }
                }
            }
        } else if (isVideo && id != null && durationMs > 0 && resumeChecked && resumeTarget == null && (wasPlaying || seekMoved)) {
            // Just paused, or moved while paused: saved now, the app may be closed before it plays again.
            val positionMs = playerConnection.currentPositionMs()
            lastPositionMs = positionMs
            lastDurationMs = durationMs
            withContext(Dispatchers.IO) { WakanVideoHistory.saveProgress(id, positionMs, durationMs) }
        }
        wasPlaying = playing
        if (!playing && resumeTarget == null) {
            // Nothing moves while paused: wait for play, another item or a move by hand, not a timer.
            val waitingId = id
            val waitingSeek = seenSeek
            merge(
                playerConnection.isPlaying.filter { it }.map { },
                playerConnection.currentSong.filter { it?.id != waitingId }.map { },
                WakanUserSeek.moves.filter { it != waitingSeek }.map { },
            ).first()
        } else {
            delay(if (resumeTarget != null || !resumeChecked) RESUME_TICK_MS else TICK_MS)
        }
    }
}
