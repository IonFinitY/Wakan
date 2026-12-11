/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/** A regular YouTube video or Short, as listed by the www.youtube.com (WEB) client. */
data class WakanVideo(
    val id: String,
    val title: String,
    val thumbnail: String?,
    val channelName: String?,
    val channelId: String?,
    val channelAvatar: String? = null,
    /** Duration as YouTube prints it, e.g. "12:34". Null for live streams and most Shorts. */
    val durationText: String? = null,
    val durationSeconds: Long? = null,
    /** Secondary line as YouTube prints it, e.g. "1,2 M de vues • il y a 3 jours". */
    val metadata: String? = null,
    val isShort: Boolean = false,
    val isLive: Boolean = false,
)

/** One page of a video feed: long-form videos, Shorts, playlists, and the token for the next page. */
data class WakanVideoPage(
    val videos: List<WakanVideo>,
    val shorts: List<WakanVideo>,
    val continuation: String?,
    val playlists: List<WakanPlaylist> = emptyList(),
)

/** A YouTube playlist, as the account's library lists it. */
data class WakanPlaylist(
    val id: String,
    val title: String,
    val thumbnail: String?,
    /** As YouTube prints it, e.g. "12 vidéos". */
    val countText: String?,
    /** The rows under the title, e.g. "Privée • Mise à jour hier". */
    val metadata: String?,
)

enum class WakanLikeStatus { LIKE, DISLIKE, INDIFFERENT }

/** The watch page of one video: what is shown under the player. */
data class WakanVideoDetails(
    val videoId: String,
    val title: String?,
    val viewCountText: String?,
    val dateText: String?,
    val description: String?,
    val channelName: String?,
    val channelId: String?,
    val channelAvatar: String?,
    val subscriberCountText: String?,
    val subscribed: Boolean?,
    val likeStatus: WakanLikeStatus?,
    val likeCountText: String?,
    val related: List<WakanVideo>,
    val relatedContinuation: String?,
)

/** A channel's header and the first page of its videos. */
data class WakanChannelPage(
    val channelId: String,
    val title: String?,
    val avatar: String?,
    val subtitle: String?,
    val subscribed: Boolean?,
    val page: WakanVideoPage,
)
