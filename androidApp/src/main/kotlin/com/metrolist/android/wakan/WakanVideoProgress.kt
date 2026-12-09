/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_resumed_at
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    @Volatile
    var atMs: Long = 0L
        private set

    fun record() {
        atMs = SystemClock.elapsedRealtime()
    }
}

/**
 * Follows whatever plays, for as long as the app is open: remembers where each Wakan video was
 * left, and when one starts again, picks it up from there (like YouTube).
 */
@Composable
fun WakanVideoProgressEffect(playerConnection: PlayerConnection) {
    val context = LocalContext.current
    LaunchedEffect(playerConnection) {
        var lastId: String? = null
        var lastPositionMs = 0L
        var lastDurationMs = 0L
        var resumeChecked = false
        // Where the video must go back to, until the player has really got there.
        var resumeTarget: Long? = null
        var resumeAttempts = 0
        var resumeStartedAt = 0L
        var ticks = 0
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
                // Filed as a Wakan video only now that it plays, not when it was merely queued.
                val song = playerConnection.currentSong.value
                if (id != null && song?.isWakanVideo == true) WakanVideoHistory.markPlaying(id)
            }
            val isVideo =
                id != null && (WakanLocalVideos.isLocalVideoId(id) || withContext(Dispatchers.IO) { WakanVideoHistory.isWakanVideo(id) })
            val durationMs = playerConnection.duration.value
            // Only once the new video really plays: before that, the duration may still be the last
            // song's and a seek is lost when the player starts the stream from zero.
            if (isVideo && id != null && durationMs > 0 && playerConnection.isPlaying.value) {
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
                                    getString(Res.string.wakan_resumed_at, formatClock(resumeAt)),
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
                        if (++ticks % SAVE_EVERY_TICKS == 0) {
                            withContext(Dispatchers.IO) { WakanVideoHistory.saveProgress(id, positionMs, durationMs) }
                        }
                    }
                }
            }
            delay(if (resumeTarget != null || !resumeChecked) RESUME_TICK_MS else TICK_MS)
        }
    }
}

internal fun formatClock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
