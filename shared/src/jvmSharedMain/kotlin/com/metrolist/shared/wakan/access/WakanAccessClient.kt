/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.access

import com.metrolist.shared.deviceconnect.DeviceCrypto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.util.Base64

enum class WakanAccessStatus {
    /** Nobody has said yet who uses this device. */
    NEW,
    WAITING,
    REFUSED,
    OPEN,
}

@Serializable
internal data class WakanAccessState(
    val privateKey: String,
    val publicKey: String,
    val name: String = "",
    val answer: WakanSignedAnswer? = null,
    val lastAsked: Long = 0,
)

/** This device's side: asks, keeps the signed answer, and renews it before it runs out. */
class WakanAccessClient(
    private val file: File,
    private val about: WakanAccessRequest,
    private val relay: WakanAccessRelay = NtfyRelay,
    private val authority: WakanAccessAuthority = WakanAccessAuthority.WAKAN,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    @Volatile
    private var state: WakanAccessState = load()

    val name: String get() = state.name
    val deviceId: String get() = WakanAccessCodec.deviceId(state.publicKey)

    private fun load(): WakanAccessState =
        runCatching { accessJson.decodeFromString(WakanAccessState.serializer(), file.readText()) }.getOrNull()
            ?: DeviceCrypto.generateEcKeyPair().let { keys ->
                val encoder = Base64.getEncoder()
                WakanAccessState(encoder.encodeToString(keys.privateKeyPkcs8), encoder.encodeToString(keys.publicKeyUncompressed))
                    .also { created -> runCatching { save(created) } }
            }

    private fun save(next: WakanAccessState) = file.writeSafely(accessJson.encodeToString(WakanAccessState.serializer(), next))

    private fun update(next: WakanAccessState) {
        state = next
        save(next)
    }

    /** The answer kept, checked again each time: the file is only text. */
    private fun answer(from: WakanAccessState = state): WakanAccessAnswer? =
        from.answer
            ?.let { WakanAccessCodec.verify(authority.signKey, it) }
            ?.takeIf { it.device == WakanAccessCodec.deviceId(from.publicKey) }

    fun status(): WakanAccessStatus {
        val answer = answer()
        return when {
            answer != null && !answer.allowed -> WakanAccessStatus.REFUSED
            answer != null && now() < answer.until -> WakanAccessStatus.OPEN
            state.name.isBlank() -> WakanAccessStatus.NEW
            else -> WakanAccessStatus.WAITING
        }
    }

    /** Asks for the access under [name], or again under the same one. */
    suspend fun ask(name: String = state.name) =
        mutex.withLock {
            update(state.copy(name = cleanName(name)))
            send()
        }

    private suspend fun send() {
        val request = about.copy(publicKey = state.publicKey, name = state.name)
        relay.send(
            authority.topic,
            WakanAccessCodec.seal(authority.boxKey, accessJson.encodeToString(WakanAccessRequest.serializer(), request)),
        )
        update(state.copy(lastAsked = now()))
    }

    /** Asks again when it is time, then reads what the administrator answered. */
    suspend fun check() =
        mutex.withLock {
            val status = status()
            if (status == WakanAccessStatus.NEW) return@withLock
            val elapsed = now() - state.lastAsked
            // The relay forgets after 12 hours: asked again before, the request is always there to be read.
            val due = if (status == WakanAccessStatus.OPEN) elapsed >= DAY_MS else elapsed >= ASK_AGAIN_MS
            val asked = if (due || elapsed < 0) attempt { send() } else Result.success(Unit)
            read()
            asked.getOrThrow()
        }

    private suspend fun read() {
        val newest =
            relay
                .read(deviceId, 0)
                .mapNotNull { WakanAccessCodec.open(state.privateKey, state.publicKey, it.message) }
                .mapNotNull { runCatching { accessJson.decodeFromString(WakanSignedAnswer.serializer(), it) }.getOrNull() }
                .mapNotNull { signed -> WakanAccessCodec.verify(authority.signKey, signed)?.let { it to signed } }
                .filter { (answer, _) -> answer.device == deviceId }
                .maxByOrNull { (answer, _) -> answer.issued } ?: return
        // An older answer sent again by someone else never undoes a newer one.
        if (newest.first.issued > (answer()?.issued ?: 0)) update(state.copy(answer = newest.second))
    }

    private companion object {
        const val ASK_AGAIN_MS = 6 * 60 * 60 * 1000L
    }
}

internal fun cleanName(name: String): String =
    name
        .filterNot { it.isISOControl() }
        .trim()
        .take(40)
