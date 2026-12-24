/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.access

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File

/** The administrator's private keys, as in the file kept apart from the code. */
@Serializable
internal class WakanAdminKey(
    val sign: String,
    val box: String,
) {
    /** Whether these are the keys the app was built with; any other could authorize nobody. */
    fun matches(authority: WakanAccessAuthority): Boolean =
        runCatching {
            val probe = WakanAccessCodec.sign(sign, WakanAccessAnswer("probe", allowed = false, issued = 0, until = 0))
            val sealed = WakanAccessCodec.seal(authority.boxKey, "probe")
            WakanAccessCodec.verify(authority.signKey, probe) != null &&
                WakanAccessCodec.open(box, authority.boxKey, sealed) == "probe"
        }.getOrDefault(false)
}

enum class WakanAccessDecision { PENDING, ALLOWED, REFUSED }

@Serializable
data class WakanAccessDevice(
    val publicKey: String,
    val name: String,
    val device: String,
    val kind: String,
    val version: String,
    val decision: WakanAccessDecision = WakanAccessDecision.PENDING,
    val lastSeen: Long = 0,
    /** The decision has not reached the relay yet. */
    val unsent: Boolean = false,
    val notified: Boolean = false,
) {
    val id: String get() = WakanAccessCodec.deviceId(publicKey)
}

@Serializable
internal data class WakanAdminState(
    val devices: List<WakanAccessDevice> = emptyList(),
    val lastTime: Long = 0,
    val seen: List<String> = emptyList(),
)

/** The administrator's side: receives the requests and signs the answers. */
class WakanAccessAdmin internal constructor(
    private val key: WakanAdminKey,
    private val file: File,
    private val relay: WakanAccessRelay = NtfyRelay,
    private val authority: WakanAccessAuthority = WakanAccessAuthority.WAKAN,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private var state =
        runCatching { accessJson.decodeFromString(WakanAdminState.serializer(), file.readText()) }.getOrDefault(WakanAdminState())
    private val mutableDevices = MutableStateFlow(state.devices)
    val devices: StateFlow<List<WakanAccessDevice>> = mutableDevices.asStateFlow()

    private fun update(next: WakanAdminState) {
        file.writeSafely(accessJson.encodeToString(WakanAdminState.serializer(), next))
        state = next
        mutableDevices.value = next.devices
    }

    private fun change(
        id: String,
        with: (WakanAccessDevice) -> WakanAccessDevice,
    ) = update(state.copy(devices = state.devices.map { if (it.id == id) with(it) else it }))

    /** Reads the new requests. The devices already decided on get their answer again, so theirs never runs out. */
    suspend fun check() =
        mutex.withLock {
            relay
                .read(authority.topic, state.lastTime)
                .filterNot { it.id in state.seen }
                .forEach { message ->
                    WakanAccessCodec
                        .open(key.box, authority.boxKey, message.message)
                        ?.let { runCatching { accessJson.decodeFromString(WakanAccessRequest.serializer(), it) }.getOrNull() }
                        ?.takeIf { runCatching { WakanAccessCodec.seal(it.publicKey, "probe") }.isSuccess }
                        ?.let(::receive)
                    update(
                        state.copy(
                            lastTime = maxOf(state.lastTime, message.time),
                            seen = (state.seen + message.id).takeLast(MAX_SEEN),
                        ),
                    )
                }
            state.devices.filter { it.unsent }.forEach { attempt { answer(it) } }
        }

    private fun receive(request: WakanAccessRequest) {
        val id = WakanAccessCodec.deviceId(request.publicKey)
        val known = state.devices.firstOrNull { it.id == id }
        if (known != null) {
            change(id) {
                it.copy(
                    // The name that was authorized stays the one shown.
                    name = if (it.decision == WakanAccessDecision.PENDING) cleanName(request.name) else it.name,
                    version = cleanName(request.version),
                    lastSeen = now(),
                    unsent = it.decision != WakanAccessDecision.PENDING,
                )
            }
            return
        }
        if (state.devices.count { it.decision == WakanAccessDecision.PENDING } >= MAX_PENDING) return
        val device =
            WakanAccessDevice(
                publicKey = request.publicKey,
                name = cleanName(request.name),
                device = cleanName(request.device),
                kind = cleanName(request.kind),
                version = cleanName(request.version),
                lastSeen = now(),
            )
        update(state.copy(devices = state.devices + device))
    }

    /** Keeps the decision at once; without network, it leaves with the next [check]. */
    suspend fun decide(
        id: String,
        allowed: Boolean,
    ) = mutex.withLock {
        change(id) {
            it.copy(
                decision = if (allowed) WakanAccessDecision.ALLOWED else WakanAccessDecision.REFUSED,
                unsent = true,
                notified = true,
            )
        }
        state.devices.firstOrNull { it.id == id }?.let { attempt { answer(it) } }
        Unit
    }

    suspend fun markNotified(id: String) = mutex.withLock { change(id) { it.copy(notified = true) } }

    private suspend fun answer(device: WakanAccessDevice) {
        val allowed = device.decision == WakanAccessDecision.ALLOWED
        val issued = now()
        val signed = WakanAccessCodec.sign(key.sign, WakanAccessAnswer(device.id, allowed, issued, if (allowed) issued + GRANT_MS else 0))
        relay.send(
            device.id,
            WakanAccessCodec.seal(device.publicKey, accessJson.encodeToString(WakanSignedAnswer.serializer(), signed)),
        )
        change(device.id) { it.copy(unsent = false) }
    }

    companion object {
        private const val MAX_SEEN = 300
        private const val MAX_PENDING = 50
        private const val KEY_FILE = "wakan-admin.key"

        /**
         * The administrator of this device, if it is one. The key arrives as a file dropped in [inbox];
         * it is moved to [dir], out of reach of the other apps and of the backups.
         */
        internal fun load(
            dir: File,
            inbox: File?,
        ): WakanAccessAdmin? {
            fun read(file: File) =
                runCatching { accessJson.decodeFromString(WakanAdminKey.serializer(), file.readText()) }
                    .getOrNull()
                    ?.takeIf { it.matches(WakanAccessAuthority.WAKAN) }
            val kept = File(dir, KEY_FILE)
            inbox?.let { File(it, KEY_FILE) }?.takeIf { it.isFile }?.let { dropped ->
                if (read(dropped) != null) {
                    runCatching {
                        kept.writeSafely(dropped.readText())
                        dropped.delete()
                    }
                }
            }
            return read(kept)?.let { WakanAccessAdmin(it, File(dir, "wakan-access-devices.json")) }
        }
    }
}
