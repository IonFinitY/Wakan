/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.metrolist.shared.cast.WakanIptvCast
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_episode_failed
import com.metrolist.shared.generated.resources.wakan_iptv_film_failed
import com.metrolist.shared.generated.resources.wakan_iptv_subtitle_label
import com.metrolist.shared.generated.resources.wakan_send_title
import com.metrolist.shared.generated.resources.wakan_tv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvVod
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvEpisode
import com.metrolist.shared.wakan.iptv.IptvResume
import com.metrolist.shared.wakan.iptv.IptvSubtitle
import com.metrolist.shared.wakan.iptv.IptvSubtitleShifts
import com.metrolist.shared.wakan.iptv.IptvSubtitleTiming
import com.metrolist.shared.wakan.iptv.IptvSubtitles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.stringResource
import java.io.File
import kotlin.coroutines.resume

/**
 * A film or an episode, full screen, with Wakan's video controls; it starts again where it was left, and
 * an episode offers the next one.
 */
@Composable
fun TvVodPlayerScreen(
    id: Long,
    episode: Boolean,
    extension: String?,
    title: String,
    subtitles: String?,
    onNavigateBack: () -> Unit,
    onOpenEpisode: (id: Long, extension: String?, title: String, subtitles: String?) -> Unit,
    // Wakan: kept playing out of sight while the user goes elsewhere in the app.
    reduced: Boolean = false,
) {
    val context = LocalContext.current
    if (!reduced) WakanVideoFrameRate()
    val account = remember { IptvAccounts.current() } ?: return
    val api = remember(account) { IptvApi(account) }
    var failed by remember { mutableStateOf(false) }
    // Kept with the place it was left, for the "Continue" list to show it and open it again.
    val resumeInfo = remember(title, extension, subtitles) { IptvResume.Info(title, extension, subtitles) }
    if (!reduced) FullscreenLandscape()
    // French subtitles from the internet, for films the provider gives without them.
    val internetSubs by produceState(emptyList<IptvSubtitle>(), subtitles) {
        wakanIptvLog(context, "subtitles ref=$subtitles")
        if (subtitles == null) return@produceState
        value =
            withContext(Dispatchers.IO) {
                runCatching { withTimeout(45_000) { IptvSubtitles.french(api, subtitles, title) { wakanIptvLog(context, it) } } }
                    .onFailure { wakanIptvLog(context, "subtitles failed: ${it::class.simpleName}") }
                    .getOrDefault(emptyList())
            }
        wakanIptvLog(context, "subtitles ref=$subtitles found=${value.size}")
    }
    val subLabels = (1..5).map { stringResource(Res.string.wakan_iptv_subtitle_label, it) }
    // The internet subtitles are rewritten for the speed the film plays at (a 25-image copy's subtitles
    // drift 4 % on a cinema-speed film) and moved by the user's shift, then read from files.
    var palFilm by remember { mutableStateOf(false) }
    var subShiftMs by remember { mutableLongStateOf(IptvSubtitleShifts.of(id, episode)) }
    var chosenSub by remember { mutableStateOf<String?>(null) }
    // Internet subtitles found but not put in yet (see below); opening the tracks menu puts them in at once.
    var subsPending by remember { mutableStateOf(false) }
    var tracksAsked by remember { mutableStateOf(false) }
    // Set when this screen reloads the film with new subtitle files, so the chosen ones are put back.
    var reselectSub by remember { mutableStateOf(false) }
    val subFiles by produceState(emptyList<Pair<Uri, Int>>(), internetSubs, palFilm, subShiftMs) {
        value =
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "wakan-subs").apply { mkdirs() }
                val prefix = "${if (episode) "e" else "m"}$id-"
                dir.listFiles { file -> file.name.startsWith(prefix) }?.forEach(File::delete)
                val target = if (palFilm) IptvSubtitleTiming.PAL_FPS else IptvSubtitleTiming.FILM_FPS
                internetSubs.map { sub ->
                    val cues = IptvSubtitleTiming.retime(sub.cues, sub.fps ?: target, target, subShiftMs)
                    val file = File(dir, "$prefix${sub.number}-${target.toInt()}-$subShiftMs.srt")
                    file.writeText(IptvSubtitleTiming.toSrt(cues))
                    Uri.fromFile(file) to sub.number
                }
            }
        wakanIptvLog(context, "subtitles files=${value.size} pal=$palFilm shift=$subShiftMs")
    }
    var syncOpen by remember { mutableStateOf(false) }
    // The episode after this one, found from the series, season and number its subtitle reference carries.
    val nextEpisode by produceState<Pair<IptvEpisode, () -> Unit>?>(null, subtitles) {
        val parts = subtitles?.split(':')
        if (!episode || parts?.firstOrNull() != "s") return@produceState
        val seriesId = parts.getOrNull(1)?.toLongOrNull() ?: return@produceState
        val list =
            runCatching { api.seriesEpisodes(seriesId) }
                .getOrNull()
                ?.sortedWith(compareBy(IptvEpisode::season, IptvEpisode::number)) ?: return@produceState
        val at = list.indexOfFirst { it.id == id }
        val next = list.getOrNull(at + 1)?.takeIf { at >= 0 } ?: return@produceState
        val showTitle = title.removeSuffix(" · ${list[at].label}")
        val year = parts.getOrNull(4)?.toIntOrNull()
        value = next to {
            // Back on the series' sheet, the remote lands on the episode that was playing last.
            WakanTvSession.opening("episode-${next.id}")
            onOpenEpisode(
                next.id,
                next.extension,
                "$showTitle · ${next.label}",
                IptvSubtitles.Ref.episode(seriesId, next.season, next.number, year),
            )
        }
    }
    StopLocalPlayback()

    val player =
        remember {
            val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
                // Takes the sound from the music player (which pauses), even if the music starts later.
                .setAudioAttributes(wakanMovieAudio, true)
                .setRenderersFactory(wakanIptvRenderers(context))
                .build()
        }
    val url = remember { if (episode) api.episodeUrl(id, extension) else api.movieUrl(id, extension) }
    // Sent to the computer: it plays the film through the phone, which becomes its remote.
    val onPc by WakanPc.connected.collectAsState()
    val tvLabel = stringResource(Res.string.wakan_tv)
    // Where the computer was when it left: the phone goes on from there.
    var pcPosition by remember { mutableStateOf<Long?>(null) }
    // Sent to a TV: it plays the film itself; the phone is its remote, then goes on where the TV was.
    val onTv by WakanSend.tv.collectAsState()
    // Asked again after a failure: the same TV gets it once more.
    val resend by WakanSend.resend.collectAsState()
    val scope = rememberCoroutineScope()
    val phonePlays by rememberUpdatedState(onTv == null && !onPc)

    // Where the film goes on from: where the TV or the computer left it, else where the phone was
    // (stopped by an error included), else, on opening, the place saved last time.
    fun resumeAt(): Long =
        pcPosition?.takeIf { player.playbackState == Player.STATE_IDLE }
            ?: if (player.currentMediaItem == null) IptvResume.position(id, episode) else player.currentPosition

    // Saved wherever the phone's player stands, an error included; not while a TV or the computer plays it.
    fun savePhonePlace() {
        if (!phonePlays || player.currentMediaItem == null || player.currentPosition <= 0) return
        IptvResume.save(id, episode, player.currentPosition, player.duration.coerceAtLeast(0), resumeInfo)
    }

    // The poster the bar shows, from the lists already on the device (never downloaded for this): an
    // episode shows its series'.
    val poster by produceState<String?>(null, id, episode, subtitles) {
        val seriesId = subtitles?.split(':')?.takeIf { it.firstOrNull() == "s" }?.getOrNull(1)?.toLongOrNull()
        val section = if (episode) IptvSection.SERIES else IptvSection.MOVIES
        val wanted = if (episode) seriesId else id
        if (wanted == null || !IptvCatalogs.has(section)) return@produceState
        value =
            try {
                val catalog = if (episode) IptvVod.series(account) else IptvVod.movies(account)
                catalog.shows.firstOrNull { it.id == wanted }?.poster
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
    }

    // What the bar shows while the user is elsewhere.
    SideEffect {
        WakanTvPlaying.title = title
        WakanTvPlaying.image = poster
        WakanTvPlaying.player = player
        WakanTvPlaying.progress = {
            player.duration.takeIf { it > 0 }?.let { player.currentPosition.toFloat() / it }
        }
        WakanTvPlaying.resume = {
            player.playWhenReady = true
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
        }
    }

    // Home, another app or the screen off: the film pauses where it is, and waits for the user.
    IptvBackgroundEffect(
        player = player,
        playsElsewhere = !phonePlays,
        onLeave = {
            player.pause()
            savePhonePlace()
        },
        onReturn = {},
    )
    LaunchedEffect(onPc, onTv, resend, subFiles.takeIf { onTv == null && !onPc }, tracksAsked) {
        subsPending = false
        onTv?.let { tv ->
            val start = resumeAt()
            // Known even before the phone played it, from the saved place: a TV told the film's length lets it be sought.
            val length =
                player.duration.takeIf { it > 0 }
                    ?: IptvResume.entries().firstOrNull { it.id == id && it.episode == episode }?.durationMs
                    ?: 0
            player.stop()
            WakanSend.sendIptv(tv, IptvSendItem("vod:$id", title, live = false, urls = listOf(url), positionMs = { start }, durationMs = length))
            try {
                awaitCancellation()
            } finally {
                WakanIptvCast.state.value?.takeIf { it.key == "vod:$id" && it.positionMs > 0 }?.let {
                    pcPosition = it.positionMs
                    IptvResume.save(id, episode, it.positionMs, it.durationMs, resumeInfo)
                }
            }
        }
        if (!onPc) {
            // Subtitles found once the film plays: it goes on from where it is, with them on offer,
            // and stays paused if the user paused it. Putting them in reloads the film: at once only when they
            // come on by themselves (a foreign film), were chosen, or the tracks menu opened; otherwise at the next
            // pause or seek, when the picture stops anyway, rather than a blank (or a start loaded twice) in the
            // first seconds.
            val subsWanted = tracksAsked || chosenSub != null || needsFrenchSubtitles(player.currentTracks.groups, unknown = true)
            if (player.currentMediaItem != null && player.playWhenReady && subFiles.isNotEmpty() && !subsWanted) {
                subsPending = true
                awaitPauseOrSeek(player)
                subsPending = false
            }
            val position = resumeAt()
            val playing = player.currentMediaItem == null || player.playWhenReady
            // Used once: a later reload (after an error) goes on from where the phone then is.
            pcPosition = null
            val item =
                MediaItem
                    .Builder()
                    .setUri(url)
                    .setSubtitleConfigurations(
                        subFiles.map { (uri, number) ->
                            MediaItem.SubtitleConfiguration
                                .Builder(uri)
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                // No language: the player never turns them on by itself; see below.
                                .setLabel(subLabels.getOrElse(number - 1) { subLabels.last() })
                                .setId("wakan-sub-$number")
                                .build()
                        },
                    ).build()
            reselectSub = chosenSub != null
            player.setMediaItem(item, position)
            player.playWhenReady = playing
            player.prepare()
            return@LaunchedEffect
        }
        val start = resumeAt()
        player.stop()
        val stream = WakanPc.Media("vod:$id", url, url.substringBefore('?').endsWith(".m3u8"), live = false, title, tvLabel, start)
        WakanPc.report.value = null
        WakanPc.mediaPlaying.value = true
        WakanPc.media.value = stream
        try {
            awaitCancellation()
        } finally {
            WakanPc.report.value?.takeIf { it.positionMs > 0 }?.let {
                pcPosition = it.positionMs
                IptvResume.save(id, episode, it.positionMs, it.durationMs, resumeInfo)
            }
            WakanPc.media.compareAndSet(stream, null)
        }
    }
    // Earbuds, a car or a watch: their keys pause and play the film, and skip to the next episode.
    IptvMediaKeys(player = player, enabled = onTv == null && !onPc, onNext = nextEpisode?.second)
    TvTogetherEffect(
        player = player,
        target = WakanTvTogether.Target.Vod(id, episode, extension),
        title = title,
        subtitle = stringResource(Res.string.wakan_tv),
        thumbnail = null,
    )
    // Shown at once when no voice is in French and the film has no French subtitles of its own; otherwise
    // left in the subtitles button. Decided once per film, so the user's own choice then stays.
    var subsDecided by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        // A network hiccup (Wi-Fi drop, provider busy) is retried once by itself, from where the film was.
        var retried = false
        var loggedFps = 0f
        var loggedSound = ""
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (!retried && error.errorCode in NETWORK_ERRORS) {
                        retried = true
                        scope.launch {
                            delay(RETRY_DELAY_MS)
                            if (player.playbackState == Player.STATE_IDLE && phonePlays) player.prepare()
                        }
                        return
                    }
                    failed = true
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        failed = false
                        retried = false
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    val groups = tracks.groups
                    // A European copy plays at 25 images a second (50 on European TV): the subtitles are timed for it then.
                    groups
                        .firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                        ?.getTrackFormat(0)
                        ?.frameRate
                        ?.takeIf { it > 0 }
                        ?.let { fps ->
                            val pal = IptvSubtitleTiming.isPalSpeed(fps)
                            if (fps != loggedFps) wakanIptvLog(context, "subtitles film fps=$fps pal=$pal")
                            loggedFps = fps
                            palFilm = pal
                        }
                    // Which sound the film carries, and whether this phone can read it: a silent film is diagnosed from this line.
                    val sound =
                        groups.filter { it.type == C.TRACK_TYPE_AUDIO }.joinToString(prefix = "[", postfix = "]") { group ->
                            (0 until group.length).joinToString {
                                val format = group.getTrackFormat(it)
                                "${format.sampleMimeType} ${format.channelCount}ch ${format.language}" +
                                    " readable=${group.isTrackSupported(it)} played=${group.isTrackSelected(it)}"
                            }
                        }
                    if (sound != loggedSound) wakanIptvLog(context, "sound tracks=$sound")
                    loggedSound = sound
                    val internetGroups =
                        groups.filter { it.type == C.TRACK_TYPE_TEXT && it.getTrackFormat(0).id?.contains("wakan-sub-") == true }
                    if (internetGroups.isNotEmpty()) {
                        val selectedSub = internetGroups.firstOrNull { it.isSelected }
                        val again = if (reselectSub) internetGroups.firstOrNull { it.getTrackFormat(0).id == chosenSub } else null
                        when {
                            selectedSub != null -> {
                                chosenSub = selectedSub.getTrackFormat(0).id
                                reselectSub = false
                            }

                            // Reloaded by this screen with retimed files: the subtitles chosen stay on.
                            again != null -> {
                                reselectSub = false
                                player.trackSelectionParameters =
                                    player.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(again.mediaTrackGroup, 0))
                                        .build()
                            }

                            // The user turned them off or chose the film's own.
                            subsDecided -> {
                                chosenSub = null
                            }
                        }
                    }
                    if (subsDecided) return
                    val internet = groups.firstOrNull { group -> group.type == C.TRACK_TYPE_TEXT && group.getTrackFormat(0).id?.contains("wakan-sub-") == true }
                    if (internet == null) return
                    subsDecided = true
                    val auto = needsFrenchSubtitles(groups)
                    wakanIptvLog(context, "subtitles auto=$auto")
                    if (auto) {
                        player.trackSelectionParameters =
                            player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(internet.mediaTrackGroup, 0))
                                .build()
                    }
                }
            }
        player.addListener(listener)
        onDispose {
            savePhonePlace()
            player.removeListener(listener)
            player.release()
        }
    }
    // Saved along the way too, in case the app is closed while it plays.
    LaunchedEffect(player) {
        while (true) {
            delay(30_000)
            // A computer still on "click to start" reports 0: that must not wipe the place the film was left at.
            val pc = WakanPc.report.value?.takeIf { WakanPc.media.value?.key == "vod:$id" && it.positionMs > 0 }
            val tv = WakanIptvCast.state.value?.takeIf { it.key == "vod:$id" && it.positionMs > 0 }
            when {
                tv != null -> {
                    IptvResume.save(id, episode, tv.positionMs, tv.durationMs, resumeInfo)
                }

                pc != null -> {
                    IptvResume.save(id, episode, pc.positionMs, pc.durationMs, resumeInfo)
                }

                else -> {
                    savePhonePlace()
                }
            }
        }
    }
    val timing = { syncOpen = true }.takeIf { chosenSub != null && onTv == null && !onPc }
    val sendIcon = if (onTv != null || onPc) MetrolistIcons.Filled.Cast else MetrolistIcons.Outlined.Cast
    val onSend = { WakanSend.open(WakanSend.Iptv(somethingOpen = true)) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (onTv != null || onPc) {
            if (onTv != null) {
                TvRemoteOverlay(
                    title = title,
                    seekable = true,
                    onBackToPhone = { at ->
                        if (at > 0) pcPosition = at
                        scope.launch { WakanSend.backToPhone() }
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                PcRemoteOverlay(title = title, seekable = true, modifier = Modifier.align(Alignment.Center))
            }
            // For touch only: the remote has its own back key.
            WakanControlsTopBar(title = null, subtitle = null, onBack = onNavigateBack, modifier = Modifier.align(Alignment.TopStart)) {
                WakanControlButton(
                    icon = sendIcon,
                    contentDescription = stringResource(Res.string.wakan_send_title),
                    onClick = onSend,
                    modifier = Modifier.focusProperties { canFocus = false },
                )
            }
        } else {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        // Wakan's own controls are drawn over it, the same as over every other video.
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        isFocusable = false
                        // A reload (subtitles put in, a retry) keeps the last picture rather than a black screen.
                        setKeepContentOnPlayerReset(true)
                        this.player = player
                    }
                },
                update = { it.keepScreenOn = !reduced },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (failed) {
            IptvFailureMessage(
                failed = if (episode) Res.string.wakan_iptv_episode_failed else Res.string.wakan_iptv_film_failed,
                modifier =
                    Modifier
                        .align(
                            Alignment.Center,
                        ).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(16.dp),
            )
        }
        if (onTv == null && !onPc) {
            WakanVideoControls(
                target = rememberPlayerVideoTarget(player, onNext = nextEpisode?.second),
                isFullscreen = true,
                onFullscreenClick = null,
                title = title,
                onBack = onNavigateBack,
                onTimingShortcut = timing,
                modifier = Modifier.fillMaxSize(),
            ) { onUse ->
                // Voices and subtitles: none, the film's own, or the French ones found on the internet.
                WakanTracksButton(
                    player = player,
                    onTiming = timing,
                    onUse = {
                        onUse()
                        if (subsPending) tracksAsked = true
                    },
                )
                // "Send to": the PC screen or a TV.
                WakanControlButton(sendIcon, stringResource(Res.string.wakan_send_title), onSend)
            }
        }
        if (syncOpen) {
            SubtitleSyncDialog(
                shiftMs = subShiftMs,
                onDone = { shift ->
                    syncOpen = false
                    if (shift != subShiftMs) {
                        IptvSubtitleShifts.set(id, episode, shift)
                        subShiftMs = shift
                    }
                },
            )
        }
    }
}

/** Network and server errors: worth one more try before telling the user. */
private val NETWORK_ERRORS = PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

private const val RETRY_DELAY_MS = 2_000L

// No voice in French and no French subtitles of the film's own: the internet ones come on by themselves. With
// [unknown], tracks not known yet count as needing them.
private fun needsFrenchSubtitles(
    groups: List<Tracks.Group>,
    unknown: Boolean = false,
): Boolean {
    fun isFrench(language: String?) = language?.lowercase()?.let { it.startsWith("fr") || it == "fre" || it == "fra" } == true
    fun languages(type: Int) =
        groups
            .filter { it.type == type && it.getTrackFormat(0).id?.contains("wakan-sub-") != true }
            .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it).language } }
    val audio = languages(C.TRACK_TYPE_AUDIO)
    if (audio.isEmpty()) return unknown
    val foreign = audio.none(::isFrench) && audio.any { it != null && it != C.LANGUAGE_UNDETERMINED }
    return foreign && languages(C.TRACK_TYPE_TEXT).none(::isFrench)
}

// Until the user pauses or seeks, or the film stops to load.
private suspend fun awaitPauseOrSeek(player: Player) =
    suspendCancellableCoroutine<Unit> { continuation ->
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isPlaying) done()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) done()
                }

                fun done() {
                    player.removeListener(this)
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
        player.addListener(listener)
        continuation.invokeOnCancellation { player.removeListener(listener) }
    }
