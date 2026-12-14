/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.network.createHttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class IptvCategory(
    val id: String,
    val name: String,
)

/** One live stream as the provider lists it: a single version (quality) of a channel. */
data class IptvStream(
    val id: Long,
    val rawName: String,
    val parsed: IptvName,
    val icon: String?,
    val categoryId: String?,
    val epgId: String?,
    val hasArchive: Boolean,
)

data class IptvProgram(
    val title: String,
    val description: String,
    val startMs: Long,
    val endMs: Long,
)

data class IptvSubscription(
    val active: Boolean,
    val expiresAtMs: Long?,
    val maxConnections: Int?,
    val activeConnections: Int? = null,
) {
    /** Every screen the subscription allows is already watching. */
    val allScreensBusy: Boolean get() = maxConnections != null && activeConnections != null && activeConnections >= maxConnections
}

class IptvAuthException : Exception()

/** A film's or series' sheet, asked when the user opens it. */
data class IptvDetails(
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val released: String?,
    val duration: String?,
    /** The sheet's own poster, for a film the lists show without one. */
    val poster: String? = null,
    val backdrop: String?,
)

data class IptvEpisode(
    val id: Long,
    val season: Int,
    val number: Int,
    val title: String,
    val extension: String?,
    val image: String?,
    val plot: String?,
) {
    /**
     * "S01E02 · Its name". Providers often name an episode "FR - The Show (2026) - S01E02 - Its name": the
     * show and the number are already known, only what follows them is kept.
     */
    val label: String
        get() {
            val code = "S${season.toString().padStart(2, '0')}E${number.toString().padStart(2, '0')}"
            val marker = EPISODE_MARKER.find(title)
            val name = (if (marker != null) title.substring(marker.range.last + 1) else title).trim(' ', '-', '–', ':', '·', '|')
            return if (name.isEmpty()) code else "$code · $name"
        }

    private companion object {
        val EPISODE_MARKER = Regex("""S\d{1,2}\s*E\d{1,3}""", RegexOption.IGNORE_CASE)
    }
}

/** Reads the provider's lists, as downloaded or as kept on the device. */
internal object IptvParse {
    private val json = Json { ignoreUnknownKeys = true }

    private fun list(text: String): List<JsonObject> =
        when (val element = json.parseToJsonElement(text)) {
            is JsonArray -> element.mapNotNull { it as? JsonObject }
            is JsonObject -> element.values.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }

    fun categories(text: String): List<IptvCategory> =
        list(text).mapNotNull { item ->
            val id = item.string("category_id") ?: return@mapNotNull null
            IptvCategory(id, item.string("category_name").orEmpty())
        }

    fun live(text: String): List<IptvStream> =
        list(text).mapNotNull { item ->
            val id = item.long("stream_id") ?: return@mapNotNull null
            val name = item.string("name") ?: return@mapNotNull null
            IptvStream(
                id = id,
                rawName = name,
                parsed = IptvNames.parse(name),
                icon = item.string("stream_icon")?.takeIf { it.startsWith("http") },
                categoryId = item.string("category_id"),
                epgId = item.string("epg_channel_id")?.takeIf { it.isNotBlank() },
                hasArchive = item.long("tv_archive") == 1L,
            )
        }

    fun movies(text: String): List<IptvShow> =
        list(text).mapNotNull { item ->
            val id = item.long("stream_id") ?: return@mapNotNull null
            val name = item.string("name") ?: return@mapNotNull null
            IptvShow.of(
                id = id,
                rawName = name,
                poster = item.string("stream_icon")?.picture(),
                categoryId = item.string("category_id"),
                rating = item.string("rating")?.toDoubleOrNull(),
                added = item.long("added"),
                extension = item.string("container_extension"),
                isSeries = false,
                year = (item.string("year") ?: item.string("releaseDate") ?: item.string("release_date"))?.take(4)?.toIntOrNull(),
            )
        }

    fun series(text: String): List<IptvShow> =
        list(text).mapNotNull { item ->
            val id = item.long("series_id") ?: return@mapNotNull null
            val name = item.string("name") ?: return@mapNotNull null
            IptvShow.of(
                id = id,
                rawName = name,
                poster = item.string("cover")?.picture(),
                categoryId = item.string("category_id"),
                rating = item.string("rating")?.toDoubleOrNull(),
                added = item.long("last_modified"),
                extension = null,
                isSeries = true,
                plot = item.string("plot"),
                cast = item.string("cast"),
                genre = item.string("genre"),
                year = (item.string("releaseDate") ?: item.string("release_date"))?.take(4)?.toIntOrNull(),
            )
        }
}

/** The provider's Xtream Codes "player_api": everything comes as JSON, codes in the query. */
class IptvApi(
    private val account: IptvAccount,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The provider's answer as it came, to keep on the device. */
    suspend fun text(
        action: String? = null,
        extra: String = "",
    ): String {
        val url =
            "${account.base}/player_api.php?username=${account.username.encodeURLParameter()}" +
                "&password=${account.password.encodeURLParameter()}" +
                (action?.let { "&action=$it" } ?: "") + extra
        val response = client.get(url)
        if (response.status.value == 401 || response.status.value == 403) throw IptvAuthException()
        check(response.status.isSuccess()) { "IPTV request failed: ${response.status}" }
        return response.bodyAsText()
    }

    // Parsed off the main thread: a channel's whole guide runs to tens of kilobytes.
    private suspend fun call(
        action: String? = null,
        extra: String = "",
    ): JsonElement {
        val body = text(action, extra)
        return withContext(Dispatchers.Default) { json.parseToJsonElement(body) }
    }

    suspend fun subscription(): IptvSubscription {
        val info = (call() as? JsonObject)?.get("user_info") as? JsonObject ?: throw IptvAuthException()
        if (info.string("auth") == "0") throw IptvAuthException()
        return IptvSubscription(
            active = info.string("status")?.equals("Active", ignoreCase = true) != false,
            expiresAtMs = info.long("exp_date")?.times(1000),
            maxConnections = info.long("max_connections")?.toInt(),
            activeConnections = info.long("active_cons")?.toInt(),
        )
    }

    /** A film's sheet: story, cast, genre, length. */
    suspend fun movieInfo(id: Long): IptvDetails? {
        val info = (call("get_vod_info", "&vod_id=$id") as? JsonObject)?.get("info") as? JsonObject ?: return null
        return IptvDetails(
            plot = info.string("plot") ?: info.string("description"),
            cast = info.string("cast") ?: info.string("actors"),
            director = info.string("director"),
            genre = info.string("genre"),
            released = info.string("releasedate") ?: info.string("release_date"),
            duration = info.string("duration"),
            poster = (info.string("movie_image") ?: info.string("cover_big"))?.picture(),
            backdrop =
                (info["backdrop_path"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull }
                    ?: info.string("backdrop_path"),
        )
    }

    /** The film's IMDb and TMDB numbers, as far as the provider knows them. */
    suspend fun movieIds(id: Long): Pair<String?, String?> {
        val answer = call("get_vod_info", "&vod_id=$id") as? JsonObject ?: return null to null
        val info = answer["info"] as? JsonObject
        val data = answer["movie_data"] as? JsonObject
        val imdb = listOfNotNull(info, data).firstNotNullOfOrNull { it.string("imdb_id") ?: it.string("imdb") }
        val tmdb = listOfNotNull(info, data).firstNotNullOfOrNull { it.string("tmdb_id") ?: it.string("tmdb") }
        return imdb to tmdb
    }

    /** The series' IMDb and TMDB numbers, as far as the provider knows them. */
    suspend fun seriesIds(id: Long): Pair<String?, String?> {
        val info = (call("get_series_info", "&series_id=$id") as? JsonObject)?.get("info") as? JsonObject ?: return null to null
        return (info.string("imdb_id") ?: info.string("imdb")) to (info.string("tmdb_id") ?: info.string("tmdb"))
    }

    /** A series' seasons and episodes. */
    suspend fun seriesEpisodes(id: Long): List<IptvEpisode> {
        val episodes = (call("get_series_info", "&series_id=$id") as? JsonObject)?.get("episodes") ?: return emptyList()
        val bySeason: List<Pair<String, JsonElement>> =
            when (episodes) {
                is JsonObject -> episodes.entries.map { it.key to it.value }
                is JsonArray -> episodes.mapIndexed { index, element -> (index + 1).toString() to element }
                else -> emptyList()
            }
        return bySeason
            .flatMap { (season, list) ->
                (list as? JsonArray).orEmpty().mapNotNull { element ->
                    val item = element as? JsonObject ?: return@mapNotNull null
                    val info = item["info"] as? JsonObject
                    IptvEpisode(
                        id = item.long("id") ?: return@mapNotNull null,
                        season = item.long("season")?.toInt() ?: season.toIntOrNull() ?: 1,
                        number = item.long("episode_num")?.toInt() ?: 0,
                        title = item.string("title").orEmpty(),
                        extension = item.string("container_extension"),
                        image = info?.string("movie_image")?.takeIf { it.startsWith("http") },
                        plot = info?.string("plot"),
                    )
                }
            }.sortedWith(compareBy({ it.season }, { it.number }))
    }

    /** What is on [streamId] now and next. Titles come base64-encoded. */
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun shortEpg(
        streamId: Long,
        limit: Int = 2,
    ): List<IptvProgram> = listings(call("get_short_epg", "&stream_id=$streamId&limit=$limit"))

    /** The channel's whole guide as the provider keeps it (often the day before and after). */
    suspend fun fullEpg(streamId: Long): List<IptvProgram> {
        val answer = call("get_simple_data_table", "&stream_id=$streamId")
        return withContext(Dispatchers.Default) { listings(answer) }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun listings(answer: JsonElement): List<IptvProgram> {
        val listings = (answer as? JsonObject)?.get("epg_listings") as? JsonArray
        return listings.orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null

            // Base64 as a rule, but some providers send plain text, and a word like "News" is valid
            // Base64 too: only text that decodes to readable UTF-8 is taken as encoded.
            fun text(key: String) =
                item
                    .string(key)
                    ?.let { value ->
                        runCatching { Base64.decode(value).decodeToString(throwOnInvalidSequence = true) }
                            .getOrNull()
                            ?.takeIf { decoded -> decoded.none { it == '\uFFFD' || (it.isISOControl() && it !in "\n\r\t") } }
                            ?: value
                    }.orEmpty()
            val start = item.long("start_timestamp") ?: return@mapNotNull null
            val end = item.long("stop_timestamp") ?: item.long("end_timestamp") ?: return@mapNotNull null
            IptvProgram(cleanTitle(text("title")), text("description"), start * 1000, end * 1000)
        }
    }

    // Some providers start a programme's title with "Live:" or "LIVE -": noise on a guide that is live already.
    private fun cleanTitle(title: String): String = title.replace(LIVE_PREFIX, "").ifBlank { title }

    /** Live streams are asked as HLS first, which the player handles best; MPEG-TS is the fallback. */
    fun liveUrls(stream: IptvStream): List<String> = listOf("m3u8", "ts").map { "${account.base}/live/$codes/${stream.id}.$it" }

    fun movieUrl(
        id: Long,
        extension: String?,
    ): String = "${account.base}/movie/$codes/$id.${extension ?: "mp4"}"

    fun episodeUrl(
        id: Long,
        extension: String?,
    ): String = "${account.base}/series/$codes/$id.${extension ?: "mp4"}"

    // In the path the codes are escaped too: a "/" or "?" in a password would break the address.
    private val codes get() = "${account.username.encodeURLPathPart()}/${account.password.encodeURLPathPart()}"

    private companion object {
        val client by lazy { createHttpClient() }
        val LIVE_PREFIX = Regex("""^\s*live\s*[:\-–|]\s*""", RegexOption.IGNORE_CASE)
    }
}

// Xtream servers write numbers as strings or as numbers, depending on the panel.
/** A picture's address, or none: providers send "", "null" or a bare file name for a missing poster. */
private fun String.picture(): String? = trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

internal fun JsonObject.long(key: String): Long? = string(key)?.toDoubleOrNull()?.toLong()

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
