/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.shared.state.GlobalInnerTube
import com.metrolist.shared.youtube.lyrics.InnerTubeLyricsApi
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One of a YouTube video's subtitle tracks. YouTube's own translations are left out: timedtext refuses them
 * (HTTP 429) without the web player's proof-of-origin token.
 */
data class WakanCaptionTrack(
    val languageCode: String,
    /** YouTube's own name for it, in the account's language ("Français (générés automatiquement)"). */
    val name: String,
    /** Made by speech recognition: its language is the one spoken in the video. */
    val automatic: Boolean,
    val baseUrl: String,
)

data class WakanCaptionCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/** A YouTube video's subtitle tracks (the player response's caption list) and their cues (timedtext json3). */
object WakanVideoCaptions {
    private val api get() = InnerTubeLyricsApi(GlobalInnerTube.instance)
    private val tracksCache = mutableMapOf<String, List<WakanCaptionTrack>>()
    private val cuesCache = mutableMapOf<String, List<WakanCaptionCue>>()

    /** Empty when the video has none or they could not be read. */
    suspend fun tracks(videoId: String): List<WakanCaptionTrack> {
        tracksCache[videoId]?.let { return it }
        val found =
            try {
                parseTracks(api.player(videoId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return emptyList()
            }
        tracksCache[videoId] = found
        return found
    }

    /** Empty when the track could not be read. */
    suspend fun cues(track: WakanCaptionTrack): List<WakanCaptionCue> {
        cuesCache[track.baseUrl]?.let { return it }
        val base = track.baseUrl.replace(Regex("([?&])fmt=[^&]*&?"), "$1").trimEnd('&', '?')
        val url = base + (if ('?' in base) "&" else "?") + "fmt=json3"
        val found =
            try {
                parseCues(api.getText(url))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return emptyList()
            }
        if (found.isNotEmpty()) cuesCache[track.baseUrl] = found
        return found
    }

    /**
     * What a video opens with, for someone reading [userLanguage]: nothing when it is spoken in that language
     * (or its language is unknown, or it has no track in that language); else that language's own track.
     */
    fun defaultTrack(
        tracks: List<WakanCaptionTrack>,
        userLanguage: String,
    ): WakanCaptionTrack? {
        val spoken = tracks.firstOrNull { it.automatic }?.languageCode ?: tracks.singleOrNull()?.languageCode ?: return null
        if (sameLanguage(spoken, userLanguage)) return null
        return inLanguage(tracks, userLanguage)
    }

    /** The track to read [tracks] in [language]: one made by hand, else an automatic one. */
    private fun inLanguage(
        tracks: List<WakanCaptionTrack>,
        language: String,
    ): WakanCaptionTrack? {
        val own = tracks.filter { sameLanguage(it.languageCode, language) }
        return own.firstOrNull { !it.automatic } ?: own.firstOrNull()
    }

    private fun sameLanguage(
        a: String,
        b: String,
    ) = a.substringBefore('-').equals(b.substringBefore('-'), ignoreCase = true)

    internal fun parseTracks(player: JsonObject): List<WakanCaptionTrack> =
        player["captions"]
            ?.jsonObject
            ?.get("playerCaptionsTracklistRenderer")
            ?.jsonObject
            ?.get("captionTracks")
            ?.jsonArray
            .orEmpty()
            .mapNotNull { element ->
                val track = element.jsonObject
                val baseUrl = track["baseUrl"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val language = track["languageCode"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name =
                    track["name"]?.jsonObject?.let { name ->
                        name["simpleText"]?.jsonPrimitive?.contentOrNull
                            ?: name["runs"]?.jsonArray?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                    } ?: language
                val kind = track["kind"]?.jsonPrimitive?.contentOrNull
                val vssId = track["vssId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                WakanCaptionTrack(
                    languageCode = language,
                    name = name,
                    automatic = kind.equals("asr", ignoreCase = true) || vssId.startsWith("a."),
                    baseUrl = baseUrl,
                )
            }

    internal fun parseCues(json3: String): List<WakanCaptionCue> {
        val events = Json.parseToJsonElement(json3).jsonObject["events"]?.jsonArray.orEmpty()
        return events.mapNotNull { element ->
            val event = element.jsonObject
            val start = event["tStartMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
            val duration = event["dDurationMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
            val text =
                event["segs"]
                    ?.jsonArray
                    ?.joinToString("") { it.jsonObject["utf8"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                    ?.trim()
                    .orEmpty()
            // Automatic tracks hold line breaks as cues of their own ("\n"): nothing to show.
            if (text.isBlank()) null else WakanCaptionCue(start, start + duration, text)
        }
    }
}
