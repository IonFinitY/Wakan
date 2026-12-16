package com.metrolist.shared.api

import com.metrolist.shared.api.YouTubeResponseParser.findFirstObject
import com.metrolist.shared.api.YouTubeResponseParser.parseItem
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.YTItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object YouTubeSearchParser {
    internal fun parseCardShelfItem(cardShelf: JsonObject): YTItem? =
        parseItem(
            buildJsonObject {
                cardShelf["title"]?.jsonObject?.let { put("title", it) }
                val nav =
                    cardShelf["onTap"]?.jsonObject
                        ?: cardShelf["title"]
                            ?.jsonObject
                            ?.get("runs")
                            ?.jsonArray
                            ?.getOrNull(0)
                            ?.jsonObject
                            ?.get("navigationEndpoint")
                            ?.jsonObject
                if (nav != null) put("navigationEndpoint", nav)
                cardShelf["thumbnail"]?.jsonObject?.let { put("thumbnail", it) }
                cardShelf["subtitle"]?.jsonObject?.let {
                    put("subtitle", if (nav?.findFirstObject("watchEndpoint") != null) it.withoutCardTypeLabel() else it)
                }
                cardShelf["badges"]?.let { put("badges", it) }
                cardShelf["subtitleBadges"]?.let { put("subtitleBadges", it) }
            },
        )

    private fun JsonObject.withoutCardTypeLabel(): JsonObject {
        val runs = get("runs")?.jsonArray ?: return this
        val separator =
            runs.indexOfFirst {
                it.jsonObject["text"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.contains('•') == true
            }
        val typeRuns = if (separator < 0) runs else runs.take(separator + 1)
        if (typeRuns.any { it.jsonObject["navigationEndpoint"] != null }) return this
        if (separator < 0) return JsonObject(this + ("runs" to JsonArray(emptyList())))
        // Card subtitles start with a localized row type before the first bullet.
        val boundary = runs[separator].jsonObject
        val remainingText =
            boundary["text"]
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty()
                .substringAfter('•')
                .trimStart()
        val metadataRuns =
            buildList {
                if (remainingText.isNotBlank()) add(JsonObject(boundary + ("text" to JsonPrimitive(remainingText))))
                addAll(runs.drop(separator + 1))
            }
        return JsonObject(this + ("runs" to JsonArray(metadataRuns)))
    }

    /** One "All" search row, its byline without the leading row type, and that type as YouTube wrote it. */
    internal class SearchRow(
        val renderer: JsonObject,
        val typeLabel: String?,
    )

    /**
     * Rows of the "All" search results start their byline with the row type in YouTube's content language
     * ("Song", "Titre", "Titel"…) before the first bullet. Read as metadata, a label other than the English one
     * became the artist or the album, so it is recognized by its place, whatever the language.
     */
    internal fun searchRow(renderer: JsonObject): SearchRow {
        val flexColumns = renderer["flexColumns"] as? JsonArray ?: return SearchRow(renderer, null)
        val column = flexColumns.getOrNull(1) as? JsonObject ?: return SearchRow(renderer, null)
        val columnRenderer = column["musicResponsiveListItemFlexColumnRenderer"] as? JsonObject ?: return SearchRow(renderer, null)
        val text = columnRenderer["text"] as? JsonObject ?: return SearchRow(renderer, null)
        val runs = text["runs"] as? JsonArray ?: return SearchRow(renderer, null)
        val first = runs.getOrNull(0) as? JsonObject ?: return SearchRow(renderer, null)
        val label = (first["text"] as? JsonPrimitive)?.contentOrNull?.trim()
        val separator = ((runs.getOrNull(1) as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull?.trim()
        if (label.isNullOrEmpty() || '•' in label || first["navigationEndpoint"] != null || separator != "•") {
            return SearchRow(renderer, null)
        }
        val newText = JsonObject(text + ("runs" to JsonArray(runs.drop(2))))
        val newColumn = JsonObject(column + ("musicResponsiveListItemFlexColumnRenderer" to JsonObject(columnRenderer + ("text" to newText))))
        val newColumns = JsonArray(flexColumns.toMutableList().also { it[1] = newColumn })
        return SearchRow(JsonObject(renderer + ("flexColumns" to newColumns)), label)
    }

    /** Parses an "All" search row; an album keeps its row type ("Single", "EP"…) as the type it shows. */
    internal fun parseSearchRow(row: SearchRow): YTItem? =
        when (val item = parseItem(row.renderer)) {
            is AlbumItem -> if (item.type == null && row.typeLabel != null) item.copy(type = row.typeLabel) else item
            else -> item
        }

    internal suspend fun parseSearchResponse(
        response: JsonObject,
        completeCardItem: suspend (YTItem) -> YTItem = { it },
    ): List<YTItem> {
        val items = mutableListOf<YTItem>()
        val contents =
            response["contents"]
                ?.jsonObject
                ?.get("tabbedSearchResultsRenderer")
                ?.jsonObject
                ?.get("tabs")
                ?.jsonArray
                ?.getOrNull(0)
                ?.jsonObject
                ?.get("tabRenderer")
                ?.jsonObject
                ?.get("content")
                ?.jsonObject
                ?.get("sectionListRenderer")
                ?.jsonObject
                ?.get("contents")
                ?.jsonArray
                ?: response["contents"]
                    ?.jsonObject
                    ?.get("sectionListRenderer")
                    ?.jsonObject
                    ?.get("contents")
                    ?.jsonArray

        contents?.forEach { section ->
            val sectionObj = section.jsonObject

            val cardShelf = sectionObj["musicCardShelfRenderer"]?.jsonObject
            if (cardShelf != null) {
                val cardItem = parseCardShelfItem(cardShelf)
                if (cardItem != null) items.add(completeCardItem(cardItem))

                cardShelf["contents"]?.jsonArray?.forEach { item ->
                    val ytItem = parseItem(item.jsonObject)
                    if (ytItem != null) items.add(ytItem)
                }
                return@forEach
            }

            val shelf = sectionObj["musicShelfRenderer"]?.jsonObject
            if (shelf != null) {
                shelf["contents"]?.jsonArray?.forEach { item ->
                    val ytItem = parseItem(item.jsonObject)
                    if (ytItem != null) items.add(ytItem)
                }
            } else {
                val itemSection = sectionObj["itemSectionRenderer"]?.jsonObject
                itemSection?.get("contents")?.jsonArray?.forEach { item ->
                    val itemObj = item.jsonObject
                    val responsive = itemObj["musicResponsiveListItemRenderer"]?.jsonObject
                    val ytItem =
                        if (responsive != null) {
                            parseSearchRow(searchRow(responsive))
                        } else {
                            parseItem(
                                itemObj["musicTwoRowItemRenderer"]?.jsonObject
                                    ?: itemObj["musicNavigationButtonRenderer"]?.jsonObject
                                    ?: itemObj,
                            )
                        }
                    if (ytItem != null) items.add(ytItem)
                }
            }
        }
        return items
    }
}
