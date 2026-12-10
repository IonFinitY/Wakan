/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.shared.equalizer.EqualizerConfiguration
import com.metrolist.shared.equalizer.EqualizerPreset
import com.metrolist.shared.equalizer.EqualizerProfile
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.equalizer.FilterType
import com.metrolist.shared.equalizer.ParametricEqBand
import com.metrolist.shared.equalizer.createEqualizerBands
import com.metrolist.shared.settings.Settings
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/** The three parts of Wakan: each has its own sound. */
enum class WakanPart { MUSIC, VIDEO, TV }

/** What the sound comes out of: decides how the immersion is made. */
enum class WakanDeviceKind { PHONE, HEADPHONES, SPEAKER, CAR }

/** How much space around the sound. */
enum class WakanImmersion {
    OFF,
    NATURAL,
    IMMERSIVE,
    ;

    companion object {
        fun of(id: String): WakanImmersion = entries.firstOrNull { it.name == id } ?: NATURAL
    }
}

private fun pk(
    frequency: Double,
    gain: Double,
    q: Double,
) = ParametricEqBand(frequency, gain, q, FilterType.PK)

private fun lowShelf(
    frequency: Double,
    gain: Double,
) = ParametricEqBand(frequency, gain, 0.7, FilterType.LSC)

private fun highShelf(
    frequency: Double,
    gain: Double,
) = ParametricEqBand(frequency, gain, 0.7, FilterType.HSC)

/**
 * What the sound is made for, on top of the device's correction (which brings any device to the
 * Harman target, the sound of Harman and Bang & Olufsen speakers). [width] narrows or widens the
 * stereo image: voices sit in the middle, so a narrower image brings them forward.
 */
enum class WakanAmbiance(
    val id: String,
    val bands: List<ParametricEqBand>,
    val width: Double = 1.0,
) {
    NEUTRAL("neutral", emptyList()),

    /** The Wakan sound: fuller bass without boom, a touch of presence, never brightness. */
    MUSIC("music", listOf(WakanSound.BASS, WakanSound.CLARITY)),

    /** Deep bass for the explosions, dialogue lifted, a little air for the room. */
    CINEMA("cinema", listOf(lowShelf(60.0, 3.0), pk(250.0, -1.0, 1.0), pk(2500.0, 1.5, 1.2), highShelf(10_000.0, 1.0))),

    /** Open and airy, as from the middle of the hall. */
    CONCERT("concert", listOf(lowShelf(90.0, 1.5), pk(500.0, -1.0, 0.8), pk(4000.0, 1.0, 1.0), highShelf(9000.0, 1.5)), 1.1),

    /** Voices first: news, talk, interviews. */
    VOICE("voice", listOf(lowShelf(120.0, -2.0), pk(300.0, -1.0, 1.0), pk(2200.0, 3.0, 1.0), pk(5000.0, 1.0, 1.5)), 0.75),

    /** More bass, kept clean. */
    BASS("bass", listOf(lowShelf(90.0, 4.5), pk(250.0, -1.0, 1.0))),

    /** Late at night: less bass and highs, voices kept clear. */
    NIGHT("night", listOf(lowShelf(100.0, -3.0), pk(2500.0, 2.0, 1.0), highShelf(8000.0, -2.0)), 0.85),
    ;

    companion object {
        fun of(id: String?): WakanAmbiance? = entries.firstOrNull { it.id == id }
    }
}

/** The five simple sliders, added on top of everything else. */
enum class WakanTweak(
    val band: (Double) -> ParametricEqBand,
) {
    BASS({ lowShelf(80.0, it) }),
    WARMTH({ pk(250.0, it, 0.9) }),
    VOICE({ pk(1500.0, it, 0.9) }),
    CLARITY({ pk(4000.0, it, 0.9) }),
    AIR({ highShelf(10_000.0, it) }),
}

/** Corrections Wakan knows by itself, for devices AutoEQ has never measured. */
object WakanDeviceProfiles {
    const val NONE = "none"
    const val PHONE = "wakan:phone"
    const val IN_EAR = "wakan:in_ear"
    const val EARBUDS_OPEN = "wakan:earbuds_open"
    const val HEADPHONES_CLOSED = "wakan:headphones_closed"
    const val HEADPHONES_OPEN = "wakan:headphones_open"
    const val SPEAKER_SMALL = "wakan:speaker_small"
    const val SPEAKER_BIG = "wakan:speaker_big"
    const val SPEAKER_PC = "wakan:speaker_pc"
    const val CAR = "wakan:car"
    const val CAR_HIFI = "wakan:car_hifi"
    const val CAR_BO = "wakan:car_bo"
    const val MEGABOOM = "wakan:megaboom3"

    /** The kinds of device anyone may have: chosen by themselves when the exact model is unknown. */
    val types = listOf(IN_EAR, EARBUDS_OPEN, HEADPHONES_CLOSED, HEADPHONES_OPEN, SPEAKER_SMALL, SPEAKER_BIG, SPEAKER_PC, CAR, CAR_HIFI)

    val builtIn = listOf(PHONE) + types + listOf(CAR_BO, MEGABOOM)

    /**
     * The phone's own speakers: nothing below what they can play (no distortion when the bass is
     * lifted), a little body above, and their usual harshness taken off.
     */
    private val phone =
        listOf(
            ParametricEqBand(150.0, 0.0, 0.7, FilterType.HPQ),
            pk(250.0, 1.5, 1.0),
            pk(3000.0, -1.0, 1.5),
        )

    // The types: what most models of the kind get wrong against the Harman target, kept gentle since
    // the exact model is unknown.

    /** Sealed earbuds: a mid-bass bump, the ear's own lift around 3 kHz missing, a sibilant peak. */
    private val inEar = listOf(pk(200.0, -1.5, 0.9), pk(3000.0, 2.0, 1.2), pk(7000.0, -2.0, 2.5))

    /** Unsealed earbuds (AirPods style): the bass leaks out of the ear. */
    private val earbudsOpen = listOf(lowShelf(110.0, 3.5), pk(4500.0, -1.0, 2.0))

    /** Closed headphones: boomy around 150 Hz, voices a little behind, hard highs. */
    private val headphonesClosed = listOf(pk(150.0, -1.5, 0.9), pk(2800.0, 1.5, 1.2), pk(8500.0, -1.5, 2.0))

    /** Open headphones: the deep bass rolls off. */
    private val headphonesOpen = listOf(lowShelf(70.0, 3.0), pk(2500.0, 1.0, 1.2), pk(7000.0, -1.0, 2.0))

    /** Small Bluetooth speakers: nothing they cannot play, their bass hump and hard highs eased, voices out. */
    private val speakerSmall =
        listOf(
            ParametricEqBand(60.0, 0.0, 0.7, FilterType.HPQ),
            pk(140.0, -1.5, 1.0),
            pk(2000.0, 1.5, 1.0),
            pk(6000.0, -1.0, 2.0),
        )

    /** Big speakers and soundbars: a boxy low end and buried dialogue. */
    private val speakerBig = listOf(pk(110.0, -1.0, 1.0), pk(300.0, -1.0, 1.0), pk(2500.0, 1.5, 1.0), highShelf(10_000.0, 1.0))

    /**
     * Computer speakers, a computer the phone plays through included: small boxes on the desk, close
     * to the ears, with a bass hump from the desk and the wall behind, nothing really below 60 Hz.
     */
    private val speakerPc =
        listOf(
            ParametricEqBand(60.0, 0.0, 0.7, FilterType.HPQ),
            pk(120.0, -2.0, 1.0),
            pk(400.0, -1.0, 1.0),
            pk(2500.0, 1.0, 1.0),
        )

    /** Any car: the cabin already adds bass; it booms around the doors and hides the voices under road noise. */
    private val car =
        listOf(
            lowShelf(80.0, 1.0),
            pk(220.0, -2.0, 1.0),
            pk(3000.0, 1.5, 1.0),
            pk(8000.0, -1.0, 1.5),
        )

    /**
     * An Audi with its Bang & Olufsen system (15 to 19 speakers, already tuned by B&O): only the
     * cabin's own faults are taken off — door boom, a boxy low-mid — voices lifted over road noise,
     * the dashboard tweeters' hardness softened and the air B&O is known for kept. Any car with a
     * premium system (Bose, Harman Kardon, Burmester…) has the same faults.
     */
    private val carBangOlufsen =
        listOf(
            pk(180.0, -1.5, 1.0),
            pk(400.0, -1.0, 1.2),
            pk(3200.0, 1.5, 1.0),
            pk(7500.0, -1.0, 2.0),
            highShelf(12_000.0, 1.0),
        )

    /**
     * Ultimate Ears Megaboom 3: a bass hump around 120 Hz, a dip in the voices and a peak near 5 kHz;
     * nothing below 45 Hz, which it cannot play and which would only make it distort.
     */
    private val megaboom =
        listOf(
            ParametricEqBand(45.0, 0.0, 0.7, FilterType.HPQ),
            pk(120.0, -1.5, 1.0),
            pk(1500.0, 1.5, 1.0),
            pk(5000.0, -1.5, 2.0),
        )

    fun bands(id: String): List<ParametricEqBand>? =
        when (id) {
            PHONE -> phone
            IN_EAR -> inEar
            EARBUDS_OPEN -> earbudsOpen
            HEADPHONES_CLOSED -> headphonesClosed
            HEADPHONES_OPEN -> headphonesOpen
            SPEAKER_SMALL -> speakerSmall
            SPEAKER_BIG -> speakerBig
            SPEAKER_PC -> speakerPc
            CAR -> car
            CAR_HIFI, CAR_BO -> carBangOlufsen
            MEGABOOM -> megaboom
            NONE -> emptyList()
            else -> null
        }

    /** The correction a device's name calls for without AutoEQ; null to look it up in AutoEQ. */
    fun guess(name: String): String? {
        val lower = name.lowercase()
        val words = lower.split(NOT_WORD).filter { it.isNotEmpty() }
        return when {
            name.isEmpty() -> PHONE
            "megaboom" in lower -> MEGABOOM
            "audi" in words -> CAR_BO
            words.any { it in CAR_WORDS } || lower.startsWith("my car") -> CAR
            words.any { it in PC_WORDS } || PC_PREFIXES.any { lower.startsWith(it) } -> SPEAKER_PC
            words.any { it in BIG_SPEAKER_WORDS } || "barre de son" in lower -> SPEAKER_BIG
            SPEAKER_WORDS.any { it in lower } -> SPEAKER_SMALL
            else -> null
        }
    }

    /**
     * The type for a device AutoEQ does not know, from what the phone says it is ([kind], null when
     * it cannot tell) and its name: most Bluetooth headphones today are earbuds.
     */
    fun typeFor(
        name: String,
        kind: WakanDeviceKind?,
    ): String {
        guess(name)?.let { return it }
        val lower = name.lowercase()
        val words = lower.split(NOT_WORD).filter { it.isNotEmpty() }
        return when (kind) {
            WakanDeviceKind.CAR -> CAR
            WakanDeviceKind.SPEAKER -> SPEAKER_SMALL
            WakanDeviceKind.PHONE -> PHONE
            else ->
                when {
                    words.any { it in OVER_EAR_WORDS } || lower.startsWith("wh-") -> HEADPHONES_CLOSED
                    else -> IN_EAR
                }
        }
    }

    fun kind(
        name: String,
        correctionId: String,
    ): WakanDeviceKind =
        when {
            name.isEmpty() -> WakanDeviceKind.PHONE
            correctionId == CAR || correctionId == CAR_HIFI || correctionId == CAR_BO -> WakanDeviceKind.CAR
            correctionId == MEGABOOM || correctionId in SPEAKER_TYPES -> WakanDeviceKind.SPEAKER
            correctionId in HEADPHONE_TYPES || correctionId.startsWith("autoeq:") -> WakanDeviceKind.HEADPHONES
            guess(name) == CAR || guess(name) == CAR_BO -> WakanDeviceKind.CAR
            guess(name) in SPEAKER_TYPES -> WakanDeviceKind.SPEAKER
            else -> WakanDeviceKind.HEADPHONES
        }

    private val HEADPHONE_TYPES = setOf(IN_EAR, EARBUDS_OPEN, HEADPHONES_CLOSED, HEADPHONES_OPEN)

    private val SPEAKER_TYPES = setOf(SPEAKER_SMALL, SPEAKER_BIG, SPEAKER_PC)

    // Windows names computers "DESKTOP-…" or "LAPTOP-…" by itself.
    private val PC_PREFIXES = listOf("desktop-", "laptop-")

    private val PC_WORDS = setOf("pc", "computer", "ordinateur", "macbook", "imac", "windows")

    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")

    private val CAR_WORDS =
        setOf(
            "vw", "volkswagen", "mmi", "car", "carplay", "peugeot", "renault", "citroen", "dacia", "toyota", "mercedes",
            "bmw", "mini", "skoda", "seat", "cupra", "ford", "sync", "kia", "hyundai", "tesla", "volvo", "opel", "fiat",
            "nissan", "mazda", "honda", "porsche", "uconnect", "mbux",
        )

    private val SPEAKER_WORDS = listOf("boom", "speaker", "flip", "charge", "jbl go", "soundlink", "enceinte", "beosound", "sonos")

    private val BIG_SPEAKER_WORDS = setOf("soundbar", "bar", "partybox", "boombox", "sonos", "beosound", "homepod")

    private val OVER_EAR_WORDS = setOf("headphones", "headphone", "casque", "max", "qc", "momentum", "overear", "over")
}

/**
 * Wakan's one sound: the correction of the device it comes out of, the ambiance of the part
 * playing (or the one picked by hand), the user's five sliders, and the bass and highs kept at low
 * volume. The player's audio processing reads it on every buffer: it is cached until a setting,
 * the device or the volume changes.
 */
object WakanAudio {
    /** The output in use: Bluetooth or wired name, "" for the phone itself. */
    @Volatile var output: String = ""

    /** The media volume, 0 to 1, as the phone sets it. */
    @Volatile var volume: Double = 1.0

    data class Spatial(
        val crossfeed: Double,
        val width: Double,
        val room: Double,
    ) {
        val isActive: Boolean get() = crossfeed > 0.0 || width != 1.0 || room > 0.0

        companion object {
            val NONE = Spatial(0.0, 1.0, 0.0)
        }
    }

    private data class Key(
        val part: WakanPart,
        val output: String,
        val on: Boolean,
        val auto: Boolean,
        val devices: String,
        val parts: String,
        val manual: String,
        val tweaks: String,
        val loudness: Boolean,
        val volumeStep: Int,
        val immersion: String,
        val profiles: String,
    )

    private class Cached(
        val key: Key,
        val configuration: EqualizerConfiguration,
        val spatial: Spatial,
    )

    @Volatile private var cache = arrayOfNulls<Cached>(WakanPart.entries.size)

    private val DEFAULT_PARTS =
        mapOf(WakanPart.MUSIC to WakanAmbiance.MUSIC, WakanPart.VIDEO to WakanAmbiance.CINEMA, WakanPart.TV to WakanAmbiance.CINEMA)

    fun configuration(part: WakanPart): EqualizerConfiguration = cached(part).configuration

    fun spatial(part: WakanPart): Spatial = cached(part).spatial

    private fun cached(part: WakanPart): Cached {
        val settings = Settings.shared
        val key =
            Key(
                part = part,
                output = output,
                on = settings.wakanSoundOn,
                auto = settings.wakanSoundAuto,
                devices = settings.wakanSoundDevices,
                parts = settings.wakanSoundParts,
                manual = settings.wakanSoundManual,
                tweaks = settings.wakanSoundTweaks,
                loudness = settings.wakanSoundLoudness,
                volumeStep = (volume.coerceIn(0.0, 1.0) * 20).roundToInt(),
                immersion = settings.wakanSoundImmersion,
                profiles = settings.equalizerProfilesJson,
            )
        cache[part.ordinal]?.let { if (it.key == key) return it }
        return build(key).also { cache = cache.copyOf().apply { this[part.ordinal] = it } }
    }

    private fun build(key: Key): Cached {
        if (!key.on) return Cached(key, EqualizerConfiguration(null, 0.0), Spatial.NONE)
        val correctionId = correctionFor(key.output)
        val correction = correctionBands(correctionId)
        val ambiance = ambianceFor(key.part)
        val sound = soundBands(key.part)
        val tweaks = tweaks().mapNotNull { (tweak, db) -> tweak.band(db).takeIf { db != 0.0 } }
        val loudness = if (key.loudness) loudnessBands(key.volumeStep / 20.0) else emptyList()
        val bands = correction + sound + tweaks + loudness
        val profile =
            if (bands.isEmpty()) {
                null
            } else {
                // Clean first: the loudest frequency stays a little under full scale, the limiter takes the rest.
                val preamp = -(-WakanSound.safePreamp(bands) - PREAMP_LEEWAY_DB).coerceAtLeast(0.0)
                EqualizerProfile(id = "wakan:sound", name = "Wakan", bands = bands, preamp = preamp, source = "wakan")
            }
        val kind = WakanDeviceProfiles.kind(key.output, correctionId)
        return Cached(key, EqualizerConfiguration(profile, 0.0), spatialFor(kind, WakanImmersion.of(key.immersion), ambiance))
    }

    /** The ambiance in use for a part: picked for it in automatic mode, the one picked by hand otherwise. */
    fun ambianceFor(part: WakanPart): WakanAmbiance? =
        if (Settings.shared.wakanSoundAuto) {
            parts()[part]
        } else {
            WakanAmbiance.of(Settings.shared.wakanSoundManual)
        }

    // The ambiance's bands, or by hand a Metrolist preset or a profile of the user's own.
    private fun soundBands(part: WakanPart): List<ParametricEqBand> {
        ambianceFor(part)?.let { return it.bands }
        return profileBands(Settings.shared.wakanSoundManual) ?: emptyList()
    }

    private fun profileBands(id: String): List<ParametricEqBand>? {
        EqualizerPreset.entries.firstOrNull { it.profileId == id }?.let { preset ->
            return createEqualizerBands(preset.gains.size).zip(preset.gains) { band, gain -> band.copy(gain = gain) }
        }
        return EqualizerProfiles.profiles.firstOrNull { it.id == id }?.bands
    }

    fun correctionFor(output: String): String = devices()[output] ?: WakanDeviceProfiles.guess(output) ?: WakanDeviceProfiles.NONE

    private fun correctionBands(id: String): List<ParametricEqBand> = WakanDeviceProfiles.bands(id) ?: profileBands(id) ?: emptyList()

    /**
     * Equal-loudness: the ear hears less bass (and a little less treble) as the volume goes down. Below
     * three quarters of the phone's volume, both come back progressively, up to +6 dB and +2 dB.
     */
    fun loudnessBands(volume: Double): List<ParametricEqBand> {
        val amount = ((LOUDNESS_FROM - volume) / (LOUDNESS_FROM - LOUDNESS_FULL)).coerceIn(0.0, 1.0)
        if (amount == 0.0) return emptyList()
        return listOf(lowShelf(100.0, (6.0 * amount * 2).roundToInt() / 2.0), highShelf(10_000.0, (2.0 * amount * 2).roundToInt() / 2.0))
    }

    /**
     * Each step must be heard on every device. Speakers sit close together (a phone's a few
     * centimetres apart), so they need a much wider image than headphones, where the crossfeed alone
     * already moves the sound out of the head. A mono recording has no width to spread: the room's
     * reflections are what it gains.
     */
    fun spatialFor(
        kind: WakanDeviceKind,
        immersion: WakanImmersion,
        ambiance: WakanAmbiance?,
    ): Spatial {
        val base = ambiance?.width ?: 1.0
        return when (immersion) {
            WakanImmersion.OFF -> {
                Spatial(0.0, base, 0.0)
            }

            WakanImmersion.NATURAL -> {
                when (kind) {
                    WakanDeviceKind.HEADPHONES -> Spatial(0.45, base * 1.15, 0.1)
                    WakanDeviceKind.PHONE -> Spatial(0.0, base * 2.0, 0.08)
                    WakanDeviceKind.SPEAKER -> Spatial(0.0, base * 1.7, 0.08)
                    WakanDeviceKind.CAR -> Spatial(0.0, base * 1.4, 0.04)
                }
            }

            WakanImmersion.IMMERSIVE -> {
                when (kind) {
                    WakanDeviceKind.HEADPHONES -> Spatial(0.35, base * 1.8, 0.35)
                    WakanDeviceKind.PHONE -> Spatial(0.0, base * 2.8, 0.25)
                    WakanDeviceKind.SPEAKER -> Spatial(0.0, base * 2.3, 0.22)
                    WakanDeviceKind.CAR -> Spatial(0.0, base * 1.8, 0.1)
                }
            }
        }
    }

    // Stored settings, one entry per line: "name<TAB>value".

    fun devices(): Map<String, String> = lines(Settings.shared.wakanSoundDevices)

    fun setCorrection(
        output: String,
        correctionId: String,
    ) {
        Settings.shared.wakanSoundDevices = write(devices() + (output to correctionId))
    }

    fun forgetDevice(output: String) {
        Settings.shared.wakanSoundDevices = write(devices() - output)
    }

    fun parts(): Map<WakanPart, WakanAmbiance> {
        val stored = lines(Settings.shared.wakanSoundParts)
        return WakanPart.entries.associateWith { part ->
            WakanAmbiance.of(stored[part.name]) ?: DEFAULT_PARTS.getValue(part)
        }
    }

    fun setPart(
        part: WakanPart,
        ambiance: WakanAmbiance,
    ) {
        Settings.shared.wakanSoundParts = write(parts().mapKeys { it.key.name }.mapValues { it.value.id } + (part.name to ambiance.id))
    }

    fun tweaks(): Map<WakanTweak, Double> {
        val stored = lines(Settings.shared.wakanSoundTweaks)
        return WakanTweak.entries.associateWith { stored[it.name]?.toDoubleOrNull()?.coerceIn(-TWEAK_RANGE, TWEAK_RANGE) ?: 0.0 }
    }

    fun setTweak(
        tweak: WakanTweak,
        db: Double,
    ) {
        val rounded = ((db * 2).roundToInt() / 2.0).coerceIn(-TWEAK_RANGE, TWEAK_RANGE)
        Settings.shared.wakanSoundTweaks = write(tweaks().mapKeys { it.key.name }.mapValues { it.value.toString() } + (tweak.name to rounded.toString()))
    }

    fun resetTweaks() {
        Settings.shared.wakanSoundTweaks = ""
    }

    private fun lines(raw: String): Map<String, String> =
        raw
            .lines()
            .mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab < 0) null else line.substring(0, tab) to line.substring(tab + 1)
            }.toMap()

    private fun write(map: Map<String, String>): String =
        map.entries.joinToString("\n") { (name, value) -> "${name.replace('\t', ' ').replace('\n', ' ')}\t$value" }

    const val TWEAK_RANGE = 6.0
    private const val PREAMP_LEEWAY_DB = 1.0
    private const val LOUDNESS_FROM = 0.75
    private const val LOUDNESS_FULL = 0.2
}
