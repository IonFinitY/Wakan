/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import com.metrolist.shared.equalizer.AutoEqEntry
import kotlinx.coroutines.CancellationException

/** What the platform knows of an output when its profile is set up. */
data class OutputFacts(
    val name: String,
    val output: DeviceSoundType,
    val bluetooth: BluetoothFamily? = null,
    val androidAuto: Boolean = false,
    /** Whether AutoEq is worth asking: a named Bluetooth or USB device. */
    val measurable: Boolean = false,
)

/** What AutoEq answered for a name. */
sealed interface AutoEqAnswer {
    data class Found(
        val choice: AutoEqChoice,
        val sound: SoundSettings,
    ) : AutoEqAnswer

    data object NotFound : AutoEqAnswer

    /** AutoEq could not be reached: asked again next time. */
    data object Unreachable : AutoEqAnswer
}

data class SetupResult(
    val profile: DeviceSoundProfile,
    /** The other AutoEq variant (noise cancelling on), to offer. */
    val alternative: AutoEqEntry? = null,
)

/**
 * Sets up a profile by itself, without asking, in the brief's order: a preset of the user's own
 * device, then AutoEq, then the type the output tells. A profile set up by hand, or already set up,
 * is left as it is.
 */
object DeviceSoundSetup {
    const val SOURCE_AUTOEQ = "autoeq:"
    const val SOURCE_PRESET = "preset:"
    const val SOURCE_USER = "user"
    private const val RETRY = "#retry"
    private val EARPHONE_TYPES = setOf(DeviceSoundType.IN_EAR, DeviceSoundType.SEMI_IN_EAR, DeviceSoundType.HEADPHONES)

    /**
     * The version of the rules above. When it goes up, the profiles set up by themselves are set up
     * again; the ones changed by hand are kept.
     */
    const val RULES_VERSION = 2

    /** Whether the profile was set up by itself, not by hand. */
    fun isAutomatic(profile: DeviceSoundProfile): Boolean =
        profile.source.startsWith(SOURCE_AUTOEQ) || profile.source.startsWith(SOURCE_PRESET)

    /** Whether the profile still waits for its automatic setup. */
    fun waits(profile: DeviceSoundProfile): Boolean = profile.source.isEmpty() || profile.source.endsWith(RETRY)

    suspend fun setUp(
        profile: DeviceSoundProfile,
        facts: OutputFacts,
        autoEq: suspend (String) -> AutoEqAnswer,
    ): SetupResult {
        if (!waits(profile)) return SetupResult(profile)
        val name = facts.name.ifEmpty { profile.displayName }
        if (!facts.androidAuto) {
            DeviceSoundPresets.named(name)?.let { (id, type, sound) ->
                return SetupResult(profile.copy(type = type).withSound(sound, SOURCE_PRESET + id))
            }
        }
        val answer =
            if (facts.measurable && !facts.androidAuto && name.isNotBlank()) {
                try {
                    autoEq(name)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AutoEqAnswer.Unreachable
                }
            } else {
                AutoEqAnswer.NotFound
            }
        if (answer is AutoEqAnswer.Found) {
            // AutoEq files open earbuds such as the Air3 under in-ear: the name tells them apart when it can.
            val type =
                DeviceSoundClassifier.fromName(name)?.takeIf { it in EARPHONE_TYPES }
                    ?: DeviceSoundAutoEq.typeOf(answer.choice.entry).takeIf { it != DeviceSoundType.UNKNOWN }
                    ?: DeviceSoundType.IN_EAR
            return SetupResult(
                profile.copy(type = type).withSound(answer.sound, SOURCE_AUTOEQ + answer.choice.entry.path),
                answer.choice.alternative,
            )
        }
        val type = DeviceSoundClassifier.classify(name, facts.output, facts.bluetooth, facts.androidAuto)
        val source = SOURCE_PRESET + type.name + if (answer == AutoEqAnswer.Unreachable) RETRY else ""
        return SetupResult(profile.copy(type = type).withSound(DeviceSoundPresets.forType(type), source))
    }

    /** The user says what the device is: its type's preset replaces whatever it had. */
    fun changeType(
        profile: DeviceSoundProfile,
        type: DeviceSoundType,
    ): DeviceSoundProfile = profile.copy(type = type).withSound(DeviceSoundPresets.forType(type), SOURCE_USER)
}
