/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.link

import com.metrolist.shared.deviceconnect.AccountIdentity
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.iptv.IptvAccount
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvProfileList
import com.metrolist.shared.wakan.iptv.IptvProfiles
import com.metrolist.shared.wakan.sync.WakanSyncOrder
import com.metrolist.shared.wakan.sync.WakanSyncSection
import com.metrolist.shared.wakan.sync.WakanTvMerge
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.reflect.KMutableProperty0

/** What one TV tells another: its lists, and which Google account it is on (a fingerprint, never the account). */
@Serializable
data class WakanTvSyncState(
    val account: String = "",
    val sections: Map<String, WakanSyncSection> = emptyMap(),
)

/** What was compared last, for one subscription or one account ([owner]): another one starts afresh. */
@Serializable
internal data class WakanTvSyncKnown(
    val owner: String,
    val sections: Map<String, WakanSyncSection> = emptyMap(),
)

/** Another TV of the house the lists were last shared with. */
data class WakanTvSyncPeer(
    val name: String,
    val atMs: Long,
)

/**
 * Keeps the TVs of the house in step over the home network: favourites, recents, films and videos started. TVs on
 * the same IPTV subscription know each other by it, no code to type; the key made from it never travels. Only TVs
 * take part: the phones, each on its owner's account, keep their own lists.
 */
object WakanTvSync {
    /** Said in place of a phone's id: the message is sealed with the key the TVs share. */
    internal const val GROUP = "@tvs"

    private val salt = "wakan-tv-sync-1".toByteArray()
    private const val ITERATIONS = 60_000
    private const val VIDEO_PREFIX = "video."

    /** The YouTube side, kept by the Android app. It gives every list it holds, each with what is [known] of it. */
    interface Videos {
        suspend fun track(
            known: Map<String, WakanSyncSection>?,
            now: Long,
        ): Map<String, WakanSyncSection>

        /** Writes [merged] where it differs from [tracked]; true when something changed on this TV. */
        suspend fun apply(
            tracked: Map<String, WakanSyncSection>,
            merged: Map<String, WakanSyncSection>,
        ): Boolean
    }

    var videos: Videos? = null

    /** Where the settings are read and written: the main thread in the app, as its screens do. */
    var settingsContext: CoroutineContext = EmptyCoroutineContext

    private val lock = Mutex()
    private val mutableChanges = MutableStateFlow(0)

    /** Goes up when another TV changed something here: the lists on the screen are read again. */
    val changes: StateFlow<Int> = mutableChanges.asStateFlow()

    private val mutablePeers = MutableStateFlow<Map<String, WakanTvSyncPeer>>(emptyMap())

    /** The TVs shared with since the app started, by their ids. */
    val peers: StateFlow<Map<String, WakanTvSyncPeer>> = mutablePeers.asStateFlow()

    /** A list as the settings keep it, in one text, for each profile ([own]) or for everyone ([common]). */
    private class SettingList(
        val name: String,
        val order: WakanSyncOrder,
        val limit: Int = Int.MAX_VALUE,
        val dated: (String) -> Long? = { null },
        val own: IptvProfileList? = null,
        val common: KMutableProperty0<String>? = null,
        val parse: (String) -> List<Pair<String, String>>,
        val format: (List<Pair<String, String>>) -> String,
    ) {
        fun read(profile: String): String = own?.let { IptvProfiles.read(profile, it) } ?: common?.get().orEmpty()

        fun write(
            profile: String,
            text: String,
        ) {
            if (own != null) IptvProfiles.write(profile, own, text) else common?.set(text)
        }
    }

    private fun lines(text: String) = text.split('\n').filter { it.isNotBlank() }.map { it to "" }

    private fun lines(items: List<Pair<String, String>>) = items.joinToString("\n") { it.first }

    private fun keyed(
        text: String,
        separator: Char,
    ) = text.split(separator).filter { '=' in it }.map { it.substringBefore('=') to it }

    private fun single(text: String) = if (text.isBlank()) emptyList() else listOf("value" to text)

    private fun single(items: List<Pair<String, String>>) = items.firstOrNull()?.second.orEmpty()

    private val lists =
        listOf(
            SettingList("live.favorites", WakanSyncOrder.NEWEST_LAST, own = IptvProfileList.LIVE_FAVORITES, parse = ::lines, format = ::lines),
            SettingList("live.recents", WakanSyncOrder.NEWEST_FIRST, 20, own = IptvProfileList.LIVE_RECENTS, parse = ::lines, format = ::lines),
            SettingList("live.countries", WakanSyncOrder.NONE, common = Settings.shared::wakanIptvCountries, parse = ::single, format = ::single),
            SettingList("vod.favorites", WakanSyncOrder.NEWEST_FIRST, own = IptvProfileList.VOD_FAVORITES, parse = ::lines, format = ::lines),
            SettingList("vod.countries", WakanSyncOrder.NONE, common = Settings.shared::wakanIptvVodCountries, parse = ::single, format = ::single),
            SettingList(
                "vod.resume",
                WakanSyncOrder.NEWEST_FIRST,
                100,
                // "m123=position", then, tab-separated, the duration and the date (see IptvResume).
                dated = { line -> line.split('\t').getOrNull(2)?.toLongOrNull()?.takeIf { it > 0 } },
                own = IptvProfileList.VOD_RESUME,
                parse = { keyed(it, '\n') },
                format = { items -> items.joinToString("\n") { it.second } },
            ),
            SettingList(
                "vod.subtitles",
                WakanSyncOrder.NEWEST_LAST,
                100,
                common = Settings.shared::wakanIptvSubtitleShifts,
                parse = { keyed(it, ',') },
                format = { items -> items.joinToString(",") { it.second } },
            ),
            SettingList("tv.searches", WakanSyncOrder.NEWEST_FIRST, 20, own = IptvProfileList.SEARCHES, parse = ::lines, format = ::lines),
        )

    private const val PROFILES = "profiles"

    private fun fingerprint(text: String): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest("wakan-tv-sync/$text".toByteArray()))

    private fun codes(account: IptvAccount) = account.username + "\n" + account.password

    @Volatile private var groupKey: Pair<String, SecretKeySpec>? = null

    /** The key every TV of this subscription makes for itself; null without a subscription. */
    internal suspend fun key(): SecretKeySpec? {
        val codes = IptvAccounts.current()?.let(::codes) ?: return null
        groupKey?.takeIf { it.first == codes }?.let { return it.second }
        return withContext(Dispatchers.Default) {
            val spec = PBEKeySpec(codes.toCharArray(), salt, ITERATIONS, 256)
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded, "AES").also { groupKey = codes to it }
        }
    }

    private fun known(
        text: String,
        owner: String,
    ): Map<String, WakanSyncSection>? =
        text
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { WakanTvLinkCodec.json.decodeFromString(WakanTvSyncKnown.serializer(), it) }.getOrNull() }
            ?.takeIf { it.owner == owner }
            ?.sections

    private fun write(
        owner: String,
        sections: Map<String, WakanSyncSection>,
    ) = WakanTvLinkCodec.json.encodeToString(WakanTvSyncKnown.serializer(), WakanTvSyncKnown(owner, sections))

    /** This TV's lists as they are now, what the user changed since last time dated; null without a subscription. */
    suspend fun state(now: Long = System.currentTimeMillis()): WakanTvSyncState? = lock.withLock { exchange(null, now) }

    /** Takes in what another TV holds, and answers with both together. */
    internal suspend fun absorb(
        other: WakanTvSyncState,
        now: Long = System.currentTimeMillis(),
    ): WakanTvSyncState? = lock.withLock { exchange(other, now) }

    private suspend fun exchange(
        other: WakanTvSyncState?,
        now: Long,
    ): WakanTvSyncState? {
        val account = AccountIdentity.snapshot().fingerprint
        var changed = false
        // In one go on the settings' thread: a favourite put on meanwhile is either before or after, never lost.
        val sections =
            withContext(settingsContext) {
                val owner = IptvAccounts.current()?.let { fingerprint(codes(it)) } ?: return@withContext null
                val before = known(Settings.shared.wakanTvSync, owner)
                val merged = mutableMapOf<String, WakanSyncSection>()

                fun share(
                    name: String,
                    current: List<Pair<String, String>>,
                    order: WakanSyncOrder,
                    limit: Int = Int.MAX_VALUE,
                    dated: (String) -> Long? = { null },
                    keep: (List<Pair<String, String>>) -> Unit,
                ) {
                    val tracked = WakanTvMerge.track(before?.let { it[name].orEmpty() }, current, order, now, dated)
                    val theirs = other?.sections?.get(name)
                    if (theirs == null) {
                        merged[name] = tracked
                        return
                    }
                    val both = WakanTvMerge.merge(tracked, theirs)
                    val shown = WakanTvMerge.shown(both, order, limit)
                    if (shown != current) {
                        keep(shown)
                        changed = true
                    }
                    merged[name] = WakanTvMerge.kept(both, shown)
                }

                // Who watches first: someone added on the other TV then gets their lists here too.
                val people = IptvProfiles.all().filterNot { it.isFamily }.map { it.id to it.name }
                share(PROFILES, people, WakanSyncOrder.NEWEST_LAST) { shown ->
                    (people - shown.toSet()).forEach { IptvProfiles.remove(it.first) }
                    (shown - people.toSet()).forEach { IptvProfiles.add(it.second) }
                }
                IptvProfiles.all().forEach { profile ->
                    val prefix = if (profile.isFamily) "" else profile.id + "/"
                    lists.filter { profile.isFamily || it.own != null }.forEach { list ->
                        share(prefix + list.name, list.parse(list.read(profile.id)), list.order, list.limit, list.dated) { list.write(profile.id, list.format(it)) }
                    }
                }
                Settings.shared.wakanTvSync = write(owner, merged)
                merged
            } ?: return null
        // The videos belong to the Google account: only between TVs on the same one.
        val source = videos?.takeIf { account.isNotEmpty() }
        val clips =
            if (source == null) {
                emptyMap()
            } else {
                val tracked = source.track(known(Settings.shared.wakanTvSyncVideos, account), now)
                val theirs = if (other?.account == account) other.sections.filterKeys { it.startsWith(VIDEO_PREFIX) } else emptyMap()
                val merged = tracked.mapValues { (name, section) -> theirs[name]?.let { WakanTvMerge.merge(section, it) } ?: section }
                if (merged != tracked && source.apply(tracked, merged)) changed = true
                Settings.shared.wakanTvSyncVideos = write(account, merged)
                merged
            }
        if (changed) mutableChanges.update { it + 1 }
        return WakanTvSyncState(account, sections + if (other == null || other.account == account) clips else emptyMap())
    }

    /** On the TV that listens: another TV's message, answered with the lists of both; null when it is not one of the group. */
    internal suspend fun receive(sealed: WakanTvLinkSealed): String? {
        val key = key() ?: return null
        val message = WakanTvLinkCodec.openMessage(sealed, key)?.takeIf { it.type == WakanTvLinkTypes.TV_SYNC } ?: return null
        val body = message.body ?: return null
        val both = absorb(decode(body) ?: return null) ?: return null
        met(message.from)
        val reply = WakanTvLinkCodec.sealReply(WakanTvLinkReply(encode(both)), key)
        return WakanTvLinkCodec.json.encodeToString(WakanTvLinkSealed.serializer(), reply)
    }

    /** Shares with the TV at [endpoint], both ways at once; false when it is not on, or not of the group. */
    suspend fun share(
        client: HttpClient,
        endpoint: WakanTvLinkEndpoint,
        me: WakanTvLinkPeer,
    ): Boolean {
        try {
            val hello = WakanTvLink.hello(client, endpoint) ?: return false
            if (hello.id == me.id || hello.version != WakanTvLinkCodec.VERSION) return false
            val key = key() ?: return false
            val mine = state() ?: return false
            val sealed = WakanTvLinkCodec.sealMessage(WakanTvLinkMessage(WakanTvLinkTypes.TV_SYNC, me, encode(mine)), key, GROUP)
            val response =
                client.post("http://${endpoint.address}:${endpoint.port}${WakanTvLinkCodec.PATH}") {
                    contentType(ContentType.Application.Json)
                    setBody(WakanTvLinkCodec.json.encodeToString(WakanTvLinkSealed.serializer(), sealed))
                    timeout { requestTimeoutMillis = 20_000 }
                }
            if (response.status != HttpStatusCode.OK) return false
            val answer = WakanTvLinkCodec.json.decodeFromString(WakanTvLinkSealed.serializer(), response.bodyAsText())
            val both = WakanTvLinkCodec.openReply(answer, key)?.body?.let(::decode) ?: return false
            absorb(both)
            met(WakanTvLinkPeer(hello.id, hello.name))
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
    }

    private fun met(tv: WakanTvLinkPeer) = mutablePeers.update { it + (tv.id to WakanTvSyncPeer(tv.name, System.currentTimeMillis())) }

    private fun encode(state: WakanTvSyncState): JsonElement = WakanTvLinkCodec.json.encodeToJsonElement(WakanTvSyncState.serializer(), state)

    private fun decode(body: JsonElement): WakanTvSyncState? =
        runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanTvSyncState.serializer(), body) }.getOrNull()
}
