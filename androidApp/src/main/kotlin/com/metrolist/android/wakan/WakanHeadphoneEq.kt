/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.edit
import com.metrolist.shared.equalizer.AutoEqCatalog
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_eq_headphones
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.WakanHeadphones
import com.metrolist.shared.wakan.WakanSound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/**
 * The equalizer follows the headphones: when Bluetooth headphones connect, the AutoEQ correction for
 * their model (found by their name) is applied, once fetched; whatever the user then picks for them is
 * kept for next time, and the phone's own setting comes back when they disconnect.
 */
object WakanHeadphoneEq {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val outputs =
        setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )

    // The output seen last: "" is the phone without headphones; null until the first look.
    private val seen = MutableStateFlow<String?>(null)

    /** The Bluetooth headphones' name, "" without any; null until known. */
    val headphones: StateFlow<String?> = seen.asStateFlow()

    private val switches = MutableStateFlow(0)

    /** Changes each time the equalizer has followed an output: what the screens show is read again. */
    val switched: StateFlow<Int> = switches.asStateFlow()

    // The output whose equalizer is in use, once switched to; null until the first switch.
    private var applied: String? = null
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java) ?: return
        // One switch at a time, in order: the state flow keeps only the latest output, so a switch
        // still fetching its profile is followed by the newest output, never by the stale ones.
        scope.launch {
            seen.filterNotNull().collect { name ->
                if (name == applied) return@collect
                val previous = applied
                applied = name
                try {
                    switch(app, previous, name)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    wakanIptvLog(app, "headphones '$name' eq switch failed: ${e::class.simpleName}")
                } finally {
                    switches.value++
                }
            }
        }
        audio.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = check(audio)

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = check(audio)
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun check(audio: AudioManager) {
        seen.value =
            audio
                .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type in outputs }
                ?.productName
                ?.toString()
                ?.trim()
                .orEmpty()
    }

    private suspend fun switch(
        context: Context,
        previous: String?,
        name: String,
    ) {
        // Shown in the equalizer: the headphones on now, and whether a profile was found for them.
        WakanHeadphones.name.value = name
        WakanHeadphones.noProfile.value = false
        val choices = load().toMutableMap()
        val inUse = Choice(EqualizerProfiles.activeProfileId.orEmpty(), Settings.shared.equalizerEnabled)
        // What was in use until now belongs to the headphones (or the phone) that just left; on the first
        // look, to the output in use when the app last ran (nothing changes the equalizer while it is
        // closed, even if the headphones went away meanwhile): it is the user's latest choice for it.
        val owner = previous ?: lastOutput()
        if (owner != null) {
            choices[owner] = inUse
        } else if ("" !in choices && (name.isEmpty() || name !in choices)) {
            // First look, on the phone or on headphones never seen: the setting in use is the phone's own.
            choices[""] = inUse
        }
        // Saved before any download, so a failed fetch below cannot lose it.
        save(choices)
        val known = choices[name]
        when {
            known != null -> {
                val choice = wakanSoundUpgrade(context, name, known)?.also { choices[name] = it } ?: known
                EqualizerProfiles.setActive(choice.profileId.ifEmpty { null })
                Settings.shared.equalizerEnabled = choice.enabled && choice.profileId.isNotEmpty()
            }

            // Back on the phone with no setting of its own on record (the app started with headphones
            // on): the headphones' correction must not stay on the speaker.
            name.isEmpty() -> Settings.shared.equalizerEnabled = false

            else -> {
                val model = withContext(Dispatchers.Default) { WakanHeadphones.model(AutoEqCatalog.models(), name) }
                WakanHeadphones.noProfile.value = model == null
                val entry = model?.let(WakanHeadphones::entry)
                if (entry != null) {
                    // The correction alone, or with the Wakan sound on top (fuller bass, clearer).
                    val plain = "autoeq:${entry.path}"
                    val id = if (Settings.shared.wakanSound) WakanSound.tunedId(plain) else plain
                    if (EqualizerProfiles.profiles.any { it.id == id }) {
                        EqualizerProfiles.setActive(id)
                        Settings.shared.equalizerEnabled = true
                    } else {
                        val correction = EqualizerProfiles.profiles.firstOrNull { it.id == plain } ?: AutoEqCatalog.load(entry)
                        EqualizerProfiles.add(if (id == plain) correction else WakanSound.tune(correction))
                    }
                    choices[name] = Choice(id, true)
                    val profileName = EqualizerProfiles.activeProfile?.name ?: entry.name
                    Toast.makeText(context, getString(Res.string.wakan_eq_headphones, profileName), Toast.LENGTH_LONG).show()
                }
            }
        }
        save(choices)
        Settings.shared.wakanHeadphoneEqOutput = OUTPUT_MARK + name
        wakanIptvLog(context, "headphones '$name' eq=${EqualizerProfiles.activeProfileId} on=${Settings.shared.equalizerEnabled}")
    }

    /**
     * Headphones met before the Wakan sound existed kept the plain AutoEQ correction Wakan had put on
     * for them. Once per headphones, that correction, if still untouched, moves to its "· Wakan"
     * version, as new headphones get it. Null when nothing changes; tried again next time when AutoEQ
     * cannot be reached.
     */
    private suspend fun wakanSoundUpgrade(
        context: Context,
        name: String,
        known: Choice,
    ): Choice? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val checked = prefs.getStringSet(WAKAN_SOUND_CHECKED_KEY, emptySet()).orEmpty()
        if (name.isEmpty() || name in checked) return null
        val markChecked = { prefs.edit { putStringSet(WAKAN_SOUND_CHECKED_KEY, checked + name) } }
        if (!WakanSound.mayUpgrade(known.profileId, known.enabled, Settings.shared.wakanSound)) {
            markChecked()
            return null
        }
        val tuned =
            try {
                val entry =
                    withContext(Dispatchers.Default) { WakanHeadphones.model(AutoEqCatalog.models(), name) }?.let(WakanHeadphones::entry)
                val plain = entry?.let { "autoeq:${it.path}" }
                val stored = EqualizerProfiles.profiles.firstOrNull { it.id == known.profileId }
                if (entry != null && plain != null &&
                    WakanSound.upgradesToWakanSound(
                        known.profileId,
                        known.enabled,
                        Settings.shared.wakanSound,
                        plain,
                        stored,
                        AutoEqCatalog.load(entry),
                    )
                ) {
                    stored?.let(WakanSound::tune)
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                wakanIptvLog(context, "headphones '$name' Wakan sound check failed: ${e::class.simpleName}")
                return null
            }
        markChecked()
        tuned ?: return null
        if (EqualizerProfiles.profiles.none { it.id == tuned.id }) EqualizerProfiles.add(tuned)
        wakanIptvLog(context, "headphones '$name' moved to the Wakan sound: ${tuned.id}")
        return Choice(tuned.id, true)
    }

    private const val PREFS = "wakan_headphone_eq"
    private const val WAKAN_SOUND_CHECKED_KEY = "wakan_sound_checked"

    // The output whose equalizer setting is in use, as of the last switch; marked, since "" is the phone.
    private const val OUTPUT_MARK = ">"

    private fun lastOutput(): String? =
        Settings.shared.wakanHeadphoneEqOutput.takeIf { it.startsWith(OUTPUT_MARK) }?.removePrefix(OUTPUT_MARK)

    private data class Choice(
        val profileId: String,
        val enabled: Boolean,
    )

    private fun load(): Map<String, Choice> =
        Settings.shared.wakanHeadphoneEq
            .lines()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size != 3) null else parts[0] to Choice(parts[1], parts[2] == "1")
            }.toMap()

    private fun save(choices: Map<String, Choice>) {
        Settings.shared.wakanHeadphoneEq =
            choices.entries.joinToString("\n") { (name, choice) -> "$name\t${choice.profileId}\t${if (choice.enabled) 1 else 0}" }
    }
}
