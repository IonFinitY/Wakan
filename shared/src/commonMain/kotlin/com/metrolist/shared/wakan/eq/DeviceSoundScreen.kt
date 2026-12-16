/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.wakan_eq_change_type
import com.metrolist.shared.generated.resources.wakan_eq_screen_amount
import com.metrolist.shared.generated.resources.wakan_eq_screen_bass
import com.metrolist.shared.generated.resources.wakan_eq_screen_bass_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_car_note
import com.metrolist.shared.generated.resources.wakan_eq_screen_compare
import com.metrolist.shared.generated.resources.wakan_eq_screen_compare_off
import com.metrolist.shared.generated.resources.wakan_eq_screen_compare_on
import com.metrolist.shared.generated.resources.wakan_eq_screen_compare_stop
import com.metrolist.shared.generated.resources.wakan_eq_screen_compressor
import com.metrolist.shared.generated.resources.wakan_eq_screen_compressor_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_correction
import com.metrolist.shared.generated.resources.wakan_eq_screen_correction_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_curve_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_device_on
import com.metrolist.shared.generated.resources.wakan_eq_screen_device_on_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_effects
import com.metrolist.shared.generated.resources.wakan_eq_screen_figures
import com.metrolist.shared.generated.resources.wakan_eq_screen_on
import com.metrolist.shared.generated.resources.wakan_eq_screen_on_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_others
import com.metrolist.shared.generated.resources.wakan_eq_screen_playing
import com.metrolist.shared.generated.resources.wakan_eq_screen_row_transparent
import com.metrolist.shared.generated.resources.wakan_eq_screen_space
import com.metrolist.shared.generated.resources.wakan_eq_screen_space_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_transparent
import com.metrolist.shared.generated.resources.wakan_eq_screen_transparent_desc
import com.metrolist.shared.generated.resources.wakan_eq_screen_type_note
import com.metrolist.shared.generated.resources.wakan_eq_screen_waiting
import com.metrolist.shared.generated.resources.wakan_eq_type_title
import com.metrolist.shared.generated.resources.wakan_remaster_intensity
import com.metrolist.shared.generated.resources.wakan_remaster_intensity_desc
import com.metrolist.shared.generated.resources.wakan_remaster_on
import com.metrolist.shared.generated.resources.wakan_remaster_profile
import com.metrolist.shared.generated.resources.wakan_remaster_profile_desc
import com.metrolist.shared.generated.resources.wakan_remaster_naturel
import com.metrolist.shared.generated.resources.wakan_remaster_naturel_desc
import com.metrolist.shared.generated.resources.wakan_remaster_studio
import com.metrolist.shared.generated.resources.wakan_remaster_studio_desc
import com.metrolist.shared.generated.resources.wakan_remaster_velours
import com.metrolist.shared.generated.resources.wakan_remaster_velours_desc
import com.metrolist.shared.generated.resources.wakan_remaster_eclat
import com.metrolist.shared.generated.resources.wakan_remaster_eclat_desc
import com.metrolist.shared.generated.resources.wakan_remaster_club
import com.metrolist.shared.generated.resources.wakan_remaster_club_desc
import com.metrolist.shared.generated.resources.wakan_remaster_on_desc
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.remaster.RemasterProfile
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.settings.LocalSettingsPageBottomPadding
import com.metrolist.shared.ui.tv.tvFocusHighlight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** The curve is drawn at the usual output rate; each player computes its own. */
private const val SHOWN_RATE = 48_000
private const val LOW_HZ = 20.0
private const val HIGH_HZ = 20_000.0
private const val RANGE_DB = 12.0
private const val CURVE_POINTS = 160

/** The 0–100 controls move by 5. */
private const val SLIDER_STEPS = 19

/** « Remaster auto »: 0 to 160 %, by 10. */
private const val REMASTER_MAX_PERCENT = 160
private const val REMASTER_STEPS = 15

/** Frequencies marked on the curve, with their label: units only, the same in every language. */
private val GRID = listOf(100.0 to "100 Hz", 1_000.0 to "1 kHz", 10_000.0 to "10 kHz")

/**
 * The equalizer per device: the general switch, the device playing with its correction, its curve
 * and its effects, the comparison without equalizer at the same level, then the other devices.
 */
@Composable
fun DeviceSoundScreen(modifier: Modifier = Modifier) {
    val settings = Settings.shared
    val current by DeviceSoundProfiles.current.collectAsState(null)
    val profiles by DeviceSoundProfiles.profiles.collectAsState(emptyList())
    val comparing by DeviceSoundProfiles.comparing.collectAsState()
    // Leaving the screen always gives the equalizer back.
    DisposableEffect(Unit) { onDispose { DeviceSoundProfiles.setComparing(false) } }
    val canCompare = settings.wakanEqOn && current?.enabled == true
    LaunchedEffect(canCompare) { if (!canCompare) DeviceSoundProfiles.setComparing(false) }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        RemasterControl()
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        SwitchLine(
            stringResource(Res.string.wakan_eq_screen_on),
            stringResource(Res.string.wakan_eq_screen_on_desc),
            settings.wakanEqOn,
        ) { settings.wakanEqOn = it }
        if (settings.wakanEqOn) {
            val shown = current
            if (shown == null) {
                Text(
                    stringResource(Res.string.wakan_eq_screen_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                CurrentDeviceCard(shown)
                if (shown.enabled) {
                    CorrectionControl(shown)
                    CompareControl(comparing)
                    if (shown.type != DeviceSoundType.CAR) EffectControls(shown)
                }
            }
            val others = profiles.filter { it.deviceId != shown?.deviceId }
            if (others.isNotEmpty()) {
                Section(stringResource(Res.string.wakan_eq_screen_others))
                var expanded by remember { mutableStateOf<String?>(null) }
                others.forEachIndexed { index, profile ->
                    if (index > 0) HorizontalDivider()
                    OtherDeviceRow(profile, expanded == profile.deviceId) {
                        expanded = if (expanded == profile.deviceId) null else profile.deviceId
                    }
                }
            }
        }
        // Clear of the music bar, which covers the end of a settings page.
        Spacer(Modifier.padding(bottom = 24.dp + LocalSettingsPageBottomPadding.current))
    }
}

/** « Remaster auto »: its switch and its intensity, 0 to 160 %, for every device. */
@Composable
private fun RemasterControl() {
    val settings = Settings.shared
    SwitchLine(
        stringResource(Res.string.wakan_remaster_on),
        stringResource(Res.string.wakan_remaster_on_desc),
        settings.wakanRemasterOn,
    ) { settings.wakanRemasterOn = it }
    if (!settings.wakanRemasterOn) return
    var intensity by remember { mutableFloatStateOf(settings.wakanRemasterIntensity.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(stringResource(Res.string.wakan_remaster_intensity, intensity.roundToInt()), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(Res.string.wakan_remaster_intensity_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = intensity,
            onValueChange = { intensity = it },
            valueRange = 0f..REMASTER_MAX_PERCENT.toFloat(),
            steps = REMASTER_STEPS,
            onValueChangeFinished = { settings.wakanRemasterIntensity = intensity.roundToInt() },
            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
        )
    }
    RemasterProfileChoice()
}

/** The profiles, each with what it does to the sound: one tap, heard at once on the song playing. */
@Composable
private fun RemasterProfileChoice() {
    val settings = Settings.shared
    var chosen by remember { mutableStateOf(RemasterProfile.of(settings.wakanRemasterProfile)) }
    Text(
        stringResource(Res.string.wakan_remaster_profile),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 12.dp),
    )
    Text(
        stringResource(Res.string.wakan_remaster_profile_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
    RemasterProfile.entries.forEach { profile ->
        val (name, description) = remasterProfileText(profile)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .tvFocusHighlight(RoundedCornerShape(12.dp))
                    .selectable(selected = profile == chosen, role = Role.RadioButton) {
                        chosen = profile
                        settings.wakanRemasterProfile = profile.key
                    }.padding(vertical = 6.dp),
        ) {
            RadioButton(selected = profile == chosen, onClick = null)
            Column(Modifier.padding(start = 12.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun remasterProfileText(profile: RemasterProfile): Pair<String, String> =
    when (profile) {
        RemasterProfile.NATUREL -> stringResource(Res.string.wakan_remaster_naturel) to stringResource(Res.string.wakan_remaster_naturel_desc)
        RemasterProfile.STUDIO -> stringResource(Res.string.wakan_remaster_studio) to stringResource(Res.string.wakan_remaster_studio_desc)
        RemasterProfile.VELOURS -> stringResource(Res.string.wakan_remaster_velours) to stringResource(Res.string.wakan_remaster_velours_desc)
        RemasterProfile.ECLAT -> stringResource(Res.string.wakan_remaster_eclat) to stringResource(Res.string.wakan_remaster_eclat_desc)
        RemasterProfile.CLUB -> stringResource(Res.string.wakan_remaster_club) to stringResource(Res.string.wakan_remaster_club_desc)
    }

/** The output playing: its name, its type and its own switch. */
@Composable
private fun CurrentDeviceCard(profile: DeviceSoundProfile) {
    val name = rememberName(profile)
    var choosing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (choosing) TypeDialog(profile, name, scope) { choosing = false }
    val car = profile.type == DeviceSoundType.CAR
    val onCard = MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(typeIcon(profile.type), null, Modifier.size(28.dp), tint = onCard)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.wakan_eq_screen_playing), style = MaterialTheme.typography.labelMedium, color = onCard)
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(profile.type.label), style = MaterialTheme.typography.bodyMedium, color = onCard)
                }
                TextButton(onClick = { choosing = true }) { Text(stringResource(Res.string.wakan_eq_change_type)) }
            }
            if (car) {
                // In the car, on means transparent: the car's own 3D processing gets the untouched sound.
                SwitchLine(
                    stringResource(Res.string.wakan_eq_screen_transparent),
                    stringResource(Res.string.wakan_eq_screen_transparent_desc),
                    !profile.enabled,
                    descriptionColor = onCard,
                ) { transparent -> scope.launch { DeviceSoundProfiles.dao()?.setEnabled(profile.deviceId, !transparent) } }
                Text(
                    stringResource(Res.string.wakan_eq_screen_car_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = onCard,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            } else {
                SwitchLine(
                    stringResource(Res.string.wakan_eq_screen_device_on),
                    stringResource(Res.string.wakan_eq_screen_device_on_desc),
                    profile.enabled,
                    descriptionColor = onCard,
                ) { on -> scope.launch { DeviceSoundProfiles.dao()?.setEnabled(profile.deviceId, on) } }
            }
        }
    }
}

/** The correction slider, the curve it gives and its figures; the curve follows the slider as it moves. */
@Composable
private fun CorrectionControl(profile: DeviceSoundProfile) {
    val scope = rememberCoroutineScope()
    var correction by remember(profile.deviceId) { mutableFloatStateOf(profile.correction.toFloat()) }
    LaunchedEffect(profile.correction) { correction = profile.correction.toFloat() }
    val percent = correction.roundToInt()
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(stringResource(Res.string.wakan_eq_screen_correction, percent), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(Res.string.wakan_eq_screen_correction_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = correction,
            onValueChange = { correction = it },
            valueRange = 0f..100f,
            steps = SLIDER_STEPS,
            onValueChangeFinished = {
                val chosen = correction.roundToInt()
                scope.launch {
                    DeviceSoundProfiles.update(
                        profile.deviceId,
                    ) { it.copy(correction = chosen, source = DeviceSoundSetup.SOURCE_USER) }
                }
            },
            // A slider shows no focus of its own: on a TV the remote would not see where it is.
            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)),
        )
        val curve = remember(profile, percent) { SoundCurve.of(profile.sound.copy(correction = percent), SHOWN_RATE) }
        ResponseCurve(curve, Modifier.fillMaxWidth().height(120.dp))
        Text(
            stringResource(
                Res.string.wakan_eq_screen_figures,
                signed(curve.preampDb),
                signed(curve.makeupDb),
                signed(curve.referenceLevelDb),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** The curve from 20 Hz to 20 kHz on a log axis, ±12 dB, with its 0 dB line. */
@Composable
private fun ResponseCurve(
    curve: SoundCurve,
    modifier: Modifier = Modifier,
) {
    val levels =
        remember(curve) {
            DoubleArray(CURVE_POINTS) { i -> curve.responseDb(frequencyAt(i / (CURVE_POINTS - 1.0))) }
        }
    val colors = MaterialTheme.colorScheme
    val lineColor = colors.primary
    val gridColor = colors.outlineVariant
    val zeroColor = colors.outline
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val description = stringResource(Res.string.wakan_eq_screen_curve_desc)
    Canvas(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(colors.surfaceContainerHigh)
            .semantics { contentDescription = description },
    ) {
        val thin = 1.dp.toPx()
        val margin = 4.dp.toPx()

        fun x(frequency: Double): Float = (ln(frequency / LOW_HZ) / ln(HIGH_HZ / LOW_HZ)).toFloat() * size.width

        fun y(db: Double): Float = size.height / 2f * (1f - (db.coerceIn(-RANGE_DB, RANGE_DB) / RANGE_DB).toFloat())

        for ((frequency, label) in GRID) {
            val at = x(frequency)
            drawLine(gridColor, Offset(at, 0f), Offset(at, size.height), thin)
            val text = measurer.measure(label, labelStyle)
            drawText(text, topLeft = Offset(at + margin, size.height - text.size.height - margin / 2))
        }
        for (db in listOf(-RANGE_DB / 2, RANGE_DB / 2)) {
            drawLine(gridColor, Offset(0f, y(db)), Offset(size.width, y(db)), thin)
        }
        drawLine(zeroColor, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), thin)
        val top = measurer.measure("+${RANGE_DB.roundToInt()} dB", labelStyle)
        drawText(top, topLeft = Offset(margin, margin / 2))
        val path = Path()
        levels.forEachIndexed { i, db ->
            val px = i / (CURVE_POINTS - 1f) * size.width
            if (i == 0) path.moveTo(px, y(db)) else path.lineTo(px, y(db))
        }
        drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The same music without the equalizer, at the same level at 1 kHz, for as long as it is on. */
@Composable
private fun CompareControl(comparing: Boolean) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        if (comparing) {
            Button(onClick = { DeviceSoundProfiles.setComparing(false) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.wakan_eq_screen_compare_stop))
            }
        } else {
            OutlinedButton(onClick = { DeviceSoundProfiles.setComparing(true) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.wakan_eq_screen_compare))
            }
        }
        Text(
            stringResource(if (comparing) Res.string.wakan_eq_screen_compare_on else Res.string.wakan_eq_screen_compare_off),
            style = MaterialTheme.typography.bodySmall,
            color = if (comparing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Bass, widening and compressor: never shown for a car, where they never apply. */
@Composable
private fun EffectControls(profile: DeviceSoundProfile) {
    val scope = rememberCoroutineScope()

    fun change(edit: (DeviceSoundProfile) -> DeviceSoundProfile) {
        scope.launch { DeviceSoundProfiles.update(profile.deviceId) { edit(it).copy(source = DeviceSoundSetup.SOURCE_USER) } }
    }
    Section(stringResource(Res.string.wakan_eq_screen_effects))
    EffectControl(
        stringResource(Res.string.wakan_eq_screen_bass),
        stringResource(Res.string.wakan_eq_screen_bass_desc),
        profile.deviceId,
        profile.bassOn,
        profile.bass,
        onToggle = { on -> change { it.copy(bassOn = on) } },
        onAmount = { amount -> change { it.copy(bass = amount) } },
    )
    EffectControl(
        stringResource(Res.string.wakan_eq_screen_space),
        stringResource(Res.string.wakan_eq_screen_space_desc),
        profile.deviceId,
        profile.spaceOn,
        profile.space,
        onToggle = { on -> change { it.copy(spaceOn = on) } },
        onAmount = { amount -> change { it.copy(space = amount) } },
    )
    EffectControl(
        stringResource(Res.string.wakan_eq_screen_compressor),
        stringResource(Res.string.wakan_eq_screen_compressor_desc),
        profile.deviceId,
        profile.compressorOn,
        profile.compressor,
        onToggle = { on -> change { it.copy(compressorOn = on) } },
        onAmount = { amount -> change { it.copy(compressor = amount) } },
    )
}

@Composable
private fun EffectControl(
    title: String,
    description: String,
    deviceId: String,
    on: Boolean,
    amount: Int,
    onToggle: (Boolean) -> Unit,
    onAmount: (Int) -> Unit,
) {
    var shown by remember(deviceId, title) { mutableFloatStateOf(amount.toFloat()) }
    LaunchedEffect(amount) { shown = amount.toFloat() }
    SwitchLine(title, description, on, onChange = onToggle)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = shown,
            onValueChange = { shown = it },
            valueRange = 0f..100f,
            steps = SLIDER_STEPS,
            enabled = on,
            onValueChangeFinished = { onAmount(shown.roundToInt()) },
            modifier = Modifier.weight(1f).tvFocusHighlight(RoundedCornerShape(12.dp)),
        )
        Text(
            stringResource(Res.string.wakan_eq_screen_amount, shown.roundToInt()),
            style = MaterialTheme.typography.bodyMedium,
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp).width(48.dp),
        )
    }
}

/** A device not playing now: its name, type and switch; a tap opens its correction and type. */
@Composable
private fun OtherDeviceRow(
    profile: DeviceSoundProfile,
    expanded: Boolean,
    onTap: () -> Unit,
) {
    val name = rememberName(profile)
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    if (choosing) TypeDialog(profile, name, scope) { choosing = false }
    val type = stringResource(profile.type.label)
    val car = profile.type == DeviceSoundType.CAR
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onTap).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(typeIcon(profile.type), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (car && !profile.enabled) stringResource(Res.string.wakan_eq_screen_row_transparent, type) else type,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                MetrolistIcons.Outlined.KeyboardArrowDown,
                null,
                Modifier.size(24.dp).rotate(if (expanded) 180f else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = profile.enabled,
                onCheckedChange = { on -> scope.launch { DeviceSoundProfiles.dao()?.setEnabled(profile.deviceId, on) } },
            )
        }
        if (expanded) {
            TextButton(onClick = { choosing = true }) { Text(stringResource(Res.string.wakan_eq_change_type)) }
            if (profile.enabled) CorrectionControl(profile)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Asks what the device is. Its type's preset replaces the curve, so picking the type it already has
 * changes nothing: a measured curve is not lost to a slip of the finger.
 */
@Composable
private fun TypeDialog(
    profile: DeviceSoundProfile,
    name: String,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.wakan_eq_type_title, name)) },
        text = {
            Column {
                Text(
                    stringResource(Res.string.wakan_eq_screen_type_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                DeviceSoundType.entries.forEach { type ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = type == profile.type, role = Role.RadioButton) {
                                    if (type != profile.type) {
                                        scope.launch {
                                            DeviceSoundProfiles.update(profile.deviceId) { DeviceSoundSetup.changeType(it, type) }
                                        }
                                    }
                                    onDismiss()
                                }.padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = type == profile.type, onClick = null)
                        Text(stringResource(type.label), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun SwitchLine(
    title: String,
    description: String,
    checked: Boolean,
    descriptionColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = descriptionColor)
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

@Composable
private fun rememberName(profile: DeviceSoundProfile): String {
    val name by produceState(profile.displayName, profile.deviceId, profile.displayName) { value = profile.shownName() }
    return name
}

private fun typeIcon(type: DeviceSoundType): ImageVector =
    when (type) {
        DeviceSoundType.PHONE_SPEAKER -> MetrolistIcons.Outlined.PhoneAndroid
        DeviceSoundType.IN_EAR, DeviceSoundType.SEMI_IN_EAR, DeviceSoundType.HEADPHONES -> MetrolistIcons.Outlined.Headphones
        DeviceSoundType.CAR -> MetrolistIcons.Outlined.DirectionsCar
        DeviceSoundType.SPEAKER, DeviceSoundType.UNKNOWN -> MetrolistIcons.Outlined.Devices
    }

/** The frequency at [share] of the log axis, 0 at 20 Hz and 1 at 20 kHz. */
private fun frequencyAt(share: Double): Double = LOW_HZ * exp(share * ln(HIGH_HZ / LOW_HZ))

private fun signed(db: Double): String {
    val tenths = SoundCurve.tenths(db)
    return when {
        tenths > 0 -> "+$tenths"
        tenths == 0.0 -> "0"
        else -> tenths.toString()
    }
}
