/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.net.Uri
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.cast.WakanIptvCast
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_iptv_subtitle_label
import com.metrolist.shared.generated.resources.wakan_send_title
import com.metrolist.shared.generated.resources.wakan_sub_sync_title
import com.metrolist.shared.generated.resources.wakan_tv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvResume
import com.metrolist.shared.wakan.iptv.IptvSubtitle
import com.metrolist.shared.wakan.iptv.IptvSubtitleTiming
import com.metrolist.shared.wakan.iptv.IptvSubtitles
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.stringResource

/** A film or an episode, full screen, with the usual controls; it starts again where it was left. */
@Composable
fun TvVodPlayerScreen(
    id: Long,
    episode: Boolean,
    extension: String?,
    title: String,
    subtitles: String?,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val account = remember { IptvAccounts.current() } ?: return
    val api = remember(account) { IptvApi(account) }
    var failed by remember { mutableStateOf(false) }
    FullscreenLandscape()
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
    var subShiftMs by remember { mutableLongStateOf(WakanSubtitleShift.of(id, episode)) }
    var chosenSub by remember { mutableStateOf<String?>(null) }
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
    val playerConnection = LocalPlayerConnection.current
    LaunchedEffect(Unit) { if (playerConnection?.isPlaying?.value == true) playerConnection.togglePlayPause() }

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
    val scope = rememberCoroutineScope()
    LaunchedEffect(onPc, onTv, subFiles.takeIf { onTv == null && !onPc }) {
        onTv?.let { tv ->
            val start = if (player.playbackState == Player.STATE_IDLE) pcPosition ?: IptvResume.position(id, episode) else player.currentPosition
            val length = player.duration.takeIf { it > 0 } ?: 0
            player.stop()
            WakanSend.sendIptv(tv, IptvSendItem("vod:$id", title, live = false, urls = listOf(url), positionMs = { start }, durationMs = length))
            try {
                awaitCancellation()
            } finally {
                WakanIptvCast.state.value?.takeIf { it.key == "vod:$id" && it.positionMs > 0 }?.let {
                    pcPosition = it.positionMs
                    IptvResume.save(id, episode, it.positionMs, it.durationMs)
                }
            }
        }
        if (!onPc) {
            // Subtitles found once the film plays: it goes on from where it is, with them on offer.
            val position =
                pcPosition?.takeIf { player.playbackState == Player.STATE_IDLE }
                    ?: if (player.playbackState == Player.STATE_IDLE) IptvResume.position(id, episode) else player.currentPosition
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
            player.playWhenReady = true
            player.prepare()
            return@LaunchedEffect
        }
        val start = if (player.playbackState == Player.STATE_IDLE) pcPosition ?: IptvResume.position(id, episode) else player.currentPosition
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
                IptvResume.save(id, episode, it.positionMs, it.durationMs)
            }
            WakanPc.media.compareAndSet(stream, null)
        }
    }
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
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    failed = true
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) failed = false
                }

                override fun onTracksChanged(tracks: Tracks) {
                    val groups = tracks.groups
                    // A European copy plays at 25 images a second: the subtitles are timed for it then.
                    groups
                        .firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                        ?.getTrackFormat(0)
                        ?.frameRate
                        ?.takeIf { it > 0 }
                        ?.let { palFilm = abs(it - 25f) < 0.5f }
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
                    fun isFrench(language: String?) = language?.lowercase()?.let { it.startsWith("fr") || it == "fre" || it == "fra" } == true
                    val audio = groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group -> (0 until group.length).map { group.getTrackFormat(it).language } }
                    val ownText = groups.filter { it.type == C.TRACK_TYPE_TEXT && it != internet }.flatMap { group -> (0 until group.length).map { group.getTrackFormat(it).language } }
                    val foreign = audio.isNotEmpty() && audio.none(::isFrench) && audio.any { it != null && it != C.LANGUAGE_UNDETERMINED }
                    wakanIptvLog(context, "subtitles audio=$audio text=$ownText auto=${foreign && ownText.none(::isFrench)}")
                    if (foreign && ownText.none(::isFrench)) {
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
            if (player.playbackState !=
                Player.STATE_IDLE
            ) {
                IptvResume.save(id, episode, player.currentPosition, player.duration.coerceAtLeast(0))
            }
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
                    IptvResume.save(id, episode, tv.positionMs, tv.durationMs)
                }

                pc != null -> {
                    IptvResume.save(id, episode, pc.positionMs, pc.durationMs)
                }

                player.playbackState != Player.STATE_IDLE -> {
                    IptvResume.save(
                        id,
                        episode,
                        player.currentPosition,
                        player.duration.coerceAtLeast(0),
                    )
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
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
        } else if (onPc) {
            PcRemoteOverlay(title = title, seekable = true, modifier = Modifier.align(Alignment.Center))
        } else {
            AndroidView(
                factory = {
                    object : PlayerView(it) {
                        private var heldOk = false

                        // The timing button on screen is for touch (OK belongs to the controls): from a remote,
                        // the menu or subtitles key, or OK held down, opens it while internet subtitles show.
                        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                            val confirm = event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER
                            // Its release may have gone to the dialog: a new press starts afresh.
                            if (confirm && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) heldOk = false
                            if (confirm && heldOk && event.action == KeyEvent.ACTION_UP) {
                                heldOk = false
                                // Let go without clicking the control under the focus.
                                return super.dispatchKeyEvent(KeyEvent.changeFlags(event, event.flags or KeyEvent.FLAG_CANCELED))
                            }
                            if (chosenSub == null) return super.dispatchKeyEvent(event)
                            when {
                                event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_CAPTIONS -> {
                                    if (event.action == KeyEvent.ACTION_UP) syncOpen = true
                                    return true
                                }

                                confirm && event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 -> {
                                    if (!heldOk) syncOpen = true
                                    heldOk = true
                                    return true
                                }
                            }
                            return super.dispatchKeyEvent(event)
                        }
                    }.apply {
                        useController = true
                        // The subtitles button: off, the film's own, or the French ones found on the internet.
                        setShowSubtitleButton(true)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        this.player = player
                        // The remote drives the controls as soon as the film opens.
                        isFocusable = true
                        post { requestFocus() }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (failed) {
            IptvFailureMessage(
                modifier =
                    Modifier
                        .align(
                            Alignment.Center,
                        ).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(16.dp),
            )
        }
        // For touch only: the remote has its own back key, and OK belongs to the player's controls.
        IconButton(onClick = onNavigateBack, modifier = Modifier.align(Alignment.TopStart).focusProperties { canFocus = false }) {
            Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back), tint = Color.White)
        }
        // Subtitle timing, while internet subtitles are shown.
        if (chosenSub != null && onTv == null && !onPc) {
            IconButton(
                onClick = { syncOpen = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 48.dp).focusProperties { canFocus = false },
            ) {
                Icon(MetrolistIcons.Default.ClosedCaption, contentDescription = stringResource(Res.string.wakan_sub_sync_title), tint = Color.White)
            }
        }
        if (syncOpen) {
            SubtitleSyncDialog(
                shiftMs = subShiftMs,
                onDone = { shift ->
                    syncOpen = false
                    if (shift != subShiftMs) {
                        WakanSubtitleShift.set(id, episode, shift)
                        subShiftMs = shift
                    }
                },
            )
        }
        // "Send to": the PC screen or a TV.
        IconButton(
            onClick = { WakanSend.open(WakanSend.Iptv(somethingOpen = true)) },
            modifier = Modifier.align(Alignment.TopEnd).focusProperties { canFocus = false },
        ) {
            Icon(
                if (onTv != null || onPc) MetrolistIcons.Filled.Cast else MetrolistIcons.Outlined.Cast,
                contentDescription = stringResource(Res.string.wakan_send_title),
                tint = Color.White,
            )
        }
    }
}
