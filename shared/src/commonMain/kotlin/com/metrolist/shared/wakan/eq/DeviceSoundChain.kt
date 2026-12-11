/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Wakan's sound for one player, in floating point between one conversion in and one out: the
 * normalization gain, the equalizer, then the look-ahead limiter, last of all; 16 bits again with
 * a TPDF dither.
 *
 * Off, it writes nothing: the caller plays its own sound unchanged. Each change (on, off, another
 * profile, another normalization gain) crossfades over [FADE_SECONDS]; a change asked during a fade
 * waits for it to end. One instance per player: the filters keep state.
 */
class DeviceSoundChain(
    val sampleRate: Int,
    val channels: Int,
    seed: Long = DITHER_SEED,
) {
    private val fadeFrames = (sampleRate * FADE_SECONDS).roundToInt().coerceAtLeast(1)
    private val limiter = SoundLimiter(sampleRate, channels)
    private var random = seed.takeIf { it != 0L } ?: DITHER_SEED

    private var asked: SoundSettings? = null
    private var current: Stage? = null
    private var from: Stage? = null
    private var fadePosition = -1

    // Frames to wait, on from silence, until the limiter's delay holds real sound.
    private var warmUp = 0
    private var pending: SoundSettings? = null
    private var hasPending = false

    private var normalization = Double.NaN
    private var normalizationFrom = 1.0
    private var normalizationTo = 1.0
    private var normalizationPosition = 0

    private val incoming = DoubleArray(channels)
    private val fromOut = DoubleArray(channels)
    private val currentOut = DoubleArray(channels)
    private val wet = DoubleArray(channels)
    private val limited = DoubleArray(channels)

    /** True while nothing plays through the chain: the caller's sound goes out untouched. */
    val isIdle: Boolean get() = current == null && fadePosition < 0

    /** The curve playing, null when off. */
    val curve: SoundCurve? get() = current?.curve

    /** The limiter's deepest gain reduction during the last buffer, in dB. */
    var gainReductionDb = 0.0
        private set

    /**
     * [raw] is the decoded PCM scaled to ±1 before normalization, [dry] the sound without Wakan's
     * equalizer in the same scale; both interleaved. Writes [frames] frames of 16-bit PCM to [out].
     * [sound] null switches the chain off.
     */
    fun process(
        raw: DoubleArray,
        dry: DoubleArray,
        frames: Int,
        normalizationGain: Double,
        sound: SoundSettings?,
        out: ShortArray,
    ) {
        val wasIdle = isIdle
        ask(sound)
        // Off, the chain follows no gain: it starts again from the stream's own.
        if (normalization.isNaN() || wasIdle) {
            normalization = normalizationGain
            normalizationTo = normalizationGain
            normalizationPosition = fadeFrames
        } else if (normalizationGain != normalizationTo) {
            normalizationFrom = normalization
            normalizationTo = normalizationGain
            normalizationPosition = 0
        }
        limiter.lowestGain = 1.0
        for (frame in 0 until frames) {
            val offset = frame * channels
            if (isIdle) {
                for (c in 0 until channels) out[offset + c] = exact(dry[offset + c])
                continue
            }
            if (normalizationPosition < fadeFrames) {
                normalizationPosition++
                normalization = normalizationFrom + (normalizationTo - normalizationFrom) * normalizationPosition / fadeFrames
            }
            val warming = warmUp > 0
            val share =
                when {
                    warming -> 0.0
                    fadePosition >= 0 -> (fadePosition + 1).toDouble() / fadeFrames
                    else -> 1.0
                }
            val fromWeight = if (from != null) 1.0 - share else 0.0
            val currentWeight = if (current != null) share else 0.0
            val wetWeight = fromWeight + currentWeight
            for (c in 0 until channels) incoming[c] = raw[offset + c] * normalization
            from?.process(incoming, fromOut)
            current?.process(incoming, currentOut)
            for (c in 0 until channels) {
                var mixed = 0.0
                if (from != null) mixed += fromWeight * fromOut[c]
                if (current != null) mixed += currentWeight * currentOut[c]
                // While warming up, the limiter is fed the new sound before anyone hears it.
                wet[c] =
                    when {
                        wetWeight > 0.0 -> mixed / wetWeight
                        current != null -> currentOut[c]
                        else -> 0.0
                    }
            }
            limiter.process(wet, limited, 0)
            for (c in 0 until channels) {
                val y = wetWeight * limited[c] + (1.0 - wetWeight) * dry[offset + c]
                out[offset + c] = dithered(y)
            }
            if (warming) {
                warmUp--
            } else if (fadePosition >= 0 && ++fadePosition >= fadeFrames) {
                endFade()
            }
        }
        gainReductionDb = if (limiter.lowestGain < 1.0) -20.0 * log10(limiter.lowestGain) else 0.0
    }

    /** After a seek or a new stream: the filters forget the old sound, a fade in progress ends now. */
    fun reset() {
        from = null
        fadePosition = -1
        if (hasPending) {
            asked = pending
            hasPending = false
            pending = null
        }
        current = asked?.let { Stage(it) }
        limiter.reset()
        warmUp = 0
        normalization = Double.NaN
        gainReductionDb = 0.0
    }

    private fun ask(sound: SoundSettings?) {
        if (sound == (if (hasPending) pending else asked)) return
        if (fadePosition >= 0) {
            pending = sound
            hasPending = true
            return
        }
        begin(sound)
    }

    private fun begin(sound: SoundSettings?) {
        asked = sound
        if (current == null && sound == null) return
        if (current == null) {
            limiter.reset()
            warmUp = limiter.latencyFrames
        }
        from = current
        current = sound?.let { Stage(it) }
        fadePosition = 0
    }

    private fun endFade() {
        from = null
        fadePosition = -1
        if (current == null) limiter.reset()
        if (hasPending) {
            val next = pending
            hasPending = false
            pending = null
            if (next != asked) begin(next)
        }
    }

    private fun exact(sample: Double): Short = (sample * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort()

    /** To 16 bits with a triangular dither of ±1 LSB. */
    private fun dithered(sample: Double): Short = (sample * 32768.0 + uniform() - uniform()).roundToInt().coerceIn(-32768, 32767).toShort()

    private fun uniform(): Double {
        var x = random
        x = x xor (x shl 13)
        x = x xor (x ushr 7)
        x = x xor (x shl 17)
        random = x
        return (x ushr 11).toDouble() / (1L shl 53).toDouble()
    }

    /**
     * One profile's sound with its own state: the equalizer, then the modules that are on (bass,
     * widening, compressor). The limiter, shared, comes after.
     */
    private inner class Stage(
        sound: SoundSettings,
    ) {
        val curve = SoundCurve.of(sound, sampleRate)
        private val biquads = curve.biquads
        private val gain = 10.0.pow(curve.outputGainDb / 20.0)
        private val modules: Array<SoundModule> =
            listOfNotNull(
                SoundBassEnhancer.of(sound, sampleRate, channels),
                SoundStereoWidener.of(sound, sampleRate, channels),
                SoundCompressor.of(sound, sampleRate, channels),
            ).toTypedArray()

        // Per biquad and channel: x1, x2, y1, y2.
        private val state = DoubleArray(biquads.size * channels * 4)

        fun process(
            input: DoubleArray,
            output: DoubleArray,
        ) {
            for (c in 0 until channels) output[c] = equalize(input[c], c)
            for (module in modules) module.process(output)
        }

        private fun equalize(
            sample: Double,
            channel: Int,
        ): Double {
            var x = sample
            for (i in biquads.indices) {
                val f = biquads[i]
                val o = (i * channels + channel) * 4
                val y = f.b0 * x + f.b1 * state[o] + f.b2 * state[o + 1] - f.a1 * state[o + 2] - f.a2 * state[o + 3]
                state[o + 1] = state[o]
                state[o] = x
                state[o + 3] = state[o + 2]
                state[o + 2] = y
                x = y
            }
            return x * gain
        }
    }

    companion object {
        const val FADE_SECONDS = 0.05
        private const val DITHER_SEED = 0x2545F4914F6CDD1DL
    }
}

/**
 * The sound settings of a profile. A car keeps its own surround and volume processing: no bass,
 * widening or compressor reach it, whatever its switches say (o).
 */
val DeviceSoundProfile.sound: SoundSettings
    get() {
        val car = type == DeviceSoundType.CAR
        return SoundSettings(
            filters,
            preampDb,
            bass,
            clarity,
            space,
            compressor,
            makeupGainDb,
            correction,
            bassOn = bassOn && !car,
            spaceOn = spaceOn && !car,
            compressorOn = compressorOn && !car,
        )
    }
