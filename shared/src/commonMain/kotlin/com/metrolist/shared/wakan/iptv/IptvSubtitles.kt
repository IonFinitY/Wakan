/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.wakan.iptv.IptvActors.value
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A French subtitle file found on the internet for a film or an episode. */
data class IptvSubtitle(
    val url: String,
    /** "srt", "vtt" or "ass": how the player must read it. */
    val format: String,
    val number: Int,
)

/**
 * French subtitles for films and episodes the provider gives without them. The film is identified by its
 * IMDb number (from the provider, from its TMDB number through Wikidata, or from its title and year), then
 * the subtitles come from the OpenSubtitles catalog as Stremio serves it to everyone: free, no account.
 */
object IptvSubtitles {
    /** What the player needs to look a film or an episode up, carried in its route as text. */
    object Ref {
        fun movie(
            vodId: Long,
            year: Int?,
        ) = "m:$vodId:${year ?: ""}"

        fun episode(
            seriesId: Long,
            season: Int,
            number: Int,
            year: Int?,
        ) = "s:$seriesId:$season:$number:${year ?: ""}"
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy { createHttpClient() }
    private val cache = HashMap<String, List<IptvSubtitle>>()
    private val languages = setOf("fre", "fra", "fr")
    private val formats = setOf("srt", "vtt", "ass", "ssa")

    /** Up to five French subtitles for [ref], the most fitting first; [title] is the name shown to the user. */
    suspend fun french(
        api: IptvApi,
        ref: String,
        title: String,
        log: (String) -> Unit = {},
    ): List<IptvSubtitle> {
        cache[ref]?.let { return it }
        val parts = ref.split(':')
        val series = parts.firstOrNull() == "s"
        val id = parts.getOrNull(1)?.toLongOrNull() ?: return emptyList()
        val season = if (series) parts.getOrNull(2)?.toIntOrNull() ?: return emptyList() else null
        val episode = if (series) parts.getOrNull(3)?.toIntOrNull() ?: return emptyList() else null
        val year = parts.lastOrNull()?.toIntOrNull()
        val (providerImdb, tmdb) = runCatching { if (series) api.seriesIds(id) else api.movieIds(id) }.getOrDefault(null to null)
        log("subtitles provider imdb=$providerImdb tmdb=$tmdb")
        val imdb =
            providerImdb?.takeIf { it.startsWith("tt") }
                ?: tmdb?.takeIf { it.all(Char::isDigit) }?.let { runCatching { imdbFromTmdb(it, series) }.getOrNull() }
                ?: runCatching { imdbFromTitle(title.substringBefore(" · "), year) }.getOrNull()
                ?: return emptyList<IptvSubtitle>().also { log("subtitles: film not identified") }
        log("subtitles imdb=$imdb")
        val path = if (series) "series/$imdb:$season:$episode" else "movie/$imdb"
        val response = client.get("https://opensubtitles-v3.strem.io/subtitles/$path.json")
        check(response.status.isSuccess()) { "Subtitles: ${response.status}" }
        val list = (json.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.get("subtitles") as? JsonArray
        val found =
            list
                .orEmpty()
                .mapNotNull { it as? JsonObject }
                .filter { it.text("lang")?.lowercase() in languages }
                .mapNotNull { item ->
                    val url = item.text("url") ?: return@mapNotNull null
                    // Unnamed files are SubRip, the catalog's usual kind; MicroDVD (.sub) is not readable.
                    val format = item.text("subtitleFileName")?.substringAfterLast('.', "srt")?.lowercase() ?: "srt"
                    if (format !in formats) null else url to format
                }.distinctBy { it.first }
                .take(5)
                .mapIndexed { index, (url, format) -> IptvSubtitle(url, format, index + 1) }
        return found.also { cache[ref] = it }
    }

    private suspend fun imdbFromTmdb(
        tmdb: String,
        series: Boolean,
    ): String? {
        val property = if (series) "P4983" else "P4947"
        return IptvActors
            .query("""SELECT ?imdb WHERE { ?item wdt:$property "$tmdb"; wdt:P345 ?imdb. } LIMIT 1""")
            .firstNotNullOfOrNull { it.value("imdb") }
    }

    // The provider's title is often the French one: Wikidata's search finds either; the year settles namesakes.
    private suspend fun imdbFromTitle(
        title: String,
        year: Int?,
    ): String? {
        val cleaned = title.replace(Regex("""[\\"]"""), " ").trim().ifEmpty { return null }
        val response =
            client.get("https://www.wikidata.org/w/api.php") {
                url.parameters.append("action", "query")
                url.parameters.append("list", "search")
                url.parameters.append("srsearch", "$cleaned haswbstatement:P345")
                url.parameters.append("srlimit", "5")
                url.parameters.append("format", "json")
                header("User-Agent", "Wakan/1.0 (IPTV catalog matching)")
            }
        if (!response.status.isSuccess()) return null
        val hits =
            ((json.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.get("query") as? JsonObject)
                ?.get("search") as? JsonArray
        val items = hits.orEmpty().mapNotNull { (it as? JsonObject)?.text("title")?.takeIf { id -> id.startsWith("Q") } }
        if (items.isEmpty()) return null
        val rows =
            IptvActors.query(
                """
                SELECT ?item ?imdb (MIN(YEAR(?date)) AS ?year) WHERE {
                  VALUES ?item { ${items.joinToString(" ") { "wd:$it" }} }
                  ?item wdt:P345 ?imdb. FILTER(STRSTARTS(?imdb, "tt"))
                  OPTIONAL { ?item wdt:P577 ?date. }
                } GROUP BY ?item ?imdb
                """.trimIndent(),
            )
        val byItem = rows.associateBy { it.value("item")?.substringAfterLast('/') }
        return items
            .mapNotNull { byItem[it] }
            .firstOrNull { row ->
                val found = row.value("year")?.toIntOrNull()
                year == null || found == null || kotlin.math.abs(found - year) <= 1
            }?.value("imdb")
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
