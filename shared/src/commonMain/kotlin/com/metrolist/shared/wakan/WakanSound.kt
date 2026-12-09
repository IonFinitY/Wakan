/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.shared.equalizer.EqualizerProfile
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.equalizer.FilterType
import com.metrolist.shared.equalizer.MAX_EQUALIZER_BANDS
import com.metrolist.shared.equalizer.ParametricEqBand
import com.metrolist.shared.equalizer.ParametricEqualizer
import com.metrolist.shared.settings.Settings
import kotlin.math.ceil
import kotlin.math.pow

/**
 * The "Wakan sound", on top of a headphones' AutoEQ correction. AutoEQ already brings them to its in-ear
 * target, which follows Harman's (the sound of Harman and Bang & Olufsen speakers); this only adds a
 * little more bass and a touch of presence, never brightness, and lowers the preamp so nothing clips.
 */
object WakanSound {
    /** Fuller bass without boom: a gentle shelf below ~105 Hz, as wide as the target's own. */
    val BASS = ParametricEqBand(frequency = 105.0, gain = 2.0, q = 0.7, filterType = FilterType.LSC)

    /** Clearer voices and instruments: a wide, small lift around 3 kHz; nothing above (no harshness). */
    val CLARITY = ParametricEqBand(frequency = 3000.0, gain = 1.0, q = 0.9, filterType = FilterType.PK)

    // Where the correction already lifts the presence region this much, more would turn harsh.
    private const val CLARITY_LIMIT_DB = 6.0

    private const val ID_MARK = "#wakan"
    private const val AUTOEQ_PREFIX = "autoeq:"
    private const val NAME_MARK = " · Wakan"
    private const val SAMPLE_RATE = 48_000

    fun isTuned(profileId: String?): Boolean = profileId?.endsWith(ID_MARK) == true

    fun tunedId(profileId: String): String = profileId + ID_MARK

    /** An AutoEQ correction: put on by Wakan for headphones, or picked in the AutoEQ wizard (named after its source). */
    fun isAutoEq(profile: EqualizerProfile?): Boolean =
        profile != null && (profile.id.startsWith(AUTOEQ_PREFIX) || profile.source !in setOf("unknown", "preset", "custom"))

    /**
     * Whether a headphones' remembered choice may be the plain AutoEQ correction Wakan put on by
     * itself before the Wakan sound existed: on, an "autoeq:" profile (a correction picked in the
     * AutoEQ wizard gets a "custom_" one), not already tuned, with the Wakan sound wanted.
     */
    fun mayUpgrade(
        profileId: String,
        enabled: Boolean,
        wakanSoundOn: Boolean,
    ): Boolean = wakanSoundOn && enabled && profileId.startsWith(AUTOEQ_PREFIX) && !isTuned(profileId)

    /**
     * Whether that choice is moved, once, to its "· Wakan" version: it is exactly the correction Wakan
     * puts on for these headphones ([plainId]), and [stored] still has the bands and preamp AutoEQ
     * serves ([fresh]): a correction the user edited and saved keeps his changes.
     */
    fun upgradesToWakanSound(
        profileId: String,
        enabled: Boolean,
        wakanSoundOn: Boolean,
        plainId: String,
        stored: EqualizerProfile?,
        fresh: EqualizerProfile,
    ): Boolean =
        mayUpgrade(profileId, enabled, wakanSoundOn) && profileId == plainId && stored != null &&
            stored.bands == fresh.bands && stored.preamp == fresh.preamp

    /** The correction with the Wakan sound on top, e.g. "SoundPeats Air5 · Wakan". */
    fun tune(profile: EqualizerProfile): EqualizerProfile {
        if (isTuned(profile.id)) return profile
        val presence = peakDb(profile.bands, 2_000.0, 4_000.0)
        val added = listOfNotNull(BASS, CLARITY.takeIf { presence <= CLARITY_LIMIT_DB }).take(MAX_EQUALIZER_BANDS - profile.bands.size)
        val bands = profile.bands + added
        return profile.copy(
            id = tunedId(profile.id),
            name = profile.name.replace(PARENTHESES, "").trim() + NAME_MARK,
            bands = bands,
            preamp = minOf(profile.preamp, safePreamp(bands)),
        )
    }

    /** Back to the correction alone, when its own profile is gone. */
    fun untune(profile: EqualizerProfile): EqualizerProfile {
        if (!isTuned(profile.id)) return profile
        var bands = profile.bands
        while (bands.lastOrNull() == BASS || bands.lastOrNull() == CLARITY) bands = bands.dropLast(1)
        return profile.copy(
            id = profile.id.removeSuffix(ID_MARK),
            name = profile.name.removeSuffix(NAME_MARK),
            bands = bands,
            preamp = safePreamp(bands),
        )
    }

    /** The preamp that keeps the loudest frequency at or below full scale (rounded down to 0.1 dB). */
    fun safePreamp(bands: List<ParametricEqBand>): Double = -ceil(peakDb(bands, 20.0, 20_000.0).coerceAtLeast(0.0) * 10) / 10

    /** The bands' gain at a frequency, preamp left out, as the player's equalizer computes it. */
    fun responseDb(
        bands: List<ParametricEqBand>,
        frequency: Double,
    ): Double = equalizer(bands).responseDb(frequency)

    private fun peakDb(
        bands: List<ParametricEqBand>,
        from: Double,
        to: Double,
    ): Double {
        val equalizer = equalizer(bands)
        val steps = 200
        return (0..steps).maxOf { equalizer.responseDb(from * (to / from).pow(it.toDouble() / steps)) }
    }

    private fun equalizer(bands: List<ParametricEqBand>) =
        ParametricEqualizer(SAMPLE_RATE, 1).apply { update(EqualizerProfile(id = "", name = "", bands = bands)) }

    /** Turns the Wakan sound on or off for the AutoEQ correction in use, and remembers it for next headphones. */
    fun set(on: Boolean) {
        Settings.shared.wakanSound = on
        val active = EqualizerProfiles.activeProfile ?: return
        if (!isAutoEq(active) || isTuned(active.id) == on) return
        val wanted = if (on) tunedId(active.id) else active.id.removeSuffix(ID_MARK)
        if (EqualizerProfiles.profiles.any { it.id == wanted }) {
            EqualizerProfiles.setActive(wanted)
        } else {
            EqualizerProfiles.add(if (on) tune(active) else untune(active), Settings.shared.equalizerEnabled)
        }
    }

    private val PARENTHESES = Regex("""\s*\([^)]*\)""")
}
