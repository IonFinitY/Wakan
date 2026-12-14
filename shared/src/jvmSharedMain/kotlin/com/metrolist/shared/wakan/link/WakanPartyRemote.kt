package com.metrolist.shared.wakan.link

import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.WakanPartyControl
import com.metrolist.shared.wakan.WakanPartyHandoff
import com.metrolist.shared.wakan.WakanPartyRemoteState
import com.metrolist.shared.wakan.WakanPlaylist
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** How handing the party to a TV went. */
sealed interface WakanPartyHandoffOutcome {
    data object Done : WakanPartyHandoffOutcome

    /** No party runs on the phone. */
    data object NoParty : WakanPartyHandoffOutcome

    /** The TV answered but could not play it: Wakan is not on its screen. */
    data object NotReady : WakanPartyHandoffOutcome

    data class Failed(
        val outcome: WakanTvLinkSendOutcome,
    ) : WakanPartyHandoffOutcome
}

/**
 * On a phone: the party it handed to a TV, seen and steered from the phone. The phone only sends what the TV's own
 * buttons would do; the TV plays the party alone, the phone off or not.
 */
object WakanPartyRemote {
    private const val POLL_OPEN_MS = 2_000L
    private const val POLL_CLOSED_MS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client: HttpClient by lazy { createHttpClient() }

    private val mutableTv =
        MutableStateFlow(Settings.shared.wakanPartyRemoteTv.takeIf { it.isNotBlank() }?.let(WakanTvLinkTrustStore::tv))

    /** The TV the phone's party runs on, or null. */
    val tv: StateFlow<WakanTvLinkPairedTv?> = mutableTv.asStateFlow()
    private val mutableState = MutableStateFlow<WakanPartyRemoteState?>(null)

    /** The party as the TV last told it. */
    val state: StateFlow<WakanPartyRemoteState?> = mutableState.asStateFlow()
    private val mutableReachable = MutableStateFlow(true)

    /** False while the TV does not answer (off, or the phone away from home). */
    val reachable: StateFlow<Boolean> = mutableReachable.asStateFlow()
    private val mutableOpen = MutableStateFlow(false)

    /** The remote's screen is shown. */
    val open: StateFlow<Boolean> = mutableOpen.asStateFlow()

    private var me: WakanTvLinkPeer? = null
    private var pollJob: Job? = null

    /** The platform tells who this phone is, and the remote of a party handed over before carries on. */
    fun attach(peer: WakanTvLinkPeer) {
        me = peer
        if (mutableTv.value != null) poll()
    }

    fun show() {
        if (mutableTv.value == null) return
        mutableOpen.value = true
        poll()
    }

    fun hide() {
        mutableOpen.value = false
        mutableAdding.value = false
        mutableBrowsing.value = null
    }

    private val mutableAdding = MutableStateFlow(false)

    /** The panel to add a song, from the phone's search or its playlists. */
    val adding: StateFlow<Boolean> = mutableAdding.asStateFlow()
    private val mutableBrowsing = MutableStateFlow<WakanPlaylist?>(null)

    /** The phone's playlist open in that panel. */
    val browsing: StateFlow<WakanPlaylist?> = mutableBrowsing.asStateFlow()

    fun openAdding(open: Boolean) {
        mutableAdding.value = open
        mutableBrowsing.value = null
    }

    fun browse(playlist: WakanPlaylist?) {
        mutableBrowsing.value = playlist
    }

    /** The back key: one level at a time, then the remote's screen closes; the party plays on. */
    fun back() {
        when {
            mutableBrowsing.value != null -> mutableBrowsing.value = null
            mutableAdding.value -> mutableAdding.value = false
            else -> hide()
        }
    }

    private fun endpoint(tv: WakanTvLinkPairedTv) = WakanTvLinkEndpoint(tv.address, tv.port)

    /** Hands the party playing on this phone to [tv]: once the TV plays it, the phone's music of before comes back, paused. */
    suspend fun handoff(
        tv: WakanTvLinkPairedTv,
        peer: WakanTvLinkPeer,
    ): WakanPartyHandoffOutcome {
        me = peer
        val handoff = WakanParty.handoff(peer.name) ?: return WakanPartyHandoffOutcome.NoParty
        val body = WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyHandoff.serializer(), handoff)
        return when (val answer = WakanTvLink.request(client, endpoint(tv), null, peer, WakanTvLinkTypes.PARTY_HANDOFF, body)) {
            is WakanTvLinkAnswer.Replied -> {
                val state = decodeState(answer.body)
                if (state?.running != true) return WakanPartyHandoffOutcome.NotReady
                WakanParty.leave(musicPaused = true)
                // The stored address may have just been updated by the request.
                mutableTv.value = WakanTvLinkTrustStore.tv(tv.tv.id) ?: tv
                Settings.shared.wakanPartyRemoteTv = tv.tv.id
                mutableState.value = state
                mutableReachable.value = true
                mutableOpen.value = true
                poll()
                WakanPartyHandoffOutcome.Done
            }

            is WakanTvLinkAnswer.Failed -> {
                WakanPartyHandoffOutcome.Failed(answer.outcome)
            }
        }
    }

    /** One press on the remote; the screen shows the TV's answer right away. */
    fun control(control: WakanPartyControl) {
        scope.launch {
            ask(WakanTvLinkTypes.PARTY_CONTROL, WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyControl.serializer(), control))
        }
    }

    /** Brings the party back to the phone, where it carries on; false when the TV does not answer. */
    suspend fun takeBack(): Boolean {
        val tv = mutableTv.value ?: return false
        val peer = me ?: return false
        val answer = WakanTvLink.request(client, endpoint(tv), null, peer, WakanTvLinkTypes.PARTY_TAKE_BACK, null)
        if (answer !is WakanTvLinkAnswer.Replied) return false
        val handoff =
            answer.body?.let { runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyHandoff.serializer(), it) }.getOrNull() }
        end()
        // The remote's screen closes now: the party starts again here apart from it, not cancelled with it.
        if (handoff != null) scope.launch { val _ = WakanParty.receive(handoff, guest = false) }
        return true
    }

    /** Stops the party on the TV. */
    fun stop() {
        control(WakanPartyControl(WakanPartyControl.Actions.STOP))
    }

    private fun end() {
        pollJob?.cancel()
        pollJob = null
        Settings.shared.wakanPartyRemoteTv = ""
        mutableTv.value = null
        mutableState.value = null
        hide()
    }

    private fun poll() {
        if (pollJob?.isActive == true) return
        pollJob =
            scope.launch {
                while (mutableTv.value != null) {
                    ask(WakanTvLinkTypes.PARTY_STATE, null)
                    delay(if (mutableOpen.value) POLL_OPEN_MS else POLL_CLOSED_MS)
                }
            }
    }

    private suspend fun ask(
        type: String,
        body: JsonElement?,
    ) {
        val tv = mutableTv.value ?: return
        val peer = me ?: return
        when (val answer = WakanTvLink.request(client, endpoint(tv), null, peer, type, body)) {
            is WakanTvLinkAnswer.Replied -> {
                mutableReachable.value = true
                val state = decodeState(answer.body) ?: return
                // Ended on the TV (its remote, or a party of its own): the phone's remote has nothing left to steer.
                if (!state.running) return end()
                mutableState.value = state
            }

            is WakanTvLinkAnswer.Failed -> {
                if (answer.outcome == WakanTvLinkSendOutcome.Forgotten) return end()
                mutableReachable.value = false
            }
        }
    }

    private fun decodeState(body: JsonElement?): WakanPartyRemoteState? =
        body?.let { runCatching { WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyRemoteState.serializer(), it) }.getOrNull() }
}
