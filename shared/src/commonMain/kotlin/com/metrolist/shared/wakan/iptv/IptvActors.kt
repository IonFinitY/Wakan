/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.network.createHttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.abs

/** An actor as Wikidata knows them: a photo and the films and series they played in or directed. */
data class IptvActor(
    val name: String,
    val photo: String?,
    /** Every title of each work, in every language, folded, with its year when known. */
    internal val works: List<Pair<Set<String>, Int?>>,
) {
    val workCount: Int get() = works.size
}

/**
 * Who played in what, from Wikidata (free, open, no key): the provider's lists only name the actors
 * of series, never of films, so the filmography is matched against the user's catalog by title.
 */
object IptvActors {
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy { createHttpClient() }
    // Looked up from screens and coroutines alike.
    private val cache = MutableStateFlow<Map<String, IptvActor?>>(emptyMap())

    /** [language] is the device's, for Wikidata to find the name the way the user writes it. */
    suspend fun find(
        name: String,
        language: String,
    ): IptvActor? {
        val key = IptvNames.fold(name)
        cache.value.let { if (it.containsKey(key)) return it[key] }
        val quoted = name.replace("\\", "").replace("\"", "")
        // The person of that name with the most works, as actor or director (Eastwood directs too).
        val actorRows =
            query(
                """
                SELECT ?actor (COUNT(?work) AS ?n) WHERE {
                  SERVICE wikibase:mwapi {
                    bd:serviceParam wikibase:endpoint "www.wikidata.org"; wikibase:api "EntitySearch";
                      mwapi:search "$quoted"; mwapi:language "$language".
                    ?actor wikibase:apiOutputItem mwapi:item.
                  }
                  ?work wdt:P161|wdt:P57 ?actor.
                } GROUP BY ?actor ORDER BY DESC(?n) LIMIT 1
                """.trimIndent(),
            )
        val actorUri = actorRows.firstOrNull()?.value("actor") ?: return null.also { cache.update { it + (key to null) } }
        val id = actorUri.substringAfterLast('/')
        val workRows =
            query(
                """
                SELECT ?work (GROUP_CONCAT(DISTINCT ?label; separator="|") AS ?labels) (MIN(YEAR(?date)) AS ?year) ?photo WHERE {
                  ?work wdt:P161|wdt:P57 wd:$id; rdfs:label ?label.
                  OPTIONAL { ?work wdt:P577 ?date. }
                  OPTIONAL { wd:$id wdt:P18 ?photo. }
                } GROUP BY ?work ?photo
                """.trimIndent(),
            )
        val works =
            workRows.mapNotNull { row ->
                val labels =
                    row
                        .value("labels")
                        ?.split('|')
                        ?.map { IptvNames.fold(it) }
                        ?.filter { it.isNotEmpty() }
                        ?.toSet()
                if (labels.isNullOrEmpty()) null else labels to row.value("year")?.toIntOrNull()
            }
        val photo = workRows.firstNotNullOfOrNull { it.value("photo") }?.let { it.replace("http://", "https://") + "?width=400" }
        return IptvActor(name, photo, works).also { actor -> cache.update { it + (key to actor) } }
    }

    /** The films and series of [shows] the actor played in, found by title (and year when both have one). */
    fun matches(
        actor: IptvActor,
        shows: List<IptvShow>,
    ): List<IptvShow> {
        val byTitle = HashMap<String, MutableList<Int?>>()
        actor.works.forEach { (labels, year) -> labels.forEach { byTitle.getOrPut(it) { mutableListOf() } += year } }
        val folded = IptvNames.fold(actor.name)

        fun yearsOf(title: String): List<Int?>? {
            val folded = IptvNames.fold(title)
            byTitle[folded]?.let { return it }
            // Providers add words after the title ("Gran Torino VF", "Impitoyable Unforgiven"): a long
            // enough known title at the start counts, the year then deciding between namesakes.
            val prefixed =
                byTitle.entries.filter { (label, _) ->
                    label.length >= 6 && folded.startsWith(label) &&
                        folded.length - label.length <= 14
                }
            return prefixed.flatMap { it.value }.takeIf { prefixed.isNotEmpty() }
        }

        fun gap(show: IptvShow): Int? {
            val years = yearsOf(show.title) ?: return null
            if (show.year == null || years.any { it == null }) return 0
            return years.minOf { abs(it!! - show.year) }.takeIf { it <= 1 }
        }
        val found =
            shows.filter { show -> gap(show) != null || (show.cast != null && IptvNames.fold(show.cast).contains(folded)) }
        // Two films of the same name a year apart: only the one whose year fits best is theirs.
        return found
            .groupBy { IptvNames.fold(it.title) }
            .flatMap { (_, same) ->
                val best = same.mapNotNull { gap(it) }.minOrNull()
                if (best == null) same else same.filter { gap(it) == null || gap(it) == best }
            }.distinctBy { IptvVod.key(it) }
            .sortedByDescending { it.year ?: 0 }
    }

    internal suspend fun query(sparql: String): List<JsonObject> {
        val response =
            client.get("https://query.wikidata.org/sparql?format=json&query=${sparql.encodeURLParameter()}") {
                // Wikidata asks every client to name itself; nothing about the user is sent.
                header("User-Agent", "Wakan/1.0 (IPTV catalog matching)")
                header("Accept", "application/sparql-results+json")
            }
        check(response.status.isSuccess()) { "Wikidata: ${response.status}" }
        val body = response.bodyAsText()
        // Parsed off the main thread: an actor's works come in one big answer.
        return withContext(Dispatchers.Default) {
            val bindings = ((json.parseToJsonElement(body) as? JsonObject)?.get("results") as? JsonObject)?.get("bindings") as? JsonArray
            bindings?.mapNotNull { it as? JsonObject }.orEmpty()
        }
    }

    internal fun JsonObject.value(name: String): String? = ((this[name] as? JsonObject)?.get("value") as? JsonPrimitive)?.contentOrNull
}
