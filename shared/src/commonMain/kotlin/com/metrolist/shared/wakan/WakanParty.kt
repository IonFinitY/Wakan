/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_party_genre_african
import com.metrolist.shared.generated.resources.wakan_party_genre_alternative
import com.metrolist.shared.generated.resources.wakan_party_genre_classical
import com.metrolist.shared.generated.resources.wakan_party_genre_country
import com.metrolist.shared.generated.resources.wakan_party_genre_dance
import com.metrolist.shared.generated.resources.wakan_party_genre_electro
import com.metrolist.shared.generated.resources.wakan_party_genre_jazz
import com.metrolist.shared.generated.resources.wakan_party_genre_kids
import com.metrolist.shared.generated.resources.wakan_party_genre_latin
import com.metrolist.shared.generated.resources.wakan_party_genre_metal
import com.metrolist.shared.generated.resources.wakan_party_genre_rap
import com.metrolist.shared.generated.resources.wakan_party_genre_reggae
import com.metrolist.shared.generated.resources.wakan_party_genre_rnb
import com.metrolist.shared.generated.resources.wakan_party_genre_rock
import com.metrolist.shared.generated.resources.wakan_party_kind_dance
import com.metrolist.shared.generated.resources.wakan_party_kind_dance_desc
import com.metrolist.shared.generated.resources.wakan_party_kind_games
import com.metrolist.shared.generated.resources.wakan_party_kind_games_desc
import com.metrolist.shared.generated.resources.wakan_party_kind_quiet
import com.metrolist.shared.generated.resources.wakan_party_kind_quiet_desc
import com.metrolist.shared.generated.resources.wakan_party_mix_mine
import com.metrolist.shared.generated.resources.wakan_party_mix_mine_desc
import com.metrolist.shared.generated.resources.wakan_party_mix_new
import com.metrolist.shared.generated.resources.wakan_party_mix_new_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_calm
import com.metrolist.shared.generated.resources.wakan_party_moment_calm_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_dance
import com.metrolist.shared.generated.resources.wakan_party_moment_dance_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_dinner
import com.metrolist.shared.generated.resources.wakan_party_moment_dinner_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_evening
import com.metrolist.shared.generated.resources.wakan_party_moment_evening_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_game_chill
import com.metrolist.shared.generated.resources.wakan_party_moment_game_chill_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_game_full
import com.metrolist.shared.generated.resources.wakan_party_moment_game_full_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_late
import com.metrolist.shared.generated.resources.wakan_party_moment_late_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_rising
import com.metrolist.shared.generated.resources.wakan_party_moment_rising_desc
import com.metrolist.shared.generated.resources.wakan_party_moment_welcome
import com.metrolist.shared.generated.resources.wakan_party_moment_welcome_desc
import com.metrolist.shared.generated.resources.wakan_party_title
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isNonMusicalVideo
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.playback.MusicQueueEntry
import com.metrolist.shared.playback.MusicQueueState
import com.metrolist.shared.playback.PlayerSession
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.SongLikeState
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The moments of an evening. Each steers YouTube Music's radio with its own moods (the radio's mood
 * filters, asked for by their playlist code) and prefers a tempo range when the tempo is known.
 *
 * The codes, as YouTube Music names its filter chips: mX Chill, mc Downbeat, mb Upbeat, md Romance,
 * me Party, mY Pump-up, mZ Workout, pY Popular. Only Chill and Downbeat stay calm whatever the seed:
 * Upbeat brings dance hits, and Romance from a dance song brings dance hits too.
 */
enum class WakanPartyMoment(
    val label: StringResource,
    val description: StringResource,
    val moods: List<String>,
    val bpm: IntRange?,
    /** A calm moment never takes a song at a dancing tempo, whatever the radio proposes. */
    val calm: Boolean = false,
) {
    // Chill and downbeat: calm but still in the chosen style.
    CALM(Res.string.wakan_party_moment_calm, Res.string.wakan_party_moment_calm_desc, listOf("mX", "mc"), 70..112, calm = true),

    // Upbeat and the hits everyone knows.
    RISING(Res.string.wakan_party_moment_rising, Res.string.wakan_party_moment_rising_desc, listOf("mb", "pY"), 95..124),

    // Party and pump-up.
    DANCE(Res.string.wakan_party_moment_dance, Res.string.wakan_party_moment_dance_desc, listOf("me", "mY"), 112..135),

    // Downbeat and chill: the slow and soft songs that end the night.
    LATE(Res.string.wakan_party_moment_late, Res.string.wakan_party_moment_late_desc, listOf("mc", "mX"), 60..112, calm = true),

    // A quiet evening: a good mood as the guests arrive, soft at the table, the well-known songs afterwards.
    WELCOME(Res.string.wakan_party_moment_welcome, Res.string.wakan_party_moment_welcome_desc, listOf("mb", "mX"), 80..120),
    DINNER(Res.string.wakan_party_moment_dinner, Res.string.wakan_party_moment_dinner_desc, listOf("mX", "mc"), 60..105, calm = true),
    EVENING(Res.string.wakan_party_moment_evening, Res.string.wakan_party_moment_evening_desc, listOf("pY", "mc"), 60..108, calm = true),

    // Friends playing games: a good mood that does not get in the way, or full energy.
    GAME_CHILL(Res.string.wakan_party_moment_game_chill, Res.string.wakan_party_moment_game_chill_desc, listOf("mX", "mb"), null),
    GAME_FULL(Res.string.wakan_party_moment_game_full, Res.string.wakan_party_moment_game_full_desc, listOf("mY", "mZ"), 115..160),
}

/**
 * The kind of evening: its own moments, and its own way of mixing. A dancing party blends songs
 * of close tempo so the dancing never breaks; a quiet evening fades slowly and cares about the mood
 * more than the tempo; friends playing games keep the energy with short blends.
 */
enum class WakanPartyKind(
    val label: StringResource,
    val description: StringResource,
    val moments: List<WakanPartyMoment>,
    /** The blend when a song plays to its end. */
    val crossfadeSeconds: Float,
    /** How much close tempos matter when choosing the next song. */
    val tempoWeight: Double,
    /** The blend when the DJ leaves a song early, or the host skips or plays a song now. */
    val blendMs: Long,
    /** Leaves this long before the end, past the fade-outs that empty a dance floor; null plays songs to their end. */
    val leaveBeforeEndMs: Long?,
    /** Never plays a song longer than this (extended mixes), so the energy keeps moving. */
    val longestPlayMs: Long?,
) {
    // Open-format party DJs play the best part of each song and bring the next one in strong.
    DANCE(
        Res.string.wakan_party_kind_dance,
        Res.string.wakan_party_kind_dance_desc,
        listOf(WakanPartyMoment.CALM, WakanPartyMoment.RISING, WakanPartyMoment.DANCE, WakanPartyMoment.LATE),
        crossfadeSeconds = 4f,
        tempoWeight = 1.0,
        blendMs = 4_000L,
        leaveBeforeEndMs = 15_000L,
        longestPlayMs = 225_000L,
    ),

    // Dinner and lounge DJs let every song play whole and fade slowly: nothing sudden.
    QUIET(
        Res.string.wakan_party_kind_quiet,
        Res.string.wakan_party_kind_quiet_desc,
        listOf(WakanPartyMoment.WELCOME, WakanPartyMoment.DINNER, WakanPartyMoment.EVENING),
        crossfadeSeconds = 10f,
        tempoWeight = 0.4,
        blendMs = 8_000L,
        leaveBeforeEndMs = null,
        longestPlayMs = null,
    ),

    // Short, dry blends that keep the energy while friends play.
    GAMES(
        Res.string.wakan_party_kind_games,
        Res.string.wakan_party_kind_games_desc,
        listOf(WakanPartyMoment.GAME_CHILL, WakanPartyMoment.GAME_FULL),
        crossfadeSeconds = 3f,
        tempoWeight = 0.6,
        blendMs = 3_000L,
        leaveBeforeEndMs = 10_000L,
        longestPlayMs = 210_000L,
    ),
}

/** The host's playlist the DJ starts from. */
data class WakanPartyPlaylist(
    val id: String,
    val title: String,
)

/** How the DJ uses the host's playlist. */
enum class WakanPartyMix(
    val label: StringResource,
    val description: StringResource,
) {
    // One of the host's songs, then a discovery of the same style: never the same evening twice.
    MINE_AND_NEW(Res.string.wakan_party_mix_new, Res.string.wakan_party_mix_new_desc),

    // Only the host's songs, in an order that flows; once all have played, the DJ carries on in their style.
    MINE_ONLY(Res.string.wakan_party_mix_mine, Res.string.wakan_party_mix_mine_desc),
}

/** What the party needs from the platform's player. */
interface WakanPartyDeck {
    val session: PlayerSession

    /** Replaces the queue with [songs] and plays them, from the one at [startIndex]. */
    fun start(
        songs: List<SongItem>,
        title: String,
        startIndex: Int = 0,
    )

    /** A passing fade on top of the user's volume (1 = their volume). */
    fun setGain(gain: Float)

    /** Blends into the next song now, over [blendMs]; false when the player cannot yet. */
    fun blendNow(blendMs: Long): Boolean = false

    /** Whether [blendNow] can ever blend; without it the DJ leaves a song with a fade of the volume. */
    val blends: Boolean get() = false

    /** A line in the app's diagnostic log. */
    fun log(line: String) {}

    /** Gets [song] ready ahead of its turn (best effort, in the background). */
    fun prepare(song: SongItem)

    /** The party mode starts or stops: the platform may route the speaker and the headphones apart. */
    fun onActiveChanged(active: Boolean)

    /** The party ends with no music of before to give back: its last song stops (paused by default). */
    fun endWithoutMusic() {
        if (session.isPlaying.value) session.togglePlayPause()
    }
}

/** What the headphones pre-listen plays, apart from the party. */
data class WakanPreviewState(
    val song: SongItem? = null,
    /** The plugged headphones' name, or null when there are none to pre-listen in. */
    val headphones: String? = null,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val failed: Boolean = false,
    /** Why it failed, to say it in a few words. */
    val problem: WakanPreviewProblem? = null,
    /** It plays, but the headphones' volume is at zero. */
    val headphonesSilent: Boolean = false,
)

/** Why the pre-listen cannot be heard. */
enum class WakanPreviewProblem {
    /** The song could not be fetched. */
    NO_FILE,

    /** The song's file would not play. */
    CANNOT_PLAY,

    /** The phone would not send the pre-listen to the headphones. */
    NOT_IN_HEADPHONES,
}

/** The headphones pre-listen: a second player that only ever plays in the headphones. */
interface WakanPartyPreview {
    val state: StateFlow<WakanPreviewState>

    fun play(song: SongItem)

    fun toggle()

    fun seekTo(positionMs: Long)

    fun stop()
}

/**
 * Party mode: a DJ that keeps the queue a few songs ahead in the chosen style and moment, with clean
 * fades between songs, and lets the host put a song next or play it now without breaking the party.
 */
object WakanParty {
    /** Songs the DJ keeps queued after the one playing. */
    private const val AHEAD = 3
    private const val FADE_OUT_MS = 2_500L
    private const val RESTORE_SEEK_TRIES = 4
    private const val RESTORE_SEEK_CHECK_MS = 700L
    private const val RESTORE_SEEK_SLACK_MS = 3_000L
    private const val NEXT_WAIT_MS = 10_000L
    private const val RESTORE_PAUSE_SETTLE_MS = 300L
    private const val SHORTLIST = 8
    private const val SUGGESTIONS = 12
    private const val MIN_SECONDS = 90L
    private const val MAX_SECONDS = 9 * 60L
    private const val MAX_CHECKED = 40

    // Where dance pop and house sit: never a calm song, whatever Deezer's half-tempo says. Ballads
    // Deezer reads at 110-117 (lovely, Summertime Sadness, Someone You Loved) stay below it.
    private val DANCING_BPM = 118.0..135.0
    private const val MIN_PLAY_MS = 75_000L

    // What a handed-over party takes along of the phone's playlists, and what a phone's remote shows coming.
    private const val HANDOFF_PLAYLISTS = 40
    private const val HANDOFF_SONGS = 400
    private const val HANDOFF_FETCHES = 4
    private const val REMOTE_UPCOMING = 20

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val mutableOpen = MutableStateFlow(false)
    val open: StateFlow<Boolean> = mutableOpen.asStateFlow()
    private val mutableRunning = MutableStateFlow(false)
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()
    private val mutableKind = MutableStateFlow(WakanPartyKind.DANCE)
    val kind: StateFlow<WakanPartyKind> = mutableKind.asStateFlow()
    private val mutableMoment = MutableStateFlow(WakanPartyMoment.CALM)
    val moment: StateFlow<WakanPartyMoment> = mutableMoment.asStateFlow()
    private val mutableSeed = MutableStateFlow<SongItem?>(null)
    val seed: StateFlow<SongItem?> = mutableSeed.asStateFlow()

    private val mutablePlaylist =
        MutableStateFlow(
            Settings.shared.wakanPartyPlaylist
                .split('\t', limit = 2)
                .takeIf { it.size == 2 && it[0].isNotBlank() }
                ?.let { WakanPartyPlaylist(it[0], it[1]) },
        )

    /** The host's playlist the DJ starts from, or null to start from one song. */
    val playlist: StateFlow<WakanPartyPlaylist?> = mutablePlaylist.asStateFlow()
    private val mutableMix =
        MutableStateFlow(WakanPartyMix.entries.firstOrNull { it.name == Settings.shared.wakanPartyMix } ?: WakanPartyMix.MINE_AND_NEW)
    val mix: StateFlow<WakanPartyMix> = mutableMix.asStateFlow()

    private val mutableFailedPlaylist = MutableStateFlow<String?>(null)

    /** The id of the last playlist that could not be read, or has no song the DJ can play. */
    val failedPlaylist: StateFlow<String?> = mutableFailedPlaylist.asStateFlow()

    /** The songs of the host's playlist, playable ones only. */
    private var mine: List<SongItem> = emptyList()
    private var mineIds: Set<String> = emptySet()

    /** Whether the last song the DJ picked was one of the host's: with discoveries, the next one is not. */
    private var lastWasMine = false
    private val playlistCache = mutableMapOf<String, List<SongItem>>()
    private var playlistsCache: List<WakanPlaylist>? = null
    private val mutableBusy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()
    private val mutableSuggestions = MutableStateFlow<List<SongItem>>(emptyList())

    /** Songs that go well after the one playing, best first. */
    val suggestions: StateFlow<List<SongItem>> = mutableSuggestions.asStateFlow()
    private val mutableLocked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = mutableLocked.asStateFlow()

    var deck: WakanPartyDeck? = null
    var preview: WakanPartyPreview? = null

    private val played = mutableSetOf<String>()
    private val playedTitles = mutableSetOf<String>()
    private val dropped = mutableSetOf<String>()

    // « Je n'aime pas » during a party, by id and by title: the same song comes back under other ids and artists
    // (« James Brown » and « James Brown & The Famous Flames »), and the app's own dislikes only know the id.
    private val refusedIds = mutableSetOf<String>()
    private val refusedTitles = mutableSetOf<String>()

    private fun refused(song: SongItem) =
        song.id in refusedIds || titleKey(song) in refusedTitles || SongLikeState.isDisliked(song.id)

    /** Songs the DJ chose itself: it may swap them for others; the host's own songs stay. */
    private val chosenByDj = mutableSetOf<String>()
    private val radioCache = mutableMapOf<String, List<SongItem>>()
    private val topUpLock = Mutex()
    private var loopJob: Job? = null
    private var suggestionsJob: Job? = null
    private var mixJob: Job? = null
    private var startJob: Job? = null
    private var transitionJob: Job? = null

    fun enter() {
        mutableOpen.value = true
    }

    /**
     * Leaves the party screen: the DJ stops adding songs, the music goes on as a plain queue. [musicPaused]: the
     * party went on elsewhere, and the music of before comes back paused.
     */
    fun leave(musicPaused: Boolean = false) {
        stopRestore()
        startJob?.cancel()
        startJob = null
        mutableBusy.value = false
        val wasRunning = mutableRunning.value
        stopDj()
        preview?.stop()
        mutableEditing.value = false
        if (wasRunning) restoreMusic(musicPaused)
        mutableGuest.value = null
        mutableLocked.value = false
        mutableLeaveAsked.value = false
        mutableSearchOpen.value = false
        mutableBrowseOpen.value = false
        mutablePickingPlaylist.value = false
        mutableOpen.value = false
        // The next party reads the host's playlists again: they may have changed meanwhile.
        playlistsCache = null
        playlistCache.clear()
    }

    /** The music list playing before the party, given back when the party ends. */
    private class MusicBefore(
        val songs: List<SongItem>,
        val index: Int,
        val title: String?,
        val positionMs: Long,
        val wasPlaying: Boolean,
    )

    private var musicBefore: MusicBefore? = null

    private fun keepMusicBefore(session: PlayerSession) {
        val queue = session.queueState.value
        // Just after the app opened, the list of last time is only shown, not loaded in the player yet: it is kept as shown.
        val loaded = queue.entries.isNotEmpty()
        val songs = if (loaded) queue.entries.map { it.song } else session.queueSongs.value
        val index = if (loaded) queue.currentIndex else session.currentMediaItemIndex.value
        musicBefore =
            if (songs.isEmpty()) {
                null
            } else {
                MusicBefore(
                    songs,
                    index.coerceIn(songs.indices),
                    session.queueTitle.value,
                    session.currentPositionMs(),
                    session.wantsPlaybackState.value,
                )
            }
    }

    /** Back to the list of before, at the song and the place it was left; nothing before: the party's music stops. */
    private fun restoreMusic(paused: Boolean = false) {
        val deck = deck ?: return
        val before = musicBefore
        musicBefore = null
        val session = deck.session
        if (before == null) {
            deck.endWithoutMusic()
            return
        }
        restoreJob?.cancel()
        restoreJob =
            scope.launch {
                // Back paused: the player plays what it is given, so not a note of it may be heard until it is paused.
                val silent = paused || !before.wasPlaying
                val songId = before.songs[before.index].id

                fun stillOurs() = session.queueState.value.let { it.entries.getOrNull(it.currentIndex)?.song?.id == songId }
                try {
                    if (silent) deck.setGain(0f)
                    val partyQueue = session.queueState.value
                    deck.start(before.songs, before.title.orEmpty(), before.index)
                    // The party's list is still the one shown for a moment, and when the party played that same song
                    // its length already reads: a seek sent then lands on the party's player, and the song of before
                    // starts over from 0:00. So it waits for the list of before to be in, and its song to be loaded.
                    withTimeoutOrNull(5_000) { session.queueState.first { it != partyQueue } }
                    withTimeoutOrNull(15_000) { session.queueState.first { stillOurs() } } ?: return@launch
                    coroutineScope {
                        // Another song or list played meanwhile, from anywhere in the app, is left alone.
                        val watch =
                            launch {
                                while (true) {
                                    session.queueState.first { !stillOurs() }
                                    delay(RESTORE_PAUSE_SETTLE_MS)
                                    if (!stillOurs()) this@coroutineScope.cancel()
                                }
                            }
                        withTimeoutOrNull(15_000) {
                            if (before.positionMs <= 0) return@withTimeoutOrNull
                            // A seek made while the song still loads can be dropped: made again until the place holds.
                            repeat(RESTORE_SEEK_TRIES) {
                                session.isPlaybackLoading.first { !it }
                                session.duration.first { it > 0 }
                                session.seekTo(before.positionMs)
                                delay(RESTORE_SEEK_CHECK_MS)
                                if (session.currentPositionMs() >= before.positionMs - RESTORE_SEEK_SLACK_MS) return@withTimeoutOrNull
                            }
                        }
                        if (silent) {
                            // Paused before the party, it comes back paused: the player asked to play while it loaded.
                            withTimeoutOrNull(5_000) { session.wantsPlaybackState.first { it } }
                            if (session.wantsPlaybackState.value) session.togglePlayPause()
                            // The volume comes back only once nothing plays any more, and the place played meanwhile
                            // is undone.
                            withTimeoutOrNull(5_000) { session.isPlaying.first { !it } }
                            delay(RESTORE_PAUSE_SETTLE_MS)
                            if (before.positionMs > 0 && !session.isPlaying.value) session.seekTo(before.positionMs)
                        }
                        watch.cancel()
                    }
                } finally {
                    if (silent) deck.setGain(1f)
                    if (restoreJob === coroutineContext[Job]) restoreJob = null
                }
            }
    }

    /** The music of before coming back after a party; stopped by any new party or song played from it. */
    private var restoreJob: Job? = null

    private fun stopRestore() {
        restoreJob?.cancel()
        restoreJob = null
    }

    private val mutableEditing = MutableStateFlow(false)

    /** The evening's choices shown again during the party, to change the kind, the moment or the style. */
    val editing: StateFlow<Boolean> = mutableEditing.asStateFlow()

    fun editEvening(edit: Boolean) {
        // The choices show again with the playlists' list closed.
        mutablePickingPlaylist.value = false
        mutableEditing.value = edit && mutableRunning.value
    }

    /** The host moves a coming song: [fromKey] takes the place of [toKey]. */
    fun moveUpcoming(
        fromKey: Long,
        toKey: Long,
    ) {
        val session = deck?.session ?: return
        val keys =
            session.queueState.value.entries
                .map { it.key }
                .toMutableList()
        val from = keys.indexOf(fromKey)
        val to = keys.indexOf(toKey)
        if (from < 0 || to < 0 || from == to) return
        keys.add(to, keys.removeAt(from))
        session.reorderQueueEntries(keys)
    }

    private val mutableLeaveAsked = MutableStateFlow(false)

    /** The back key asks before leaving, so a guest's tap cannot end the party. */
    val leaveAsked: StateFlow<Boolean> = mutableLeaveAsked.asStateFlow()

    fun askLeave(asked: Boolean = true) {
        // Back from the search, or from the evening's choices, returns to the party first.
        if (asked && mutableSearchOpen.value) return openSearch(false)
        if (asked && mutableBrowsing.value != null) return browse(null)
        if (asked && mutableBrowseOpen.value) return openBrowse(false)
        if (asked && mutablePickingPlaylist.value) return pickPlaylist(false)
        if (asked && mutableEditing.value) return editEvening(false)
        mutableLeaveAsked.value = asked && !mutableLocked.value
    }

    private val mutableSearchOpen = MutableStateFlow(false)
    val searchOpen: StateFlow<Boolean> = mutableSearchOpen.asStateFlow()

    /** The host's last search, kept while they go back to the party and return to it. */
    var lastQuery = ""
    var lastResults: List<SongItem>? = null

    fun openSearch(open: Boolean) {
        mutableSearchOpen.value = open
    }

    private val mutableBrowseOpen = MutableStateFlow(false)

    /** The host's playlists, open to add their songs to the party. */
    val browseOpen: StateFlow<Boolean> = mutableBrowseOpen.asStateFlow()

    fun openBrowse(open: Boolean) {
        mutableBrowseOpen.value = open
        mutableBrowsing.value = null
    }

    private val mutablePickingPlaylist = MutableStateFlow(false)

    /** The host's playlists listed among the evening's choices, to pick the evening's own: back closes the list first. */
    val pickingPlaylist: StateFlow<Boolean> = mutablePickingPlaylist.asStateFlow()

    fun pickPlaylist(picking: Boolean) {
        mutablePickingPlaylist.value = picking
    }

    private val mutableBrowsing = MutableStateFlow<WakanPlaylist?>(null)

    /** The playlist open in "From my playlists": back closes it before the panel. */
    val browsing: StateFlow<WakanPlaylist?> = mutableBrowsing.asStateFlow()

    fun browse(playlist: WakanPlaylist?) {
        mutableBrowsing.value = playlist
    }

    fun setLocked(locked: Boolean) {
        mutableLocked.value = locked
    }

    /**
     * Starts the DJ from [seed]: the style to stay in. When [seed] is playing now, it plays on. With the
     * host's [playlist], the DJ draws from its songs as [mix] says, and opens with one of them when there
     * is no [seed]. Changed during the party, the song playing plays on and a new [seed] comes next.
     */
    fun start(
        seed: SongItem?,
        kind: WakanPartyKind,
        moment: WakanPartyMoment,
        playlist: WakanPartyPlaylist? = null,
        mix: WakanPartyMix = WakanPartyMix.MINE_AND_NEW,
    ) {
        val deck = deck ?: return
        stopRestore()
        startJob?.cancel()
        mutableBusy.value = true
        startJob =
            scope.launch {
                try {
                    val restarting = mutableRunning.value
                    val session = deck.session
                    // Nothing changes until the evening has its opening song: a playlist that cannot be read
                    // leaves the party as it was.
                    val songs = playlist?.let { playlistSongs(it.id) }.orEmpty()
                    val failed = playlist != null && songs.isEmpty()
                    mutableFailedPlaylist.value = playlist?.id?.takeIf { failed }
                    if (failed && seed == null) return@launch
                    // Changed during the party, the songs already played stay out of the opening too.
                    val notAgain = if (restarting) played + dropped else emptySet()
                    val playing = session.currentSong.value?.takeIf { restarting }
                    val opening =
                        seed ?: playing
                            ?: rankMine(null, notAgain, emptySet(), from = songs, moment = moment, tempoWeight = kind.tempoWeight)
                                .firstOrNull()
                            ?: return@launch
                    mine = songs
                    mineIds = songs.mapTo(mutableSetOf()) { it.id }
                    lastWasMine = opening.id in mineIds
                    mutablePlaylist.value = playlist
                    mutableMix.value = mix
                    Settings.shared.wakanPartyPlaylist = playlist?.let { "${it.id}\t${it.title}" }.orEmpty()
                    Settings.shared.wakanPartyMix = mix.name
                    mutableMoment.value = moment
                    if (!restarting) keepMusicBefore(session)
                    // The party's speaker is kept: giving it up and back built the song's track twice (a gap, and
                    // a moment on the phone's own choice, the host's headphones).
                    stopDj(keepOutput = true)
                    // Changed during the party: the songs already played are still not played again.
                    if (!restarting) {
                        played.clear()
                        playedTitles.clear()
                        dropped.clear()
                        chosenByDj.clear()
                    }
                    mutableEditing.value = false
                    mutableSeed.value = opening
                    mutableKind.value = kind
                    if (Settings.shared.wakanPartySavedCrossfade.isEmpty()) {
                        Settings.shared.wakanPartySavedCrossfade =
                            "${Settings.shared.crossfadeEnabled},${Settings.shared.crossfadeDuration}"
                    }
                    Settings.shared.crossfadeEnabled = true
                    Settings.shared.crossfadeDuration = kind.crossfadeSeconds
                    deck.onActiveChanged(true)
                    // Running from here on keeps the app's own recommendations out of the new queue.
                    mutableRunning.value = true
                    val current = session.currentSong.value
                    when {
                        restarting && current != null -> {
                            // The DJ's songs make way for ones of the new choices; the host's own stay.
                            dropDjSongsAfter(session, session.queueState.value.currentIndex)
                            if (opening.id != current.id) putNext(session, opening)
                        }

                        current?.id == opening.id -> {
                            // Keeps what plays and lets the DJ write what follows. After the app was reopened, the
                            // player only comes back with playback, so the list is cleared once it is there.
                            if (!session.isPlaying.value) session.togglePlayPause()
                            withTimeoutOrNull(15_000) {
                                session.isConnected.first { it }
                                session.queueState.first { queue ->
                                    queue.entries
                                        .getOrNull(queue.currentIndex)
                                        ?.song
                                        ?.id == opening.id
                                }
                            }
                            session.queueState.value.let { queue ->
                                val after =
                                    queue.entries
                                        .drop(queue.currentIndex + 1)
                                        .map { it.key }
                                        .toSet()
                                if (after.isNotEmpty()) session.removeQueueEntries(after)
                            }
                        }

                        else -> {
                            // The song the host picked opens the evening; the DJ carries on in its style.
                            deck.start(listOf(opening), getString(Res.string.wakan_party_title))
                        }
                    }
                    mutableRunning.value = true
                    runDj(deck)
                } finally {
                    // A start replaced by a newer one, or ended by leaving, leaves the busy state to them.
                    if (startJob === coroutineContext[Job]) {
                        startJob = null
                        mutableBusy.value = false
                    }
                }
            }
    }

    private val mutableGuest = MutableStateFlow<String?>(null)

    /**
     * On a TV running a party a phone handed over: the phone's name. "From my playlists" then shows the phone's
     * playlists, which came with the party, not the TV account's.
     */
    val guest: StateFlow<String?> = mutableGuest.asStateFlow()

    /** On the phone: the party as it is now, with the phone's playlists and their songs, for a TV to carry on alone. */
    suspend fun handoff(phone: String): WakanPartyHandoff? {
        val session = deck?.session ?: return null
        if (!mutableRunning.value) return null
        val queue = session.queueState.value
        val current = queue.entries.getOrNull(queue.currentIndex)?.song ?: return null
        val chosen = mutablePlaylist.value
        val gate = Semaphore(HANDOFF_FETCHES)
        val lists =
            coroutineScope {
                playlists().take(HANDOFF_PLAYLISTS).map { list ->
                    async {
                        val songs = gate.withPermit { playlistSongs(list.id) }
                        WakanPartyHandoffPlaylist(list.id, list.title, list.thumbnail, songs.take(HANDOFF_SONGS).map { it.forTransfer() })
                    }
                }.awaitAll()
            }
        return WakanPartyHandoff(
            kind = mutableKind.value.name,
            moment = mutableMoment.value.name,
            mix = mutableMix.value.name,
            playlist = chosen?.let { WakanPartyHandoffPlaylist(it.id, it.title) },
            mine = mine.map { it.forTransfer() },
            played = played.toList(),
            playedTitles = playedTitles.toList(),
            dropped = dropped.toList(),
            chosenByDj = chosenByDj.toList(),
            avoidedGenres = mutableAvoidedGenres.value.toList(),
            current = current.forTransfer(),
            positionMs = session.currentPositionMs(),
            playing = session.wantsPlaybackState.value,
            upcoming = queue.entries.drop(queue.currentIndex + 1).map { it.song.forTransfer() },
            playlists = lists.filter { it.songs.isNotEmpty() },
            phone = phone,
        )
    }

    /**
     * Carries on a party handed over by another device, from where it was, without reading any playlist with this
     * device's account. [guest]: the playlists are another device's, named so on the screen. False when this
     * device's player is not there to play it.
     */
    suspend fun receive(
        handoff: WakanPartyHandoff,
        guest: Boolean = true,
    ): Boolean {
        val songs = listOfNotNull(handoff.current) + handoff.upcoming
        if (songs.isEmpty()) return false
        enter()
        // The party's screen gives the player: it comes as soon as the screen is shown.
        val deck =
            withTimeoutOrNull(10_000) {
                var found = this@WakanParty.deck
                while (found == null) {
                    delay(100)
                    found = this@WakanParty.deck
                }
                found
            } ?: return false
        stopRestore()
        startJob?.cancel()
        startJob = null
        val session = deck.session
        if (!mutableRunning.value) keepMusicBefore(session)
        stopDj()
        mutableEditing.value = false
        mutableLeaveAsked.value = false
        mutableSearchOpen.value = false
        mutableBrowseOpen.value = false
        played.clear()
        played += handoff.played
        playedTitles.clear()
        playedTitles += handoff.playedTitles
        dropped.clear()
        dropped += handoff.dropped
        chosenByDj.clear()
        chosenByDj += handoff.chosenByDj
        mine = handoff.mine
        mineIds = mine.mapTo(mutableSetOf()) { it.id }
        lastWasMine = handoff.current?.id in mineIds
        // Kept for this party only: the next one starts from this device's own choices.
        mutablePlaylist.value = handoff.playlist?.let { WakanPartyPlaylist(it.id, it.title) }
        WakanPartyMix.entries.firstOrNull { it.name == handoff.mix }?.let { mutableMix.value = it }
        WakanPartyMoment.entries.firstOrNull { it.name == handoff.moment }?.let { mutableMoment.value = it }
        val kind = WakanPartyKind.entries.firstOrNull { it.name == handoff.kind } ?: mutableKind.value
        mutableKind.value = kind
        mutableAvoidedGenres.value = handoff.avoidedGenres.toSet()
        playlistCache.clear()
        handoff.playlists.forEach { playlistCache[it.id] = it.songs }
        handoff.playlist?.let { playlistCache[it.id] = handoff.mine }
        playlistsCache =
            if (guest) handoff.playlists.map { WakanPlaylist(it.id, it.title, it.thumbnail, countText = null, metadata = null) } else null
        mutableGuest.value = handoff.phone.takeIf { guest }
        mutableSeed.value = handoff.current
        if (Settings.shared.wakanPartySavedCrossfade.isEmpty()) {
            Settings.shared.wakanPartySavedCrossfade = "${Settings.shared.crossfadeEnabled},${Settings.shared.crossfadeDuration}"
        }
        Settings.shared.crossfadeEnabled = true
        Settings.shared.crossfadeDuration = kind.crossfadeSeconds
        deck.onActiveChanged(true)
        mutableRunning.value = true
        deck.start(songs, getString(Res.string.wakan_party_title))
        val first = songs.first().id
        val loaded =
            withTimeoutOrNull(15_000) {
                session.queueState.first { queue -> queue.entries.getOrNull(queue.currentIndex)?.song?.id == first }
                session.duration.first { it > 0 }
            }
        if (loaded != null && handoff.positionMs > 0) session.seekTo(handoff.positionMs)
        if (!handoff.playing) {
            withTimeoutOrNull(5_000) { session.wantsPlaybackState.first { it } }
            if (session.wantsPlaybackState.value) session.togglePlayPause()
        }
        runDj(deck)
        return true
    }

    /** On a TV: the party as a phone's remote shows it; not running when there is none. */
    fun remoteState(): WakanPartyRemoteState {
        val session = deck?.session
        if (!mutableRunning.value || session == null) return WakanPartyRemoteState(running = false)
        val queue = session.queueState.value
        return WakanPartyRemoteState(
            running = true,
            kind = mutableKind.value.name,
            moment = mutableMoment.value.name,
            current = queue.entries.getOrNull(queue.currentIndex)?.let { WakanPartyRemoteEntry(it.key, it.song.forTransfer()) },
            positionMs = session.currentPositionMs(),
            durationMs = session.duration.value,
            playing = session.wantsPlaybackState.value,
            upcoming =
                queue.entries
                    .drop(queue.currentIndex + 1)
                    .take(REMOTE_UPCOMING)
                    .map { WakanPartyRemoteEntry(it.key, it.song.forTransfer()) },
        )
    }

    /** On a TV: a phone's remote acts as the TV's own buttons would. False when there is no party to act on. */
    fun control(control: WakanPartyControl): Boolean {
        val session = deck?.session ?: return false
        if (!mutableRunning.value) return false
        val entry = control.key?.let { key -> session.queueState.value.entries.firstOrNull { it.key == key } }
        when (control.action) {
            WakanPartyControl.Actions.SKIP -> skip()
            WakanPartyControl.Actions.PLAY_NOW -> playNow(control.song ?: return false)
            WakanPartyControl.Actions.PLAY_NEXT -> playNext(control.song ?: return false)
            WakanPartyControl.Actions.ADD_TO_END -> addToEnd(control.song ?: return false)
            WakanPartyControl.Actions.MOVE -> moveUpcoming(control.key ?: return false, control.toKey ?: return false)
            WakanPartyControl.Actions.MOMENT -> setMoment(WakanPartyMoment.entries.firstOrNull { it.name == control.moment } ?: return false)
            WakanPartyControl.Actions.PAUSE -> if (session.wantsPlaybackState.value) session.togglePlayPause()
            WakanPartyControl.Actions.RESUME -> if (!session.wantsPlaybackState.value) session.togglePlayPause()
            WakanPartyControl.Actions.DISLIKE -> dislike(entry ?: return false)
            WakanPartyControl.Actions.REMOVE -> remove(entry ?: return false)
            WakanPartyControl.Actions.STOP -> leave()
            else -> return false
        }
        return true
    }

    /** Changes the moment: the songs the DJ had lined up make way for ones of the new moment. */
    fun setMoment(moment: WakanPartyMoment) {
        if (mutableMoment.value == moment) return
        mutableMoment.value = moment
        if (!mutableRunning.value) return
        val session = deck?.session ?: return
        scope.launch { dropDjSongsAfter(session, session.queueState.value.currentIndex) }
    }

    /** "Play next": the host's song goes right after this one, and the DJ carries on from it. */
    fun playNext(song: SongItem) {
        val session = deck?.session ?: return
        scope.launch { putNext(session, song) }
    }

    /** "At the end of the list": after the songs already coming; the DJ then carries on from it. */
    fun addToEnd(song: SongItem) {
        val deck = deck ?: return
        chosenByDj -= song.id
        dropped -= song.id
        deck.session.addToQueue(song)
        deck.prepare(song)
    }

    /** "Play now": the host's song comes in after a fade, never a hard cut. */
    fun playNow(song: SongItem) {
        val deck = deck ?: return
        stopRestore()
        scope.launch {
            if (putNext(deck.session, song)) transition { fadeToNext(deck) }
        }
    }

    /**
     * "I don't like it": the whole app remembers it and never suggests it again. A coming song makes way
     * for another; the song playing fades into the next one.
     */
    fun dislike(entry: MusicQueueEntry) {
        val deck = deck ?: return
        val session = deck.session
        if (!SongLikeState.isDisliked(entry.song.id)) session.toggleDislike(entry.song)
        refusedIds += entry.song.id
        refusedTitles += titleKey(entry.song)
        if (entry.key == session.currentQueueEntry()?.key) skip() else remove(entry)
        // Another version of it already lined up goes too.
        val queue = session.queueState.value
        val again =
            queue.entries
                .drop(queue.currentIndex + 1)
                .filter { it.key != entry.key && it.song.id in chosenByDj && refused(it.song) }
                .map { it.key }
                .toSet()
        if (again.isNotEmpty()) session.removeQueueEntries(again)
    }

    private val mutableSkipPending = MutableStateFlow(false)

    /** « Passer » pressed before the DJ had a next song: it is kept, and the song changes as soon as one is there. */
    val skipPending: StateFlow<Boolean> = mutableSkipPending.asStateFlow()

    private var pendingSkipJob: Job? = null

    /** Skips the song playing, with a fade; with nothing lined up yet, as soon as the DJ has the next one. */
    fun skip() {
        val deck = deck ?: return
        val session = deck.session
        if (hasNext(session)) {
            transition { fadeToNext(deck) }
            return
        }
        if (pendingSkipJob?.isActive == true) return
        val leaving = session.currentQueueEntry()?.key
        mutableSkipPending.value = true
        pendingSkipJob =
            scope.launch {
                try {
                    // The song plays on at its volume meanwhile; once it has changed by itself, the press is done.
                    val queue = session.queueState.first { hasNext(it) || it.entries.getOrNull(it.currentIndex)?.key != leaving }
                    if (queue.entries.getOrNull(queue.currentIndex)?.key == leaving) transition { fadeToNext(deck) }
                } finally {
                    mutableSkipPending.value = false
                }
            }
    }

    /** One song change at a time: a skip during a fade-out would skip the song coming in too. */
    private fun transition(change: suspend () -> Unit) {
        if (transitionJob?.isActive == true) return
        transitionJob = scope.launch { change() }
    }

    private val mutableAvoidedGenres =
        MutableStateFlow(
            Settings.shared.wakanPartyAvoidGenres
                .split(',')
                .mapNotNull { it.trim().toIntOrNull() }
                .toSet(),
        )

    /** Deezer genre ids the DJ never picks; the host's own choices always play. */
    val avoidedGenres: StateFlow<Set<Int>> = mutableAvoidedGenres.asStateFlow()

    fun setAvoided(
        genre: WakanPartyGenre,
        avoided: Boolean,
    ) {
        val genres = if (avoided) mutableAvoidedGenres.value + genre.deezerId else mutableAvoidedGenres.value - genre.deezerId
        mutableAvoidedGenres.value = genres
        Settings.shared.wakanPartyAvoidGenres = genres.joinToString(",")
        if (!avoided || !mutableRunning.value) return
        val deck = deck ?: return
        scope.launch {
            // What the DJ had lined up in that style goes, and the top-up finds others.
            val queue = deck.session.queueState.value
            val gone =
                queue.entries
                    .drop(queue.currentIndex + 1)
                    .filter { it.song.id in chosenByDj && genre.deezerId in WakanTrackInfo.of(it.song).genres }
                    .map { it.key }
                    .toSet()
            if (gone.isNotEmpty()) deck.session.removeQueueEntries(gone)
        }
    }

    private val mutableReplacing = MutableStateFlow<Set<Long>>(emptySet())

    /** Coming songs the DJ is finding another one for. */
    val replacing: StateFlow<Set<Long>> = mutableReplacing.asStateFlow()

    /** "Not this one": the DJ puts another song of the same style in its place, and never picks it again. */
    fun remove(entry: MusicQueueEntry) {
        val deck = deck ?: return
        val session = deck.session
        if (entry.key in mutableReplacing.value) return
        dropped += entry.song.id
        mutableReplacing.value += entry.key
        scope.launch {
            try {
                // Holding the top-up keeps it from filling the gap at the end while the new song is found.
                topUpLock.withLock {
                    val queue = session.queueState.value
                    val index = queue.entries.indexOfFirst { it.key == entry.key }
                    if (index <= queue.currentIndex) return@withLock
                    val previous = queue.entries[index - 1].song
                    val lined = queue.entries.drop(queue.currentIndex).map { it.song }
                    val around = queue.entries.subList(maxOf(0, index - 2), minOf(queue.entries.size, index + 2)).map { it.song }
                    val pick =
                        rank(
                            previous,
                            played + dropped + lined.map { it.id },
                            around.filter { it.id != entry.song.id }.flatMap { song -> song.artists.map { it.name.lowercase() } }.toSet(),
                            titles = lined.map(::titleKey).toSet(),
                        ).firstOrNull()
                    session.removeQueueEntry(entry.key)
                    if (pick == null) return@withLock
                    chosenByDj += pick.id
                    session.addToQueue(pick)
                    val state =
                        withTimeoutOrNull(5_000) { session.queueState.first { state -> state.entries.any { it.song.id == pick.id } } }
                            ?: return@withLock
                    val added = state.entries.last { it.song.id == pick.id }
                    state.entries
                        .getOrNull(index)
                        ?.takeIf { it.key != added.key }
                        ?.let { session.moveQueueEntry(added.key, it.key) }
                    deck.prepare(pick)
                }
            } finally {
                mutableReplacing.value -= entry.key
            }
        }
    }

    suspend fun search(query: String): List<SongItem> =
        try {
            GlobalYouTubeRepository.instance
                .searchFiltered(query, SearchFilter.SONG)
                .items
                .filterIsInstance<SongItem>()
                .filter(::playable)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private fun stopDj(keepOutput: Boolean = false) {
        loopJob?.cancel()
        loopJob = null
        suggestionsJob?.cancel()
        suggestionsJob = null
        mixJob?.cancel()
        mixJob = null
        transitionJob?.cancel()
        transitionJob = null
        pendingSkipJob?.cancel()
        pendingSkipJob = null
        mutableSkipPending.value = false
        mutableSuggestions.value = emptyList()
        if (mutableRunning.value && !keepOutput) deck?.onActiveChanged(false)
        mutableRunning.value = false
        deck?.setGain(1f)
        restoreCrossfade()
    }

    /** Gives the user their own crossfade and queue settings back, also after the app was closed in the middle of a party. */
    private fun restoreCrossfade() {
        val saved = Settings.shared.wakanPartySavedCrossfade.split(',')
        if (saved.size < 2) return
        saved[0].toBooleanStrictOrNull()?.let { Settings.shared.crossfadeEnabled = it }
        saved[1].toFloatOrNull()?.let { Settings.shared.crossfadeDuration = it }
        // Migration: older versions also turned the queue's auto-load off during a party and saved it third.
        saved.getOrNull(2)?.toBooleanStrictOrNull()?.let { Settings.shared.autoLoadMore = it }
        Settings.shared.wakanPartySavedCrossfade = ""
    }

    init {
        restoreCrossfade()
    }

    private fun runDj(deck: WakanPartyDeck) {
        val session = deck.session
        loopJob =
            scope.launch {
                combine(session.queueState, mutableMoment) { queue, _ -> queue }
                    .conflate()
                    .collect { topUp(deck) }
            }
        mixJob =
            scope.launch {
                var leftEntry: Long? = null
                combine(session.currentPosition, session.duration) { position, duration -> position to duration }
                    .collect { (position, duration) ->
                        val entry = session.currentQueueEntry() ?: return@collect
                        if (entry.key == leftEntry || !session.isPlaying.value) return@collect
                        // Nothing lined up yet (the DJ is still choosing, as just after the start): leaving now would
                        // run off the end of the list and stop the music. It leaves once a next song is there.
                        if (!hasNext(session)) return@collect
                        val point = mixOutPoint(entry.song, duration) ?: return@collect
                        if (position < point) return@collect
                        val blend = mutableKind.value.blendMs
                        if (deck.blends && !deck.blendNow(blend)) return@collect
                        leftEntry = entry.key
                        deck.log("party mix out of ${entry.song.title} at ${position / 1000}s of ${duration / 1000}s")
                        if (!deck.blends) transition { fadeOut(deck, blend) }
                    }
            }
        suggestionsJob =
            scope.launch {
                combine(session.currentSong, mutableMoment) { song, moment -> song to moment }
                    .distinctUntilChanged { old, new -> old.first?.id == new.first?.id && old.second == new.second }
                    .collectLatest { (song, _) ->
                        if (song == null) return@collectLatest
                        // Every song that plays counts as played, also one skipped while the DJ was still choosing.
                        played += song.id
                        playedTitles += titleKey(song)
                        mutableSuggestions.value = emptyList()
                        val lined = session.queueState.value.entries
                        val queued = lined.mapTo(mutableSetOf()) { it.song.id }
                        val titles = lined.mapTo(mutableSetOf()) { titleKey(it.song) }
                        mutableSuggestions.value =
                            rank(song, queued + played + dropped, emptySet(), titles = titles, tempo = false).take(SUGGESTIONS)
                    }
            }
    }

    /** Keeps [AHEAD] songs queued after the one playing, and the next ones ready. */
    private suspend fun topUp(deck: WakanPartyDeck) =
        topUpLock.withLock {
            val session = deck.session
            val queue = session.queueState.value
            val current = queue.entries.getOrNull(queue.currentIndex) ?: return@withLock
            played += current.song.id
            playedTitles += titleKey(current.song)
            val upcoming = queue.entries.drop(queue.currentIndex + 1)
            upcoming.take(AHEAD).forEach { deck.prepare(it.song) }
            if (upcoming.size > AHEAD + 1) {
                deck.log("party coming ${upcoming.size}: " + upcoming.joinToString { "${it.song.title} [${it.song.queueSourceTitle}]" })
            }
            if (upcoming.size >= AHEAD) return@withLock
            var previous = upcoming.lastOrNull()?.song ?: current.song
            val lined =
                queue.entries
                    .drop(queue.currentIndex)
                    .map { it.song }
                    .toMutableList()
            repeat(AHEAD - upcoming.size) {
                val exclude = played + dropped + lined.map { it.id }
                val recentArtists = lined.takeLast(3).flatMap { song -> song.artists.map { it.name.lowercase() } }.toSet()
                val titles = lined.map(::titleKey).toSet()
                // With the host's playlist: only theirs, or theirs and a discovery in turn. When all of
                // theirs have played, the discoveries carry on in their style.
                val fromMine = mine.isNotEmpty() && (mutableMix.value == WakanPartyMix.MINE_ONLY || !lastWasMine)
                val pick =
                    (if (fromMine) rankMine(previous, exclude, recentArtists, titles).firstOrNull() else null)
                        ?: rank(previous, exclude, recentArtists, titles = titles).firstOrNull()
                        ?: return@withLock
                lastWasMine = pick.id in mineIds
                chosenByDj += pick.id
                deck.log("party dj adds ${pick.id} ${pick.title} after ${previous.title} (coming ${lined.size - 1})")
                session.addToQueue(pick)
                withTimeoutOrNull(5_000) { session.queueState.first { state -> state.entries.any { it.song.id == pick.id } } }
                deck.prepare(pick)
                lined += pick
                previous = pick
            }
        }

    private suspend fun putNext(
        session: PlayerSession,
        song: SongItem,
    ): Boolean {
        chosenByDj -= song.id
        dropped -= song.id
        session.addToQueue(song, playNext = true)
        val placed =
            withTimeoutOrNull(5_000) {
                session.queueState.first { state ->
                    state.entries
                        .getOrNull(state.currentIndex + 1)
                        ?.song
                        ?.id == song.id
                }
            } ?: return false
        deck?.prepare(song)
        // What the DJ had lined up followed the song before; it now follows the host's song instead.
        if (mutableRunning.value) dropDjSongsAfter(session, placed.currentIndex + 1)
        return true
    }

    private fun dropDjSongsAfter(
        session: PlayerSession,
        index: Int,
    ) {
        val queue = session.queueState.value
        val keys =
            queue.entries
                .drop(index + 1)
                .filter { it.song.id in chosenByDj }
                .map { it.key }
                .toSet()
        if (keys.isNotEmpty()) session.removeQueueEntries(keys)
    }

    private suspend fun fadeToNext(deck: WakanPartyDeck) {
        // Nothing lined up yet (the DJ is still choosing): the song plays on at its volume until a next one is there,
        // and nothing changes when none comes.
        withTimeoutOrNull(NEXT_WAIT_MS) { deck.session.queueState.first { hasNext(it) } } ?: return
        // A real blend of the two songs when the next one is loaded (it loads in a moment after a change).
        val blend = mutableKind.value.blendMs
        if (deck.blends) {
            repeat(8) {
                if (deck.blendNow(blend)) return
                delay(500)
            }
        }
        fadeOut(deck, FADE_OUT_MS)
    }

    private fun hasNext(queue: MusicQueueState) = queue.currentIndex in 0 until queue.entries.lastIndex

    private fun hasNext(session: PlayerSession) = hasNext(session.queueState.value)

    private suspend fun fadeOut(
        deck: WakanPartyDeck,
        fadeMs: Long,
    ) {
        val steps = 25
        try {
            for (step in 1..steps) {
                deck.setGain(1f - step.toFloat() / steps)
                delay(fadeMs / steps)
            }
            // The next song may have been taken off during the fade: a skip past the last one would stop the music,
            // so the song comes back instead of a long silence.
            if (!hasNext(deck.session)) return
            deck.session.skipToNext()
            delay(400)
        } finally {
            deck.setGain(1f)
        }
    }

    /**
     * Where the DJ leaves [song]: before its fade-out and never past the longest play of the kind of
     * evening, on the end of a 32-beat phrase when its tempo is known, as a DJ mixes on the phrase.
     * Null lets the song play to its end.
     */
    private fun mixOutPoint(
        song: SongItem,
        durationMs: Long,
    ): Long? {
        val kind = mutableKind.value
        val beforeEnd = kind.leaveBeforeEndMs ?: return null
        if (durationMs <= 0L) return null
        val target = minOf(durationMs - beforeEnd, kind.longestPlayMs ?: Long.MAX_VALUE)
        if (target < MIN_PLAY_MS) return null
        val bpm = WakanTrackInfo.cached(song)?.bpm ?: 0.0
        if (bpm < 60.0) return target
        val phraseMs = (32 * 60_000 / bpm).toLong()
        val onPhrase = target / phraseMs * phraseMs
        return if (onPhrase >= MIN_PLAY_MS) onPhrase else target
    }

    /**
     * The songs that go well after [previous], best first: what its radio and the seed's radio agree on
     * for this moment, then closest in tempo, never twice the same song or the same artist in a row.
     */
    private suspend fun rank(
        previous: SongItem,
        exclude: Set<String>,
        recentArtists: Set<String>,
        titles: Set<String> = emptySet(),
        tempo: Boolean = true,
    ): List<SongItem> {
        // One of the host's songs too, a different one each time: the discoveries follow their taste.
        val inspiration = mine.filter { it.id != previous.id && it.id != mutableSeed.value?.id }.randomOrNull()
        // A song from the phone has no radio on YouTube.
        val anchors =
            listOfNotNull(previous, mutableSeed.value?.takeIf { it.id != previous.id }, inspiration)
                .filterNot { WakanLocalIds.isLocal(it.id) }
        val moment = mutableMoment.value
        val lists =
            coroutineScope {
                anchors
                    .flatMap { anchor -> moment.moods.map { mood -> anchor to mood } }
                    .map { (anchor, mood) -> async { radio(anchor.id, mood) } }
                    .awaitAll()
            }.filter { it.isNotEmpty() }
                .ifEmpty { anchors.take(1).map { radio(it.id, null) } }
        val scores = mutableMapOf<String, Double>()
        val songs = mutableMapOf<String, SongItem>()
        lists.forEach { list ->
            list.forEachIndexed { index, song ->
                if (song.id == previous.id) return@forEachIndexed
                // Earlier in a radio is closer; a song several radios agree on stays in the style.
                scores[song.id] = (scores[song.id] ?: 0.0) + 1.0 - index.toDouble() / list.size
                songs.getOrPut(song.id) { song }
            }
        }
        val avoidTitles = playedTitles + titles
        val candidates =
            scores.entries
                .asSequence()
                .filter { it.key !in exclude }
                .mapNotNull { songs[it.key]?.let { song -> song to it.value } }
                .filterNot { (song, _) -> refused(song) }
                .filter { (song, _) -> titleKey(song) !in avoidTitles }
                .filter { (song, _) -> song.artists.none { it.name.lowercase() in recentArtists } }
                .sortedByDescending { it.second }
                .toList()
        return refine(candidates, previous, tempo)
    }

    /**
     * The host's own songs that fit after [previous] (or open the evening when it is null), best first:
     * the moment's tempo and the closest tempo, as for the discoveries.
     */
    private suspend fun rankMine(
        previous: SongItem?,
        exclude: Set<String>,
        recentArtists: Set<String>,
        titles: Set<String> = emptySet(),
        from: List<SongItem> = mine,
        moment: WakanPartyMoment = mutableMoment.value,
        tempoWeight: Double = mutableKind.value.tempoWeight,
    ): List<SongItem> {
        val avoidTitles = playedTitles + titles
        val candidates =
            from
                .asSequence()
                .filter { it.id !in exclude && it.id != previous?.id && !refused(it) }
                .filter { titleKey(it) !in avoidTitles }
                .filter { song -> song.artists.none { it.name.lowercase() in recentArtists } }
                .map { it to Random.nextDouble(0.5, 1.0) }
                .sortedByDescending { it.second }
                .toList()
        return refine(candidates, previous, tempo = true, moment = moment, tempoWeight = tempoWeight)
    }

    /** Keeps the candidates of a style the host keeps and calm when the moment is, then scores their tempo. */
    private suspend fun refine(
        candidates: List<Pair<SongItem, Double>>,
        previous: SongItem?,
        tempo: Boolean,
        moment: WakanPartyMoment = mutableMoment.value,
        tempoWeight: Double = mutableKind.value.tempoWeight,
    ): List<SongItem> {
        val avoided = avoidedGenres.value
        if (!tempo && avoided.isEmpty() && !moment.calm) return candidates.map { it.first }
        // Checks the best candidates on Deezer, a batch at a time, until enough are of a style the host keeps.
        val wanted = if (tempo) SHORTLIST else SUGGESTIONS
        val kept = mutableListOf<Triple<SongItem, Double, WakanTrackInfo>>()
        var checked = 0
        while (kept.size < wanted && checked < candidates.size && checked < MAX_CHECKED) {
            val batch = candidates.subList(checked, minOf(candidates.size, checked + wanted))
            checked += batch.size
            val infos = coroutineScope { batch.map { (song, _) -> async { WakanTrackInfo.of(song) } }.awaitAll() }
            batch.zip(infos).forEach { (candidate, info) ->
                // A dancing tempo is never calm, even when half of it falls in the moment's range.
                val dancing = moment.calm && info.bpm in DANCING_BPM
                if (kept.size < wanted && !dancing &&
                    info.genres.none { it in avoided }
                ) {
                    kept += Triple(candidate.first, candidate.second, info)
                }
            }
        }
        val unchecked = if (avoided.isEmpty() && !moment.calm) candidates.drop(checked).map { it.first } else emptyList()
        if (!tempo) return kept.map { it.first } + unchecked
        val previousBpm = previous?.let { WakanTrackInfo.of(it).bpm } ?: 0.0
        val rescored =
            kept.map { (song, score, info) ->
                var tempoBonus = 0.0
                val bpm = info.bpm
                if (bpm > 0) {
                    moment.bpm?.let { range ->
                        tempoBonus += if (listOf(bpm, bpm * 2, bpm / 2).any { it.toInt() in range }) 0.4 else -0.3
                    }
                    if (previousBpm > 0) {
                        val gap = listOf(abs(bpm - previousBpm), abs(bpm * 2 - previousBpm), abs(bpm - previousBpm * 2)).min()
                        tempoBonus +=
                            when {
                                gap < 6 -> 0.3
                                gap < 12 -> 0.1
                                gap > 25 -> -0.2
                                else -> 0.0
                            }
                    }
                }
                song to score + tempoBonus * tempoWeight + Random.nextDouble(0.0, 0.25)
            }
        return rescored.sortedByDescending { it.second }.map { it.first } + unchecked
    }

    /** The account's playlists, for the host to pick theirs; empty when signed out. */
    suspend fun playlists(): List<WakanPlaylist> =
        playlistsCache ?: try {
            val all = mutableListOf<WakanPlaylist>()
            var page = WakanVideoRepository.playlists()
            all += page.playlists
            repeat(4) {
                val next = page.continuation ?: return@repeat
                page = WakanVideoRepository.playlists(next)
                all += page.playlists
            }
            all.distinctBy { it.id }.also { if (it.isNotEmpty()) playlistsCache = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    /** All the playable songs of playlist [id], in its order. */
    suspend fun playlistSongs(id: String): List<SongItem> {
        playlistCache[id]?.let { return it }
        return try {
            val repository = GlobalYouTubeRepository.instance
            repository
                .completePlaylistPage(repository.getPlaylistPageData(id, applyContentFilters = false), applyContentFilters = false)
                .songs
                .filter(::playable)
                .distinctBy { it.id }
                .also { if (it.isNotEmpty()) playlistCache[id] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** The song's radio filtered by [mood] (a YouTube Music radio mood code), or its plain radio. */
    private suspend fun radio(
        videoId: String,
        mood: String?,
    ): List<SongItem> {
        val playlistId = if (mood == null) "RDAMVM$videoId" else "RDAT${mood}v$videoId"
        radioCache[playlistId]?.let { return it }
        return try {
            GlobalYouTubeRepository.instance
                .startRadioQueue(videoId, playlistId = playlistId)
                .songs
                .filter(::playable)
                .also { radioCache[playlistId] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun playable(song: SongItem) =
        !song.isNonMusicalVideo && !song.isPodcast && !song.isUnavailable && !WakanLocalIds.isLocal(song.id) &&
            (song.duration == null || song.duration in MIN_SECONDS..MAX_SECONDS)

    /**
     * Same song in another version (live, remix, lyric video, another singer's cover…) counts as the same song,
     * and so does a title written with other punctuation ("Rockin`" and "Rockin'"): one evening plays it once.
     */
    internal fun titleKey(song: SongItem): String =
        cleanTitle(song.title, song.artists.firstOrNull()?.name).lowercase().filter(Char::isLetterOrDigit)

    /** The song's own title, without "(Official Video)", "feat." or, in "Artist - Title" uploads, the artist. */
    internal fun cleanTitle(
        title: String,
        artist: String? = null,
    ): String {
        val bare = title.replace(Regex("""\s*[(\[].*?[)\]]"""), "")
        val parts = bare.split(" - ", limit = 2)
        val main =
            when {
                parts.size < 2 -> bare
                artist != null && parts[0].trim().equals(artist, ignoreCase = true) -> parts[1]
                else -> parts[0]
            }
        return main.replace(Regex("""\s+(feat\.|ft\.).*""", RegexOption.IGNORE_CASE), "").trim()
    }
}

/** What Deezer knows of a song: its tempo (0 when unknown) and its styles (Deezer genre ids). */
internal data class WakanTrackInfo(
    val bpm: Double = 0.0,
    val genres: Set<Int> = emptySet(),
) {
    companion object {
        private val client by lazy { createHttpClient() }
        private val json = Json { ignoreUnknownKeys = true }
        private val cache = mutableMapOf<String, WakanTrackInfo>()
        private val REQUEST_SPACING = 120.milliseconds

        fun cached(song: SongItem): WakanTrackInfo? = cache[song.id]

        /** From Deezer's public catalogue: free, no account. */
        suspend fun of(song: SongItem): WakanTrackInfo {
            cache[song.id]?.let { return it }
            // A failed lookup is not remembered: the next pick asks again rather than taking the song as unknown.
            val info =
                try {
                    withTimeoutOrNull(20_000) { lookup(song) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: return WakanTrackInfo()
            cache[song.id] = info
            return info
        }

        private val pace = Mutex()
        private var lastRequest: TimeMark? = null

        /** One Deezer call, spaced out under its limit (50 calls in 5 seconds), retried when it says to slow down. */
        private suspend fun call(
            path: String,
            query: String? = null,
        ): JsonObject {
            repeat(4) { attempt ->
                pace.withLock {
                    lastRequest?.let { delay((REQUEST_SPACING - it.elapsedNow()).coerceAtLeast(Duration.ZERO)) }
                    lastRequest = TimeSource.Monotonic.markNow()
                }
                val response =
                    client.get("https://api.deezer.com/$path") {
                        if (query != null) {
                            parameter("q", query)
                            parameter("limit", 1)
                        }
                    }
                val body = json.parseToJsonElement(response.bodyAsText()) as? JsonObject ?: error("Unreadable Deezer answer")
                val error = body["error"] as? JsonObject ?: return body
                // Code 4: too many calls; anything else will not get better by asking again.
                if ((error["code"] as? JsonPrimitive)?.longOrNull != 4L) error("Deezer error")
                delay(1_500L * (attempt + 1))
            }
            error("Deezer quota")
        }

        private suspend fun search(query: String): JsonObject? {
            val data = call("search", query)["data"] as? JsonArray
            return data?.firstOrNull() as? JsonObject
        }

        private suspend fun get(path: String) = call(path)

        private suspend fun lookup(song: SongItem): WakanTrackInfo {
            val artist = song.artists.firstOrNull()?.name ?: return WakanTrackInfo()
            val title = WakanParty.cleanTitle(song.title, artist)
            // The strict search misses some titles written differently; the plain one with the whole title finds them.
            val track =
                search("artist:\"$artist\" track:\"$title\"")
                    ?: search("$artist ${song.title.replace(Regex("""\s*[(\[].*?[)\]]"""), "")}")
                    ?: return WakanTrackInfo()
            val trackId = (track["id"] as? JsonPrimitive)?.longOrNull
            val albumId = ((track["album"] as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull
            val details =
                coroutineScope {
                    val bpm = async { trackId?.let { get("track/$it") }?.let { (it["bpm"] as? JsonPrimitive)?.doubleOrNull } ?: 0.0 }
                    val genres =
                        async {
                            val album = albumId?.let { get("album/$it") }
                            ((album?.get("genres") as? JsonObject)?.get("data") as? JsonArray)
                                ?.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull?.toInt() }
                                ?.toSet()
                                .orEmpty()
                        }
                    WakanTrackInfo(bpm.await(), genres.await())
                }
            return details
        }
    }
}

/** The styles the host can keep out of the party, by Deezer genre id. */
enum class WakanPartyGenre(
    val deezerId: Int,
    val label: StringResource,
) {
    RAP(116, Res.string.wakan_party_genre_rap),
    RNB(165, Res.string.wakan_party_genre_rnb),
    ELECTRO(106, Res.string.wakan_party_genre_electro),
    DANCE(113, Res.string.wakan_party_genre_dance),
    ROCK(152, Res.string.wakan_party_genre_rock),
    METAL(464, Res.string.wakan_party_genre_metal),
    ALTERNATIVE(85, Res.string.wakan_party_genre_alternative),
    REGGAE(144, Res.string.wakan_party_genre_reggae),
    LATIN(197, Res.string.wakan_party_genre_latin),
    AFRICAN(2, Res.string.wakan_party_genre_african),
    JAZZ(129, Res.string.wakan_party_genre_jazz),
    CLASSICAL(98, Res.string.wakan_party_genre_classical),
    COUNTRY(84, Res.string.wakan_party_genre_country),
    KIDS(95, Res.string.wakan_party_genre_kids),
}
