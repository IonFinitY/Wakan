/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The matching equalizer as a bank of biquads (RBJ): peaking filters, Q 3, on the third-octave
 * centres from 25 Hz to 12.5 kHz, then a high shelf at 14 kHz (Q 0.7) for the top; and the fit of
 * their gains to a correction curve. 29 filters at any sample rate.
 *
 * The prototype drew the curve with an 8191-tap linear-phase FIR (gains interpolated linearly in
 * frequency between the third-octave points, -12 dB at 20 Hz and below). The bank follows that same
 * curve, minimum phase; the curve aimed at is first smoothed as the FIR smooths it (±11.7 Hz).
 * Measured on the bench's four songs in full mode (60 % and 100 %), per third octave from 40 Hz to
 * 16 kHz: within 0.5 dB of the FIR.
 */
internal class RemasterBank(
    val sampleRate: Int,
) {
    // Only bands well under Nyquist: a centre above it would make an unstable filter.
    private val hasShelf = SHELF_HZ < BAND_LIMIT * sampleRate
    val centres: DoubleArray =
        (
            RemasterCorrection.CENTRES.filter { it in 25.0..12500.0 && it < BAND_LIMIT * sampleRate } +
                listOfNotNull(SHELF_HZ.takeIf { hasShelf })
        ).toDoubleArray()
    val size = centres.size
    private val shelf = if (hasShelf) size - 1 else -1
    private val cosW = DoubleArray(size) { cos(2.0 * PI * centres[it] / sampleRate) }
    private val alpha =
        DoubleArray(size) { sin(2.0 * PI * centres[it] / sampleRate) / (2.0 * if (it == shelf) SHELF_Q else Q) }
    private val raw = DoubleArray(6)

    // The prototype FIR's smoothing: a raised cosine of 41 points over ±FIR_SMOOTHING_HZ, summing to 1.
    private val kernelOffsets = DoubleArray(KERNEL_POINTS) { FIR_SMOOTHING_HZ * (2.0 * it / (KERNEL_POINTS - 1) - 1.0) }
    private val kernel =
        DoubleArray(KERNEL_POINTS) { cos(PI * kernelOffsets[it] / (2.0 * FIR_SMOOTHING_HZ)).pow(2) }.let { k ->
            val total = k.sum()
            DoubleArray(k.size) { k[it] / total }
        }

    // The fit grid: log-spaced points from 20 Hz to 20 kHz (or just under Nyquist), with weights.
    private val grid: DoubleArray
    private val weight: DoubleArray
    private val gridCos1: DoubleArray
    private val gridCos2: DoubleArray
    private val gridSin1: DoubleArray
    private val gridSin2: DoubleArray

    init {
        val top = minOf(20000.0, sampleRate * 0.48)
        grid = DoubleArray(GRID_POINTS) { 20.0 * exp(ln(top / 20.0) * it / (GRID_POINTS - 1)) }
        weight = DoubleArray(GRID_POINTS) { if (grid[it] in 30.0..17000.0) 1.0 else 0.2 }
        gridCos1 = DoubleArray(GRID_POINTS) { cos(2.0 * PI * grid[it] / sampleRate) }
        gridCos2 = DoubleArray(GRID_POINTS) { cos(4.0 * PI * grid[it] / sampleRate) }
        gridSin1 = DoubleArray(GRID_POINTS) { sin(2.0 * PI * grid[it] / sampleRate) }
        gridSin2 = DoubleArray(GRID_POINTS) { sin(4.0 * PI * grid[it] / sampleRate) }
    }

    /**
     * Band [band]'s coefficients for [gainDb], not normalized, into [raw]: b0, b1, b2, a0, a1, a2. At
     * 0 dB the numerator and the denominator are the same numbers: the filter is exactly the identity.
     */
    private fun design(
        band: Int,
        gainDb: Double,
    ) {
        val a = 10.0.pow(gainDb / 40.0)
        val al = alpha[band]
        val c = cosW[band]
        if (band == shelf) {
            val s = 2.0 * sqrt(a) * al
            raw[0] = a * ((a + 1) + (a - 1) * c + s)
            raw[1] = -2.0 * a * ((a - 1) + (a + 1) * c)
            raw[2] = a * ((a + 1) + (a - 1) * c - s)
            raw[3] = (a + 1) - (a - 1) * c + s
            raw[4] = 2.0 * ((a - 1) - (a + 1) * c)
            raw[5] = (a + 1) - (a - 1) * c - s
        } else {
            raw[0] = 1.0 + al * a
            raw[1] = -2.0 * c
            raw[2] = 1.0 - al * a
            raw[3] = 1.0 + al / a
            raw[4] = -2.0 * c
            raw[5] = 1.0 - al / a
        }
    }

    /** Writes band [band]'s normalized coefficients for [gainDb] into [out] at [offset]: b0, b1, b2, a1, a2. */
    fun coefficients(
        band: Int,
        gainDb: Double,
        out: DoubleArray,
        offset: Int,
    ) {
        design(band, gainDb)
        val a0 = raw[3]
        out[offset] = raw[0] / a0
        out[offset + 1] = raw[1] / a0
        out[offset + 2] = raw[2] / a0
        out[offset + 3] = raw[4] / a0
        out[offset + 4] = raw[5] / a0
    }

    /** Band [band]'s response at [gainDb], in dB, at every grid point, into [out]. */
    private fun responseDb(
        band: Int,
        gainDb: Double,
        out: DoubleArray,
    ) {
        design(band, gainDb)
        val b0 = raw[0]
        val b1 = raw[1]
        val b2 = raw[2]
        val d0 = raw[3]
        val d1 = raw[4]
        val d2 = raw[5]
        for (p in 0 until GRID_POINTS) {
            val nr = b0 + b1 * gridCos1[p] + b2 * gridCos2[p]
            val ni = b1 * gridSin1[p] + b2 * gridSin2[p]
            val dr = d0 + d1 * gridCos1[p] + d2 * gridCos2[p]
            val di = d1 * gridSin1[p] + d2 * gridSin2[p]
            out[p] = 10.0 * log10((nr * nr + ni * ni) / (dr * dr + di * di))
        }
    }

    /**
     * The curve the prototype's FIR draws for [correctionDb] (31 third-octave points), in dB at the
     * grid points: linear gains interpolated linearly in frequency, from 0 Hz to Nyquist, then smoothed
     * as its 8191-tap Hamming window smooths them (a raised cosine of ±11.7 Hz). That smoothing only
     * matters in the low bass, where the third octaves are a few hertz apart: without it the bank
     * missed the FIR by up to 2.2 dB at 40 Hz in full mode, with it by 0.2 dB (bench, 14/12).
     * Below 25 Hz the prototype cut to -12 dB; here that cut scales with [subsonic] (0 to 1), so a
     * correction fading to nothing reaches exactly flat.
     */
    fun targetDb(
        correctionDb: DoubleArray,
        subsonic: Double,
    ): DoubleArray {
        val n = RemasterCorrection.CENTRES.size
        val nodesF = DoubleArray(n + 2)
        val nodesG = DoubleArray(n + 2)
        nodesF[0] = 0.0
        nodesG[0] = correctionDb[0]
        for (i in 0 until n) {
            nodesF[i + 1] = RemasterCorrection.CENTRES[i]
            nodesG[i + 1] = correctionDb[i]
        }
        nodesF[n + 1] = sampleRate / 2.0
        nodesG[n + 1] = correctionDb[n - 1]
        for (i in nodesF.indices) {
            if (nodesF[i] < 25.0) nodesG[i] = minOf(nodesG[i], -12.0 * subsonic)
        }
        val linear = DoubleArray(nodesG.size) { 10.0.pow(nodesG[it] / 20.0) }
        val out = DoubleArray(GRID_POINTS)
        for (p in 0 until GRID_POINTS) {
            var sum = 0.0
            for (j in kernel.indices) sum += kernel[j] * linearAt(abs(grid[p] + kernelOffsets[j]), nodesF, linear)
            out[p] = 20.0 * log10(sum)
        }
        return out
    }

    private fun linearAt(
        f: Double,
        nodesF: DoubleArray,
        linear: DoubleArray,
    ): Double {
        var lo = 0
        var hi = nodesF.size - 1
        if (f >= nodesF[hi]) return linear[hi]
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (nodesF[mid] <= f) lo = mid else hi = mid
        }
        val t = (f - nodesF[lo]) / (nodesF[hi] - nodesF[lo])
        return linear[lo] + t * (linear[hi] - linear[lo])
    }

    /**
     * The band gains, in dB, whose summed response is closest to [target] (dB at the grid points),
     * weighted least squares by Gauss-Newton with a little ridge. A flat target gives all zeros.
     */
    fun fit(target: DoubleArray): DoubleArray {
        val gains = DoubleArray(size)
        if (target.all { abs(it) < FLAT_DB }) return gains
        val response = fitResponse
        val band = fitBand
        val jacobian = fitJacobian
        val normal = fitNormal
        repeat(ITERATIONS) {
            response.fill(0.0)
            for (b in 0 until size) {
                val column = jacobian[b]
                responseDb(b, gains[b], band)
                responseDb(b, gains[b] + STEP_DB, column)
                for (p in 0 until GRID_POINTS) {
                    response[p] += band[p]
                    column[p] = (column[p] - band[p]) / STEP_DB
                }
            }
            for (i in 0 until size) {
                for (j in i until size) {
                    var s = 0.0
                    val ci = jacobian[i]
                    val cj = jacobian[j]
                    for (p in 0 until GRID_POINTS) s += weight[p] * ci[p] * cj[p]
                    normal[i][j] = s
                    normal[j][i] = s
                }
                normal[i][i] += RIDGE
                var e = 0.0
                val ci = jacobian[i]
                for (p in 0 until GRID_POINTS) e += weight[p] * ci[p] * (target[p] - response[p])
                normal[i][size] = e
            }
            val step = solve(normal)
            for (b in 0 until size) gains[b] += step[b]
        }
        return gains
    }

    // The fit's work arrays, kept: it runs every half second on the playback thread.
    private val fitResponse = DoubleArray(GRID_POINTS)
    private val fitBand = DoubleArray(GRID_POINTS)
    private val fitJacobian = Array(size) { DoubleArray(GRID_POINTS) }
    private val fitNormal = Array(size) { DoubleArray(size + 1) }
    private val fitStep = DoubleArray(size)

    /** The bank's response at the grid points for [gains], in dB: for checks. */
    fun responseDb(gains: DoubleArray): DoubleArray {
        val total = DoubleArray(GRID_POINTS)
        val band = DoubleArray(GRID_POINTS)
        for (b in 0 until size) {
            responseDb(b, gains[b], band)
            for (p in 0 until GRID_POINTS) total[p] += band[p]
        }
        return total
    }

    val gridFrequencies: DoubleArray get() = grid.copyOf()

    /** Gaussian elimination with partial pivoting on an augmented square system. */
    private fun solve(m: Array<DoubleArray>): DoubleArray {
        val n = m.size
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
            if (pivot != col) {
                val t = m[pivot]
                m[pivot] = m[col]
                m[col] = t
            }
            val d = m[col][col]
            for (r in col + 1 until n) {
                val f = m[r][col] / d
                if (f == 0.0) continue
                for (c in col until n + 1) m[r][c] -= f * m[col][c]
            }
        }
        val x = fitStep
        for (r in n - 1 downTo 0) {
            var s = m[r][n]
            for (c in r + 1 until n) s -= m[r][c] * x[c]
            x[r] = s / m[r][r]
        }
        return x
    }

    companion object {
        const val Q = 3.0
        private const val SHELF_HZ = 14000.0

        // Half the main lobe of an 8191-point Hamming window at 48 kHz: 2 x 48000 / 8191.
        private const val FIR_SMOOTHING_HZ = 2.0 * 48000.0 / 8191.0
        private const val KERNEL_POINTS = 41
        private const val SHELF_Q = 0.7
        private const val GRID_POINTS = 241
        private const val ITERATIONS = 5
        private const val STEP_DB = 0.1
        private const val RIDGE = 1e-3
        private const val FLAT_DB = 1e-9

        // Band centres stay under 0.45 x the sample rate.
        private const val BAND_LIMIT = 0.45
    }
}
