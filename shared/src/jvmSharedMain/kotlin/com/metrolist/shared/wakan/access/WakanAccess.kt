/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.access

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Wakan is for the family: a device opens only once the administrator has authorized it from their phone.
 * [open] is what the rest of the app asks.
 */
object WakanAccess {
    private lateinit var client: WakanAccessClient
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val mutableStatus = MutableStateFlow(WakanAccessStatus.NEW)
    val status: StateFlow<WakanAccessStatus> = mutableStatus.asStateFlow()

    /** The last exchange failed: most often, no Internet. */
    private val mutableOffline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = mutableOffline.asStateFlow()

    /** Set on the administrator's phone only. */
    var admin: WakanAccessAdmin? = null
        private set

    val open: Boolean get() = status.value == WakanAccessStatus.OPEN
    val name: String get() = client.name

    /**
     * Called once, before anything opens. [onChange] runs before the screens learn the change.
     */
    fun start(
        dir: File,
        inbox: File?,
        device: String,
        kind: String,
        version: String,
        scope: CoroutineScope,
        onChange: (open: Boolean) -> Unit = {},
    ) {
        admin = WakanAccessAdmin.load(dir, inbox)
        client = WakanAccessClient(File(dir, "wakan-access.json"), WakanAccessRequest("", "", device, kind, version))
        mutableStatus.value = current()
        if (admin != null) return
        scope.launch {
            var tries = 0
            while (true) {
                if (status.value != WakanAccessStatus.NEW) {
                    mutableOffline.value = attempt { withContext(Dispatchers.IO) { client.check() } }.isFailure
                }
                publish(onChange)
                val pause =
                    when (status.value) {
                        WakanAccessStatus.NEW -> Long.MAX_VALUE
                        WakanAccessStatus.WAITING -> if (tries++ < QUICK_TRIES) 10_000L else 30_000L
                        // Quick at first here too: a refusal by mistake is put right while the person waits.
                        WakanAccessStatus.REFUSED -> if (tries++ < QUICK_TRIES) 10_000L else 5 * 60_000L
                        WakanAccessStatus.OPEN -> 30 * 60_000L
                    }
                if (withTimeoutOrNull(pause) { wake.receive() } != null) tries = 0
            }
        }
    }

    private fun current() = if (admin != null) WakanAccessStatus.OPEN else client.status()

    private fun publish(onChange: (Boolean) -> Unit) {
        val next = current()
        if (next == status.value) return
        val opens = next == WakanAccessStatus.OPEN
        if (opens != open) onChange(opens)
        mutableStatus.value = next
    }

    /** Sends the request, for the first time or again. */
    suspend fun ask(name: String) {
        mutableOffline.value = attempt { withContext(Dispatchers.IO) { client.ask(name) } }.isFailure
        if (status.value == WakanAccessStatus.NEW) mutableStatus.value = current()
        wake.trySend(Unit)
    }

    private const val QUICK_TRIES = 60
}
