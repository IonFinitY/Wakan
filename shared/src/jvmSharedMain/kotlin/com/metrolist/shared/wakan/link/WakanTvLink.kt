/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.link

import com.metrolist.shared.auth.AuthManager
import com.metrolist.shared.auth.hasSupportedYouTubeAuthCookie
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.WakanPartyControl
import com.metrolist.shared.wakan.WakanPartyHandoff
import com.metrolist.shared.wakan.WakanPartyRemoteState
import com.metrolist.shared.wakan.homeNetworkAddress
import com.metrolist.shared.wakan.iptv.IptvAccount
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvUpdater
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A Google account for the TV, signed in on the phone for it alone (never the phone's own account): what
 * the sign-in page gives, as the app's sign-in reads it.
 */
@Serializable
data class WakanTvLinkGoogle(
    val cookie: String,
    val visitorData: String = "",
    val dataSyncId: String = "",
    val authUser: String = "",
)

/** What the phone hands to a TV in a [WakanTvLinkTypes.SETUP] message: a Google account, an IPTV subscription, or both. */
@Serializable
data class WakanTvLinkPayload(
    val google: WakanTvLinkGoogle? = null,
    val iptv: IptvAccount? = null,
)

/** A phone or a TV, as the other one knows it: an id made once on the device, and its name. */
@Serializable
data class WakanTvLinkPeer(
    val id: String,
    val name: String,
)

/**
 * What the phone and the TV say to each other. [type] says what [body] holds, so a new kind of message (handing a
 * party over, a remote's skip) is a new type on the same channel: no new pairing, no new format.
 */
object WakanTvLinkTypes {
    /** Body: [WakanTvLinkPayload]. Answer: [WakanTvLinkResult]. */
    const val SETUP = "setup"

    /** Body: [WakanPartyHandoff]. Answer: [WakanPartyRemoteState], running when the TV took the party. */
    const val PARTY_HANDOFF = "party.handoff"

    /** No body. Answer: [WakanPartyRemoteState]. */
    const val PARTY_STATE = "party.state"

    /** Body: [WakanPartyControl]. Answer: [WakanPartyRemoteState] after it, not running when there was no party. */
    const val PARTY_CONTROL = "party.control"

    /** No body. Answer: [WakanPartyHandoff], the party the TV hands back and stops, or none. */
    const val PARTY_TAKE_BACK = "party.take_back"

    /** Between TVs only, sealed with their shared key. Body and answer: [WakanTvSyncState]. */
    const val TV_SYNC = "tv.sync"
}

/** One message from a phone, before it is sealed. */
@Serializable
data class WakanTvLinkMessage(
    val type: String,
    val from: WakanTvLinkPeer,
    val body: JsonElement? = null,
)

/** The TV's answer, sealed with the same key as the message. [trust] comes once, when a code pairs the phone. */
@Serializable
data class WakanTvLinkReply(
    val body: JsonElement? = null,
    val trust: WakanTvLinkTrust? = null,
)

/** The key a paired phone seals its later messages with: no code needed again until the TV forgets the phone. */
@Serializable
data class WakanTvLinkTrust(
    val tv: WakanTvLinkPeer,
    val key: String,
)

/** The TV's answer to "who are you?": its name and id, whether its code screen is open, and the code's salt. */
@Serializable
data class WakanTvLinkHello(
    val name: String,
    val salt: String,
    val id: String = "",
    val pairing: Boolean = true,
    val version: Int = WakanTvLinkCodec.VERSION,
)

/**
 * A message as it travels. Without [phone] it is sealed with the code shown on the TV (which never travels);
 * with it, with the key that phone was given when it was paired.
 */
@Serializable
data class WakanTvLinkSealed(
    val iv: String,
    val data: String,
    val phone: String? = null,
)

/** What the TV made of each part: true applied, false refused, null not sent; and the account it signed in to. */
@Serializable
data class WakanTvLinkResult(
    val google: Boolean? = null,
    val iptv: Boolean? = null,
    val accountName: String? = null,
)

/**
 * The phone-to-TV codec: AES-GCM, with a key stretched from the TV's code for pairing, then the key the TV gave
 * the phone. A message sealed with another key does not open, which is how the TV tells a wrong code.
 */
object WakanTvLinkCodec {
    const val VERSION = 2
    const val CODE_LENGTH = 6

    /** Advertised on the home network while Wakan runs on the TV, so the phone finds it. */
    const val SERVICE_TYPE = "_wakan-pair._tcp"

    /** The port tried first: a TV typed by hand then needs only its address. */
    const val DEFAULT_PORT = 47633
    const val PATH = "/wakan/link"

    private const val ITERATIONS = 60_000
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private val associated = "wakan-tv-link-$VERSION".toByteArray()
    private val random = SecureRandom()
    internal val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    fun newCode(): String = (0 until CODE_LENGTH).joinToString("") { random.nextInt(10).toString() }

    fun newSalt(): ByteArray = ByteArray(16).also(random::nextBytes)

    /** A paired phone's own key, as it is kept on both sides. */
    fun newTrustKey(): String = Base64.getEncoder().encodeToString(ByteArray(32).also(random::nextBytes))

    /** Only the digits of what was typed: "482 913" and "482913" are the same code. */
    fun normalizeCode(typed: String): String = typed.filter(Char::isDigit)

    fun codeKey(
        code: String,
        salt: ByteArray,
    ): SecretKeySpec {
        // SHA-1 here because PBKDF2 with SHA-256 needs Android 8, and Wakan still runs on Android 7.
        val spec = PBEKeySpec(normalizeCode(code).toCharArray(), salt, ITERATIONS, KEY_BITS)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    fun trustKey(key: String): SecretKeySpec? =
        runCatching { Base64.getDecoder().decode(key) }.getOrNull()?.takeIf { it.size == 32 }?.let { SecretKeySpec(it, "AES") }

    fun seal(
        text: String,
        key: SecretKeySpec,
        phone: String? = null,
    ): WakanTvLinkSealed {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(associated)
        val data = cipher.doFinal(text.toByteArray())
        val encoder = Base64.getEncoder()
        return WakanTvLinkSealed(encoder.encodeToString(iv), encoder.encodeToString(data), phone)
    }

    /** The text, or null when [key] is not the one it was sealed with (or it was damaged on the way). */
    fun open(
        sealed: WakanTvLinkSealed,
        key: SecretKeySpec,
    ): String? {
        val decoder = Base64.getDecoder()
        val iv = runCatching { decoder.decode(sealed.iv) }.getOrNull()?.takeIf { it.size == 12 } ?: return null
        val data = runCatching { decoder.decode(sealed.data) }.getOrNull() ?: return null
        return try {
            Cipher
                .getInstance("AES/GCM/NoPadding")
                .run {
                    init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                    updateAAD(associated)
                    doFinal(data)
                }.decodeToString()
        } catch (_: AEADBadTagException) {
            null
        }
    }

    fun sealMessage(
        message: WakanTvLinkMessage,
        key: SecretKeySpec,
        phone: String? = null,
    ): WakanTvLinkSealed = seal(json.encodeToString(WakanTvLinkMessage.serializer(), message), key, phone)

    fun openMessage(
        sealed: WakanTvLinkSealed,
        key: SecretKeySpec,
    ): WakanTvLinkMessage? = open(sealed, key)?.let { runCatching { json.decodeFromString(WakanTvLinkMessage.serializer(), it) }.getOrNull() }

    fun sealReply(
        reply: WakanTvLinkReply,
        key: SecretKeySpec,
    ): WakanTvLinkSealed = seal(json.encodeToString(WakanTvLinkReply.serializer(), reply), key)

    fun openReply(
        sealed: WakanTvLinkSealed,
        key: SecretKeySpec,
    ): WakanTvLinkReply? = open(sealed, key)?.let { runCatching { json.decodeFromString(WakanTvLinkReply.serializer(), it) }.getOrNull() }

    fun encodeSalt(salt: ByteArray): String = Base64.getEncoder().encodeToString(salt)

    fun decodeSalt(text: String): ByteArray? = runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.takeIf { it.size >= 16 }
}

/** Where the TV listens: its home network address, and the port when it is not the usual one. */
data class WakanTvLinkEndpoint(
    val address: String,
    val port: Int,
) {
    /** What the TV shows to type on the phone. */
    val shown: String get() = if (port == WakanTvLinkCodec.DEFAULT_PORT) address else "$address:$port"
}

/** A phone this TV trusts, kept until it is forgotten on the TV. */
@Serializable
data class WakanTvLinkPairedPhone(
    val phone: WakanTvLinkPeer,
    val key: String,
    val since: Long,
)

/** A TV this phone was paired with, and where it was last found. */
@Serializable
data class WakanTvLinkPairedTv(
    val tv: WakanTvLinkPeer,
    val key: String,
    val address: String = "",
    val port: Int = WakanTvLinkCodec.DEFAULT_PORT,
)

/** This device's own id and the devices it trusts, kept with the app's other secrets. */
object WakanTvLinkTrustStore {
    private val phoneList = ListSerializer(WakanTvLinkPairedPhone.serializer())
    private val tvList = ListSerializer(WakanTvLinkPairedTv.serializer())
    private val mutablePhones = MutableStateFlow(readPhones())
    private val mutableTvs = MutableStateFlow(readTvs())

    /** On a TV: the phones that can talk to it without a code. */
    val phones: StateFlow<List<WakanTvLinkPairedPhone>> = mutablePhones.asStateFlow()

    /** On a phone: the TVs it was paired with. */
    val tvs: StateFlow<List<WakanTvLinkPairedTv>> = mutableTvs.asStateFlow()

    /** Made once, the first time it is needed. */
    @Synchronized
    fun myId(): String = Settings.shared.wakanTvLinkId.ifBlank { UUID.randomUUID().toString().also { Settings.shared.wakanTvLinkId = it } }

    private fun readPhones() =
        runCatching { WakanTvLinkCodec.json.decodeFromString(phoneList, Settings.shared.wakanTvLinkPhones) }.getOrDefault(emptyList())

    private fun readTvs() = runCatching { WakanTvLinkCodec.json.decodeFromString(tvList, Settings.shared.wakanTvLinkTvs) }.getOrDefault(emptyList())

    fun phoneKey(id: String): String? = mutablePhones.value.firstOrNull { it.phone.id == id }?.key

    @Synchronized
    fun trustPhone(
        phone: WakanTvLinkPeer,
        key: String,
    ) {
        val list = mutablePhones.value.filterNot { it.phone.id == phone.id } + WakanTvLinkPairedPhone(phone, key, System.currentTimeMillis())
        Settings.shared.wakanTvLinkPhones = WakanTvLinkCodec.json.encodeToString(phoneList, list)
        mutablePhones.value = list
    }

    @Synchronized
    fun forgetPhone(id: String) {
        val list = mutablePhones.value.filterNot { it.phone.id == id }
        Settings.shared.wakanTvLinkPhones = WakanTvLinkCodec.json.encodeToString(phoneList, list)
        mutablePhones.value = list
    }

    fun tv(id: String): WakanTvLinkPairedTv? = mutableTvs.value.firstOrNull { it.tv.id == id }

    @Synchronized
    fun trustTv(tv: WakanTvLinkPairedTv) {
        val list = mutableTvs.value.filterNot { it.tv.id == tv.tv.id } + tv
        Settings.shared.wakanTvLinkTvs = WakanTvLinkCodec.json.encodeToString(tvList, list)
        mutableTvs.value = list
    }

    @Synchronized
    fun forgetTv(id: String) {
        val list = mutableTvs.value.filterNot { it.tv.id == id }
        Settings.shared.wakanTvLinkTvs = WakanTvLinkCodec.json.encodeToString(tvList, list)
        mutableTvs.value = list
    }
}

/**
 * The TV's side. It listens on the home network for as long as Wakan runs, and answers only phones it trusts;
 * while its code screen is open ([openPairing]), a phone that sends the code shown is trusted from then on.
 * Five wrong codes in a row change the code and make the phone wait; the first right one closes the pairing.
 * Each message is handed to [handle] by its type; null means the TV does not know that type.
 */
class WakanTvLinkServer(
    private val me: () -> WakanTvLinkPeer,
    private val handle: suspend (WakanTvLinkMessage) -> JsonElement?,
) {
    private var engine: EmbeddedServer<*, *>? = null
    private val lock = Mutex()
    private var salt = WakanTvLinkCodec.newSalt()
    private var failures = 0
    private var lockedUntil = 0L
    @Volatile private var pairing = false

    private val mutableCode = MutableStateFlow(WakanTvLinkCodec.newCode())
    val code: StateFlow<String> = mutableCode.asStateFlow()

    private val mutableResult = MutableStateFlow<WakanTvLinkResult?>(null)

    /** Set once a phone has paired with the code and what it sent has been applied. */
    val result: StateFlow<WakanTvLinkResult?> = mutableResult.asStateFlow()

    private val mutableReceiving = MutableStateFlow(false)

    /** True while what the phone sent is being applied. */
    val receiving: StateFlow<Boolean> = mutableReceiving.asStateFlow()

    val running: Boolean get() = engine != null

    /** Starts listening; null when the TV is on no home network. Blocks: never call it on the main thread. */
    fun start(): WakanTvLinkEndpoint? {
        val address = homeNetworkAddress() ?: return null
        val port = listen(WakanTvLinkCodec.DEFAULT_PORT) ?: listen(0) ?: return null
        return WakanTvLinkEndpoint(address.hostAddress ?: return null, port)
    }

    /** A fresh code, accepted once, until [closePairing]. */
    suspend fun openPairing() {
        lock.withLock {
            salt = WakanTvLinkCodec.newSalt()
            mutableCode.value = WakanTvLinkCodec.newCode()
            failures = 0
            mutableResult.value = null
            pairing = true
        }
    }

    /** When the code screen closes: only paired phones are heard. */
    fun closePairing() {
        pairing = false
    }

    private fun listen(port: Int): Int? {
        val server =
            embeddedServer(
                CIO,
                serverConfig {
                    developmentMode = false
                    watchPaths = emptyList()
                    module {
                        routing {
                            get(WakanTvLinkCodec.PATH) {
                                val hello =
                                    lock.withLock {
                                        val tv = me()
                                        WakanTvLinkHello(tv.name, WakanTvLinkCodec.encodeSalt(salt), tv.id, pairing)
                                    }
                                call.respondText(
                                    WakanTvLinkCodec.json.encodeToString(WakanTvLinkHello.serializer(), hello),
                                    ContentType.Application.Json,
                                )
                            }
                            post(WakanTvLinkCodec.PATH) {
                                val sealed =
                                    runCatching {
                                        WakanTvLinkCodec.json.decodeFromString(WakanTvLinkSealed.serializer(), call.receiveText().take(MAX_BODY))
                                    }.getOrNull() ?: return@post call.respondText("", status = HttpStatusCode.BadRequest)
                                val (status, body) =
                                    when (sealed.phone) {
                                        null -> pair(sealed)
                                        WakanTvSync.GROUP -> group(sealed)
                                        else -> trusted(sealed, sealed.phone)
                                    }
                                call.respondText(body, ContentType.Application.Json, status)
                            }
                        }
                    }
                },
            ) {
                connector {
                    host = "0.0.0.0"
                    this.port = port
                }
            }
        return try {
            server.start(wait = false)
            val bound = runBlocking { server.engine.resolvedConnectors().first().port }
            engine = server
            bound
        } catch (e: Exception) {
            runCatching { server.stop(0, 0) }
            null
        }
    }

    // A message sealed with the code: the phone is trusted from now on, and what it sent is applied.
    private suspend fun pair(sealed: WakanTvLinkSealed): Pair<HttpStatusCode, String> {
        var key: SecretKeySpec? = null
        val message =
            lock.withLock {
                if (!pairing) return HttpStatusCode.Gone to ""
                if (System.currentTimeMillis() < lockedUntil) return HttpStatusCode.TooManyRequests to ""
                val codeKey = WakanTvLinkCodec.codeKey(mutableCode.value, salt)
                key = codeKey
                val opened = WakanTvLinkCodec.openMessage(sealed, codeKey)
                if (opened == null) {
                    failures++
                    if (failures >= MAX_FAILURES) {
                        failures = 0
                        lockedUntil = System.currentTimeMillis() + LOCK_MS
                        salt = WakanTvLinkCodec.newSalt()
                        mutableCode.value = WakanTvLinkCodec.newCode()
                    }
                    null
                } else {
                    pairing = false
                    opened
                }
            }
        if (message == null) {
            // Slows guessing down further: a wrong code is answered only after a pause.
            delay(WRONG_CODE_DELAY_MS)
            return HttpStatusCode.Forbidden to ""
        }
        val trust = WakanTvLinkTrust(me(), WakanTvLinkCodec.newTrustKey())
        WakanTvLinkTrustStore.trustPhone(message.from, trust.key)
        val body = run(message) ?: return HttpStatusCode.NotImplemented to ""
        val reply = WakanTvLinkCodec.sealReply(WakanTvLinkReply(body, trust), key ?: return HttpStatusCode.InternalServerError to "")
        return HttpStatusCode.OK to WakanTvLinkCodec.json.encodeToString(WakanTvLinkSealed.serializer(), reply)
    }

    // A message from a phone paired before: sealed with its own key, which only it and this TV hold.
    private suspend fun trusted(
        sealed: WakanTvLinkSealed,
        phone: String,
    ): Pair<HttpStatusCode, String> {
        val key = WakanTvLinkTrustStore.phoneKey(phone)?.let(WakanTvLinkCodec::trustKey)
        val message = key?.let { WakanTvLinkCodec.openMessage(sealed, it) }?.takeIf { it.from.id == phone }
        if (key == null || message == null) {
            delay(WRONG_CODE_DELAY_MS)
            return HttpStatusCode.Unauthorized to ""
        }
        val body = run(message) ?: return HttpStatusCode.NotImplemented to ""
        val reply = WakanTvLinkCodec.sealReply(WakanTvLinkReply(body), key)
        return HttpStatusCode.OK to WakanTvLinkCodec.json.encodeToString(WakanTvLinkSealed.serializer(), reply)
    }

    // Another TV of the house, on the same subscription: the two share their lists.
    private suspend fun group(sealed: WakanTvLinkSealed): Pair<HttpStatusCode, String> {
        val reply = WakanTvSync.receive(sealed)
        if (reply == null) {
            delay(WRONG_CODE_DELAY_MS)
            return HttpStatusCode.Unauthorized to ""
        }
        return HttpStatusCode.OK to reply
    }

    private suspend fun run(message: WakanTvLinkMessage): JsonElement? {
        val setup = message.type == WakanTvLinkTypes.SETUP
        if (setup) mutableReceiving.value = true
        val body =
            try {
                handle(message)
            } finally {
                if (setup) mutableReceiving.value = false
            }
        if (setup && body != null) {
            mutableResult.value = runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanTvLinkResult.serializer(), body) }.getOrNull()
        }
        return body
    }

    fun stop() {
        engine?.stop(200, 500)
        engine = null
    }

    private companion object {
        const val MAX_FAILURES = 5
        const val LOCK_MS = 30_000L
        const val WRONG_CODE_DELAY_MS = 1_000L
        // A handed-over party carries the phone's playlists and their songs.
        const val MAX_BODY = 32_000_000
    }
}

/** How sending to a TV ended, for the phone to say. */
sealed interface WakanTvLinkSendOutcome {
    data class Done(
        val result: WakanTvLinkResult,
    ) : WakanTvLinkSendOutcome

    data object WrongCode : WakanTvLinkSendOutcome

    data object TooManyTries : WakanTvLinkSendOutcome

    /** The TV's code screen is closed, or its code was already used: it must be opened again for a new code. */
    data object Closed : WakanTvLinkSendOutcome

    data object Unreachable : WakanTvLinkSendOutcome

    /** The TV no longer knows this phone (it was forgotten there): its code is needed again. */
    data object Forgotten : WakanTvLinkSendOutcome

    /** The TV runs an older Wakan that does not know this kind of message yet. */
    data object Unsupported : WakanTvLinkSendOutcome
}

/** A message's answer: the TV's reply body, or why there is none. */
sealed interface WakanTvLinkAnswer {
    data class Replied(
        val body: JsonElement?,
    ) : WakanTvLinkAnswer

    data class Failed(
        val outcome: WakanTvLinkSendOutcome,
    ) : WakanTvLinkAnswer
}

/** The phone's side: what it can send, and the sending itself. */
object WakanTvLink {
    private const val SIGN_IN_TIMEOUT_MS = 20_000L

    /** A private address of the home network (10.x, 172.16-31.x, 192.168.x): the codes go nowhere else. */
    fun isHomeNetworkAddress(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4 || parts.any { part -> part.isEmpty() || part.length > 3 || !part.all(Char::isDigit) }) return false
        val bytes = parts.map { it.toInt() }
        if (bytes.any { it > 255 }) return false
        val (a, b) = bytes
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    /** "192.168.1.20" or "192.168.1.20:5000", as the TV shows it; null for anything else. */
    fun parseEndpoint(typed: String): WakanTvLinkEndpoint? {
        val text = typed.trim()
        val host = text.substringBefore(':')
        val port = if (':' in text) text.substringAfter(':').toIntOrNull() ?: return null else WakanTvLinkCodec.DEFAULT_PORT
        if (port !in 1..65535 || !isHomeNetworkAddress(host)) return null
        return WakanTvLinkEndpoint(host, port)
    }

    private fun url(endpoint: WakanTvLinkEndpoint) = "http://${endpoint.address}:${endpoint.port}${WakanTvLinkCodec.PATH}"

    /** The TV's name, or null when no Wakan TV answers there. */
    suspend fun hello(
        client: HttpClient,
        endpoint: WakanTvLinkEndpoint,
    ): WakanTvLinkHello? =
        try {
            val response = client.get(url(endpoint)) { timeout { requestTimeoutMillis = 5_000 } }
            if (response.status != HttpStatusCode.OK) {
                null
            } else {
                WakanTvLinkCodec.json.decodeFromString(WakanTvLinkHello.serializer(), response.bodyAsText())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /**
     * Sends [payload] to the TV at [endpoint]: with this phone's own key when the TV paired it before, else with
     * the [code] its screen shows, which pairs the phone for next time. [me] is this phone.
     */
    suspend fun send(
        client: HttpClient,
        endpoint: WakanTvLinkEndpoint,
        code: String?,
        me: WakanTvLinkPeer,
        payload: WakanTvLinkPayload,
    ): WakanTvLinkSendOutcome {
        val body = WakanTvLinkCodec.json.encodeToJsonElement(WakanTvLinkPayload.serializer(), payload)
        return when (val answer = request(client, endpoint, code, me, WakanTvLinkTypes.SETUP, body)) {
            is WakanTvLinkAnswer.Replied -> {
                answer.body
                    ?.let { runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanTvLinkResult.serializer(), it) }.getOrNull() }
                    ?.let { WakanTvLinkSendOutcome.Done(it) }
                    ?: WakanTvLinkSendOutcome.Unreachable
            }

            is WakanTvLinkAnswer.Failed -> {
                answer.outcome
            }
        }
    }

    /**
     * One message of any [type] to a TV, and its answer's body. The way every later feature talks to the TV:
     * a paired phone passes no [code]; an unpaired one passes the code its screen shows, and is paired by it.
     */
    suspend fun request(
        client: HttpClient,
        endpoint: WakanTvLinkEndpoint,
        code: String?,
        me: WakanTvLinkPeer,
        type: String,
        body: JsonElement?,
    ): WakanTvLinkAnswer {
        try {
            val hello = hello(client, endpoint) ?: return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Unreachable)
            if (hello.version != WakanTvLinkCodec.VERSION) return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Unreachable)
            val message = WakanTvLinkMessage(type, me, body)
            val paired = WakanTvLinkTrustStore.tv(hello.id)?.takeIf { code == null }
            val key: SecretKeySpec
            val sealed: WakanTvLinkSealed
            if (paired != null) {
                key = WakanTvLinkCodec.trustKey(paired.key) ?: return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Forgotten)
                sealed = WakanTvLinkCodec.sealMessage(message, key, me.id)
            } else {
                if (code == null) return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Forgotten)
                if (!hello.pairing) return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Closed)
                val salt = WakanTvLinkCodec.decodeSalt(hello.salt) ?: return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Unreachable)
                // The key stretching takes a moment: kept off the screen's thread.
                key = withContext(Dispatchers.Default) { WakanTvLinkCodec.codeKey(code, salt) }
                sealed = WakanTvLinkCodec.sealMessage(message, key)
            }
            val response =
                client.post(url(endpoint)) {
                    contentType(ContentType.Application.Json)
                    setBody(WakanTvLinkCodec.json.encodeToString(WakanTvLinkSealed.serializer(), sealed))
                    // The TV checks a subscription with its provider, or a Google account, before it answers.
                    timeout { requestTimeoutMillis = 90_000 }
                }
            val outcome =
                when (response.status) {
                    HttpStatusCode.OK -> null
                    HttpStatusCode.Forbidden -> WakanTvLinkSendOutcome.WrongCode
                    HttpStatusCode.TooManyRequests -> WakanTvLinkSendOutcome.TooManyTries
                    HttpStatusCode.Gone -> WakanTvLinkSendOutcome.Closed
                    HttpStatusCode.Unauthorized -> WakanTvLinkSendOutcome.Forgotten
                    HttpStatusCode.NotImplemented -> WakanTvLinkSendOutcome.Unsupported
                    else -> WakanTvLinkSendOutcome.Unreachable
                }
            if (outcome == WakanTvLinkSendOutcome.Forgotten) WakanTvLinkTrustStore.forgetTv(hello.id)
            if (outcome != null) return WakanTvLinkAnswer.Failed(outcome)
            val reply =
                runCatching { WakanTvLinkCodec.json.decodeFromString(WakanTvLinkSealed.serializer(), response.bodyAsText()) }
                    .getOrNull()
                    ?.let { WakanTvLinkCodec.openReply(it, key) }
                    ?: return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Unreachable)
            reply.trust?.let { WakanTvLinkTrustStore.trustTv(WakanTvLinkPairedTv(it.tv, it.key, endpoint.address, endpoint.port)) }
            // Found again elsewhere on the network: the next message goes to the new address first.
            if (paired != null && (paired.address != endpoint.address || paired.port != endpoint.port)) {
                WakanTvLinkTrustStore.trustTv(paired.copy(address = endpoint.address, port = endpoint.port))
            }
            return WakanTvLinkAnswer.Replied(reply.body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return WakanTvLinkAnswer.Failed(WakanTvLinkSendOutcome.Unreachable)
        }
    }

    /** On the TV: the messages it knows, by type. A later feature adds its type here. */
    suspend fun handleOnTv(message: WakanTvLinkMessage): JsonElement? =
        when (message.type) {
            WakanTvLinkTypes.SETUP -> {
                val payload =
                    message.body?.let { runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanTvLinkPayload.serializer(), it) }.getOrNull() }
                        ?: WakanTvLinkPayload()
                WakanTvLinkCodec.json.encodeToJsonElement(WakanTvLinkResult.serializer(), apply(payload))
            }

            WakanTvLinkTypes.PARTY_HANDOFF -> {
                val handoff =
                    message.body?.let { runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyHandoff.serializer(), it) }.getOrNull() }
                val taken =
                    handoff != null &&
                        withContext(Dispatchers.Main) {
                            onPartyArriving?.invoke()
                            WakanParty.receive(handoff)
                        }
                partyState(running = taken)
            }

            WakanTvLinkTypes.PARTY_STATE -> {
                partyState()
            }

            WakanTvLinkTypes.PARTY_CONTROL -> {
                message.body
                    ?.let { runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyControl.serializer(), it) }.getOrNull() }
                    ?.let { control -> withContext(Dispatchers.Main) { WakanParty.control(control) } }
                partyState()
            }

            WakanTvLinkTypes.PARTY_TAKE_BACK -> {
                withContext(Dispatchers.Main) {
                    WakanParty.handoff(message.from.name)?.also { WakanParty.leave() }
                }?.let { WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyHandoff.serializer(), it) } ?: JsonNull
            }

            else -> {
                null
            }
        }

    /** On the TV: brings the app to the screen when a party arrives, so its player is there to play it. */
    @Volatile
    var onPartyArriving: (() -> Unit)? = null

    private suspend fun partyState(running: Boolean = true): JsonElement {
        val state = withContext(Dispatchers.Main) { WakanParty.remoteState() }.let { if (running) it else WakanPartyRemoteState(running = false) }
        return WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyRemoteState.serializer(), state)
    }

    /** On the TV: what the phone sent, applied as a sign-in and an IPTV connection made on the TV would be. */
    suspend fun apply(payload: WakanTvLinkPayload): WakanTvLinkResult {
        val google = payload.google?.let { applyGoogle(it) }
        val iptv = payload.iptv?.let { applyIptv(it) }
        return WakanTvLinkResult(
            google = google,
            iptv = iptv,
            accountName = Settings.shared.accountName.takeIf { google == true && it.isNotBlank() },
        )
    }

    // The app's own sign-in: Google must recognise the account before it is kept, then its likes follow.
    private suspend fun applyGoogle(google: WakanTvLinkGoogle): Boolean {
        if (!hasSupportedYouTubeAuthCookie(google.cookie)) return false
        val saved =
            try {
                withTimeoutOrNull(SIGN_IN_TIMEOUT_MS) {
                    AuthManager().validateAndSaveCredentials(
                        cookie = google.cookie,
                        visitorData = google.visitorData,
                        dataSyncId = google.dataSyncId,
                        authUser = google.authUser,
                    )
                } == true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        if (saved) SongLikeState.refreshLikesFromRemoteAsync()
        return saved
    }

    private suspend fun applyIptv(account: IptvAccount): Boolean =
        try {
            // As the setup screen connects: the provider must accept the codes before they are kept.
            IptvApi(account).subscription()
            IptvAccounts.save(account)
            IptvUpdater.start(account)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
}
