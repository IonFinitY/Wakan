/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.shared.state.GlobalInnerTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Regular YouTube (www.youtube.com) requests for Wakan's video tab.
 *
 * Uses the same InnerTube session as Metrolist, so the Google account cookies signed in for
 * YouTube Music also authenticate these requests: the home feed is the account's recommendations,
 * likes and subscriptions land on the real account.
 */
object WakanVideoRepository {
    private const val HOME_BROWSE_ID = "FEwhat_to_watch"
    private const val SUBSCRIPTIONS_BROWSE_ID = "FEsubscriptions"
    private const val PLAYLISTS_BROWSE_ID = "FEplaylist_aggregation"

    /** The account's own lists, which every YouTube account has. */
    const val WATCH_LATER_ID = "WL"
    const val LIKED_VIDEOS_ID = "LL"
    private const val CHANNEL_VIDEOS_PARAMS = "EgZ2aWRlb3PyBgQKAjoA"

    private val client = YouTubeClient.WEB
    private val innerTube get() = GlobalInnerTube.instance

    val isSignedIn: Boolean get() = innerTube.hasSapCookieAuth()

    /** Debug builds install this to keep the last raw response of each request kind for diagnosis. */
    var debugResponseSink: ((kind: String, body: String) -> Unit)? = null

    suspend fun home(continuation: String? = null): WakanVideoPage = browseFeed(HOME_BROWSE_ID, continuation = continuation)

    suspend fun subscriptions(continuation: String? = null): WakanVideoPage =
        browseFeed(SUBSCRIPTIONS_BROWSE_ID, continuation = continuation)

    /** The account's playlists, saved ones included. */
    suspend fun playlists(continuation: String? = null): WakanVideoPage = browseFeed(PLAYLISTS_BROWSE_ID, continuation = continuation)

    /** The videos of playlist [playlistId], in its order. */
    suspend fun playlist(
        playlistId: String,
        continuation: String? = null,
    ): WakanVideoPage = browseFeed("VL$playlistId", continuation = continuation)

    /**
     * As Metrolist's music search: signed in (so the account's YouTube history keeps the words) only when
     * [recordSearchHistory], that is when the user has not paused the search history.
     */
    suspend fun search(
        query: String,
        continuation: String? = null,
        recordSearchHistory: Boolean,
    ): WakanVideoPage {
        val response =
            if (continuation != null) {
                innerTube.search(client, continuation = continuation, setLogin = recordSearchHistory)
            } else {
                innerTube.search(client, query = query, setLogin = recordSearchHistory)
            }
        return WakanVideoParser.parseFeed(response.json("search"))
    }

    suspend fun channel(channelId: String): WakanChannelPage {
        val response = innerTube.browse(client, browseId = channelId, params = CHANNEL_VIDEOS_PARAMS, setLogin = true)
        return WakanVideoParser.parseChannel(channelId, response.json("channel"))
    }

    suspend fun channelContinuation(continuation: String): WakanVideoPage = browseFeed(null, continuation = continuation)

    suspend fun details(videoId: String): WakanVideoDetails {
        val response = innerTube.next(client, videoId = videoId)
        return WakanVideoParser.parseWatchNext(videoId, response.json("next"))
    }

    // Votes and subscriptions go through Metrolist's existing account calls: a like on
    // music.youtube.com and on www.youtube.com is the same like on the same account.
    suspend fun setLikeStatus(
        videoId: String,
        status: WakanLikeStatus,
    ): Boolean {
        val repository = GlobalYouTubeRepository.instance
        return when (status) {
            WakanLikeStatus.LIKE -> repository.likeVideo(videoId)
            WakanLikeStatus.DISLIKE -> repository.dislikeVideo(videoId)
            WakanLikeStatus.INDIFFERENT -> repository.unlikeVideo(videoId)
        }
    }

    suspend fun setSubscribed(
        channelId: String,
        subscribed: Boolean,
    ): Boolean = GlobalYouTubeRepository.instance.subscribeChannel(channelId, subscribed)

    private suspend fun browseFeed(
        browseId: String?,
        continuation: String?,
    ): WakanVideoPage {
        val response =
            if (continuation != null) {
                innerTube.browse(client, continuation = continuation, setLogin = true)
            } else {
                innerTube.browse(client, browseId = browseId, setLogin = true)
            }
        return WakanVideoParser.parseFeed(response.json("browse-" + (browseId ?: "continuation")))
    }

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun HttpResponse.json(kind: String): JsonObject {
        val body = bodyAsText()
        debugResponseSink?.let { sink -> withContext(Dispatchers.IO) { sink(kind, "HTTP ${status.value}\n$body") } }
        check(status.isSuccess()) { "YouTube request failed with HTTP ${status.value}" }
        return withContext(Dispatchers.Default) { json.parseToJsonElement(body).jsonObject }
    }
}
