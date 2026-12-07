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
import io.ktor.http.isSuccess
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

/** One stream as the provider lists it: a single version (quality) of a channel, or a film. */
data class IptvStream(
    val id: Long,
    val rawName: String,
    val parsed: IptvName,
    val icon: String?,
    val categoryId: String?,
    val epgId: String?,
    val hasArchive: Boolean,
    val extension: String? = null,
    val rating: Double? = null,
    val added: Long? = null,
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
)

class IptvAuthException : Exception()

/** The provider's Xtream Codes "player_api": everything comes as JSON, codes in the query. */
class IptvApi(
    private val account: IptvAccount,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun call(action: String? = null, extra: String = ""): JsonElement {
        val url =
            "${account.base}/player_api.php?username=${account.username.encodeURLParameter()}" +
                "&password=${account.password.encodeURLParameter()}" +
                (action?.let { "&action=$it" } ?: "") + extra
        val response = client.get(url)
        if (response.status.value == 401 || response.status.value == 403) throw IptvAuthException()
        check(response.status.isSuccess()) { "IPTV request failed: ${response.status}" }
        return json.parseToJsonElement(response.bodyAsText())
    }

    suspend fun subscription(): IptvSubscription {
        val info = (call() as? JsonObject)?.get("user_info") as? JsonObject ?: throw IptvAuthException()
        if (info.string("auth") == "0") throw IptvAuthException()
        return IptvSubscription(
            active = info.string("status")?.equals("Active", ignoreCase = true) != false,
            expiresAtMs = info.long("exp_date")?.times(1000),
            maxConnections = info.long("max_connections")?.toInt(),
        )
    }

    suspend fun liveCategories(): List<IptvCategory> = categories("get_live_categories")

    suspend fun movieCategories(): List<IptvCategory> = categories("get_vod_categories")

    suspend fun seriesCategories(): List<IptvCategory> = categories("get_series_categories")

    suspend fun liveStreams(): List<IptvStream> =
        list(call("get_live_streams")).mapNotNull { item ->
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

    suspend fun movies(): List<IptvStream> =
        list(call("get_vod_streams")).mapNotNull { item ->
            val id = item.long("stream_id") ?: return@mapNotNull null
            val name = item.string("name") ?: return@mapNotNull null
            IptvStream(
                id = id,
                rawName = name,
                parsed = IptvNames.parse(name),
                icon = item.string("stream_icon")?.takeIf { it.startsWith("http") },
                categoryId = item.string("category_id"),
                epgId = null,
                hasArchive = false,
                extension = item.string("container_extension"),
                rating = item.string("rating")?.toDoubleOrNull(),
                added = item.long("added"),
            )
        }

    /** What is on [streamId] now and next. Titles come base64-encoded. */
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun shortEpg(
        streamId: Long,
        limit: Int = 2,
    ): List<IptvProgram> {
        val listings = (call("get_short_epg", "&stream_id=$streamId&limit=$limit") as? JsonObject)?.get("epg_listings") as? JsonArray
        return listings.orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            fun text(key: String) =
                item.string(key)?.let { value ->
                    runCatching { Base64.decode(value).decodeToString() }.getOrDefault(value)
                }.orEmpty()
            val start = item.long("start_timestamp") ?: return@mapNotNull null
            val end = item.long("stop_timestamp") ?: item.long("end_timestamp") ?: return@mapNotNull null
            IptvProgram(text("title"), text("description"), start * 1000, end * 1000)
        }
    }

    /** Live streams are asked as HLS first, which the player handles best; MPEG-TS is the fallback. */
    fun liveUrls(stream: IptvStream): List<String> =
        listOf("m3u8", "ts").map { "${account.base}/live/${account.username}/${account.password}/${stream.id}.$it" }

    fun movieUrl(stream: IptvStream): String =
        "${account.base}/movie/${account.username}/${account.password}/${stream.id}.${stream.extension ?: "mp4"}"

    private suspend fun categories(action: String): List<IptvCategory> =
        list(call(action)).mapNotNull { item ->
            val id = item.string("category_id") ?: return@mapNotNull null
            IptvCategory(id, item.string("category_name").orEmpty())
        }

    private fun list(element: JsonElement): List<JsonObject> =
        (element as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: (element as? JsonObject)?.values?.mapNotNull { it as? JsonObject }.orEmpty()

    private companion object {
        val client by lazy { createHttpClient() }
    }
}

// Xtream servers write numbers as strings or as numbers, depending on the panel.
internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

internal fun JsonObject.long(key: String): Long? = string(key)?.toDoubleOrNull()?.toLong()

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
