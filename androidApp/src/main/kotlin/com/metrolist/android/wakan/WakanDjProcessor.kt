/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where a song's beats fall, as heard: [periodMs] between two beats and [anchorMs] one of them, both in the
 * song's own time (its position, whatever the speed it plays at). [confidence] above 1.5 is a clear beat.
 */
internal data class WakanBeatGrid(
    val periodMs: Double,
    val anchorMs: Double,
    val confidence: Double,
) {
    val bpm get() = 60_000.0 / periodMs

    /** The first beat at or after [positionMs]. */
    fun nextBeat(positionMs: Double): Double {
        val beats = kotlin.math.ceil((positionMs - anchorMs) / periodMs)
        return anchorMs + beats * periodMs
    }
}

/**
 * The DJ's hands on one player: the bass of the song can be taken out (the « bass swap » of a mix, so two kicks
 * never pile up), and the beats it plays are followed, so the next song can be laid on them.
 *
 * Runs before the speed change, so all its times are the song's own.
 */
internal class WakanDjProcessor : BaseAudioProcessor() {
    /** 1 keeps the bass, 0 takes it out; the change is spread over [BASS_RAMP_MS] so it never clicks. */
    @Volatile var bass = 1f

    private var bassNow = 1f
    private var bassStep = 0f

    // A second-order low-pass at the kick's frequencies, per channel: the bass taken out is what it lets through.
    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var z1 = DoubleArray(0)
    private var z2 = DoubleArray(0)

    // The onsets, one value per hop of ~10 ms, with the song time each hop starts at.
    private val lock = Any()
    private val onsets = FloatArray(HISTORY)
    private val times = DoubleArray(HISTORY)
    private var head = 0
    private var filled = 0
    private var hopFrames = 0
    private var hopCount = 0
    private var hopLow = 0.0
    private var hopAll = 0.0
    private var lastLow = 0.0
    private var lastAll = 0.0
    private var startUs = 0L
    private var framesSinceFlush = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val format = outputAudioFormat
        if (format == AudioProcessor.AudioFormat.NOT_SET) return
        val channels = format.channelCount
        if (z1.size != channels) {
            z1 = DoubleArray(channels)
            z2 = DoubleArray(channels)
        } else {
            z1.fill(0.0)
            z2.fill(0.0)
        }
        // RBJ low-pass, Butterworth Q.
        val w = 2 * PI * BASS_HZ / format.sampleRate
        val alpha = sin(w) / (2 * sqrt(0.5))
        val a0 = 1 + alpha
        b0 = (1 - cos(w)) / 2 / a0
        b1 = (1 - cos(w)) / a0
        b2 = b0
        a1 = -2 * cos(w) / a0
        a2 = (1 - alpha) / a0
        bassStep = 1f / max(1, (format.sampleRate * BASS_RAMP_MS / 1000))
        hopFrames = max(1, format.sampleRate / HOPS_PER_SECOND)
        startUs = streamMetadata.positionOffsetUs
        framesSinceFlush = 0
        hopCount = 0
        hopLow = 0.0
        hopAll = 0.0
        // A seek starts the beats over: those of before are another part of the song.
        synchronized(lock) {
            head = 0
            filled = 0
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = outputAudioFormat
        val count = inputBuffer.remaining() / 2
        if (count == 0) return
        val channels = format.channelCount
        val frames = count / channels
        val output = replaceOutputBuffer(count * 2)
        val input = inputBuffer.asShortBuffer()
        val out = output.asShortBuffer()
        val sampleRate = format.sampleRate.toDouble()
        val target = bass.coerceIn(0f, 1f)
        for (frame in 0 until frames) {
            if (bassNow != target) {
                bassNow = if (bassNow < target) minOf(target, bassNow + bassStep) else maxOf(target, bassNow - bassStep)
            }
            var low = 0.0
            var all = 0.0
            for (channel in 0 until channels) {
                val x = input.get(frame * channels + channel) / 32768.0
                // Transposed direct form II.
                val y = b0 * x + z1[channel]
                z1[channel] = b1 * x - a1 * y + z2[channel]
                z2[channel] = b2 * x - a2 * y
                low += y * y
                all += x * x
                val shaped = if (bassNow >= 1f) x else x + (bassNow - 1f) * y
                out.put(frame * channels + channel, (shaped * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            hopLow += low
            hopAll += all
            if (++hopCount == hopFrames) {
                endHop(startUs / 1000.0 + (framesSinceFlush + frame + 1 - hopFrames) * 1000.0 / sampleRate)
            }
        }
        framesSinceFlush += frames
        inputBuffer.position(inputBuffer.limit())
        output.position(count * 2)
        output.flip()
    }

    // An onset is a rise of the energy, the kick's above all: on a log scale, so loud and quiet songs count alike.
    private fun endHop(timeMs: Double) {
        val low = ln(1.0 + 1_000.0 * hopLow / hopCount)
        val all = ln(1.0 + 1_000.0 * hopAll / hopCount)
        val onset = 2.0 * max(0.0, low - lastLow) + max(0.0, all - lastAll)
        lastLow = low
        lastAll = all
        hopLow = 0.0
        hopAll = 0.0
        hopCount = 0
        synchronized(lock) {
            onsets[head] = onset.toFloat()
            times[head] = timeMs
            head = (head + 1) % HISTORY
            if (filled < HISTORY) filled++
        }
    }

    /** How long the beats have been followed since the last seek or song change, in ms. */
    fun heardMs(): Long = synchronized(lock) { filled.toLong() * 1000 / HOPS_PER_SECOND }

    /**
     * The beat of the last [windowMs] heard. [hintBpm] (Deezer's tempo, or the other song's) settles between a
     * tempo and its double or half; null when the song has no clear beat.
     */
    fun grid(
        hintBpm: Double? = null,
        windowMs: Long = 8_000,
    ): WakanBeatGrid? {
        val (signal, startMs) =
            synchronized(lock) {
                val n = minOf(filled, (windowMs * HOPS_PER_SECOND / 1000).toInt())
                if (n < MIN_HOPS) return null
                val first = (head - n + HISTORY) % HISTORY
                DoubleArray(n) { onsets[(first + it) % HISTORY].toDouble() } to times[first]
            }
        val n = signal.size
        // The local mean taken off, so only what stands out of the music counts.
        val smooth = HOPS_PER_SECOND / 4
        val centred = DoubleArray(n)
        var sum = 0.0
        for (i in 0 until n) {
            sum += signal[i]
            if (i >= smooth) sum -= signal[i - smooth]
            centred[i] = max(0.0, signal[i] - sum / minOf(i + 1, smooth))
        }
        val hopMs = 1000.0 / HOPS_PER_SECOND
        val minLag = (60_000.0 / MAX_BPM / hopMs).toInt()
        val maxLag = (60_000.0 / MIN_BPM / hopMs).toInt()
        if (n < maxLag * 3) return null
        val correlation = DoubleArray(maxLag + 2)
        for (lag in minLag - 1..maxLag + 1) {
            var total = 0.0
            for (i in lag until n) total += centred[i] * centred[i - lag]
            correlation[lag] = total / (n - lag)
        }
        // A tempo near 120 is likelier than one far off; near the hint (or its double or half) more still.
        val hintLags = hintBpm?.takeIf { it > 0 }?.let { bpm -> listOf(bpm, bpm * 2, bpm / 2).map { 60_000.0 / it / hopMs } }
        var bestLag = -1
        var bestScore = 0.0
        for (lag in minLag..maxLag) {
            val bpm = 60_000.0 / (lag * hopMs)
            var weight = exp(-0.5 * (ln(bpm / 120.0) / 0.5).let { it * it })
            if (hintLags != null && hintLags.any { abs(it - lag) <= 1.5 }) weight *= 1.6
            val score = correlation[lag] * weight
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        if (bestLag < 0 || bestScore <= 0.0) return null
        // Between two hops, from the peak's neighbours.
        val left = correlation[bestLag - 1]
        val middle = correlation[bestLag]
        val right = correlation[bestLag + 1]
        val bend = left - 2 * middle + right
        val period = bestLag + if (bend < 0) 0.5 * (left - right) / bend else 0.0
        // The phase: where the beats, stepped by the period, land on the most onsets.
        val steps = period.toInt()
        var bestPhase = 0
        var bestComb = -1.0
        var combTotal = 0.0
        for (phase in 0 until steps) {
            var total = 0.0
            var at = phase.toDouble()
            while (at < n) {
                total += centred[at.toInt()]
                at += period
            }
            combTotal += total
            if (total > bestComb) {
                bestComb = total
                bestPhase = phase
            }
        }
        val mean = combTotal / steps
        if (mean <= 0.0) return null
        // Between two hops too: from the neighbouring phases, around the circle.
        fun comb(phase: Int): Double {
            var total = 0.0
            var at = ((phase % steps) + steps) % steps.toDouble()
            while (at < n) {
                total += centred[at.toInt()]
                at += period
            }
            return total
        }
        val before = comb(bestPhase - 1)
        val after = comb(bestPhase + 1)
        val curve = before - 2 * bestComb + after
        val phase = bestPhase + if (curve < 0) 0.5 * (before - after) / curve else 0.0
        // The last beat of the window as the anchor: the closest to what plays now.
        val beats = ((n - 1 - phase) / period).toInt()
        val anchorMs = startMs + (phase + beats * period) * hopMs
        return WakanBeatGrid(period * hopMs, anchorMs, bestComb / mean)
    }

    override fun onReset() {
        synchronized(lock) {
            head = 0
            filled = 0
        }
        bassNow = 1f
        bass = 1f
    }

    private companion object {
        const val BASS_HZ = 200.0
        const val BASS_RAMP_MS = 250
        const val HOPS_PER_SECOND = 100
        const val HISTORY = 12 * HOPS_PER_SECOND
        const val MIN_HOPS = 4 * HOPS_PER_SECOND
        const val MIN_BPM = 70.0
        const val MAX_BPM = 180.0
    }
}
