package com.metrolist.android.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.metrolist.shared.equalizer.AudioSpectrumMeter
import com.metrolist.shared.equalizer.MAX_AUDIO_BOOST_DB
import com.metrolist.shared.equalizer.MIN_AUDIO_PREAMP_DB
import com.metrolist.shared.equalizer.ParametricEqualizer
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.WakanAudio
import com.metrolist.shared.wakan.WakanPart
import java.nio.ByteBuffer

/**
 * Bypasses non-16-bit PCM to avoid failing playback on unsupported formats.
 *
 * Wakan: plays Wakan's one sound ([WakanAudio]) for the part playing: the main player is music, or
 * videos when its queue was started as videos; the IPTV players are TV.
 */
@OptIn(UnstableApi::class)
internal class EqualizerAudioProcessor(
    private val part: () -> WakanPart = ::wakanMainPart,
    /** 5.1 and 7.1 sound mixed down to stereo here (on a phone), so the 3D immersion works on films too. */
    private val downmix: Boolean = false,
) : BaseAudioProcessor() {
    // The input's channel count when it is mixed down to stereo, 0 otherwise.
    private var downmixFrom = 0
    private var surround = ShortArray(0)

    private var equalizer: ParametricEqualizer? = null
    private var samples = ShortArray(0)
    private var pendingInput = AudioProcessor.EMPTY_BUFFER
    private var pendingOutput = AudioProcessor.EMPTY_BUFFER

    @Volatile private var configuredFormat = AudioProcessor.AudioFormat.NOT_SET

    @Volatile private var gainReductionDb = 0f

    fun diagnosticDetails(): Map<String, String> =
        mapOf(
            "eqSampleRate" to configuredFormat.sampleRate.toString(),
            "eqChannels" to configuredFormat.channelCount.toString(),
            "eqEncoding" to configuredFormat.encoding.toString(),
            "eqGainReductionDb" to gainReductionDb.toString(),
        )

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        configuredFormat = inputAudioFormat
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        val channels = inputAudioFormat.channelCount
        downmixFrom = if (downmix && (channels == 6 || channels == 8)) channels else 0
        val output =
            if (downmixFrom > 0) AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT) else inputAudioFormat
        equalizer = ParametricEqualizer(output.sampleRate, output.channelCount)
        return output
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (pendingOutput.hasRemaining()) return
        if (pendingInput !== AudioProcessor.EMPTY_BUFFER) {
            pendingInput.position(pendingInput.limit())
            pendingInput = AudioProcessor.EMPTY_BUFFER
            pendingOutput = AudioProcessor.EMPTY_BUFFER
        }
        val size = inputBuffer.remaining()
        if (size == 0) return
        val eq = equalizer
        val playing = part()
        val current = WakanAudio.configuration(playing)
        eq?.update(current.profile)
        eq?.spatial?.update(WakanAudio.spatial(playing))
        val boostDb = current.preampDb.coerceIn(MIN_AUDIO_PREAMP_DB, MAX_AUDIO_BOOST_DB)
        if (downmixFrom == 0 && (eq == null || eq.canBypassPcm16(boostDb)) && !AudioSpectrumMeter.hasConsumers.value) {
            gainReductionDb = 0f
            pendingInput = inputBuffer
            pendingOutput = inputBuffer.duplicate().order(inputBuffer.order())
            return
        }
        val count = if (downmixFrom > 0) size / 2 / downmixFrom * 2 else size / 2
        val output = replaceOutputBuffer(count * 2)
        if (samples.size < count) samples = ShortArray(count)
        // Media3 PCM buffers use native byte order, which the short views inherit.
        if (downmixFrom > 0) {
            val inCount = size / 2
            if (surround.size < inCount) surround = ShortArray(inCount)
            inputBuffer.asShortBuffer().get(surround, 0, inCount)
            mixDown(surround, downmixFrom, samples, count / 2)
        } else {
            inputBuffer.asShortBuffer().get(samples, 0, count)
        }
        inputBuffer.position(inputBuffer.limit())
        if (eq != null) {
            eq.processPcm16(samples, count, boostDb)
        }
        gainReductionDb = eq?.gainReductionDb?.toFloat() ?: 0f
        AudioSpectrumMeter.accept(
            samples,
            count,
            outputAudioFormat.channelCount,
            outputAudioFormat.sampleRate,
            eq?.gainReductionDb?.toFloat() ?: 0f,
        )
        output.asShortBuffer().put(samples, 0, count)
        output.position(count * 2)
        output.flip()
    }

    override fun getOutput(): ByteBuffer {
        if (pendingInput !== AudioProcessor.EMPTY_BUFFER) {
            super.getOutput()
            return pendingOutput
        }
        return super.getOutput()
    }

    override fun isEnded(): Boolean = super.isEnded() && !pendingOutput.hasRemaining()

    override fun onQueueEndOfStream() {
        if (!pendingOutput.hasRemaining() && pendingInput !== AudioProcessor.EMPTY_BUFFER) {
            pendingInput.position(pendingInput.limit())
            pendingInput = AudioProcessor.EMPTY_BUFFER
            pendingOutput = AudioProcessor.EMPTY_BUFFER
        }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        pendingInput = AudioProcessor.EMPTY_BUFFER
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        equalizer?.reset()
    }

    override fun onReset() {
        pendingInput = AudioProcessor.EMPTY_BUFFER
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        equalizer = null
        configuredFormat = AudioProcessor.AudioFormat.NOT_SET
        gainReductionDb = 0f
    }
}

/** The part the main player plays: videos when its queue was started as videos, music otherwise. */
internal fun wakanMainPart(): WakanPart = if (Settings.shared.wakanQueueStart == "video") WakanPart.VIDEO else WakanPart.MUSIC

/**
 * Front left, front right, centre, LFE, then the surrounds (5.1: back; 7.1: back then side), as
 * Media3 orders them: the ITU stereo downmix, centre and surrounds at -3 dB, a little of the LFE for
 * the impact, scaled so a full mix rarely reaches the limiter.
 */
private fun mixDown(
    input: ShortArray,
    channels: Int,
    output: ShortArray,
    frames: Int,
) {
    val center = 0.707
    val surround = 0.707
    val lfe = 0.5
    val scale = 0.55
    for (frame in 0 until frames) {
        val i = frame * channels
        var left = input[i] + center * input[i + 2] + lfe * input[i + 3] + surround * input[i + 4]
        var right = input[i + 1] + center * input[i + 2] + lfe * input[i + 3] + surround * input[i + 5]
        if (channels == 8) {
            left += surround * input[i + 6]
            right += surround * input[i + 7]
        }
        output[frame * 2] = (left * scale).coerceIn(-32768.0, 32767.0).toInt().toShort()
        output[frame * 2 + 1] = (right * scale).coerceIn(-32768.0, 32767.0).toInt().toShort()
    }
}
