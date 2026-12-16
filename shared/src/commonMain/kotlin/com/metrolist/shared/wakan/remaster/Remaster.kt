/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * « Remaster auto », its matching equalizer: it measures the song's tonal balance as it plays and
 * moves it toward the target (the AI productions he likes), at [intensity]. The streaming version of
 * the bench prototype's `correction` + `apply_curve`.
 *
 * - One instance per player: the filters and the analysis keep state.
 * - [intensity] 0 to [MAX_INTENSITY] (1 = the prototype's correction, above 1 the same correction
 *   scaled up), set from any thread. At 0, once the last change has faded, the buffer is not
 *   touched at all: the output is the input, bit for bit.
 * - Every change (intensity, or the balance learnt from the song) moves the filter gains linearly over
 *   [RAMP_SECONDS], coefficients refreshed every [BLOCK] frames.
 * - The analysis is causal. On a new song ([newSong]) a fast attack: from the correction playing,
 *   the song's own comes in over [FAST_CONFIDENCE_SECONDS] of sound, moving up to
 *   [FAST_SLEW_DB_PER_SECOND]; after [FAST_SECONDS] what it learns never moves
 *   faster than [SLEW_DB_PER_SECOND] per third octave, so it cannot pump. A song heard before (its id
 *   in a memory of [REMEMBERED_SONGS]) starts at once from its curve, with the slow smoothing.
 *
 * [sourceCurveDb] fixes the song's balance instead of learning it (31 third-octave points relative to
 * 200 Hz-4 kHz, as the bench measures): for the bench, or a balance kept from an earlier listen.
 * [keepLoudness] (the default) offsets the loudness the correction adds or takes away, estimated
 * from the song's balance and the curve (K-weighted, as LUFS): his blind choices were made at equal
 * loudness, so on and off must sound equally loud. It ramps with the curve.
 * [full] (the default, chosen at the 14/12 noon session) corrects the whole gap with wide limits
 * (±8 dB from 120 Hz to 4 kHz, ±10 dB outside), as the prototype's P8; false keeps its weighting
 * and ±4/±6 dB limits.
 *
 * Under [MIN_SAMPLE_RATE] it does nothing (bypassed, bit for bit): too few bands fit under Nyquist.
 * In the playback chain through [com.metrolist.shared.wakan.eq.DeviceSoundChain], on Android and desktop.
 */
class Remaster(
    val sampleRate: Int,
    val channels: Int,
    private val full: Boolean = true,
    sourceCurveDb: DoubleArray? = null,
    private val keepLoudness: Boolean = true,
) {
    /** 0 to [MAX_INTENSITY]. Read once per block of [BLOCK] frames; a change ramps over [RAMP_SECONDS]. */
    @Volatile var intensity: Double = 0.0

    /**
     * The profile he chose (its mode and its colour), read once per block; null keeps [full] and no colour.
     * A change applies at once, without the learning's slow glide, so profiles can be compared by ear.
     */
    @Volatile var profile: RemasterProfile? = null
    private var usedProfile: RemasterProfile? = null
    private var profileJump = false

    // The colour aimed at, filled in place on the audio thread.
    private val colourNow = DoubleArray(RemasterCorrection.CENTRES.size)

    private val bank = RemasterBank(sampleRate)
    private val bands = bank.size
    private val fixedCurve = sourceCurveDb?.copyOf()
    private val analyzer = if (fixedCurve == null) RemasterAnalyzer(sampleRate) else null
    private val rampFrames = (sampleRate * RAMP_SECONDS).roundToInt().coerceAtLeast(1)
    private val aimFrames = (sampleRate * AIM_SECONDS).roundToInt()
    private var sinceAim = aimFrames

    private var usedIntensity = 0.0
    private var active = false
    private var hops = 0
    private var retarget = false

    // The song's correction at full intensity (31 points), and the previous song's while a new one is learnt.
    private val songCorrection = DoubleArray(RemasterCorrection.CENTRES.size)
    private val carried = DoubleArray(RemasterCorrection.CENTRES.size)
    private val learnt = DoubleArray(RemasterCorrection.CENTRES.size)
    private var learntFrames = 0L
    private var fast = true
    private var songId: String? = null
    private var knownBalance: DoubleArray? = null
    private val enabled = sampleRate >= MIN_SAMPLE_RATE

    // What was learnt 1 to 2 s ago: the player tells of a song change after the new song has started,
    // so the last second learnt may hold the next song already.
    private val older = DoubleArray(RemasterCorrection.CENTRES.size)
    private val newer = DoubleArray(RemasterCorrection.CENTRES.size)
    private var newerFrames = 0L
    private var playedFrames = 0L
    private val target = DoubleArray(RemasterCorrection.CENTRES.size)
    private val fitted = DoubleArray(RemasterCorrection.CENTRES.size)
    private var lastSubsonic = 0.0
    private var hasTarget = false

    private val gains = DoubleArray(bands)
    private var levelDb = 0.0
    private var fromLevelDb = 0.0
    private var toLevelDb = 0.0
    private val fromGains = DoubleArray(bands)
    private val toGains = DoubleArray(bands)
    private var rampPosition = -1

    // Per band: b0, b1, b2, a1, a2. Per band and channel: x1, x2, y1, y2 (direct form I).
    private val coefficients = DoubleArray(bands * 5)
    private val state = DoubleArray(bands * channels * 4)

    // The last two input frames while bypassed, to start the filters exactly where the sound is.
    private val last1 = DoubleArray(channels)
    private val last2 = DoubleArray(channels)

    /** True while the buffer passes untouched. */
    var isBypassed = true
        private set

    /** The gains playing now, in dB per band. */
    val gainsDb: DoubleArray get() = gains.copyOf()

    /** The band centres, in Hz. */
    val bandCentres: DoubleArray get() = bank.centres.copyOf()

    /** The correction aimed at now (31 third-octave points, intensity included), in dB. */
    val correctionDb: DoubleArray get() = target.copyOf()

    /** Seconds of sound the song's balance rests on so far (the whole song for a fixed balance). */
    val analysedSeconds: Double get() = analyzer?.seconds ?: Double.POSITIVE_INFINITY

    init {
        for (b in 0 until bands) bank.coefficients(b, 0.0, coefficients, b * 5)
        if (fixedCurve != null) correctionFor(fixedCurve, songCorrection)
    }

    /** Works in place on [frames] interleaved frames of [buffer], ±1 full scale. */
    fun process(
        buffer: DoubleArray,
        frames: Int,
    ) {
        if (!enabled) return
        var start = 0
        while (start < frames) {
            val count = min(BLOCK, frames - start)
            val offset = start * channels
            if (analyzer != null && analyzer.accept(buffer, offset, count, channels) && ++hops >= UPDATE_HOPS) {
                hops = 0
                retarget = true
            }
            val wanted = intensity.let { if (it.isNaN()) 0.0 else it.coerceIn(0.0, MAX_INTENSITY) }
            if (wanted != usedIntensity) {
                usedIntensity = wanted
                retarget = true
            }
            val chosen = profile
            if (chosen != usedProfile) {
                usedProfile = chosen
                profileJump = true
                retarget = true
                sinceAim = aimFrames
            }
            // Gains for this block come from sound already heard: the block's own analysis waits.
            if (rampPosition >= 0) advanceRamp(count)
            if (isBypassed) {
                remember(buffer, offset, count)
            } else {
                filter(buffer, offset, count)
                if (!state[0].isFinite() || !state[state.size - 1].isFinite()) recover(buffer, offset, count)
                if (levelDb != 0.0) {
                    val g = 10.0.pow(levelDb / 20.0)
                    for (i in offset until offset + count * channels) buffer[i] *= g
                }
                if (rampPosition < 0 && settledFlat()) isBypassed = true
            }
            if (sinceAim < aimFrames) sinceAim += count
            learntFrames += count
            playedFrames += count
            if (retarget && sinceAim >= aimFrames) {
                retarget = false
                sinceAim = 0
                aim()
            }
            start += count
        }
    }

    /** After a seek: the filters forget the old sound, the song's balance is kept. */
    fun flush() {
        state.fill(0.0)
        last1.fill(0.0)
        last2.fill(0.0)
        analyzer?.flush()
    }

    /**
     * A new song ([id] null when unknown): back to flat in [RAMP_SECONDS] and a fast attack, or straight
     * to its curve when it was heard before. The song leaving is remembered once learnt.
     */
    fun newSong(id: String? = null) {
        val analyzer = analyzer ?: return
        val leaving = songId
        val balance = analyzer.curve()
        if (leaving != null && balance != null && analyzer.seconds >= REMEMBER_SECONDS) {
            remember(leaving, older.copyOf(), balance)
        }
        songId = id
        val known = id?.let { recall(it) }
        if (known != null) {
            known.first.copyInto(learnt)
            knownBalance = known.second
            fast = false
        } else {
            // From the correction playing toward the new song's: no dip to flat in between.
            knownBalance = null
            fast = true
        }
        learnt.copyInto(carried)
        learnt.copyInto(older)
        learnt.copyInto(newer)
        newerFrames = playedFrames
        analyzer.restart()
        analyzer.flush()
        hops = 0
        learntFrames = 0
        retarget = true
        sinceAim = aimFrames
    }

    private fun aim() {
        val confidence: Double
        val balance: DoubleArray?
        if (analyzer != null) {
            val curve = analyzer.curve()
            if (curve != null) correctionFor(curve, songCorrection) else songCorrection.fill(0.0)
            confidence = min(1.0, analyzer.seconds / if (fast) FAST_CONFIDENCE_SECONDS else CONFIDENCE_SECONDS)
            balance = curve ?: knownBalance
        } else {
            confidence = 1.0
            balance = fixedCurve
        }
        // What the analysis learnt moves at SLEW_DB_PER_SECOND at most: a section that changes the
        // balance, or a band crossing one of the prototype's thresholds, glides instead of jumping.
        val slew = if (fast && analyzer != null && analyzer.seconds < FAST_SECONDS) FAST_SLEW_DB_PER_SECOND else SLEW_DB_PER_SECOND
        val step = slew * learntFrames / sampleRate
        learntFrames = 0
        if (playedFrames - newerFrames >= sampleRate) {
            newer.copyInto(older)
            learnt.copyInto(newer)
            newerFrames = playedFrames
        }
        val jump = profileJump
        profileJump = false
        // A fixed balance (the bench) was corrected once: again in the new profile's mode.
        if (jump && fixedCurve != null) correctionFor(fixedCurve, songCorrection)
        val colour = colourFor(balance)
        for (i in target.indices) {
            val wanted = carried[i] * (1.0 - confidence) + songCorrection[i] * confidence
            learnt[i] = if (analyzer == null || jump) wanted else learnt[i] + (wanted - learnt[i]).coerceIn(-step, step)
            target[i] = usedIntensity * (learnt[i] + colour[i])
        }
        // The prototype's cut under 25 Hz is -12 dB whatever the intensity, once on.
        val subsonic = min(usedIntensity, 1.0)
        // Once the song is learnt its balance hardly moves: no new fit for less than SKIP_DB anywhere.
        if (hasTarget && subsonic == lastSubsonic && usedIntensity != 0.0 && closeTo(fitted, target)) return
        target.copyInto(fitted)
        val next =
            if (usedIntensity == 0.0) DoubleArray(bands) else bank.fit(bank.targetDb(target, subsonic))
        val nextLevel = if (keepLoudness && usedIntensity != 0.0 && balance != null) -loudnessChangeDb(balance, target) else 0.0
        if (hasTarget && subsonic == lastSubsonic && next.contentEquals(toGains) && nextLevel == toLevelDb) return
        hasTarget = true
        lastSubsonic = subsonic
        if (next.contentEquals(gains) && nextLevel == levelDb && rampPosition < 0) {
            next.copyInto(toGains)
            toLevelDb = nextLevel
            return
        }
        gains.copyInto(fromGains)
        next.copyInto(toGains)
        fromLevelDb = levelDb
        toLevelDb = nextLevel
        rampPosition = 0
        if (isBypassed) {
            prime()
            isBypassed = false
        }
    }

    /**
     * Back to flat at once, filters at rest, nothing playing through: for a chain switched on again
     * after a while off. What was learnt is kept; the next block ramps in from flat.
     */
    fun reset() {
        gains.fill(0.0)
        fromGains.fill(0.0)
        toGains.fill(0.0)
        levelDb = 0.0
        fromLevelDb = 0.0
        toLevelDb = 0.0
        rampPosition = -1
        for (b in 0 until bands) bank.coefficients(b, 0.0, coefficients, b * 5)
        state.fill(0.0)
        last1.fill(0.0)
        last2.fill(0.0)
        isBypassed = true
        hasTarget = false
        retarget = true
        sinceAim = aimFrames
    }

    /** The filters blew up (never seen; the last line of defence): silence for this block, filters at rest. */
    private fun recover(
        buffer: DoubleArray,
        offset: Int,
        count: Int,
    ) {
        state.fill(0.0)
        buffer.fill(0.0, offset, offset + count * channels)
    }

    /**
     * How much louder (dB, K-weighted as LUFS) the song gets through [correctionDb] (31 points), for a
     * song whose balance is [balance] (dB per third octave, any reference).
     */
    private fun loudnessChangeDb(
        balance: DoubleArray,
        correctionDb: DoubleArray,
    ): Double {
        var before = 0.0
        var after = 0.0
        for (i in balance.indices) {
            val p = 10.0.pow(balance[i] / 10.0) * K_WEIGHT[i]
            before += p
            after += p * 10.0.pow(correctionDb[i] / 10.0)
        }
        return if (before > 0.0) 10.0 * log10(after / before) else 0.0
    }

    private fun closeTo(
        a: DoubleArray,
        b: DoubleArray,
    ): Boolean {
        for (i in a.indices) if (abs(a[i] - b[i]) >= SKIP_DB) return false
        return true
    }

    /** The song's correction at full intensity, with the on/off decision kept from one update to the next. */
    private fun correctionFor(
        curve: DoubleArray,
        out: DoubleArray,
    ) {
        val gap = RemasterCorrection.gap(curve)
        active = if (active) gap >= RemasterCorrection.INACTIVE_DB else gap >= RemasterCorrection.ACTIVE_DB
        if (active) RemasterCorrection.of(curve, usedProfile?.full ?: full).copyInto(out) else out.fill(0.0)
    }

    /**
     * The profile's colour, added whether or not the song needed a correction; no boost under 63 Hz
     * where the song has almost nothing (rumble), as in [RemasterCorrection.of].
     */
    private fun colourFor(balance: DoubleArray?): DoubleArray {
        val chosen = usedProfile
        val colour = colourNow
        if (chosen == null || chosen.plain) {
            colour.fill(0.0)
            return colour
        }
        chosen.colourDb.copyInto(colour)
        if (balance != null) {
            var reference = Double.NEGATIVE_INFINITY
            for (i in colour.indices) if (RemasterCorrection.CENTRES[i] in 63.0..125.0) reference = max(reference, balance[i])
            for (i in colour.indices) {
                if (RemasterCorrection.CENTRES[i] < 63.0 && balance[i] < reference - 25.0) colour[i] = min(colour[i], 0.0)
            }
        }
        return colour
    }

    private fun advanceRamp(count: Int) {
        rampPosition += count
        val t = min(1.0, rampPosition.toDouble() / rampFrames)
        for (b in 0 until bands) {
            gains[b] = if (t >= 1.0) toGains[b] else fromGains[b] + (toGains[b] - fromGains[b]) * t
            bank.coefficients(b, gains[b], coefficients, b * 5)
        }
        levelDb = if (t >= 1.0) toLevelDb else fromLevelDb + (toLevelDb - fromLevelDb) * t
        if (t >= 1.0) rampPosition = -1
    }

    private fun filter(
        buffer: DoubleArray,
        offset: Int,
        count: Int,
    ) {
        if (channels == 2) {
            filterStereo(buffer, offset, count)
            return
        }
        for (c in 0 until channels) {
            for (b in 0 until bands) {
                val k = b * 5
                val b0 = coefficients[k]
                val b1 = coefficients[k + 1]
                val b2 = coefficients[k + 2]
                val a1 = coefficients[k + 3]
                val a2 = coefficients[k + 4]
                val s = (b * channels + c) * 4
                var x1 = state[s]
                var x2 = state[s + 1]
                var y1 = state[s + 2]
                var y2 = state[s + 3]
                var i = offset + c
                repeat(count) {
                    val x = buffer[i]
                    val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                    x2 = x1
                    x1 = x
                    y2 = y1
                    y1 = y
                    buffer[i] = y
                    i += channels
                }
                if (!y1.isFinite() || !y2.isFinite()) {
                    // A broken input must not leave the filters ringing forever.
                    x1 = 0.0
                    x2 = 0.0
                    y1 = 0.0
                    y2 = 0.0
                }
                state[s] = x1
                state[s + 1] = x2
                state[s + 2] = y1
                state[s + 3] = y2
            }
        }
    }

    /** The same arithmetic, both channels in one pass: two independent chains keep the processor busy. */
    private fun filterStereo(
        buffer: DoubleArray,
        offset: Int,
        count: Int,
    ) {
        for (b in 0 until bands) {
            val k = b * 5
            val b0 = coefficients[k]
            val b1 = coefficients[k + 1]
            val b2 = coefficients[k + 2]
            val a1 = coefficients[k + 3]
            val a2 = coefficients[k + 4]
            val s = b * 8
            var lx1 = state[s]
            var lx2 = state[s + 1]
            var ly1 = state[s + 2]
            var ly2 = state[s + 3]
            var rx1 = state[s + 4]
            var rx2 = state[s + 5]
            var ry1 = state[s + 6]
            var ry2 = state[s + 7]
            var i = offset
            repeat(count) {
                val l = buffer[i]
                val r = buffer[i + 1]
                val yl = b0 * l + b1 * lx1 + b2 * lx2 - a1 * ly1 - a2 * ly2
                val yr = b0 * r + b1 * rx1 + b2 * rx2 - a1 * ry1 - a2 * ry2
                lx2 = lx1
                lx1 = l
                ly2 = ly1
                ly1 = yl
                rx2 = rx1
                rx1 = r
                ry2 = ry1
                ry1 = yr
                buffer[i] = yl
                buffer[i + 1] = yr
                i += 2
            }
            if (!ly1.isFinite() || !ly2.isFinite() || !ry1.isFinite() || !ry2.isFinite()) {
                lx1 = 0.0
                lx2 = 0.0
                ly1 = 0.0
                ly2 = 0.0
                rx1 = 0.0
                rx2 = 0.0
                ry1 = 0.0
                ry2 = 0.0
            }
            state[s] = lx1
            state[s + 1] = lx2
            state[s + 2] = ly1
            state[s + 3] = ly2
            state[s + 4] = rx1
            state[s + 5] = rx2
            state[s + 6] = ry1
            state[s + 7] = ry2
        }
    }

    private fun remember(
        buffer: DoubleArray,
        offset: Int,
        count: Int,
    ) {
        for (c in 0 until channels) {
            if (count >= 2) {
                last1[c] = buffer[offset + (count - 1) * channels + c]
                last2[c] = buffer[offset + (count - 2) * channels + c]
            } else {
                last2[c] = last1[c]
                last1[c] = buffer[offset + c]
            }
        }
    }

    /** Filters at 0 dB fed with the sound's own history: their output starts equal to the input. */
    private fun prime() {
        for (b in 0 until bands) {
            for (c in 0 until channels) {
                val s = (b * channels + c) * 4
                state[s] = last1[c]
                state[s + 1] = last2[c]
                state[s + 2] = last1[c]
                state[s + 3] = last2[c]
            }
        }
    }

    /** All gains at 0 dB and every filter's memory equal to its input's: the filters are the identity now. */
    private fun settledFlat(): Boolean {
        if (levelDb != 0.0) return false
        for (g in gains) if (g != 0.0) return false
        for (s in state.indices step 4) {
            if (abs(state[s] - state[s + 2]) > SETTLED || abs(state[s + 1] - state[s + 3]) > SETTLED) return false
        }
        return true
    }

    companion object {
        const val RAMP_SECONDS = 0.2

        /** What he chose on 14/12 noon (full mode, 100 %). */
        const val DEFAULT_INTENSITY = 1.0
        const val MAX_INTENSITY = 1.6

        /** BS.1770 K-weighting (its 48 kHz filters) at each third-octave centre, as a power ratio. */
        private val K_WEIGHT =
            DoubleArray(RemasterCorrection.CENTRES.size) { i ->
                val w = 2.0 * PI * RemasterCorrection.CENTRES[i] / 48000.0
                power(w, 1.53512485958697, -2.69169618940638, 1.19839281085285, -1.69065929318241, 0.73248077421585) *
                    power(w, 1.0, -2.0, 1.0, -1.99004745483398, 0.99007225036621)
            }

        private fun power(
            w: Double,
            b0: Double,
            b1: Double,
            b2: Double,
            a1: Double,
            a2: Double,
        ): Double {
            val nr = b0 + b1 * cos(w) + b2 * cos(2 * w)
            val ni = b1 * sin(w) + b2 * sin(2 * w)
            val dr = 1.0 + a1 * cos(w) + a2 * cos(2 * w)
            val di = a1 * sin(w) + a2 * sin(2 * w)
            return (nr * nr + ni * ni) / (dr * dr + di * di)
        }
        const val CONFIDENCE_SECONDS = 30.0
        const val BLOCK = 32

        // A slider dragged sends many values: the bank is fitted again at most every 50 ms.
        private const val AIM_SECONDS = 0.05

        // The analysis gives a frame every ~0.17 s; the correction is fitted again every 3 (~0.5 s).
        private const val UPDATE_HOPS = 3
        private const val SKIP_DB = 0.02
        const val SLEW_DB_PER_SECOND = 0.3

        /** Under this sample rate the module stays bypassed. */
        const val MIN_SAMPLE_RATE = 32_000

        // A new song: its own correction in over 4 s of sound, at up to 3 dB/s, for its first 12 s.
        const val FAST_CONFIDENCE_SECONDS = 4.0
        const val FAST_SECONDS = 12.0
        const val FAST_SLEW_DB_PER_SECOND = 3.0

        // Songs heard for 30 s or more keep their curve, for the last 200 songs (all players together).
        const val REMEMBER_SECONDS = 30.0
        const val REMEMBERED_SONGS = 200
        private val songsLock = SynchronizedObject()

        // In order of use, the latest last.
        private val songs = LinkedHashMap<String, Pair<DoubleArray, DoubleArray>>()

        private fun remember(
            id: String,
            correction: DoubleArray,
            balance: DoubleArray,
        ) = synchronized(songsLock) {
            songs.remove(id)
            songs[id] = correction to balance
            if (songs.size > REMEMBERED_SONGS) songs.remove(songs.keys.first())
        }

        private fun recall(id: String): Pair<DoubleArray, DoubleArray>? =
            synchronized(songsLock) {
                songs.remove(id)?.also { songs[id] = it }
            }

        // Far under a 24-bit step (6e-8).
        private const val SETTLED = 1e-10
    }
}
