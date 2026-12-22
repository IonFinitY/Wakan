/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Reads www.youtube.com (WEB client) InnerTube responses.
 *
 * YouTube mixes three item shapes depending on the page: `videoRenderer` (search),
 * `lockupViewModel` (home, subscriptions, channels, related) and `shortsLockupViewModel`
 * (Shorts shelves). The walker collects all of them in page order and ignores menus,
 * ads and headers, so a reshuffled layout still yields the items.
 */
object WakanVideoParser {
    private val skippedKeys =
        setOf(
            "header",
            "topbar",
            "frameworkUpdates",
            "menu",
            "menuButton",
            "menuOnTap",
            "overlay",
            "playerOverlays",
            "endScreen",
            "adSlotRenderer",
            "adSlotAndLayoutRenderer",
            "promotedSparklesWebRenderer",
            "searchPyvRenderer",
            "responseContext",
            "microformat",
            "metadata",
        )

    fun parseFeed(root: JsonObject): WakanVideoPage {
        val videos = LinkedHashMap<String, WakanVideo>()
        val shorts = LinkedHashMap<String, WakanVideo>()
        val playlists = LinkedHashMap<String, WakanPlaylist>()
        var continuation: String? = null
        val sources =
            listOfNotNull(
                root["contents"],
                root["onResponseReceivedActions"],
                root["onResponseReceivedCommands"],
                root["onResponseReceivedEndpoints"],
                root["continuationContents"],
            )
        for (source in sources) {
            walk(source) { key, value ->
                when (key) {
                    "videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "playlistVideoRenderer" -> {
                        parseVideoRenderer(value)?.let { if (it.isShort) shorts.putIfAbsent(it.id, it) else videos.putIfAbsent(it.id, it) }
                        true
                    }

                    "lockupViewModel" -> {
                        parseLockup(value)?.let { if (it.isShort) shorts.putIfAbsent(it.id, it) else videos.putIfAbsent(it.id, it) }
                            ?: parsePlaylistLockup(value)?.let { playlists.putIfAbsent(it.id, it) }
                        true
                    }

                    "shortsLockupViewModel" -> {
                        parseShortsLockup(value)?.let { shorts.putIfAbsent(it.id, it) }
                        true
                    }

                    "reelItemRenderer" -> {
                        parseReelItem(value)?.let { shorts.putIfAbsent(it.id, it) }
                        true
                    }

                    "continuationItemRenderer" -> {
                        continuationToken(value)?.let { continuation = it }
                        true
                    }

                    // A playlist's page: the first one carries the next videos, a later one the page's other parts.
                    "continuationItemViewModel" -> {
                        if (continuation == null) continuationToken(value)?.let { continuation = it }
                        true
                    }

                    else -> {
                        false
                    }
                }
            }
        }
        return WakanVideoPage(videos.values.toList(), shorts.values.toList(), continuation, playlists.values.toList())
    }

    fun parseWatchNext(
        videoId: String,
        root: JsonObject,
    ): WakanVideoDetails {
        val twoColumn = root.obj("contents")?.obj("twoColumnWatchNextResults")
        val primary = findFirst(twoColumn?.obj("results"), "videoPrimaryInfoRenderer")
        val secondary = findFirst(twoColumn?.obj("results"), "videoSecondaryInfoRenderer")
        val owner = secondary?.obj("owner")?.obj("videoOwnerRenderer")
        val relatedRoot = twoColumn?.obj("secondaryResults")
        val related = relatedRoot?.let { parseFeed(JsonObject(mapOf("contents" to it))) }

        val likeButton = findFirst(primary, "likeButtonViewModel")
        val likeCount =
            findFirst(likeButton, "buttonViewModel")
                ?.str("title")
                ?.takeIf { it.isNotBlank() }

        return WakanVideoDetails(
            videoId = videoId,
            title = primary?.text("title"),
            viewCountText =
                primary
                    ?.obj("viewCount")
                    ?.obj("videoViewCountRenderer")
                    ?.let { it.text("shortViewCount") ?: it.text("viewCount") },
            dateText = primary?.text("relativeDateText") ?: primary?.text("dateText"),
            description = secondary?.obj("attributedDescription")?.str("content"),
            // A video made by several channels has no plain title: "A and B" plus a stack of avatars.
            channelName = owner?.text("title") ?: owner?.obj("attributedTitle")?.str("content"),
            channelId = owner?.let { findBrowseId(it.obj("navigationEndpoint")) ?: findBrowseId(it.obj("title")) },
            channelAvatar =
                owner?.obj("thumbnail")?.let(::thumbnailUrl)
                    ?: findFirst(owner?.obj("avatarStack"), "avatarViewModel")?.obj("image")?.let(::largestSource),
            subscriberCountText = owner?.text("subscriberCountText"),
            subscribed = findSubscribed(root),
            likeStatus = findLikeStatus(root),
            likeCountText = likeCount,
            // A video can be listed both as a video and as a Short: listed once, its row keys stay unique.
            related =
                related
                    ?.let { (it.videos + it.shorts).filter { video -> video.id != videoId }.distinctBy { video -> video.id } }
                    .orEmpty(),
            relatedContinuation = related?.continuation,
        )
    }

    fun parseChannel(
        channelId: String,
        root: JsonObject,
    ): WakanChannelPage {
        val pageHeader = findFirst(root.obj("header"), "pageHeaderViewModel")
        val channelMetadata = findFirst(root.obj("metadata"), "channelMetadataRenderer")
        val rows = findFirst(pageHeader, "contentMetadataViewModel")?.arr("metadataRows")
        val subtitle =
            rows
                ?.mapNotNull { row ->
                    row
                        .asObj()
                        ?.arr("metadataParts")
                        ?.mapNotNull { it.asObj()?.obj("text")?.str("content") }
                        ?.joinToString(" • ")
                }?.filter { it.isNotBlank() }
                ?.joinToString(" • ")
        val title =
            findFirst(pageHeader?.obj("title"), "dynamicTextViewModel")?.obj("text")?.str("content")
                ?: channelMetadata?.str("title")
        val feed = parseFeed(root)
        return WakanChannelPage(
            channelId = channelId,
            title = title,
            avatar = findFirst(pageHeader?.obj("image"), "avatarViewModel")?.obj("image")?.let(::largestSource),
            subtitle = subtitle,
            subscribed = findSubscribed(root),
            page =
                feed.copy(
                    videos = feed.videos.map { it.copy(channelName = it.channelName ?: title, channelId = it.channelId ?: channelId) },
                ),
        )
    }

    // ---------------------------------------------------------------------------------------------

    private fun parseVideoRenderer(value: JsonElement): WakanVideo? {
        val o = value.asObj() ?: return null
        val id = o.str("videoId") ?: return null
        val owner = o.obj("ownerText") ?: o.obj("longBylineText") ?: o.obj("shortBylineText")
        val overlays = o.arr("thumbnailOverlays")
        val overlayTime = overlays?.firstNotNullOfOrNull { it.asObj()?.obj("thumbnailOverlayTimeStatusRenderer") }
        val overlayStyle = overlayTime?.str("style")
        val durationText = o.text("lengthText") ?: overlayTime?.text("text")
        val isLive =
            overlayStyle == "LIVE" ||
                o.arr("badges")?.any {
                    it
                        .asObj()
                        ?.obj("metadataBadgeRenderer")
                        ?.str("style")
                        ?.contains("LIVE") == true
                } == true
        val isShort =
            overlayStyle == "SHORTS" ||
                findFirst(o.obj("navigationEndpoint"), "reelWatchEndpoint") != null
        val meta =
            listOfNotNull(
                o.text("shortViewCountText") ?: o.text("viewCountText"),
                o.text("publishedTimeText"),
            ).filter { it.isNotBlank() }.joinToString(" • ")
        return WakanVideo(
            id = id,
            title = o.text("title") ?: o.text("headline") ?: return null,
            thumbnail = o.obj("thumbnail")?.let(::thumbnailUrl),
            channelName = owner?.text(),
            channelId = findBrowseId(owner),
            channelAvatar =
                findFirst(o.obj("channelThumbnailSupportedRenderers"), "thumbnail")
                    ?.let(::thumbnailUrl),
            durationText = durationText.takeUnless { isLive },
            durationSeconds = durationText?.takeUnless { isLive }?.let(::parseDuration),
            metadata = meta.ifBlank { null },
            isShort = isShort,
            isLive = isLive,
        )
    }

    private fun parseLockup(value: JsonElement): WakanVideo? {
        val o = value.asObj() ?: return null
        val type = o.str("contentType")
        val isShort = type == "LOCKUP_CONTENT_TYPE_SHORT"
        if (type != "LOCKUP_CONTENT_TYPE_VIDEO" && !isShort) return null
        val id = o.str("contentId") ?: return null
        val metadata = o.obj("metadata")?.obj("lockupMetadataViewModel")
        val title = metadata?.obj("title")?.str("content") ?: return null
        val contentImage = o.obj("contentImage")
        val badge = findFirst(contentImage, "thumbnailBadgeViewModel")
        val badgeText = badge?.str("text")
        val isLive = badge?.str("badgeStyle")?.contains("LIVE") == true
        val rows =
            findFirst(metadata.obj("metadata"), "contentMetadataViewModel")
                ?.arr("metadataRows")
                ?.map { row ->
                    row
                        .asObj()
                        ?.arr("metadataParts")
                        ?.mapNotNull { it.asObj()?.obj("text")?.str("content") }
                        .orEmpty()
                }.orEmpty()
        val avatar = metadata.obj("image")
        // On a channel's own page the lockup has no channel row, only views and date.
        val hasChannelRow = rows.size >= 2
        val durationText = badgeText?.takeIf { !isLive && it.any(Char::isDigit) && ':' in it }
        return WakanVideo(
            id = id,
            title = title,
            thumbnail = findFirst(contentImage, "thumbnailViewModel")?.obj("image")?.let(::largestSource),
            channelName = rows.firstOrNull()?.firstOrNull()?.takeIf { hasChannelRow },
            channelId = findBrowseId(avatar),
            channelAvatar = findFirst(avatar, "avatarViewModel")?.obj("image")?.let(::largestSource),
            durationText = durationText,
            durationSeconds = durationText?.let(::parseDuration),
            metadata =
                rows
                    .drop(if (hasChannelRow) 1 else 0)
                    .flatten()
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                    .ifBlank { null },
            isShort = isShort,
            isLive = isLive,
        )
    }

    private fun parsePlaylistLockup(value: JsonElement): WakanPlaylist? {
        val o = value.asObj() ?: return null
        if (o.str("contentType") != "LOCKUP_CONTENT_TYPE_PLAYLIST") return null
        val id = o.str("contentId") ?: return null
        val metadata = o.obj("metadata")?.obj("lockupMetadataViewModel")
        val title = metadata?.obj("title")?.str("content") ?: return null
        val contentImage = o.obj("contentImage")
        // Plain text only ("Private", "Updated yesterday"): the links are the "Playlist" label, "View
        // full playlist" and, after the spacer row, a preview of its first videos.
        val rows =
            findFirst(metadata.obj("metadata"), "contentMetadataViewModel")
                ?.arr("metadataRows")
                ?.mapNotNull { it.asObj() }
                ?.takeWhile { it["isSpacerRow"]?.asPrimitive()?.booleanOrNull != true }
                ?.mapNotNull { row ->
                    row
                        .arr("metadataParts")
                        ?.mapNotNull { part ->
                            part
                                .asObj()
                                ?.obj("text")
                                ?.takeIf { "commandRuns" !in it }
                                ?.str("content")
                        }?.filter { it.isNotBlank() }
                        ?.joinToString(" • ")
                        ?.takeIf { it.isNotBlank() }
                }.orEmpty()
        return WakanPlaylist(
            id = id,
            title = title,
            thumbnail = findFirst(contentImage, "thumbnailViewModel")?.obj("image")?.let(::largestSource),
            countText = findFirst(contentImage, "thumbnailBadgeViewModel")?.str("text"),
            metadata = rows.joinToString(" • ").ifBlank { null },
        )
    }

    /** A page of the Shorts player's feed: the IDs and pictures only, the watch page says the rest. */
    fun parseShortsSequence(root: JsonObject): WakanVideoPage {
        val shorts = LinkedHashMap<String, WakanVideo>()
        for (entry in (root["entries"] as? JsonArray).orEmpty()) {
            val reel = entry.asObj()?.obj("command")?.obj("reelWatchEndpoint") ?: continue
            // An advertisement takes a place in the feed too.
            if (reel.containsKey("adClientParams")) continue
            val id = reel.str("videoId") ?: continue
            val about = findFirst(reel, "videoDetails")
            shorts.getOrPut(id) {
                WakanVideo(
                    id = id,
                    title = about?.str("title").orEmpty(),
                    thumbnail = "https://i.ytimg.com/vi/$id/oar2.jpg",
                    channelName = about?.str("author"),
                    channelId = about?.str("channelId"),
                    isShort = true,
                )
            }
        }
        val next = root.obj("continuationEndpoint")?.obj("continuationCommand")?.str("token")
        return WakanVideoPage(emptyList(), shorts.values.toList(), next)
    }

    private fun parseShortsLockup(value: JsonElement): WakanVideo? {
        val o = value.asObj() ?: return null
        val id =
            findFirst(o.obj("onTap"), "reelWatchEndpoint")?.str("videoId")
                ?: o.str("entityId")?.removePrefix("shorts-shelf-item-")?.takeIf { it.length == 11 }
                ?: return null
        val overlay = o.obj("overlayMetadata")
        return WakanVideo(
            id = id,
            title = overlay?.obj("primaryText")?.str("content") ?: o.str("accessibilityText") ?: return null,
            thumbnail =
                (o.obj("thumbnailViewModel")?.let { findFirst(it, "image") } ?: o.obj("thumbnail"))
                    ?.let(::largestSource)
                    ?: "https://i.ytimg.com/vi/$id/oar2.jpg",
            channelName = null,
            channelId = null,
            metadata = overlay?.obj("secondaryText")?.str("content"),
            isShort = true,
        )
    }

    private fun parseReelItem(value: JsonElement): WakanVideo? {
        val o = value.asObj() ?: return null
        val id = o.str("videoId") ?: return null
        return WakanVideo(
            id = id,
            title = o.text("headline") ?: return null,
            thumbnail = o.obj("thumbnail")?.let(::thumbnailUrl),
            channelName = null,
            channelId = null,
            metadata = o.text("viewCountText"),
            isShort = true,
        )
    }

    private fun continuationToken(value: JsonElement): String? {
        val o = value.asObj() ?: return null
        return findFirst(o.obj("continuationEndpoint"), "continuationCommand")?.str("token")
            ?: findFirst(o, "continuationCommand")?.let { it.str("token") ?: findFirst(it, "continuationCommand")?.str("token") }
    }

    private fun findSubscribed(root: JsonObject): Boolean? {
        findFirst(root["frameworkUpdates"], "subscriptionStateEntity")?.let { entity ->
            entity["subscribed"]?.asPrimitive()?.booleanOrNull?.let { return it }
        }
        findFirst(root["contents"], "subscribeButtonRenderer")?.let { renderer ->
            renderer["subscribed"]?.asPrimitive()?.booleanOrNull?.let { return it }
        }
        findFirst(root["header"], "subscribeButtonRenderer")?.let { renderer ->
            renderer["subscribed"]?.asPrimitive()?.booleanOrNull?.let { return it }
        }
        return null
    }

    private fun findLikeStatus(root: JsonObject): WakanLikeStatus? {
        val raw =
            findFirst(root["frameworkUpdates"], "likeStatusEntity")?.str("likeStatus")
                ?: findFirst(root["contents"], "likeStatusEntity")?.str("likeStatus")
                ?: return null
        return when (raw) {
            "LIKE" -> WakanLikeStatus.LIKE
            "DISLIKE" -> WakanLikeStatus.DISLIKE
            else -> WakanLikeStatus.INDIFFERENT
        }
    }

    private fun findBrowseId(element: JsonElement?): String? =
        findFirst(element, "browseEndpoint")?.str("browseId")?.takeIf { it.startsWith("UC") }

    /** "1:02:03" -> 3723 seconds. */
    fun parseDuration(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.size !in 2..3) return null
        var total = 0L
        for (part in parts) {
            val value = part.trim().toLongOrNull() ?: return null
            total = total * 60 + value
        }
        return total
    }

    // ---------------------------------------------------------------------------------------------
    // JSON helpers

    /** Depth-first walk in document order. [visit] returns true when it consumed the subtree. */
    private fun walk(
        element: JsonElement,
        visit: (key: String, value: JsonElement) -> Boolean,
    ) {
        when (element) {
            is JsonObject -> {
                for ((key, value) in element) {
                    if (key in skippedKeys) continue
                    if (!visit(key, value)) walk(value, visit)
                }
            }

            is JsonArray -> {
                element.forEach { walk(it, visit) }
            }

            else -> {
                Unit
            }
        }
    }

    private fun findFirst(
        element: JsonElement?,
        key: String,
    ): JsonObject? {
        when (element) {
            is JsonObject -> {
                element[key]?.asObj()?.let { return it }
                for (value in element.values) findFirst(value, key)?.let { return it }
            }

            is JsonArray -> {
                for (value in element) findFirst(value, key)?.let { return it }
            }

            else -> {
                Unit
            }
        }
        return null
    }

    private fun thumbnailUrl(o: JsonObject): String? =
        o
            .arr("thumbnails")
            ?.lastOrNull()
            ?.asObj()
            ?.str("url")
            ?.normalizeUrl()

    private fun largestSource(o: JsonObject): String? =
        o
            .arr("sources")
            ?.mapNotNull { it.asObj() }
            ?.maxByOrNull { (it.str("width")?.toIntOrNull() ?: 0) * (it.str("height")?.toIntOrNull() ?: 0) }
            ?.str("url")
            ?.normalizeUrl()

    private fun String.normalizeUrl(): String = if (startsWith("//")) "https:$this" else this

    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject

    private fun JsonElement.asPrimitive(): JsonPrimitive? = this as? JsonPrimitive

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    /** Reads `{simpleText}` or `{runs:[{text}]}` (or `{content}`) under [key]; without a key, reads this object. */
    private fun JsonObject.text(key: String? = null): String? {
        val o = if (key == null) this else obj(key) ?: return null
        o.str("simpleText")?.let { return it }
        o.str("content")?.let { return it }
        return o
            .arr("runs")
            ?.mapNotNull { it.asObj()?.str("text") }
            ?.joinToString("")
            ?.takeIf { it.isNotBlank() }
    }
}
