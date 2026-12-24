/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.access

import com.metrolist.shared.deviceconnect.DeviceCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

internal val accessJson =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

internal const val DAY_MS = 24 * 60 * 60 * 1000L

/** How long an authorization lasts; it is renewed long before, without anyone noticing. */
internal const val GRANT_MS = 30 * DAY_MS

/** Who may authorize devices: only the public halves of the keys, the private ones are on the administrator's phone. */
class WakanAccessAuthority(
    val signKey: String,
    val boxKey: String,
    val topic: String,
) {
    companion object {
        val WAKAN =
            WakanAccessAuthority(
                signKey =
                    "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEaJUmyAhcD8eiNw58lL26el+/lnoGGVqKzNfYP4W9" +
                        "Z6nMReAMA08w4QwN5D+aabZp7UzhBY8s8vm/sUboNDpNMQ==",
                boxKey =
                    "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEhoA1OlUkBYpJzUIzddkjFrs/NXGa0e27sHUkPNyt" +
                        "b6ZAvSNBFATkNzlZt43XXqVnW94WmU/oArk82lytCb0VpQ==",
                topic = "ff4a9dc71bf4089832ceb6b446dd1f6bb06e948d",
            )
    }
}

/** What a device says of itself when it asks. */
@Serializable
data class WakanAccessRequest(
    val publicKey: String,
    val name: String,
    val device: String,
    val kind: String,
    val version: String,
)

@Serializable
data class WakanAccessAnswer(
    val device: String,
    val allowed: Boolean,
    val issued: Long,
    val until: Long,
)

/** An answer as the administrator signed it: [payload] is the exact text the signature covers. */
@Serializable
data class WakanSignedAnswer(
    val payload: String,
    val signature: String,
)

internal object WakanAccessCodec {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    private const val PURPOSE = "wakan-access-v1"

    fun deviceId(publicKey: String): String =
        DeviceCrypto.sha256(Base64.getDecoder().decode(publicKey)).take(20).joinToString("") { "%02x".format(it) }

    /** Encrypts [text] so that only the holder of the private half of [publicKey] reads it. */
    fun seal(
        publicKey: String,
        text: String,
    ): String {
        val once = DeviceCrypto.generateEcKeyPair()
        val peer = Base64.getDecoder().decode(publicKey)
        val key = key(DeviceCrypto.deriveSharedSecret(once.privateKeyPkcs8, peer), once.publicKeyUncompressed, peer)
        val sealed = DeviceCrypto.aesGcmEncrypt(key, text.encodeToByteArray(), PURPOSE.encodeToByteArray())
        return encoder.encodeToString(once.publicKeyUncompressed) + "." + encoder.encodeToString(sealed)
    }

    /** The text, or null when it was not meant for these keys or was altered: anyone can write on the relay. */
    fun open(
        privateKey: String,
        publicKey: String,
        message: String,
    ): String? =
        runCatching {
            val (once, sealed) = message.split('.').map(decoder::decode)
            val own = Base64.getDecoder().decode(publicKey)
            val key = key(DeviceCrypto.deriveSharedSecret(Base64.getDecoder().decode(privateKey), once), once, own)
            DeviceCrypto.aesGcmDecrypt(key, sealed, PURPOSE.encodeToByteArray()).decodeToString()
        }.getOrNull()

    private fun key(
        secret: ByteArray,
        once: ByteArray,
        peer: ByteArray,
    ) = DeviceCrypto.hkdfSha256(secret, null, PURPOSE.encodeToByteArray() + once + peer)

    fun sign(
        privateKey: String,
        answer: WakanAccessAnswer,
    ): WakanSignedAnswer {
        val payload = accessJson.encodeToString(WakanAccessAnswer.serializer(), answer)
        val signature =
            Signature.getInstance("SHA256withECDSA").run {
                initSign(KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey))))
                update(payload.encodeToByteArray())
                sign()
            }
        return WakanSignedAnswer(payload, encoder.encodeToString(signature))
    }

    fun verify(
        signKey: String,
        signed: WakanSignedAnswer,
    ): WakanAccessAnswer? =
        runCatching {
            val valid =
                Signature.getInstance("SHA256withECDSA").run {
                    initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(signKey))))
                    update(signed.payload.encodeToByteArray())
                    verify(decoder.decode(signed.signature))
                }
            if (valid) accessJson.decodeFromString(WakanAccessAnswer.serializer(), signed.payload) else null
        }.getOrNull()
}

@Serializable
data class WakanRelayMessage(
    val id: String = "",
    val time: Long = 0,
    val event: String = "",
    val message: String = "",
)

/** Carries messages between devices that are not on the same network. Everything on it can be read and written by anyone. */
interface WakanAccessRelay {
    suspend fun send(
        topic: String,
        message: String,
    )

    /** The messages kept since [since], in seconds, oldest first. */
    suspend fun read(
        topic: String,
        since: Long,
    ): List<WakanRelayMessage>
}

/** ntfy.sh: free, no account, keeps messages 12 hours. */
object NtfyRelay : WakanAccessRelay {
    private const val BASE = "https://ntfy.sh/"
    private const val MAX_READ = 2 * 1024 * 1024

    override suspend fun send(
        topic: String,
        message: String,
    ) {
        request(BASE + topic) {
            requestMethod = "POST"
            doOutput = true
            // Only Wakan reads these: nothing to push through the relay's own phone app.
            setRequestProperty("Firebase", "no")
            outputStream.use { it.write(message.encodeToByteArray()) }
        }
    }

    override suspend fun read(
        topic: String,
        since: Long,
    ): List<WakanRelayMessage> =
        request("$BASE$topic/json?poll=1&since=${if (since > 0) since else "all"}")
            .lineSequence()
            .filter(String::isNotBlank)
            .mapNotNull { line -> runCatching { accessJson.decodeFromString(WakanRelayMessage.serializer(), line) }.getOrNull() }
            .filter { it.event == "message" }
            .toList()

    private suspend fun request(
        url: String,
        prepare: HttpURLConnection.() -> Unit = {},
    ): String =
        withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                // The default one names the phone's model.
                connection.setRequestProperty("User-Agent", "client")
                connection.prepare()
                check(connection.responseCode == 200) { "relay answered ${connection.responseCode}" }
                connection.inputStream.use { input ->
                    val bytes = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes.write(buffer, 0, count)
                        check(bytes.size() <= MAX_READ) { "relay answer too long" }
                    }
                    bytes.toString("UTF-8")
                }
            } finally {
                connection.disconnect()
            }
        }
}

/** Replaces the file in one go: a device cut off in the middle keeps the previous one. */
internal fun File.writeSafely(text: String) {
    parentFile?.mkdirs()
    val next = File(parentFile, "$name.tmp")
    next.writeText(text)
    if (!next.renameTo(this)) {
        delete()
        check(next.renameTo(this)) { "could not write $name" }
    }
}

internal inline fun <T> attempt(block: () -> T): Result<T> =
    runCatching(block).onFailure { if (it is CancellationException) throw it }
