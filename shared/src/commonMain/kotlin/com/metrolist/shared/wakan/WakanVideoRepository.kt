/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.utils.sha1
import com.metrolist.shared.state.GlobalInnerTube
import com.metrolist.shared.state.GlobalYouTubeRepository
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Clock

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
    private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
    private const val SHORTS_TIMEOUT_MS = 15_000L
    private const val CHANNEL_VIDEOS_PARAMS = "EgZ2aWRlb3PyBgQKAjoA"

    private val client = YouTubeClient.WEB
    private val innerTube get() = GlobalInnerTube.instance

    val isSignedIn: Boolean get() = innerTube.hasSapCookieAuth()

    /** Debug builds install this to keep the last raw response of each request kind for diagnosis. */
    var debugResponseSink: ((kind: String, body: String) -> Unit)? = null

    suspend fun home(continuation: String? = null): WakanVideoPage = browseFeed(HOME_BROWSE_ID, continuation = continuation)

    /**
     * YouTube's own endless Shorts feed, the one its Shorts player scrolls through; the shelf of the home page
     * is only a small sample of it and keeps offering the same ones. Starts from [startVideoId] when given.
     * Signed in, it is the account's; if YouTube refuses the session, the feed for everyone follows.
     */
    suspend fun shorts(
        startVideoId: String? = null,
        continuation: String? = null,
    ): WakanVideoPage {
        val sequence = continuation ?: startVideoId?.let(::shortsSequenceFrom).orEmpty()
        if (isSignedIn) {
            val response = reelSequence(sequence, signedIn = true)
            if (response.status.isSuccess()) {
                val page = WakanVideoParser.parseShortsSequence(response.json("shorts"))
                if (page.shorts.isNotEmpty()) return page
            }
        }
        return WakanVideoParser.parseShortsSequence(reelSequence(sequence, signedIn = false).json("shorts-anonymous"))
    }

    /** What YouTube's player sends to start from a Short: a message whose first field is the video's ID. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun shortsSequenceFrom(videoId: String): String {
        val id = videoId.encodeToByteArray()
        return Base64.encode(byteArrayOf(0x0A, id.size.toByte()) + id)
    }

    private suspend fun reelSequence(
        sequence: String,
        signedIn: Boolean,
    ): HttpResponse {
        val session = innerTube.sessionSnapshot()
        val sapisid = session.sapisid
        val context = client.toContext(session.locale, session.visitorData, session.dataSyncId.takeIf { signedIn })
        return innerTube.httpClient.post("$YOUTUBE_ORIGIN/youtubei/v1/reel/reel_watch_sequence") {
            parameter("prettyPrint", false)
            timeout { requestTimeoutMillis = SHORTS_TIMEOUT_MS }
            contentType(ContentType.Application.Json)
            header("X-YouTube-Client-Name", client.clientId)
            header("X-YouTube-Client-Version", client.clientVersion)
            header(HttpHeaders.UserAgent, client.userAgent)
            header(HttpHeaders.Origin, YOUTUBE_ORIGIN)
            header("X-Origin", YOUTUBE_ORIGIN)
            session.visitorData?.let { header("X-Goog-Visitor-Id", it) }
            if (signedIn && sapisid != null) {
                val seconds = Clock.System.now().epochSeconds
                header(HttpHeaders.Cookie, session.cookie)
                header(HttpHeaders.Authorization, "SAPISIDHASH ${seconds}_${sha1("$seconds $sapisid $YOUTUBE_ORIGIN")}")
                header("X-Goog-AuthUser", session.authUser)
            }
            setBody(
                buildJsonObject {
                    put("context", json.encodeToJsonElement(context))
                    put("sequenceParams", sequence)
                },
            )
        }
    }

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

    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private suspend fun HttpResponse.json(kind: String): JsonObject {
        val body = bodyAsText()
        debugResponseSink?.let { sink -> withContext(Dispatchers.IO) { sink(kind, "HTTP ${status.value}\n$body") } }
        check(status.isSuccess()) { "YouTube request failed with HTTP ${status.value}" }
        return withContext(Dispatchers.Default) { json.parseToJsonElement(body).jsonObject }
    }
}
