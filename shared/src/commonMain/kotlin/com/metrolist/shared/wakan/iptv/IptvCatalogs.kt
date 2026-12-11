/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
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

    private fun file(section: IptvSection) = section.name.lowercase()

    /** When [section] was last downloaded, or null when it never was. */
    fun updatedAt(section: IptvSection): Long? = storage?.read(file(section) + ".updated")?.toLongOrNull()

    /** The oldest of the three, which is what "last updated" means to the user. */
    fun updatedAt(): Long? = IptvSection.entries.map { updatedAt(it) ?: return null }.min()

    // Whether each section's file was found: has() is asked on every recomposition while an update runs.
    private val stored = MutableStateFlow<Map<IptvSection, Boolean>>(emptyMap())

    /** Whether [section] is on the device already (else opening it downloads it). */
    fun has(section: IptvSection): Boolean =
        stored.value[section] ?: (updatedAt(section) != null).also { found -> stored.update { it + (section to found) } }

    fun isStale(): Boolean = updatedAt()?.let { Clock.System.now().toEpochMilliseconds() - it > MAX_AGE_MS } ?: true

    /**
     * Categories and streams of [section]: from the device when it has them, else downloaded. Never kept
     * in memory: the parsed lists are (IptvLive, IptvVod), and the raw text of a big subscription runs to
     * tens of megabytes, too much for a TV box.
     */
    internal suspend fun raw(
        account: IptvAccount,
        section: IptvSection,
    ): Pair<String, String> {
        val (categories, streams) =
            withContext(Dispatchers.IO) {
                storage?.read(file(section) + ".categories") to storage?.read(file(section) + ".streams")
            }
        if (categories != null && streams != null) return categories to streams
        return download(account, section)
    }

    internal suspend fun download(
        account: IptvAccount,
        section: IptvSection,
    ): Pair<String, String> {
        val api = IptvApi(account)
        val categories = api.text(section.categoriesAction)
        val streams = api.text(section.streamsAction)
        // Forgotten or replaced while downloading: the other account's lists must not land on the device.
        // Under the lock of forget(), which runs after the account changed: a write either ends before the
        // device is cleared or sees the new account.
        val kept =
            withContext(Dispatchers.IO) {
                synchronized(writeLock) {
                    val store = storage?.takeIf { IptvAccounts.current() == account }
                    if (store == null) {
                        false
                    } else {
                        store.write(file(section) + ".categories", categories)
                        store.write(file(section) + ".streams", streams)
                        store.write(
                            file(section) + ".updated",
                            Clock.System
                                .now()
                                .toEpochMilliseconds()
                                .toString(),
                        )
                        true
                    }
                }
            }
        if (kept) stored.update { it + (section to true) }
        return categories to streams
    }

    private val writeLock = SynchronizedObject()

    /** Clears the device's lists: call it once the account was changed or removed in the settings. */
    fun forget() {
        synchronized(writeLock) {
            stored.value = emptyMap()
            storage?.clear()
        }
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

    // The update running now, and for which account: another account's update is dropped, not awaited.
    // Written from the main thread and from the update's own end: always under [stateLock].
    private var job: Job? = null
    private var updating: IptvAccount? = null
    private val stateLock = SynchronizedObject()

    // Bumped by each start or cancel: an update dropped meanwhile no longer reports its step or failure.
    @Volatile private var run = 0

    /** Called from the main thread, like [cancel]. */
    fun start(account: IptvAccount) {
        synchronized(stateLock) {
            // Two quick taps must not run two updates.
            if (updating == account && job?.isActive == true) return
            val previous = job
            previous?.cancel()
            val token = ++run
            updating = account
            _failed.value = false
            _step.value = IptvUpdateStep.LIVE
            job =
                scope.launch {
                    // The dropped update finishes its last write (refused for its account) before this one starts.
                    previous?.join()
                    if (token != run) return@launch
                    _step.value = IptvUpdateStep.LIVE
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
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        if (token == run) _failed.value = true
                    } finally {
                        synchronized(stateLock) {
                            if (token == run) {
                                _step.value = null
                                updating = null
                            }
                        }
                    }
                }
        }
    }

    /** The account was forgotten or replaced: its update stops, and writes nothing more. */
    fun cancel() {
        synchronized(stateLock) {
            // Kept, cancelled: the next start waits for it to end.
            job?.cancel()
            run++
            updating = null
            _step.value = null
        }
    }

    /** The guide is asked per channel: the ones the user looks at first, a few at a time. */
    private suspend fun refreshGuide(account: IptvAccount) {
        IptvEpg.clear()
        val catalog = IptvLive.catalog(account)
        val channels = IptvLive.visible(catalog)
        val byKey = channels.associateBy { it.key }
        val first =
            (
                IptvLive.favorites().mapNotNull { byKey[it] } + IptvLive.recents().mapNotNull { byKey[it] } +
                    channels.filter { it.number != null }
            ).distinctBy { it.key }
        val gate = Semaphore(4)
        coroutineScope {
            first.map { channel -> async { gate.withPermit { IptvEpg.nowAndNext(account, channel) } } }.awaitAll()
        }
    }
}
