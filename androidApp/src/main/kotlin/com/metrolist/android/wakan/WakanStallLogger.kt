/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.metrolist.shared.youtube.playback.PlaybackEventKind
import com.metrolist.shared.youtube.playback.PlaybackEventLog

/**
 * Writes every playback freeze (the player running out of data while it should be playing) and
 * every video quality change to the playback log, with what was going on at that moment.
 */
@OptIn(UnstableApi::class)
class WakanStallLogger(
    private val player: ExoPlayer,
    private val videoId: () -> String?,
) : AnalyticsListener {
    private var wasReady = false
    private var stallStartedAt = 0L
    private var stallDetails: Map<String, String> = emptyMap()
    private var bandwidthBps = 0L

    override fun onPlaybackStateChanged(
        eventTime: AnalyticsListener.EventTime,
        state: Int,
    ) {
        when (state) {
            Player.STATE_BUFFERING -> {
                if (wasReady && player.playWhenReady && stallStartedAt == 0L) {
                    stallStartedAt = SystemClock.elapsedRealtime()
                    stallDetails = snapshot()
                }
            }

            Player.STATE_READY -> {
                wasReady = true
                if (stallStartedAt != 0L) {
                    val lasted = SystemClock.elapsedRealtime() - stallStartedAt
                    PlaybackEventLog.warn(
                        PlaybackEventKind.PLAYER,
                        "Wakan stall: playback froze for ${lasted}ms.",
                        videoId = videoId(),
                        details = stallDetails + ("stallMs" to lasted.toString()),
                    )
                    stallStartedAt = 0L
                }
            }

            else -> {
                wasReady = false
                stallStartedAt = 0L
            }
        }
    }

    // Buffering after a seek or on a new item is the player loading what was asked, not a freeze.
    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) resetStall()
    }

    override fun onMediaItemTransition(
        eventTime: AnalyticsListener.EventTime,
        mediaItem: MediaItem?,
        reason: Int,
    ) = resetStall()

    private fun resetStall() {
        wasReady = false
        stallStartedAt = 0L
    }

    override fun onBandwidthEstimate(
        eventTime: AnalyticsListener.EventTime,
        totalLoadTimeMs: Int,
        totalBytesLoaded: Long,
        bitrateEstimate: Long,
    ) {
        bandwidthBps = bitrateEstimate
    }

    override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        PlaybackEventLog.info(
            PlaybackEventKind.PLAYER,
            "Wakan video quality: ${format.height}p.",
            videoId = videoId(),
            details = snapshot() + ("newBitrateKbps" to (format.bitrate / 1000).toString()),
        )
    }

    private fun snapshot(): Map<String, String> {
        val video = player.videoFormat
        return mapOf(
            "positionMs" to player.currentPosition.toString(),
            "bufferedAheadMs" to (player.bufferedPosition - player.currentPosition).toString(),
            "videoHeight" to (video?.height?.toString() ?: "none"),
            "videoBitrateKbps" to ((video?.bitrate ?: 0) / 1000).toString(),
            "audioBitrateKbps" to ((player.audioFormat?.bitrate ?: 0) / 1000).toString(),
            "bandwidthKbps" to (bandwidthBps / 1000).toString(),
        )
    }
}
