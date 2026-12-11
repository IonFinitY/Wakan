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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.abs

/** A French subtitle file found on the internet for a film or an episode. */
data class IptvSubtitle(
    val cues: List<SubtitleCue>,
    /** The speed of the copy it was timed for (see [IptvSubtitleTiming]); null when nothing tells. */
    val fps: Double?,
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
    private val cacheLock = Mutex()
    private val languages = setOf("fre", "fra", "fr")
    private val formats = setOf("srt", "vtt")

    // A lookup given up (the film closed) must stop here, not go on as a failed lookup.
    private fun <T> Result<T>.keepCancellation(): Result<T> = onFailure { if (it is CancellationException) throw it }

    /** Up to five French subtitles for [ref], the most fitting first; [title] is the name shown to the user. */
    suspend fun french(
        api: IptvApi,
        ref: String,
        title: String,
        log: (String) -> Unit = {},
    ): List<IptvSubtitle> {
        cacheLock.withLock { cache[ref] }?.let { return it }
        val parts = ref.split(':')
        val series = parts.firstOrNull() == "s"
        val id = parts.getOrNull(1)?.toLongOrNull() ?: return emptyList()
        val season = if (series) parts.getOrNull(2)?.toIntOrNull() ?: return emptyList() else null
        val episode = if (series) parts.getOrNull(3)?.toIntOrNull() ?: return emptyList() else null
        val year = parts.lastOrNull()?.toIntOrNull()
        val (providerImdb, tmdb) =
            runCatching { if (series) api.seriesIds(id) else api.movieIds(id) }.keepCancellation().getOrDefault(null to null)
        log("subtitles provider imdb=$providerImdb tmdb=$tmdb")
        val imdb =
            providerImdb?.takeIf { it.startsWith("tt") }
                ?: tmdb?.takeIf { it.all(Char::isDigit) }?.let { runCatching { imdbFromTmdb(it, series) }.keepCancellation().getOrNull() }
                ?: runCatching { imdbFromTitle(title.substringBefore(" · "), year) }.keepCancellation().getOrNull()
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
                    val fileName = item.text("subtitleFileName")
                    // Unnamed files are SubRip, the catalog's usual kind; MicroDVD (.sub) and styled ASS
                    // are left out, and so are files covering only half the film ("cd1").
                    val format = fileName?.substringAfterLast('.', "srt")?.lowercase() ?: "srt"
                    if (format !in formats || IptvSubtitleTiming.isPart(fileName)) return@mapNotNull null
                    val fps =
                        when (item.text("fpsMilli")?.toIntOrNull()) {
                            25000 -> IptvSubtitleTiming.PAL_FPS
                            23976 -> IptvSubtitleTiming.FILM_FPS
                            24000 -> IptvSubtitleTiming.CINEMA_FPS
                            else -> null
                        }
                    Triple(url, fps, fileName)
                }.distinctBy { it.first }
                .take(MAX_DOWNLOADED)
        var downloadFailed = false
        val read =
            found.mapNotNull { (url, fps, fileName) ->
                val cues =
                    runCatching { IptvSubtitleTiming.parse(client.get(url).bodyAsText()) }
                        .keepCancellation()
                        .onFailure {
                            downloadFailed = true
                            log("subtitles download failed: ${it::class.simpleName}")
                        }.getOrNull()
                        ?.takeIf { it.size >= MIN_CUES }
                        ?: return@mapNotNull null
                Triple(cues, fps, fileName)
            }
        // A file without a stated speed takes it from a file of known speed sharing its lines.
        val known = read.filter { it.second != null }
        val timed =
            read.map { (cues, fps, fileName) ->
                val speed =
                    fps ?: known.firstNotNullOfOrNull { (reference, referenceFps, _) ->
                        IptvSubtitleTiming.inferredFps(reference, referenceFps!!, cues)
                    }
                log("subtitles file=$fileName cues=${cues.size} fps=${fps ?: "?"} → ${speed ?: "?"}")
                cues to speed
            }
        // Files of known speed first (they can be put right), the cinema's speed before the others.
        val result =
            timed
                .sortedBy { (_, fps) ->
                    if (fps == IptvSubtitleTiming.FILM_FPS) {
                        0
                    } else if (fps != null) {
                        1
                    } else {
                        2
                    }
                }.take(5)
                .mapIndexed { index, (cues, fps) -> IptvSubtitle(cues, fps, index + 1) }
        // A network failure is not remembered: the next opening of the film tries again.
        if (!downloadFailed && result.isNotEmpty()) cacheLock.withLock { cache[ref] = result }
        return result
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
                year == null || found == null || abs(found - year) <= 1
            }?.value("imdb")
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private const val MAX_DOWNLOADED = 8
    private const val MIN_CUES = 50
}
