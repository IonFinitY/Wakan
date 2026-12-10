package com.metrolist.android.playback

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.metrolist.android.wakan.WakanBuffering

private const val VIDEO_BUFFER_FOR_PLAYBACK_MS = 500

internal fun playbackTargetBufferBytes(hasVideo: Boolean): Int =
    if (hasVideo) {
        WakanBuffering.videoBufferBytes
    } else {
        WakanBuffering.AUDIO_BUFFER_BYTES
    }

internal fun createPlaybackLoadControl(
    bufferForPlaybackMs: Int = 750,
    bufferForPlaybackAfterRebufferMs: Int = 2_000,
): DefaultLoadControl = PlaybackLoadControl(bufferForPlaybackMs, bufferForPlaybackAfterRebufferMs)

private class PlaybackLoadControl(
    bufferForPlaybackMs: Int,
    bufferForPlaybackAfterRebufferMs: Int,
) : DefaultLoadControl(
        DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
        WakanBuffering.MIN_BUFFER_MS,
        10_000,
        WakanBuffering.MAX_BUFFER_MS,
        20_000,
        bufferForPlaybackMs,
        bufferForPlaybackMs,
        // Wakan: after a stall, wait for a longer cushion than Metrolist does, or a weak network stalls again at once.
        maxOf(bufferForPlaybackAfterRebufferMs, WakanBuffering.BUFFER_AFTER_REBUFFER_MS),
        maxOf(bufferForPlaybackAfterRebufferMs, 5_000),
        C.LENGTH_UNSET,
        false,
        false,
        0,
        false,
        emptyMap(),
    ) {
    private var usesAudioBursts = false
    private var loadingAudioBurst = false
    private var usesVideoTracks = false

    override fun onPrepared(playerId: PlayerId) {
        usesAudioBursts = false
        loadingAudioBurst = false
        usesVideoTracks = false
        super.onPrepared(playerId)
    }

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) {
        val windowIndex = parameters.timeline.getPeriodByUid(parameters.mediaPeriodId.periodUid, Timeline.Period()).windowIndex
        val uri =
            parameters.timeline
                .getWindow(windowIndex, Timeline.Window())
                .mediaItem.localConfiguration
                ?.uri
        val isNetworkAudioUri =
            uri?.scheme in listOf("http", "https") ||
                (uri?.scheme == "metrolist" && uri.host == "sabr")
        val hasVideoTrack = trackSelections.any { it?.trackGroup?.type == C.TRACK_TYPE_VIDEO }
        usesVideoTracks = hasVideoTrack
        usesAudioBursts =
            isNetworkAudioUri &&
            trackSelections.any { it?.trackGroup?.type == C.TRACK_TYPE_AUDIO } &&
            !hasVideoTrack
        loadingAudioBurst = false
        super.onTracksSelected(parameters, trackGroups, trackSelections)
    }

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (super.shouldStartPlayback(parameters)) return true
        if (!usesVideoTracks) return false
        val bufferedDurationUs =
            Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed)
        val minBufferDurationUs =
            (if (parameters.rebuffering) WakanBuffering.BUFFER_AFTER_REBUFFER_MS else VIDEO_BUFFER_FOR_PLAYBACK_MS) * 1000L
        val targetMinBufferDurationUs =
            if (parameters.targetLiveOffsetUs != C.TIME_UNSET) {
                minOf(parameters.targetLiveOffsetUs / 2, minBufferDurationUs)
            } else {
                minBufferDurationUs
            }
        return bufferedDurationUs >= targetMinBufferDurationUs
    }

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (!usesAudioBursts) return super.shouldContinueLoading(parameters)
        val byteBudgetReached = getAllocator(parameters.playerId).totalBytesAllocated >= playbackTargetBufferBytes(false)
        val refillDurationUs =
            Util
                .getMediaDurationForPlayoutDuration(WakanBuffering.AUDIO_REFILL_BELOW_US, parameters.playbackSpeed.coerceAtLeast(1f))
                .coerceAtMost(WakanBuffering.AUDIO_FILL_UP_TO_US)
        loadingAudioBurst =
            when {
                byteBudgetReached || parameters.bufferedDurationUs >= WakanBuffering.AUDIO_FILL_UP_TO_US -> false
                parameters.bufferedDurationUs < refillDurationUs -> true
                else -> loadingAudioBurst
            }
        return loadingAudioBurst
    }

    override fun calculateTargetBufferBytes(
        parameters: LoadControl.Parameters,
        trackSelectionArray: Array<out ExoTrackSelection?>,
    ): Int = playbackTargetBufferBytes(trackSelectionArray.any { it?.trackGroup?.type == C.TRACK_TYPE_VIDEO })
}
