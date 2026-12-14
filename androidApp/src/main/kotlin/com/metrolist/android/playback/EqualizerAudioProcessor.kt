package com.metrolist.android.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.metrolist.shared.equalizer.AudioSpectrumMeter
import com.metrolist.shared.wakan.WakanPart
import java.nio.ByteBuffer

/**
 * Bypasses non-16-bit PCM to avoid failing playback on unsupported formats.
 *
 * Wakan: no longer shapes the sound (the equalizer per device does); it only mixes 5.1 and 7.1 down to
 * stereo when asked and feeds the spectrum meter, and passes the buffer through untouched otherwise.
 */
@OptIn(UnstableApi::class)
internal class EqualizerAudioProcessor(
    /** The part this player plays; no longer used, kept for the callers. */
    private val part: () -> WakanPart = { WakanPart.MUSIC },
    /** 5.1 and 7.1 sound mixed down to stereo here (on a phone). */
    private val downmix: Boolean = false,
) : BaseAudioProcessor() {
    // The input's channel count when it is mixed down to stereo, 0 otherwise.
    private var downmixFrom = 0
    private var surround = ShortArray(0)

    private var samples = ShortArray(0)
    private var pendingInput = AudioProcessor.EMPTY_BUFFER
    private var pendingOutput = AudioProcessor.EMPTY_BUFFER
    private val passthrough = PassthroughView()

    @Volatile private var configuredFormat = AudioProcessor.AudioFormat.NOT_SET

    fun diagnosticDetails(): Map<String, String> =
        mapOf(
            "eqSampleRate" to configuredFormat.sampleRate.toString(),
            "eqChannels" to configuredFormat.channelCount.toString(),
            "eqEncoding" to configuredFormat.encoding.toString(),
        )

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        configuredFormat = inputAudioFormat
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        val channels = inputAudioFormat.channelCount
        downmixFrom = if (downmix && (channels == 6 || channels == 8)) channels else 0
        return if (downmixFrom > 0) AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT) else inputAudioFormat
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
        if (downmixFrom == 0 && !AudioSpectrumMeter.hasConsumers.value) {
            pendingInput = inputBuffer
            pendingOutput = passthrough.of(inputBuffer)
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
        AudioSpectrumMeter.accept(
            samples,
            count,
            outputAudioFormat.channelCount,
            outputAudioFormat.sampleRate,
            0f,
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
    }

    override fun onReset() {
        pendingInput = AudioProcessor.EMPTY_BUFFER
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        passthrough.reset()
        configuredFormat = AudioProcessor.AudioFormat.NOT_SET
    }
}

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
