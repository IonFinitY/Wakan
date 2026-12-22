/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.wakan.WakanVideo
import com.metrolist.shared.wakan.link.WakanTvLink
import com.metrolist.shared.wakan.link.WakanTvLinkCodec
import com.metrolist.shared.wakan.link.WakanTvLinkEndpoint
import com.metrolist.shared.wakan.link.WakanTvLinkPeer
import com.metrolist.shared.wakan.link.WakanTvLinkTrustStore
import com.metrolist.shared.wakan.link.WakanTvSync
import com.metrolist.shared.wakan.link.WakanTvSyncState
import com.metrolist.shared.wakan.sync.WakanSyncItem
import com.metrolist.shared.wakan.sync.WakanSyncOrder
import com.metrolist.shared.wakan.sync.WakanSyncSection
import com.metrolist.shared.wakan.sync.WakanTvMerge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap

/**
 * On a TV, looks for the other TVs of the house for as long as Wakan runs and shares with them: as soon as one is
 * found, shortly after something changed here, and now and then for what a TV missed.
 */
object WakanTvSyncHost {
    private const val LOOK_EVERY_MS = 20_000L
    private const val AGAIN_AFTER_MS = 5 * 60_000L

    /** Addresses to share with that the network does not announce ("192.168.1.20:47633", one a line), put there over USB. */
    private const val PEERS_FILE = "wakan-tv-sync-peers.txt"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val found = ConcurrentHashMap<String, WakanTvLinkEndpoint>()

    /** Called once, on a TV. */
    fun start(context: Context) {
        val app = context.applicationContext
        WakanTvSync.settingsContext = Dispatchers.Main
        WakanTvSync.videos = WakanTvSyncVideos
        val arrivals = Channel<Unit>(Channel.CONFLATED)
        scope.launch { discover(app, arrivals) }
        scope.launch { follow(app, arrivals) }
    }

    private suspend fun follow(
        app: Context,
        arrivals: Channel<Unit>,
    ) {
        val client = createHttpClient()
        val me = WakanTvLinkPeer(WakanTvLinkTrustStore.myId(), deviceName(app))
        // What each TV was last given, and when.
        val given = mutableMapOf<WakanTvLinkEndpoint, Pair<WakanTvSyncState, Long>>()
        while (true) {
            // The TV may have started before its network: it listens from the first moment it can.
            runCatching { WakanTvLinkHost.start(app) }
            runCatching {
                val state = WakanTvSync.state()
                val now = System.currentTimeMillis()
                if (state != null) {
                    (found.values + written(app)).distinct().forEach { tv ->
                        val last = given[tv]
                        if (last != null && last.first == state && now - last.second < AGAIN_AFTER_MS) return@forEach
                        val before = WakanTvSync.changes.value
                        val shared = WakanTvSync.share(client, tv, me)
                        if (shared) WakanTvSync.state()?.let { given[tv] = it to now }
                        if (shared != (last != null) || WakanTvSync.changes.value != before) {
                            wakanIptvLog(app, "tv sync ${tv.address}: ${if (shared) "shared" else "no answer"}, changes ${WakanTvSync.changes.value}")
                        }
                        if (!shared) given.remove(tv)
                    }
                }
            }
            withTimeoutOrNull(LOOK_EVERY_MS) { arrivals.receive() }
        }
    }

    private fun written(app: Context): List<WakanTvLinkEndpoint> =
        runCatching { File(app.getExternalFilesDir(null), PEERS_FILE).takeIf { it.exists() }?.readLines() }
            .getOrNull()
            .orEmpty()
            .mapNotNull(WakanTvLink::parseEndpoint)

    private suspend fun discover(
        app: Context,
        arrivals: Channel<Unit>,
    ) {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return
        val queue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val failed = Channel<Unit>(Channel.CONFLATED)
        scope.launch {
            for (info in queue) {
                val resolved = resolveService(nsd, info) ?: continue
                @Suppress("DEPRECATION")
                val address = (resolved.host as? Inet4Address)?.hostAddress?.takeIf(WakanTvLink::isHomeNetworkAddress) ?: continue
                found[resolved.serviceName] = WakanTvLinkEndpoint(address, resolved.port)
                arrivals.trySend(Unit)
            }
        }
        while (true) {
            val listener =
                object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) = Unit

                    override fun onDiscoveryStopped(serviceType: String) = Unit

                    override fun onStartDiscoveryFailed(
                        serviceType: String,
                        errorCode: Int,
                    ) {
                        failed.trySend(Unit)
                    }

                    override fun onStopDiscoveryFailed(
                        serviceType: String,
                        errorCode: Int,
                    ) = Unit

                    override fun onServiceFound(info: NsdServiceInfo) {
                        queue.trySend(info)
                    }

                    override fun onServiceLost(info: NsdServiceInfo) {
                        found.remove(info.serviceName)
                    }
                }
            if (runCatching { nsd.discoverServices(WakanTvLinkCodec.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess) failed.receive()
            delay(60_000)
        }
    }
}

/** The videos left part way and the channels hidden, as the TVs share them. */
internal object WakanTvSyncVideos : WakanTvSync.Videos {
    private const val STARTED = "video.started"
    private const val HIDDEN = "video.hidden"

    /** Older ones are left out on both sides, and dropping them is no removal. */
    private const val STARTED_KEPT_MS = 90L * 86_400_000L

    @Serializable
    private data class Started(
        val position: Long,
        val duration: Long,
        val at: Long,
        val title: String,
        val thumbnail: String? = null,
        val channelName: String? = null,
        val channelId: String? = null,
        val channelAvatar: String? = null,
        val seconds: Long? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun track(
        known: Map<String, WakanSyncSection>?,
        now: Long,
    ): Map<String, WakanSyncSection> =
        withContext(Dispatchers.IO) {
            val since = now - STARTED_KEPT_MS
            val started =
                WakanVideoHistory.startedSince(since).mapNotNull { item ->
                    val video = item.video ?: return@mapNotNull null
                    val value =
                        Started(
                            item.positionMs, item.durationMs, item.updatedAt, video.title, video.thumbnail,
                            video.channelName, video.channelId, video.channelAvatar, video.durationSeconds,
                        )
                    item.id to json.encodeToString(Started.serializer(), value)
                }
            val hidden = WakanVideoHistory.hiddenChannelList().map { it.id to it.name.orEmpty() }
            mapOf(
                STARTED to
                    WakanTvMerge.track(
                        known?.get(STARTED).orEmpty().filterValues { it.value == null || it.at >= since }.takeIf { known != null },
                        started,
                        WakanSyncOrder.NONE,
                        now,
                        dated = { read(it)?.at },
                    ),
                HIDDEN to WakanTvMerge.track(known?.let { it[HIDDEN].orEmpty() }, hidden, WakanSyncOrder.NONE, now),
            )
        }

    override suspend fun apply(
        tracked: Map<String, WakanSyncSection>,
        merged: Map<String, WakanSyncSection>,
    ): Boolean =
        withContext(Dispatchers.IO) {
            var changed = false

            fun differing(
                section: String,
                act: (String, WakanSyncItem) -> Unit,
            ) = merged[section].orEmpty().forEach { (key, item) ->
                val before = tracked[section]?.get(key)?.value
                if (before == item.value) return@forEach
                act(key, item)
                changed = true
            }
            differing(STARTED) { id, item ->
                val started = item.value?.let(::read)
                if (started == null) {
                    WakanVideoHistory.syncProgress(id, null, 0, 0, 0)
                } else {
                    val video =
                        WakanVideo(
                            id = id, title = started.title, thumbnail = started.thumbnail, channelName = started.channelName,
                            channelId = started.channelId, channelAvatar = started.channelAvatar, durationSeconds = started.seconds,
                        )
                    WakanVideoHistory.syncProgress(id, video, started.position, started.duration, started.at)
                }
            }
            differing(HIDDEN) { id, item ->
                val name = item.value
                if (name == null) WakanVideoHistory.unhideChannel(id) else WakanVideoHistory.hideChannel(id, name.ifEmpty { null })
            }
            changed
        }

    private fun read(value: String): Started? = runCatching { json.decodeFromString(Started.serializer(), value) }.getOrNull()
}
