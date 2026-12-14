/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The song's tonal balance, measured from the stream as it plays: the same third-octave spectrum as
 * the bench (Welch, Hann window of about 0.34 s, half overlap, mono), averaged over everything heard
 * so far. Causal: only past sound counts. The mean is cumulative at first, then follows the song with
 * a time constant of [memorySeconds], so a long mix can still drift slowly; it never jumps. An
 * infinite memory gives the bench's whole-song mean.
 */
internal class RemasterAnalyzer(
    sampleRate: Int,
    memorySeconds: Double = MEMORY_SECONDS,
) {
    /** A power of two near 16 384 points at 48 kHz, for the same resolution in Hz. */
    val size = 1 shl (ln(sampleRate * 16384.0 / 48000.0) / ln(2.0)).roundToInt()
    private val hop = size / 2
    private val memoryWeight = hop / (sampleRate * memorySeconds)
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2.0 * PI * it / size) }
    private val ring = DoubleArray(size)
    private var ringPosition = 0
    private var sinceFrame = 0
    private var filled = 0
    private val real = DoubleArray(size)
    private val imaginary = DoubleArray(size)
    private val fft = Fft(size)

    // FFT bins of each third octave: [lo, hi).
    private val bandStart = IntArray(RemasterCorrection.CENTRES.size)
    private val bandEnd = IntArray(RemasterCorrection.CENTRES.size)
    private val bandPower = DoubleArray(RemasterCorrection.CENTRES.size)
    private val mean = DoubleArray(RemasterCorrection.CENTRES.size)
    private val secondsPerFrame = hop.toDouble() / sampleRate

    /** Frames with sound averaged so far. */
    var frames = 0
        private set

    /** Seconds of sound analysed, silence left out. */
    val seconds: Double get() = frames * secondsPerFrame

    init {
        val binHz = sampleRate.toDouble() / size
        val sixth = 2.0.pow(1.0 / 6.0)
        for (i in RemasterCorrection.CENTRES.indices) {
            val f = RemasterCorrection.CENTRES[i]
            // Bins k with lo <= k * binHz < hi, as the bench's mask.
            bandStart[i] = ceilIndex(f / sixth / binHz)
            bandEnd[i] = ceilIndex(f * sixth / binHz).coerceAtMost(size / 2 + 1)
        }
    }

    /**
     * Takes [count] frames of interleaved [samples] from [offset], [channels] per frame. Returns true
     * when a new analysis frame entered the mean.
     */
    fun accept(
        samples: DoubleArray,
        offset: Int,
        count: Int,
        channels: Int,
    ): Boolean {
        var updated = false
        val scale = 1.0 / channels
        for (frame in 0 until count) {
            var mono = 0.0
            val base = offset + frame * channels
            for (c in 0 until channels) mono += samples[base + c]
            ring[ringPosition] = mono * scale
            ringPosition = if (ringPosition + 1 == size) 0 else ringPosition + 1
            if (filled < size) filled++
            if (++sinceFrame >= hop && filled == size) {
                sinceFrame = 0
                if (analyse()) updated = true
            }
        }
        return updated
    }

    /** The balance in dB per third octave, relative to the mean of 200 Hz to 4 kHz; null before any sound. */
    fun curve(): DoubleArray? {
        if (frames == 0) return null
        return relativeCurve(mean)
    }

    /** A new song: the mean starts again. */
    fun restart() {
        frames = 0
        mean.fill(0.0)
    }

    /** After a seek: the window refills from the new position, the mean is kept (same song). */
    fun flush() {
        ring.fill(0.0)
        ringPosition = 0
        sinceFrame = 0
        filled = 0
    }

    private fun analyse(): Boolean {
        // Oldest sample first.
        val head = size - ringPosition
        ring.copyInto(real, 0, ringPosition, size)
        ring.copyInto(real, head, 0, ringPosition)
        var sum = 0.0
        for (i in 0 until size) sum += real[i]
        val average = sum / size
        var energy = 0.0
        for (i in 0 until size) {
            val x = real[i] - average
            energy += x * x
            real[i] = x * window[i]
        }
        imaginary.fill(0.0)
        // Silence (under -100 dBFS mean square) tells nothing about the balance.
        if (energy / size < SILENCE) return false
        fft.transform(real, imaginary)
        for (b in bandPower.indices) {
            var p = 0.0
            for (k in bandStart[b] until bandEnd[b]) p += real[k] * real[k] + imaginary[k] * imaginary[k]
            bandPower[b] = p
        }
        frames++
        val weight = max(1.0 / frames, memoryWeight)
        for (b in mean.indices) mean[b] += (bandPower[b] - mean[b]) * weight
        return true
    }

    private fun ceilIndex(x: Double): Int {
        val r = x.roundToInt()
        // Guard against x landing a hair under an integer.
        return if (abs(x - r) < 1e-9) r else ceil(x).toInt()
    }

    companion object {
        const val MEMORY_SECONDS = 60.0
        private const val SILENCE = 1e-10

        fun relativeCurve(power: DoubleArray): DoubleArray {
            val db = DoubleArray(power.size) { 10.0 * log10(power[it] + 1e-20) }
            var sum = 0.0
            var count = 0
            for (i in db.indices) {
                if (RemasterCorrection.CENTRES[i] in 200.0..4000.0) {
                    sum += db[i]
                    count++
                }
            }
            val reference = sum / count
            return DoubleArray(db.size) { db[it] - reference }
        }
    }
}

/** An in-place radix-2 complex FFT of a fixed power-of-two size. */
internal class Fft(
    private val size: Int,
) {
    private val cosTable = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
    private val sinTable = DoubleArray(size / 2) { -sin(2.0 * PI * it / size) }
    private val levels = 31 - size.countLeadingZeroBits()

    fun transform(
        real: DoubleArray,
        imaginary: DoubleArray,
    ) {
        for (i in 0 until size) {
            val j = reversed[i]
            if (j > i) {
                var t = real[i]
                real[i] = real[j]
                real[j] = t
                t = imaginary[i]
                imaginary[i] = imaginary[j]
                imaginary[j] = t
            }
        }
        var half = 1
        while (half < size) {
            val step = size / (half * 2)
            var start = 0
            while (start < size) {
                var k = 0
                for (j in start until start + half) {
                    val l = j + half
                    val tr = real[l] * cosTable[k] - imaginary[l] * sinTable[k]
                    val ti = real[l] * sinTable[k] + imaginary[l] * cosTable[k]
                    real[l] = real[j] - tr
                    imaginary[l] = imaginary[j] - ti
                    real[j] += tr
                    imaginary[j] += ti
                    k += step
                }
                start += half * 2
            }
            half *= 2
        }
    }

    private val reversed =
        IntArray(size) { i ->
            var x = i
            var r = 0
            repeat(levels) {
                r = (r shl 1) or (x and 1)
                x = x shr 1
            }
            r
        }
}
