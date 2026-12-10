/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.shared.equalizer.AutoEqEntry
import com.metrolist.shared.equalizer.AutoEqModel
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow

/** The Bluetooth headphones on now, as the equalizer shows them; the Android side keeps it up to date. */
object WakanHeadphones {
    /** Their Bluetooth name, "" without any. */
    val name = MutableStateFlow("")

    /** No AutoEQ profile was found for their name. */
    val noProfile = MutableStateFlow(false)

    /** Bumped when a device got its correction by itself: the sound screen reads its list again. */
    val changes = MutableStateFlow(0)

    /** The phone's paired devices cannot be read yet: the app was not allowed to see them. */
    val pairedHidden = MutableStateFlow(false)

    /** Android: asks to see the paired devices; remembered in the sound screen. */
    var rememberPairedRequest: (@Composable () -> () -> Unit)? = null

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
