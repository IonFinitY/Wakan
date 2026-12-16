/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.metrolist.shared.playback.normalizationBoostPcm16
import com.metrolist.shared.wakan.remaster.RemasterSetting
import com.metrolist.shared.wakan.eq.DeviceSoundChain
import com.metrolist.shared.wakan.eq.DeviceSoundProfile
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles
import com.metrolist.shared.wakan.eq.SoundCurve
import com.metrolist.shared.wakan.eq.SoundSettings
import com.metrolist.shared.wakan.eq.sound
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference

/**
 * Wakan's equalizer per device for one player, right after the normalization: it applies the
 * normalization boost itself, so that gain and the equalizer meet in floating point and the limiter
 * comes last. Without a profile playing it gives exactly what the normalization alone gave.
 *
 * [boost] is the stream's normalization boost (1 or more), read from the normalization processor
 * placed before this one, which then leaves the PCM alone. The cut part of the normalization stays
 * in the player volume, an attenuation after the limiter.
 *
 * [remaster] is the « Remaster auto » intensity (1 = 100 %, 0 = off): above 0 the chain runs even
 * without a profile, the remaster right after the normalization gain, the limiter holding -1 dBTP.
 */
@OptIn(UnstableApi::class)
internal class DeviceSoundAudioProcessor(
    private val boost: () -> Float,
    private val profile: () -> DeviceSoundProfile? = { DeviceSoundProfiles.active.value },
    private val comparing: () -> Boolean = { DeviceSoundProfiles.comparing.value },
    private val remaster: () -> Double = { 0.0 },
) : BaseAudioProcessor() {
    private var chain: DeviceSoundChain? = null
    private var samples = ShortArray(0)
    private var raw = DoubleArray(0)
    private var dry = DoubleArray(0)
    private var lastProfile: DeviceSoundProfile? = null
    private var lastSound: SoundSettings? = null
    private var lastComparing = false
    private var pendingInput = AudioProcessor.EMPTY_BUFFER
    private var pendingOutput = AudioProcessor.EMPTY_BUFFER

    // A song change told by the player, applied by the audio thread before its next buffer.
    private val songChange = AtomicReference<SongChange?>(null)
    private var songId: String? = null

    @Volatile var gainReductionDb = 0.0
        private set

    /** The remaster's band gains playing now, in dB (empty while it is off): for the bench. */
    internal val remasterGainsDb: DoubleArray get() = chain?.remasterGainsDb ?: DoubleArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Like the normalization: other encodings pass by.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (pendingOutput.hasRemaining()) return
        if (pendingInput !== AudioProcessor.EMPTY_BUFFER) {
            pendingInput.position(pendingInput.limit())
            pendingInput = AudioProcessor.EMPTY_BUFFER
            pendingOutput = AudioProcessor.EMPTY_BUFFER
        }
        if (!inputBuffer.hasRemaining()) return
        songChange.getAndSet(null)?.let { change ->
            songId = change.id
            chain?.newSong(change.id)
        }
        val gain = boost()
        val playing = profile()
        val sound = soundOf(playing)
        val chain = chain
        val intensity = remaster()
        if (DeviceSoundCapture.armed) {
            measured(inputBuffer, gain, playing, intensity)
            return
        }
        if (chain == null || (sound == null && intensity <= 0.0 && chain.isIdle)) {
            if (gain == 1f) {
                pendingInput = inputBuffer
                pendingOutput = inputBuffer.duplicate().order(inputBuffer.order())
            } else {
                legacy(inputBuffer, gain)
            }
            gainReductionDb = 0.0
            return
        }
        process(inputBuffer, gain, sound, chain, intensity)
    }

    /** The same work, with the PCM in and out handed to [DeviceSoundCapture]. */
    private fun measured(
        inputBuffer: ByteBuffer,
        gain: Float,
        playing: DeviceSoundProfile?,
        intensity: Double,
    ) {
        val count = inputBuffer.remaining() / 2
        val before = ShortArray(count)
        inputBuffer
            .duplicate()
            .order(inputBuffer.order())
            .asShortBuffer()
            .get(before)
        val chain = chain
        val sound = soundOf(playing)
        val output =
            if (chain == null || (sound == null && intensity <= 0.0 && chain.isIdle)) {
                legacy(inputBuffer, gain)
            } else {
                process(inputBuffer, gain, sound, chain, intensity)
            }
        val format = outputAudioFormat
        val after = ShortArray(count)
        output
            .duplicate()
            .order(output.order())
            .asShortBuffer()
            .get(after)
        DeviceSoundCapture.offer(this, format.sampleRate, format.channelCount, before, after, count, gain, playing)
    }

    private fun process(
        inputBuffer: ByteBuffer,
        gain: Float,
        sound: SoundSettings?,
        chain: DeviceSoundChain,
        intensity: Double,
    ): ByteBuffer {
        val count = inputBuffer.remaining() / 2
        val frames = count / outputAudioFormat.channelCount
        if (samples.size < count) {
            samples = ShortArray(count)
            raw = DoubleArray(count)
            dry = DoubleArray(count)
        }
        // Media3 PCM buffers use native byte order, which the short views inherit.
        inputBuffer.asShortBuffer().get(samples, 0, count)
        inputBuffer.position(inputBuffer.limit())
        for (i in 0 until count) {
            val sample = samples[i]
            raw[i] = sample / 32768.0
            dry[i] = normalizationBoostPcm16(sample, gain) / 32768.0
        }
        chain.process(raw, dry, frames, gain.toDouble(), sound, samples, intensity, if (intensity > 0.0) RemasterSetting.profile() else null)
        gainReductionDb = chain.gainReductionDb
        val output = replaceOutputBuffer(count * 2)
        output.asShortBuffer().put(samples, 0, count)
        output.position(count * 2)
        output.flip()
        return output
    }

    /** What the normalization processor did on its own: the boost, with its soft clip. */
    private fun legacy(
        inputBuffer: ByteBuffer,
        gain: Float,
    ): ByteBuffer {
        val output = replaceOutputBuffer(inputBuffer.remaining())
        while (inputBuffer.hasRemaining()) output.putShort(normalizationBoostPcm16(inputBuffer.short, gain))
        output.flip()
        return output
    }

    /**
     * The profile's sound; while the screen compares, the untouched sound instead, at the level the
     * profile gives at 1 kHz, so only the curve differs (n).
     */
    private fun soundOf(profile: DeviceSoundProfile?): SoundSettings? {
        val compare = comparing()
        if (profile !== lastProfile || compare != lastComparing) {
            lastProfile = profile
            lastComparing = compare
            lastSound =
                profile?.sound?.let { sound ->
                    if (compare) {
                        SoundSettings(
                            makeupGainDb = SoundCurve.of(sound, outputAudioFormat.sampleRate).referenceLevelDb,
                        )
                    } else {
                        sound
                    }
                }
        }
        return lastSound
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
        val format = outputAudioFormat
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            chain = null
        } else if (chain?.let { it.sampleRate != format.sampleRate || it.channels != format.channelCount } != false) {
            chain = DeviceSoundChain(format.sampleRate, format.channelCount, truePeak = true).apply { newSong(songId) }
        } else {
            chain?.reset()
        }
    }

    /** The player moved to another song ([id] its media id): the remaster learns it again, or recalls it. */
    fun newSong(id: String?) {
        songChange.set(SongChange(id))
    }

    private class SongChange(
        val id: String?,
    )

    override fun onReset() {
        pendingInput = AudioProcessor.EMPTY_BUFFER
        pendingOutput = AudioProcessor.EMPTY_BUFFER
        chain = null
        gainReductionDb = 0.0
    }
}
