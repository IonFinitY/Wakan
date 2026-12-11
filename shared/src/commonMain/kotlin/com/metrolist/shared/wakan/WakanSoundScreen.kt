/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.metrolist.shared.wakan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.metrolist.shared.equalizer.EqualizerPreset
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_amb_bass
import com.metrolist.shared.generated.resources.wakan_amb_cinema
import com.metrolist.shared.generated.resources.wakan_amb_concert
import com.metrolist.shared.generated.resources.wakan_amb_music
import com.metrolist.shared.generated.resources.wakan_amb_neutral
import com.metrolist.shared.generated.resources.wakan_amb_night
import com.metrolist.shared.generated.resources.wakan_amb_voice
import com.metrolist.shared.generated.resources.wakan_corr_air3_deluxe_hs
import com.metrolist.shared.generated.resources.wakan_corr_car
import com.metrolist.shared.generated.resources.wakan_corr_car_bo
import com.metrolist.shared.generated.resources.wakan_corr_car_hifi
import com.metrolist.shared.generated.resources.wakan_corr_earbuds_open
import com.metrolist.shared.generated.resources.wakan_corr_headphones_closed
import com.metrolist.shared.generated.resources.wakan_corr_headphones_open
import com.metrolist.shared.generated.resources.wakan_corr_in_ear
import com.metrolist.shared.generated.resources.wakan_corr_megaboom
import com.metrolist.shared.generated.resources.wakan_corr_none
import com.metrolist.shared.generated.resources.wakan_corr_phone
import com.metrolist.shared.generated.resources.wakan_corr_speaker_big
import com.metrolist.shared.generated.resources.wakan_corr_speaker_pc
import com.metrolist.shared.generated.resources.wakan_corr_speaker_small
import com.metrolist.shared.generated.resources.wakan_imm_headphones_immersive
import com.metrolist.shared.generated.resources.wakan_imm_headphones_natural
import com.metrolist.shared.generated.resources.wakan_imm_immersive
import com.metrolist.shared.generated.resources.wakan_imm_mono
import com.metrolist.shared.generated.resources.wakan_imm_natural
import com.metrolist.shared.generated.resources.wakan_imm_off
import com.metrolist.shared.generated.resources.wakan_imm_off_desc
import com.metrolist.shared.generated.resources.wakan_imm_speakers
import com.metrolist.shared.generated.resources.wakan_imm_speakers_immersive
import com.metrolist.shared.generated.resources.wakan_sound_advanced
import com.metrolist.shared.generated.resources.wakan_sound_advanced_desc
import com.metrolist.shared.generated.resources.wakan_sound_ambiance
import com.metrolist.shared.generated.resources.wakan_sound_ambiance_desc
import com.metrolist.shared.generated.resources.wakan_sound_auto
import com.metrolist.shared.generated.resources.wakan_sound_auto_desc
import com.metrolist.shared.generated.resources.wakan_sound_devices
import com.metrolist.shared.generated.resources.wakan_sound_devices_desc
import com.metrolist.shared.generated.resources.wakan_sound_find_devices
import com.metrolist.shared.generated.resources.wakan_sound_forget
import com.metrolist.shared.generated.resources.wakan_sound_group_mine
import com.metrolist.shared.generated.resources.wakan_sound_group_types
import com.metrolist.shared.generated.resources.wakan_sound_immersion
import com.metrolist.shared.generated.resources.wakan_sound_in_use
import com.metrolist.shared.generated.resources.wakan_sound_loudness
import com.metrolist.shared.generated.resources.wakan_sound_loudness_desc
import com.metrolist.shared.generated.resources.wakan_sound_manual
import com.metrolist.shared.generated.resources.wakan_sound_manual_desc
import com.metrolist.shared.generated.resources.wakan_sound_normalize
import com.metrolist.shared.generated.resources.wakan_sound_normalize_desc
import com.metrolist.shared.generated.resources.wakan_sound_now
import com.metrolist.shared.generated.resources.wakan_sound_now_correction
import com.metrolist.shared.generated.resources.wakan_sound_on
import com.metrolist.shared.generated.resources.wakan_sound_on_desc
import com.metrolist.shared.generated.resources.wakan_sound_other_profiles
import com.metrolist.shared.generated.resources.wakan_sound_part_music
import com.metrolist.shared.generated.resources.wakan_sound_part_tv
import com.metrolist.shared.generated.resources.wakan_sound_part_video
import com.metrolist.shared.generated.resources.wakan_sound_phone
import com.metrolist.shared.generated.resources.wakan_sound_reset
import com.metrolist.shared.generated.resources.wakan_sound_title
import com.metrolist.shared.generated.resources.wakan_sound_tweaks
import com.metrolist.shared.generated.resources.wakan_sound_volume
import com.metrolist.shared.generated.resources.wakan_tweak_air
import com.metrolist.shared.generated.resources.wakan_tweak_bass
import com.metrolist.shared.generated.resources.wakan_tweak_clarity
import com.metrolist.shared.generated.resources.wakan_tweak_value
import com.metrolist.shared.generated.resources.wakan_tweak_voice
import com.metrolist.shared.generated.resources.wakan_tweak_warmth
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.equalizer.MetroEqDialog
import com.metrolist.shared.ui.equalizer.presetName
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.settings.LocalSettingsPageBottomPadding
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Wakan's sound screen, over whatever is open: the one place where the sound is set. */
@Composable
fun WakanSoundDialog(
    onDismiss: () -> Unit,
    rememberProfilePicker: (@Composable (onPicked: (fileName: String, content: String) -> Unit) -> () -> Unit)? = null,
) {
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth(),
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.heightIn(max = 860.dp).fillMaxHeight(0.92f),
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(Res.string.wakan_sound_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                        Icon(MetrolistIcons.Default.Close, stringResource(Res.string.close))
                    }
                }
                Box(Modifier.weight(1f)) {
                    WakanSoundScreen(rememberProfilePicker)
                }
            }
        }
    }
}

/** The sound settings themselves, also shown as a page of the settings. */
@Composable
fun WakanSoundScreen(
    rememberProfilePicker: (@Composable (onPicked: (fileName: String, content: String) -> Unit) -> () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // Every change bumps it: the stored settings are read again.
    var version by remember { mutableIntStateOf(0) }

    fun changed() {
        version++
    }
    val output by WakanHeadphones.name.collectAsState()
    val found by WakanHeadphones.changes.collectAsState()
    val pairedHidden by WakanHeadphones.pairedHidden.collectAsState()
    var advanced by remember { mutableStateOf(false) }
    if (advanced) {
        MetroEqDialog(onDismiss = {
            advanced = false
            changed()
        }, rememberProfilePicker = rememberProfilePicker)
    }
    val settings = Settings.shared
    val on = settings.wakanSoundOn
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        SwitchLine(
            title = stringResource(Res.string.wakan_sound_on),
            description = stringResource(Res.string.wakan_sound_on_desc),
            checked = on,
        ) {
            settings.wakanSoundOn = it
            changed()
        }
        if (on) {
            NowCard(output, version)
            Section(stringResource(Res.string.wakan_sound_ambiance))
            Text(
                stringResource(Res.string.wakan_sound_ambiance_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            AmbianceSettings(version, onChange = ::changed)
            Section(stringResource(Res.string.wakan_sound_immersion))
            ImmersionSettings(output, version, onChange = ::changed)
            Section(stringResource(Res.string.wakan_sound_tweaks))
            TweakSettings(version, onChange = ::changed)
            Section(stringResource(Res.string.wakan_sound_volume))
            SwitchLine(
                stringResource(Res.string.wakan_sound_loudness),
                stringResource(Res.string.wakan_sound_loudness_desc),
                settings.wakanSoundLoudness,
            ) {
                settings.wakanSoundLoudness = it
                changed()
            }
            SwitchLine(
                stringResource(Res.string.wakan_sound_normalize),
                stringResource(Res.string.wakan_sound_normalize_desc),
                settings.audioNormalization,
            ) {
                settings.audioNormalization = it
                changed()
            }
            Section(stringResource(Res.string.wakan_sound_devices))
            Text(
                stringResource(Res.string.wakan_sound_devices_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (pairedHidden) {
                WakanHeadphones.rememberPairedRequest?.invoke()?.let { ask ->
                    FilledTonalButton(onClick = ask, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(MetrolistIcons.Outlined.Devices, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.wakan_sound_find_devices))
                    }
                }
            }
            DeviceList(output, version + found, onChange = ::changed)
            Section(stringResource(Res.string.wakan_sound_advanced))
            Text(
                stringResource(Res.string.wakan_sound_advanced_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = { advanced = true }, modifier = Modifier.padding(top = 8.dp)) {
                Icon(MetrolistIcons.Outlined.Equalizer, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.wakan_sound_advanced))
            }
        }
        // Clear of the music bar, which covers the end of a settings page.
        Spacer(Modifier.padding(bottom = 24.dp + LocalSettingsPageBottomPadding.current))
    }
}

// Each part takes the screen's version, which changes with every setting: what it shows is read again.
@Composable
private fun NowCard(
    output: String,
    version: Int,
) {
    val name = output.ifEmpty { stringResource(Res.string.wakan_sound_phone) }
    val correction = correctionName(WakanAudio.correctionFor(output))
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(deviceIcon(output), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(Res.string.wakan_sound_now, name), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(Res.string.wakan_sound_now_correction, correction),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun AmbianceSettings(
    version: Int,
    onChange: () -> Unit,
) {
    val settings = Settings.shared
    val auto = settings.wakanSoundAuto
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = auto,
            onClick = {
                settings.wakanSoundAuto = true
                onChange()
            },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
        ) { Text(stringResource(Res.string.wakan_sound_auto)) }
        SegmentedButton(
            selected = !auto,
            onClick = {
                settings.wakanSoundAuto = false
                onChange()
            },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
        ) { Text(stringResource(Res.string.wakan_sound_manual)) }
    }
    Text(
        stringResource(if (auto) Res.string.wakan_sound_auto_desc else Res.string.wakan_sound_manual_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
    )
    if (auto) {
        val parts = WakanAudio.parts()
        for (part in WakanPart.entries) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(partName(part)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Choice(
                    current = stringResource(ambianceName(parts.getValue(part))),
                    options = WakanAmbiance.entries.map { it to stringResource(ambianceName(it)) },
                ) {
                    WakanAudio.setPart(part, it)
                    onChange()
                }
            }
        }
    } else {
        val manual = settings.wakanSoundManual
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ambiance in WakanAmbiance.entries) {
                FilterChip(
                    selected = manual == ambiance.id,
                    onClick = {
                        settings.wakanSoundManual = ambiance.id
                        onChange()
                    },
                    label = { Text(stringResource(ambianceName(ambiance))) },
                )
            }
        }
        val others =
            EqualizerPreset.entries.filter { it != EqualizerPreset.FLAT }.map { it.profileId to presetName(it) } +
                EqualizerProfiles.profiles.filter { !it.id.startsWith("autoeq:") }.map { it.id to it.name }
        val picked = others.firstOrNull { it.first == manual }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.wakan_sound_other_profiles),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Choice(current = picked?.second ?: "—", options = others) {
                settings.wakanSoundManual = it
                onChange()
            }
        }
    }
}

@Composable
private fun ImmersionSettings(
    output: String,
    version: Int,
    onChange: () -> Unit,
) {
    val immersion = WakanImmersion.of(Settings.shared.wakanSoundImmersion)
    val options =
        listOf(
            WakanImmersion.OFF to Res.string.wakan_imm_off,
            WakanImmersion.NATURAL to Res.string.wakan_imm_natural,
            WakanImmersion.IMMERSIVE to Res.string.wakan_imm_immersive,
        )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
                selected = immersion == mode,
                onClick = {
                    Settings.shared.wakanSoundImmersion = mode.name
                    onChange()
                },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(stringResource(label)) }
        }
    }
    val headphones = WakanDeviceProfiles.kind(output, WakanAudio.correctionFor(output)) == WakanDeviceKind.HEADPHONES
    Text(
        stringResource(
            when {
                immersion == WakanImmersion.OFF -> Res.string.wakan_imm_off_desc
                headphones && immersion == WakanImmersion.NATURAL -> Res.string.wakan_imm_headphones_natural
                headphones -> Res.string.wakan_imm_headphones_immersive
                immersion == WakanImmersion.NATURAL -> Res.string.wakan_imm_speakers
                else -> Res.string.wakan_imm_speakers_immersive
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
    if (immersion != WakanImmersion.OFF) {
        Text(
            stringResource(Res.string.wakan_imm_mono),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun TweakSettings(
    version: Int,
    onChange: () -> Unit,
) {
    val tweaks = WakanAudio.tweaks()
    for (tweak in WakanTweak.entries) {
        val value = tweaks.getValue(tweak)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(tweakName(tweak)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(84.dp))
            Slider(
                value = value.toFloat(),
                onValueChange = {
                    WakanAudio.setTweak(tweak, it.roundToInt().toDouble())
                    onChange()
                },
                valueRange = -WakanAudio.TWEAK_RANGE.toFloat()..WakanAudio.TWEAK_RANGE.toFloat(),
                steps = (WakanAudio.TWEAK_RANGE * 2).toInt() - 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(Res.string.wakan_tweak_value, (if (value > 0) "+" else "") + value.roundToInt()),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.width(64.dp).padding(start = 8.dp),
            )
        }
    }
    if (tweaks.values.any { it != 0.0 }) {
        TextButton(onClick = {
            WakanAudio.resetTweaks()
            onChange()
        }) { Text(stringResource(Res.string.wakan_sound_reset)) }
    }
}

@Composable
private fun DeviceList(
    output: String,
    version: Int,
    onChange: () -> Unit,
) {
    val devices = WakanAudio.devices()
    val names = (listOf("") + devices.keys.sortedBy { it.lowercase() }).distinct()
    val labels =
        (
            listOf(WakanDeviceProfiles.NONE to stringResource(Res.string.wakan_corr_none)) +
                WakanDeviceProfiles.builtIn.map { it to stringResource(builtInName(it)) } +
                EqualizerProfiles.profiles.map { it.id to shortName(it.name) }
        ).toMap()
    // The corrections of the devices already met first, then the types anyone may pick, then the rest.
    val mine = (names.map { WakanAudio.correctionFor(it) } - WakanDeviceProfiles.NONE).distinct().filter { it in labels }
    val types = WakanDeviceProfiles.types - mine.toSet()
    val others = labels.keys.filter { it !in mine && it !in types }
    val groups =
        listOf(
            stringResource(Res.string.wakan_sound_group_mine) to mine,
            stringResource(Res.string.wakan_sound_group_types) to types,
            stringResource(Res.string.wakan_sound_other_profiles) to others,
        ).map { (title, ids) -> title to ids.map { it to labels.getValue(it) } }
    for (name in names) {
        val correction = WakanAudio.correctionFor(name)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(deviceIcon(name), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name.ifEmpty { stringResource(Res.string.wakan_sound_phone) },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (name == output) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(Res.string.wakan_sound_in_use),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                GroupedChoice(current = labels[correction] ?: correction, groups = groups) {
                    WakanAudio.setCorrection(name, it)
                    onChange()
                }
            }
            if (name.isNotEmpty() && name != output) {
                IconButton(onClick = {
                    WakanAudio.forgetDevice(name)
                    onChange()
                }, shapes = IconButtonDefaults.shapes()) {
                    Icon(MetrolistIcons.Outlined.Delete, stringResource(Res.string.wakan_sound_forget))
                }
            }
        }
        HorizontalDivider()
    }
}

/** Like [Choice], with the options under titles. */
@Composable
private fun <T> GroupedChoice(
    current: String,
    groups: List<Pair<String, List<Pair<T, String>>>>,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(current, maxLines = 1, modifier = Modifier.widthIn(max = 220.dp))
            Icon(MetrolistIcons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((title, options) in groups) {
                if (options.isEmpty()) continue
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                )
                for ((value, label) in options) {
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        open = false
                        onPick(value)
                    })
                }
            }
        }
    }
}

// "SoundPeats Air5 (ANC on, SoundPEATS Classic)" reads "SoundPeats Air5".
private fun shortName(name: String): String = name.replace(Regex("""\s*\([^)]*\)"""), "").trim().ifEmpty { name }

/** A value that opens the list of the others when tapped. */
@Composable
private fun <T> Choice(
    current: String,
    options: List<Pair<T, String>>,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(current, maxLines = 1, modifier = Modifier.widthIn(max = 180.dp))
            Icon(MetrolistIcons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((value, label) in options) {
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    onPick(value)
                })
            }
        }
    }
}

@Composable
private fun SwitchLine(
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
    )
}

private fun deviceIcon(name: String): ImageVector =
    when (WakanDeviceProfiles.kind(name, WakanAudio.correctionFor(name))) {
        WakanDeviceKind.PHONE -> MetrolistIcons.Outlined.PhoneAndroid
        WakanDeviceKind.HEADPHONES -> MetrolistIcons.Outlined.Headphones
        WakanDeviceKind.CAR -> MetrolistIcons.Outlined.DirectionsCar
        WakanDeviceKind.SPEAKER -> MetrolistIcons.Outlined.Devices
    }

@Composable
private fun correctionName(id: String): String =
    when {
        id == WakanDeviceProfiles.NONE -> {
            stringResource(Res.string.wakan_corr_none)
        }

        id in WakanDeviceProfiles.builtIn -> {
            stringResource(builtInName(id))
        }

        else -> {
            EqualizerProfiles.profiles
                .firstOrNull { it.id == id }
                ?.name
                ?.let(::shortName) ?: stringResource(Res.string.wakan_corr_none)
        }
    }

private fun builtInName(id: String): StringResource =
    when (id) {
        WakanDeviceProfiles.PHONE -> Res.string.wakan_corr_phone
        WakanDeviceProfiles.IN_EAR -> Res.string.wakan_corr_in_ear
        WakanDeviceProfiles.EARBUDS_OPEN -> Res.string.wakan_corr_earbuds_open
        WakanDeviceProfiles.HEADPHONES_CLOSED -> Res.string.wakan_corr_headphones_closed
        WakanDeviceProfiles.HEADPHONES_OPEN -> Res.string.wakan_corr_headphones_open
        WakanDeviceProfiles.SPEAKER_SMALL -> Res.string.wakan_corr_speaker_small
        WakanDeviceProfiles.SPEAKER_BIG -> Res.string.wakan_corr_speaker_big
        WakanDeviceProfiles.SPEAKER_PC -> Res.string.wakan_corr_speaker_pc
        WakanDeviceProfiles.CAR -> Res.string.wakan_corr_car
        WakanDeviceProfiles.CAR_HIFI -> Res.string.wakan_corr_car_hifi
        WakanDeviceProfiles.CAR_BO -> Res.string.wakan_corr_car_bo
        WakanDeviceProfiles.MEGABOOM -> Res.string.wakan_corr_megaboom
        WakanDeviceProfiles.AIR3_DELUXE_HS -> Res.string.wakan_corr_air3_deluxe_hs
        else -> Res.string.wakan_corr_none
    }

private fun ambianceName(ambiance: WakanAmbiance): StringResource =
    when (ambiance) {
        WakanAmbiance.NEUTRAL -> Res.string.wakan_amb_neutral
        WakanAmbiance.MUSIC -> Res.string.wakan_amb_music
        WakanAmbiance.CINEMA -> Res.string.wakan_amb_cinema
        WakanAmbiance.CONCERT -> Res.string.wakan_amb_concert
        WakanAmbiance.VOICE -> Res.string.wakan_amb_voice
        WakanAmbiance.BASS -> Res.string.wakan_amb_bass
        WakanAmbiance.NIGHT -> Res.string.wakan_amb_night
    }

private fun partName(part: WakanPart): StringResource =
    when (part) {
        WakanPart.MUSIC -> Res.string.wakan_sound_part_music
        WakanPart.VIDEO -> Res.string.wakan_sound_part_video
        WakanPart.TV -> Res.string.wakan_sound_part_tv
    }

private fun tweakName(tweak: WakanTweak): StringResource =
    when (tweak) {
        WakanTweak.BASS -> Res.string.wakan_tweak_bass
        WakanTweak.WARMTH -> Res.string.wakan_tweak_warmth
        WakanTweak.VOICE -> Res.string.wakan_tweak_voice
        WakanTweak.CLARITY -> Res.string.wakan_tweak_clarity
        WakanTweak.AIR -> Res.string.wakan_tweak_air
    }
