/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.metrolist.shared.equalizer.AutoEqEntry
import com.metrolist.shared.equalizer.AutoEqModel
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_eq_line
import com.metrolist.shared.generated.resources.wakan_eq_line_applied
import com.metrolist.shared.generated.resources.wakan_eq_line_unknown
import com.metrolist.shared.generated.resources.wakan_sound
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource

/** The Bluetooth headphones on now, as the equalizer shows them; the Android side keeps it up to date. */
object WakanHeadphones {
    /** Their Bluetooth name, "" without any. */
    val name = MutableStateFlow("")

    /** No AutoEQ profile was found for their name. */
    val noProfile = MutableStateFlow(false)

    /** The AutoEQ model for a Bluetooth name such as "SOUNDPEATS Air5"; null when none is clearly theirs. */
    fun model(
        models: List<AutoEqModel>,
        name: String,
    ): AutoEqModel? {
        val plain = words(name)
        // Glued names ("Air3DeluxeHS") read as their parts, when read whole they name nothing.
        return find(models, plain) ?: words(name.replace(CASE_BREAK, " ")).takeIf { it != plain }?.let { find(models, it) }
    }

    /** The profile to use for a model: with noise cancelling on, when it was measured both ways. */
    fun entry(model: AutoEqModel): AutoEqEntry = model.entries.firstOrNull { "ANC on" in it.name } ?: model.entries.first()

    private fun find(
        models: List<AutoEqModel>,
        words: List<String>,
    ): AutoEqModel? {
        val known = models.map { it to words(it.name) }
        // The longest run of the name's words that names one model: extra words around it (the owner's
        // name, "LE", "HS", a side) do not count.
        for (size in words.size downTo 1) {
            for (start in 0..words.size - size) {
                val run = words.subList(start, start + size)
                // A single word only when it looks like a model ("air5"), never a brand or "pro".
                if (size == 1 && !run[0].looksLikeModel()) continue
                val fits = known.filter { (_, model) -> fits(run, model) }
                if (fits.isEmpty()) continue
                // Two brands could be meant ("Air3" is also an Oppo): no guess.
                if (fits.map { (_, model) -> model.first() }.distinct().size > 1) continue
                return fits.minWith(compareBy({ (_, model) -> model.size }, { (model, _) -> model.name })).first
            }
        }
        return null
    }

    // The model has all the words, and nothing more after them but a variant mark: "Air5" is never the
    // "Air5 Pro", while the brand before ("SoundPeats") may be missing from the name.
    private fun fits(
        run: List<String>,
        model: List<String>,
    ): Boolean {
        if (!model.containsAll(run)) return false
        val first = model.indexOfFirst { it in run }
        return model.drop(first).all { it in run || it in VARIANT_MARKS }
    }

    private fun words(text: String): List<String> = text.lowercase().split(NOT_WORD).filter { it.isNotEmpty() }

    private fun String.looksLikeModel(): Boolean = any(Char::isLetter) && any(Char::isDigit)

    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")

    // Before a capital that follows a small letter or a digit: "Air3DeluxeHS" → "Air3 Deluxe HS".
    private val CASE_BREAK = Regex("""(?<=[\p{Ll}\p{N}])(?=\p{Lu})""")

    private val VARIANT_MARKS = setOf("hs", "le")
}

/**
 * In the equalizer: the headphones on now and whether their AutoEQ profile is the one in use, then, with
 * an AutoEQ profile, the switch of the Wakan sound on top of it.
 */
@Composable
fun WakanEqHeadphonesLine(modifier: Modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
    val name by WakanHeadphones.name.collectAsState()
    val noProfile by WakanHeadphones.noProfile.collectAsState()
    val active = EqualizerProfiles.activeProfile
    val activeId = active?.id
    val autoEq = WakanSound.isAutoEq(active)
    if (name.isEmpty() && !autoEq) return
    Column(modifier) {
        if (name.isNotEmpty()) {
            Text(
                when {
                    autoEq && EqualizerProfiles.isEnabled -> stringResource(Res.string.wakan_eq_line_applied, name)
                    noProfile -> stringResource(Res.string.wakan_eq_line_unknown, name)
                    else -> stringResource(Res.string.wakan_eq_line, name)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (autoEq) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier.toggleable(
                        value = WakanSound.isTuned(activeId),
                        enabled = !EqualizerProfiles.hasUnsavedChanges,
                        role = Role.Switch,
                        onValueChange = WakanSound::set,
                    ),
            ) {
                Text(stringResource(Res.string.wakan_sound), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(
                    checked = WakanSound.isTuned(activeId),
                    onCheckedChange = null,
                    enabled = !EqualizerProfiles.hasUnsavedChanges,
                    modifier = Modifier.scale(0.8f),
                )
            }
        }
    }
}
