/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.eq

import com.metrolist.shared.equalizer.AutoEqEntry
import com.metrolist.shared.equalizer.AutoEqModel
import com.metrolist.shared.equalizer.FilterType
import com.metrolist.shared.equalizer.groupAutoEqModels
import com.metrolist.shared.equalizer.parseAutoEqIndex
import com.metrolist.shared.equalizer.parseParametricEq
import com.metrolist.shared.network.createHttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess

/** The measurement AutoEq has for a device, and the other variant when it was measured both ways. */
data class AutoEqChoice(
    val entry: AutoEqEntry,
    val alternative: AutoEqEntry? = null,
)

/**
 * AutoEq (github.com/jaakkopasanen/AutoEq): its index of measured models, found by a device's
 * Bluetooth name, and their ParametricEQ curves. Its curves already aim at the Harman target:
 * nothing is ever put on top of them.
 */
object DeviceSoundAutoEq {
    private const val RESULTS_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"
    private val client by lazy { createHttpClient() }

    suspend fun downloadIndex(): String = fetch("$RESULTS_URL/INDEX.md")

    fun models(index: String): List<AutoEqModel> = groupAutoEqModels(parseAutoEqIndex(index))

    /** The curve of a measurement, as the profile keeps it; null when the file cannot be read. */
    suspend fun downloadCurve(entry: AutoEqEntry): SoundSettings? {
        val fileName = entry.path.substringAfterLast('/') + "%20ParametricEQ.txt"
        return curve(fetch("$RESULTS_URL/${entry.path}/$fileName"))
    }

    fun curve(parametricEq: String): SoundSettings? {
        val (preamp, bands) = parseParametricEq(parametricEq) ?: return null
        val filters =
            bands.filter { it.enabled }.mapNotNull { band ->
                val type =
                    when (band.filterType) {
                        FilterType.PK -> SoundFilterType.PEAK
                        FilterType.LSC -> SoundFilterType.LOW_SHELF
                        FilterType.HSC -> SoundFilterType.HIGH_SHELF
                        FilterType.HPQ -> SoundFilterType.HIGH_PASS
                        FilterType.LPQ -> return@mapNotNull null
                    }
                SoundFilter(type, band.frequency, band.gain, band.q)
            }
        return SoundSettings(
            filters = DeviceSoundPresets.guarded(filters),
            preampDb = preamp,
            correction = SoundSettings.MEASURED_CORRECTION,
        )
    }

    /** The type AutoEq files a measurement under. */
    fun typeOf(entry: AutoEqEntry): DeviceSoundType =
        when (entry.form.lowercase()) {
            "in-ear" -> DeviceSoundType.IN_EAR
            "earbud" -> DeviceSoundType.SEMI_IN_EAR
            "over-ear" -> DeviceSoundType.HEADPHONES
            else -> DeviceSoundType.UNKNOWN
        }

    /** The measurement for a Bluetooth name such as "SOUNDPEATS Air5"; null when none is clearly theirs. */
    fun choose(
        models: List<AutoEqModel>,
        name: String,
    ): AutoEqChoice? {
        val model = model(models, name) ?: return null
        val off = model.entries.firstOrNull { it.name.ancState() == false }
        val on = model.entries.firstOrNull { it.name.ancState() == true }
        // Noise cancelling off by default; the other one stays on offer.
        return if (off != null) AutoEqChoice(off, on) else AutoEqChoice(model.entries.first(), null)
    }

    // "(ANC on, …)" or "(ANC off)": true, false, or null when the name says neither.
    private fun String.ancState(): Boolean? {
        val lower = lowercase()
        return when {
            ANC_OFF.containsMatchIn(lower) -> false
            ANC_ON.containsMatchIn(lower) -> true
            else -> null
        }
    }

    fun model(
        models: List<AutoEqModel>,
        name: String,
    ): AutoEqModel? {
        val plain = DeviceSoundClassifier.words(name)
        // Glued names ("Air3DeluxeHS") read as their parts, when read whole they name nothing.
        return find(models, plain)
            ?: DeviceSoundClassifier.words(name.replace(CASE_BREAK, " ")).takeIf { it != plain }?.let { find(models, it) }
    }

    private fun find(
        models: List<AutoEqModel>,
        words: List<String>,
    ): AutoEqModel? {
        val known = models.map { it to DeviceSoundClassifier.words(it.name) }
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

    private fun String.looksLikeModel(): Boolean = any(Char::isLetter) && any(Char::isDigit)

    private suspend fun fetch(url: String): String {
        val response = client.get(url)
        check(response.status.isSuccess()) { "AutoEq request failed: ${response.status}" }
        return response.bodyAsText()
    }

    // Before a capital that follows a small letter or a digit: "Air3DeluxeHS" → "Air3 Deluxe HS".
    private val CASE_BREAK = Regex("""(?<=[\p{Ll}\p{N}])(?=\p{Lu})""")

    private val VARIANT_MARKS = setOf("hs", "le")

    private val ANC_OFF = Regex("""\b(anc|noise cancelling|noise canceling)\s+off\b""")
    private val ANC_ON = Regex("""\b(anc|noise cancelling|noise canceling)\s+on\b""")
}
