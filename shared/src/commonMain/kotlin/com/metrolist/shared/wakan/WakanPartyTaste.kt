/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_party_era_2000
import com.metrolist.shared.generated.resources.wakan_party_era_2010
import com.metrolist.shared.generated.resources.wakan_party_era_2020
import com.metrolist.shared.generated.resources.wakan_party_era_60
import com.metrolist.shared.generated.resources.wakan_party_era_70
import com.metrolist.shared.generated.resources.wakan_party_era_80
import com.metrolist.shared.generated.resources.wakan_party_era_90
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.settings.Settings
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** The decades the host can keep the party in; several together make a span (the 80s and 90s, 2000 to 2020). */
enum class WakanPartyEra(
    val years: IntRange,
    val label: StringResource,
    /** How YouTube Music is asked for the decade's hits, to find songs of it. */
    val query: String,
) {
    SIXTIES(1960..1969, Res.string.wakan_party_era_60, "tubes années 60"),
    SEVENTIES(1970..1979, Res.string.wakan_party_era_70, "tubes années 70"),
    EIGHTIES(1980..1989, Res.string.wakan_party_era_80, "tubes années 80"),
    NINETIES(1990..1999, Res.string.wakan_party_era_90, "tubes années 90"),
    TWO_THOUSANDS(2000..2009, Res.string.wakan_party_era_2000, "tubes années 2000"),
    TWENTY_TENS(2010..2019, Res.string.wakan_party_era_2010, "tubes années 2010"),
    TWENTY_TWENTIES(2020..2029, Res.string.wakan_party_era_2020, "tubes 2020"),
    ;

    companion object {
        fun of(year: Int) = entries.firstOrNull { year in it.years }
    }
}

/** An evening the host kept, to play again: its songs in the order they played. */
@Serializable
data class WakanSavedEvening(
    val id: String,
    val title: String,
    val savedAt: Long,
    val songs: List<SongItem>,
) {
    companion object {
        const val PREFIX = "wakan-evening:"
    }
}

@Serializable
private data class WakanTaste(
    /** Songs that played on without being pushed aside, newest first. */
    val liked: List<SongItem> = emptyList(),
    /** How many times each song was skipped early, newest first. */
    val skipped: List<SkippedSong> = emptyList(),
)

@Serializable
private data class SkippedSong(
    val id: String,
    val title: String,
    val times: Int,
)

/**
 * What the DJ learns from one party to the next: the songs that played on (liked) and the ones skipped
 * early (pushed aside), kept on the device. Liked songs lead the DJ's picks and come back now and then;
 * a song skipped twice is not picked again.
 */
object WakanPartyMemory {
    private const val LIKED_KEPT = 400
    private const val SKIPPED_KEPT = 800
    private const val EVENINGS_KEPT = 40
    const val SKIPS_TO_DROP = 2

    private val json = Json { ignoreUnknownKeys = true }

    private var taste: WakanTaste =
        runCatching { json.decodeFromString(WakanTaste.serializer(), Settings.shared.wakanPartyTaste) }.getOrDefault(WakanTaste())

    private fun save() {
        Settings.shared.wakanPartyTaste = json.encodeToString(WakanTaste.serializer(), taste)
    }

    val liked: List<SongItem> get() = taste.liked

    fun isLiked(id: String) = taste.liked.any { it.id == id }

    fun skips(song: SongItem): Int {
        val key = WakanParty.titleKey(song)
        return taste.skipped.firstOrNull { it.id == song.id || it.title == key }?.times ?: 0
    }

    fun liked(song: SongItem) {
        if (WakanLocalIds.isLocal(song.id)) return
        val key = WakanParty.titleKey(song)
        taste =
            taste.copy(
                liked = (listOf(song) + taste.liked.filter { it.id != song.id && WakanParty.titleKey(it) != key }).take(LIKED_KEPT),
                // Liked once more: an old skip no longer counts against it.
                skipped = taste.skipped.filterNot { it.id == song.id || it.title == key },
            )
        save()
    }

    fun skipped(song: SongItem) {
        val key = WakanParty.titleKey(song)
        val before = taste.skipped.firstOrNull { it.id == song.id || it.title == key }
        val entry = SkippedSong(song.id, key, (before?.times ?: 0) + 1)
        taste =
            taste.copy(
                liked = taste.liked.filterNot { it.id == song.id || WakanParty.titleKey(it) == key },
                skipped = (listOf(entry) + taste.skipped.filterNot { it === before }).take(SKIPPED_KEPT),
            )
        save()
    }

    private val eveningList = ListSerializer(WakanSavedEvening.serializer())

    fun evenings(): List<WakanSavedEvening> =
        runCatching { json.decodeFromString(eveningList, Settings.shared.wakanPartyEvenings) }.getOrDefault(emptyList())

    fun evening(id: String): WakanSavedEvening? = evenings().firstOrNull { WakanSavedEvening.PREFIX + it.id == id || it.id == id }

    fun saveEvening(
        title: String,
        songs: List<SongItem>,
    ): WakanSavedEvening {
        val now = Clock.System.now().toEpochMilliseconds()
        val evening = WakanSavedEvening(now.toString(36), title, now, songs.distinctBy { it.id })
        Settings.shared.wakanPartyEvenings =
            json.encodeToString(eveningList, (listOf(evening) + evenings().filter { it.title != title }).take(EVENINGS_KEPT))
        return evening
    }

    fun forgetEvening(id: String) {
        Settings.shared.wakanPartyEvenings = json.encodeToString(eveningList, evenings().filterNot { it.id == id })
    }
}

/**
 * The year a song first came out, from MusicBrainz (free, no account): the oldest release of the
 * recordings with its title and artist. Deezer and YouTube give the year of the album a song is on,
 * often a best-of or a remaster decades later.
 */
object WakanTrackYear {
    private const val KEPT = 5000
    private val client by lazy { createHttpClient() }
    private val json = Json { ignoreUnknownKeys = true }

    // MusicBrainz asks for one call a second at most.
    private val SPACING = 1_100.milliseconds
    private val BUSY_PAUSE = 1_500.milliseconds
    private const val ATTEMPTS = 3
    private val pace = Mutex()
    private var lastCall: TimeMark? = null

    private val cache: MutableMap<String, Int> by lazy {
        Settings.shared.wakanPartyYears
            .split(';')
            .mapNotNull { entry ->
                val parts = entry.split('=')
                if (parts.size == 2) parts[1].toIntOrNull()?.let { parts[0] to it } else null
            }.toMap(LinkedHashMap())
    }

    fun cached(song: SongItem): Int? = cache[song.id]?.takeIf { it > 0 }

    /** Whether MusicBrainz was already asked about [song], even when it did not know. */
    fun known(song: SongItem): Boolean = song.id in cache

    /** The first year of [song], null when unknown (also when MusicBrainz could not be asked). */
    suspend fun of(song: SongItem): Int? {
        cache[song.id]?.let { return it.takeIf { year -> year > 0 } }
        val artist = song.artists.firstOrNull()?.name ?: return null
        val title = WakanParty.cleanTitle(song.title, artist)
        val year =
            try {
                withTimeoutOrNull(15_000) { lookup(title, artist) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: return null
        // 0 remembers that MusicBrainz does not know it, so it is not asked again.
        cache[song.id] = year
        while (cache.size > KEPT) cache.remove(cache.keys.first())
        Settings.shared.wakanPartyYears = cache.entries.joinToString(";") { "${it.key}=${it.value}" }
        return year.takeIf { it > 0 }
    }

    private suspend fun lookup(
        title: String,
        artist: String,
    ): Int {
        val query = "recording:\"${title.replace("\"", "")}\" AND artist:\"${artist.replace("\"", "")}\""
        // MusicBrainz often answers that it is busy: asked again a moment later, it answers.
        var recordings: JsonArray? = null
        for (attempt in 0 until ATTEMPTS) {
            if (attempt > 0) delay(BUSY_PAUSE)
            pace.withLock {
                lastCall?.let { delay((SPACING - it.elapsedNow()).coerceAtLeast(Duration.ZERO)) }
                lastCall = TimeSource.Monotonic.markNow()
            }
            val body =
                client
                    .get("https://musicbrainz.org/ws/2/recording") {
                        parameter("query", query)
                        parameter("fmt", "json")
                        parameter("limit", 25)
                        header("User-Agent", "Wakan/14 (music player)")
                    }.bodyAsText()
            recordings = (json.parseToJsonElement(body) as? JsonObject)?.get("recordings") as? JsonArray
            if (recordings != null) break
        }
        if (recordings == null) error("MusicBrainz busy")
        val wanted = fold(title)
        return recordings
            .mapNotNull { it as? JsonObject }
            .filter { ((it["score"] as? JsonPrimitive)?.intOrNull ?: 0) >= 90 }
            .filter { fold((it["title"] as? JsonPrimitive)?.content.orEmpty()) == wanted }
            .mapNotNull { (it["first-release-date"] as? JsonPrimitive)?.content?.take(4)?.toIntOrNull() }
            .filter { it >= 1900 }
            .minOrNull() ?: 0
    }

    private fun fold(text: String) = WakanParty.cleanTitle(text).lowercase().filter(Char::isLetterOrDigit)
}
