/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.time.Clock

/** Where the downloaded catalogs are kept between launches; each platform gives its own. */
interface IptvStorage {
    fun read(name: String): String?

    fun write(
        name: String,
        text: String,
    )

    fun clear()
}

/** The provider's three catalogs, as Smarters calls them: live channels, films and series. */
enum class IptvSection(
    internal val categoriesAction: String,
    internal val streamsAction: String,
) {
    LIVE("get_live_categories", "get_live_streams"),
    MOVIES("get_vod_categories", "get_vod_streams"),
    SERIES("get_series_categories", "get_series"),
}

/** What the update is doing now, for the screen to tell. */
enum class IptvUpdateStep { LIVE, MOVIES, SERIES, GUIDE }

/**
 * The catalogs as the provider sent them, kept on the device: the TV tab opens at once, and the
 * provider is asked again only when the user updates or the copy is a day old.
 */
object IptvCatalogs {
    var storage: IptvStorage? = null

    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private val memory = MutableStateFlow<Map<IptvSection, Pair<String, String>>>(emptyMap())

    private fun file(section: IptvSection) = section.name.lowercase()

    /** When [section] was last downloaded, or null when it never was. */
    fun updatedAt(section: IptvSection): Long? = storage?.read(file(section) + ".updated")?.toLongOrNull()

    /** The oldest of the three, which is what "last updated" means to the user. */
    fun updatedAt(): Long? = IptvSection.entries.map { updatedAt(it) ?: return null }.min()

    // Whether each section's file was found: has() is asked on every recomposition while an update runs.
    private val stored = MutableStateFlow<Map<IptvSection, Boolean>>(emptyMap())

    /** Whether [section] is on the device already (else opening it downloads it). */
    fun has(section: IptvSection): Boolean =
        memory.value.containsKey(section) ||
            stored.value[section] ?: (updatedAt(section) != null).also { found -> stored.update { it + (section to found) } }

    fun isStale(): Boolean = updatedAt()?.let { Clock.System.now().toEpochMilliseconds() - it > MAX_AGE_MS } ?: true

    /** Categories and streams of [section]: from the device when it has them, else downloaded. */
    internal suspend fun raw(
        account: IptvAccount,
        section: IptvSection,
    ): Pair<String, String> {
        memory.value[section]?.let { return it }
        val (categories, streams) =
            withContext(Dispatchers.IO) {
                storage?.read(file(section) + ".categories") to storage?.read(file(section) + ".streams")
            }
        if (categories != null && streams != null) return (categories to streams).also { pair -> memory.update { it + (section to pair) } }
        return download(account, section)
    }

    internal suspend fun download(
        account: IptvAccount,
        section: IptvSection,
    ): Pair<String, String> {
        val api = IptvApi(account)
        val categories = api.text(section.categoriesAction)
        val streams = api.text(section.streamsAction)
        withContext(Dispatchers.IO) {
            storage?.let { store ->
                store.write(file(section) + ".categories", categories)
                store.write(file(section) + ".streams", streams)
                store.write(file(section) + ".updated", Clock.System.now().toEpochMilliseconds().toString())
            }
        }
        return (categories to streams).also { pair -> memory.update { it + (section to pair) } }
    }

    fun forget() {
        memory.value = emptyMap()
        stored.value = emptyMap()
        storage?.clear()
        IptvLive.reset()
        IptvVod.reset()
        IptvEpg.clear()
    }
}

/** Downloads the three catalogs and the guide in the background, whatever screen is open. */
object IptvUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _step = MutableStateFlow<IptvUpdateStep?>(null)
    val step: StateFlow<IptvUpdateStep?> = _step.asStateFlow()

    /** Goes up after each successful update: screens reload their lists from it. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    fun start(account: IptvAccount) {
        // Taken here, before the coroutine starts: two quick taps must not run two updates.
        if (!_step.compareAndSet(null, IptvUpdateStep.LIVE)) return
        _failed.value = false
        scope.launch {
            try {
                IptvCatalogs.download(account, IptvSection.LIVE)
                IptvLive.reset()
                _step.value = IptvUpdateStep.MOVIES
                IptvCatalogs.download(account, IptvSection.MOVIES)
                _step.value = IptvUpdateStep.SERIES
                IptvCatalogs.download(account, IptvSection.SERIES)
                IptvVod.reset()
                _step.value = IptvUpdateStep.GUIDE
                refreshGuide(account)
                _version.value++
            } catch (failure: Exception) {
                _failed.value = true
            } finally {
                _step.value = null
            }
        }
    }

    /** The guide is asked per channel: the ones the user looks at first, a few at a time. */
    private suspend fun refreshGuide(account: IptvAccount) {
        IptvEpg.clear()
        val catalog = IptvLive.catalog(account)
        val channels = IptvLive.visible(catalog)
        val byKey = channels.associateBy { it.key }
        val first =
            (IptvLive.favorites().mapNotNull { byKey[it] } + IptvLive.recents().mapNotNull { byKey[it] } + channels.filter { it.number != null })
                .distinctBy { it.key }
        val gate = Semaphore(4)
        coroutineScope {
            first.map { channel -> async { gate.withPermit { IptvEpg.nowAndNext(account, channel) } } }.awaitAll()
        }
    }
}
