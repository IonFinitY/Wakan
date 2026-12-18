/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_party_add
import com.metrolist.shared.generated.resources.wakan_party_add_end
import com.metrolist.shared.generated.resources.wakan_party_added
import com.metrolist.shared.generated.resources.wakan_party_ahead
import com.metrolist.shared.generated.resources.wakan_party_ahead_desc
import com.metrolist.shared.generated.resources.wakan_party_apply
import com.metrolist.shared.generated.resources.wakan_party_avoid
import com.metrolist.shared.generated.resources.wakan_party_eras
import com.metrolist.shared.generated.resources.wakan_party_eras_desc
import com.metrolist.shared.generated.resources.wakan_party_want
import com.metrolist.shared.generated.resources.wakan_party_want_desc
import com.metrolist.shared.generated.resources.wakan_party_leave_save
import com.metrolist.shared.generated.resources.wakan_party_leave_save_desc
import com.metrolist.shared.generated.resources.wakan_party_evening_title
import com.metrolist.shared.generated.resources.wakan_party_avoid_desc
import com.metrolist.shared.generated.resources.wakan_party_part_first
import com.metrolist.shared.generated.resources.wakan_party_part_first_desc
import com.metrolist.shared.generated.resources.wakan_party_parts_desc
import com.metrolist.shared.generated.resources.wakan_party_slows
import com.metrolist.shared.generated.resources.wakan_party_slows_desc
import com.metrolist.shared.generated.resources.wakan_party_slows_none
import com.metrolist.shared.generated.resources.wakan_party_slows_few
import com.metrolist.shared.generated.resources.wakan_party_slows_many
import com.metrolist.shared.generated.resources.wakan_party_collective
import com.metrolist.shared.generated.resources.wakan_party_collective_desc
import com.metrolist.shared.generated.resources.wakan_party_yes
import com.metrolist.shared.generated.resources.wakan_party_no
import com.metrolist.shared.generated.resources.wakan_party_refusals
import com.metrolist.shared.generated.resources.wakan_party_refusals_desc
import com.metrolist.shared.generated.resources.wakan_party_refusal_artist
import com.metrolist.shared.generated.resources.wakan_party_change
import com.metrolist.shared.generated.resources.wakan_party_style_all
import com.metrolist.shared.generated.resources.wakan_party_styles_desc
import com.metrolist.shared.generated.resources.wakan_party_ban_artist
import com.metrolist.shared.generated.resources.wakan_party_dislike
import com.metrolist.shared.generated.resources.wakan_party_find
import com.metrolist.shared.generated.resources.wakan_party_fits
import com.metrolist.shared.generated.resources.wakan_party_fits_desc
import com.metrolist.shared.generated.resources.wakan_party_fits_desc_add
import com.metrolist.shared.generated.resources.wakan_party_from_playing
import com.metrolist.shared.generated.resources.wakan_party_from_playlists
import com.metrolist.shared.generated.resources.wakan_party_guest_playlists
import com.metrolist.shared.generated.resources.wakan_party_headphones_none
import com.metrolist.shared.generated.resources.wakan_party_headphones_on
import com.metrolist.shared.generated.resources.wakan_party_speaker_back
import com.metrolist.shared.generated.resources.wakan_party_speaker_set_aside
import com.metrolist.shared.generated.resources.wakan_party_speaker_set_aside_unnamed
import com.metrolist.shared.generated.resources.wakan_party_kind
import com.metrolist.shared.generated.resources.wakan_party_kind_hint
import com.metrolist.shared.generated.resources.wakan_party_leave
import com.metrolist.shared.generated.resources.wakan_party_leave_confirm
import com.metrolist.shared.generated.resources.wakan_party_leave_desc
import com.metrolist.shared.generated.resources.wakan_party_listen
import com.metrolist.shared.generated.resources.wakan_party_lock
import com.metrolist.shared.generated.resources.wakan_party_moment
import com.metrolist.shared.generated.resources.wakan_party_moment_hint
import com.metrolist.shared.generated.resources.wakan_party_move
import com.metrolist.shared.generated.resources.wakan_party_move_keys
import com.metrolist.shared.generated.resources.wakan_party_next
import com.metrolist.shared.generated.resources.wakan_party_no_results
import com.metrolist.shared.generated.resources.wakan_party_now
import com.metrolist.shared.generated.resources.wakan_party_playlist
import com.metrolist.shared.generated.resources.wakan_party_playlist_desc
import com.metrolist.shared.generated.resources.wakan_party_playlist_failed
import com.metrolist.shared.generated.resources.wakan_party_playlist_none
import com.metrolist.shared.generated.resources.wakan_party_playlist_none_desc
import com.metrolist.shared.generated.resources.wakan_party_playlist_other
import com.metrolist.shared.generated.resources.wakan_party_playlists_empty
import com.metrolist.shared.generated.resources.wakan_party_preset_80s
import com.metrolist.shared.generated.resources.wakan_party_preset_christmas
import com.metrolist.shared.generated.resources.wakan_party_preset_french
import com.metrolist.shared.generated.resources.wakan_party_preset_hits
import com.metrolist.shared.generated.resources.wakan_party_preview_failed
import com.metrolist.shared.generated.resources.wakan_party_preview_loading
import com.metrolist.shared.generated.resources.wakan_party_preview_no_file
import com.metrolist.shared.generated.resources.wakan_party_preview_not_routed
import com.metrolist.shared.generated.resources.wakan_party_preview_volume_zero
import com.metrolist.shared.generated.resources.wakan_party_remove
import com.metrolist.shared.generated.resources.wakan_party_search
import com.metrolist.shared.generated.resources.wakan_party_seed
import com.metrolist.shared.generated.resources.wakan_party_seed_desc
import com.metrolist.shared.generated.resources.wakan_party_seed_optional
import com.metrolist.shared.generated.resources.wakan_party_skip
import com.metrolist.shared.generated.resources.wakan_party_skip_pending
import com.metrolist.shared.generated.resources.wakan_party_start
import com.metrolist.shared.generated.resources.wakan_party_stay
import com.metrolist.shared.generated.resources.wakan_party_title
import com.metrolist.shared.generated.resources.wakan_party_unlock
import com.metrolist.shared.generated.resources.wakan_split_kind_usb
import com.metrolist.shared.model.SongItem
import androidx.compose.material3.AssistChip
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.StringResource
import com.metrolist.shared.generated.resources.wakan_party_key_moments_desc
import com.metrolist.shared.generated.resources.wakan_party_key_moments
import com.metrolist.shared.generated.resources.wakan_party_must_desc
import com.metrolist.shared.generated.resources.wakan_party_must
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.playback.MusicQueueEntry
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.icons.materialSymbol
import com.metrolist.shared.ui.tv.RequestTvFocus
import com.metrolist.shared.ui.tv.tvFocusHighlight
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableColumn
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

internal val PartyBackground = Brush.verticalGradient(listOf(Color(0xFF1A0B2E), Color(0xFF0B0B14)))
internal val PartyAccent = Color(0xFFFFB627)

/** How long the TV's controls stay without a key before the stage comes back. */
private const val STAGE_IDLE_MS = 45_000L
internal val PartyText = Color.White
internal val PartyDim = Color.White.copy(alpha = 0.65f)
internal val PartySurface = Color.White.copy(alpha = 0.08f)

// White, apart from the orange of what is chosen: the remote's place is never mistaken for a choice.
private val PartyFocus = Color.White
private val WIDE_LAYOUT = 840.dp

/** Where the remote is, drawn in the party's colour: every control is reached with the arrows. */
@Composable
internal fun Modifier.partyFocus(shape: Shape = RoundedCornerShape(16.dp)): Modifier {
    // The ring is drawn around the control: a list scrolls the control into view with room for the ring,
    // or the ring is cut at the list's edge (the last chips of a list, reached with the keyboard).
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val room = with(LocalDensity.current) { FocusRingRoom.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    return this
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .onFocusChanged { state ->
            if (state.isFocused) {
                scope.launch { requester.bringIntoView(Rect(-room, -room, size.width + room, size.height + room)) }
            }
        }.tvFocusHighlight(shape, color = PartyFocus)
}

private val FocusRingRoom = 12.dp

/** Material Symbols "celebration": the party mode's own mark. */
val WakanPartyIcon: ImageVector by lazy {
    materialSymbol(
        name = "Outlined.Celebration",
        pathData =
            "m80-80 200-560 360 360L80-80Zm132-132 282-100-182-182-100 282Zm370-246-42-42 224-224q32-32 77-32t77 32l24 24-42 42-24-24q-14-14-35-14t-35 14L582-458ZM422-618l-42-42 24-24q14-14 14-34t-14-34l-26-26 42-42 26 26q32 32 32 76t-32 76l-24 24Zm80 80-42-42 144-144q14-14 14-35t-14-35l-64-64 42-42 64 64q32 32 32 77t-32 77L502-538Zm160 160-42-42 64-64q32-32 77-32t77 32l64 64-42 42-64-64q-14-14-35-14t-35 14l-64 64ZM212-212Z",
    )
}

/** The platform's own buttons in the running party's top bar (a phone's "hand to the TV"). */
val LocalWakanPartyActions = staticCompositionLocalOf<@Composable () -> Unit> { {} }

/** The whole party mode: a screen of its own, apart from the rest of the app. */
@Composable
fun WakanPartyScreen() {
    // The party is always drawn on a dark background: an app in a light theme lends it dark colours,
    // otherwise typed text and chips would be dark on dark.
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) {
        MaterialTheme(
            colorScheme = darkColorScheme(),
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
        ) { PartyContent() }
    } else {
        PartyContent()
    }
}

@Composable
private fun PartyContent() {
    val running by WakanParty.running.collectAsState()
    val locked by WakanParty.locked.collectAsState()
    val leaveAsked by WakanParty.leaveAsked.collectAsState()
    val editing by WakanParty.editing.collectAsState()
    val isTv = LocalIsTv.current
    val stage by WakanParty.stage.collectAsState()
    val searchOpen by WakanParty.searchOpen.collectAsState()
    val browseOpen by WakanParty.browseOpen.collectAsState()
    // On a TV the party is shown on its stage, the controls a press of OK away.
    LaunchedEffect(isTv) { WakanParty.stageWanted = isTv }
    LaunchedEffect(running, isTv) { if (running && isTv) WakanParty.showStage(true) }
    // Left alone on the controls, the TV goes back to the stage.
    var keys by remember { mutableIntStateOf(0) }
    LaunchedEffect(keys, isTv, running, stage, editing, searchOpen, browseOpen) {
        if (!isTv || !running || stage || editing || searchOpen || browseOpen) return@LaunchedEffect
        delay(STAGE_IDLE_MS)
        WakanParty.showStage(true)
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(PartyBackground)
            .onPreviewKeyEvent {
                keys++
                false
            }.safeDrawingPadding(),
    ) {
        // A computer or a tablet: what plays on one side, everything else on the other, nothing to scroll to.
        val wide = maxWidth >= WIDE_LAYOUT
        when {
            running && isTv && stage && !editing -> StageView()
            locked -> LockedView()
            running && editing -> SetupView(wide)
            running && wide -> WideRunningView()
            running -> RunningView()
            else -> SetupView(wide)
        }
    }
    if (leaveAsked) {
        // An evening with songs that played can be kept, under its date.
        val canSave = remember { WakanParty.eveningSongs().isNotEmpty() }
        val today = remember { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date }
        val eveningTitle =
            stringResource(
                Res.string.wakan_party_evening_title,
                "${today.day.toString().padStart(2, '0')}/${today.month.number.toString().padStart(2, '0')}",
            )
        AlertDialog(
            onDismissRequest = { WakanParty.askLeave(false) },
            title = { Text(stringResource(Res.string.wakan_party_leave)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.wakan_party_leave_desc))
                    if (canSave) Text(stringResource(Res.string.wakan_party_leave_save_desc))
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { WakanParty.leave() }, modifier = Modifier.partyFocus(CircleShape)) {
                        Text(stringResource(Res.string.wakan_party_leave_confirm))
                    }
                    if (canSave) {
                        TextButton(
                            onClick = {
                                WakanParty.saveEvening(eveningTitle)
                                WakanParty.leave()
                            },
                            modifier = Modifier.partyFocus(CircleShape),
                        ) {
                            Text(stringResource(Res.string.wakan_party_leave_save))
                        }
                    }
                }
            },
            dismissButton = {
                // With a remote, OK on the dialog keeps the party: leaving takes a move to the other button.
                val stay = remember { FocusRequester() }
                RequestTvFocus(stay)
                TextButton(onClick = { WakanParty.askLeave(false) }, modifier = Modifier.focusRequester(stay).partyFocus(CircleShape)) {
                    Text(stringResource(Res.string.wakan_party_stay))
                }
            },
        )
    }
}

/** [locking]: the party runs, with its lock and the button back to the evening's choices. */
@Composable
private fun TopBar(locking: Boolean) {
    val running by WakanParty.running.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(WakanPartyIcon, contentDescription = null, tint = PartyAccent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(Res.string.wakan_party_title),
            color = PartyText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (locking) {
            LocalWakanPartyActions.current()
            IconButton(onClick = { WakanParty.editEvening(true) }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(MetrolistIcons.Outlined.Tune, contentDescription = stringResource(Res.string.wakan_party_change), tint = PartyText)
            }
            IconButton(onClick = { WakanParty.setLocked(true) }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(MetrolistIcons.Rounded.Lock, contentDescription = stringResource(Res.string.wakan_party_lock), tint = PartyText)
            }
        }
        // The evening's choices during the party close back to the party; otherwise the cross leaves it.
        IconButton(
            onClick = { if (running && !locking) WakanParty.editEvening(false) else WakanParty.askLeave() },
            modifier = Modifier.partyFocus(CircleShape),
        ) {
            Icon(MetrolistIcons.Outlined.Close, contentDescription = stringResource(Res.string.wakan_party_leave), tint = PartyText)
        }
    }
}

@Composable
private fun SetupView(wide: Boolean) {
    val session = WakanParty.deck?.session
    // A song from the phone has no radio on YouTube, and a video from the Videos part is no song:
    // neither can set the evening's style.
    val playing =
        session
            ?.currentSong
            ?.collectAsState()
            ?.value
            ?.takeUnless {
                WakanLocalIds.isLocal(it.id) ||
                    WakanMusicSeparation.isPlayedAsVideo(it.id) ||
                    WakanMusicSeparation.isVideoOnly(it.id)
            }
    val busy by WakanParty.busy.collectAsState()
    val running by WakanParty.running.collectAsState()
    val eras by WakanParty.eras.collectAsState()
    val styles by WakanParty.wantedGenres.collectAsState()
    var playlist by remember { mutableStateOf(WakanParty.playlist.value) }
    var mix by remember { mutableStateOf(WakanParty.mix.value) }
    // With a playlist, the DJ opens with one of its songs unless the host picks one.
    var seed by remember { mutableStateOf(if (playlist == null) playing else null) }
    var part by remember { mutableStateOf(WakanParty.part.value.takeUnless { it.oneOff } ?: WakanPartyPart.WELCOME) }
    // With a remote, a song picked as the starting point leads straight to the button that starts the evening.
    val isTv = LocalIsTv.current
    val start = remember { FocusRequester() }
    var seedPicked by remember { mutableStateOf(0) }
    if (isTv && seedPicked > 0) {
        LaunchedEffect(seedPicked) {
            withFrameNanos {}
            runCatching { start.requestFocus() }
        }
    }
    val startButton: @Composable () -> Unit = {
        Button(
            onClick = { WakanParty.startPart(seed, part, playlist, mix) },
            // Nothing chosen is enough: the DJ opens with one of the catalogue's hits.
            enabled = !busy && WakanParty.deck != null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .height(56.dp)
                    .focusRequester(start)
                    .partyFocus(CircleShape),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                Text(
                    stringResource(if (running) Res.string.wakan_party_apply else Res.string.wakan_party_start),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
    // With a remote, the screen starts on the evening's kind.
    val firstChoice = remember { FocusRequester() }
    RequestTvFocus(firstChoice)
    val evening: LazyListScope.() -> Unit = {
        item { SectionTitle(stringResource(Res.string.wakan_party_part_first), stringResource(Res.string.wakan_party_part_first_desc)) }
        item {
            ChipChoice(
                WakanPartyPart.main.map { stringResource(it.label) },
                WakanPartyPart.main.indexOf(part),
                Modifier.focusRequester(firstChoice),
            ) { part = WakanPartyPart.main[it] }
        }
        item { BriefSeries() }
    }
    val music: LazyListScope.() -> Unit = {
        item(key = "playlist") {
            PlaylistChoice(
                chosen = playlist,
                mix = mix,
                onChoose = { chosen ->
                    playlist = chosen
                    seed = if (chosen == null) seed ?: playing else null
                },
                onMix = { mix = it },
            )
        }
        item {
            SectionTitle(
                stringResource(Res.string.wakan_party_seed),
                stringResource(if (playlist != null) Res.string.wakan_party_seed_optional else Res.string.wakan_party_seed_desc),
            )
        }
        if (playing != null) {
            item {
                SongRow(
                    song = playing,
                    selected = seed?.id == playing.id,
                    caption = stringResource(Res.string.wakan_party_from_playing),
                    onClick = {
                        seed = playing
                        seedPicked++
                    },
                )
            }
        }
        seed?.takeIf { it.id != playing?.id }?.let { chosen ->
            item { SongRow(song = chosen, selected = true, onClick = {}) }
        }
        searchSection(key = "seed", presets = true) { found ->
            SongRow(song = found, selected = seed?.id == found.id, onClick = {
                seed = found
                seedPicked++
            })
        }
        briefSongs(
            key = "must",
            title = Res.string.wakan_party_must,
            description = Res.string.wakan_party_must_desc,
            songs = WakanPartyBriefSongs.mustPlay,
            toggle = WakanPartyBriefSongs::toggleMustPlay,
        )
        briefSongs(
            key = "moments",
            title = Res.string.wakan_party_key_moments,
            description = Res.string.wakan_party_key_moments_desc,
            songs = WakanPartyBriefSongs.keySongs,
            toggle = WakanPartyBriefSongs::toggleKeySong,
        )
        item { EraSection() }
        item { WantSection() }
        item { AvoidSection() }
        item { RefusalsSection() }
        // On a big screen the button stays in view below the column, however long the results.
        if (!wide) item { startButton() }
    }
    if (wide) {
        Column(Modifier.fillMaxSize()) {
            TopBar(locking = false)
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 32.dp), content = evening)
                Column(Modifier.weight(1f).fillMaxHeight().noJumpRight()) {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp), content = music)
                    startButton()
                }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { TopBar(locking = false) }
            evening()
            music()
        }
    }
}

@Composable
private fun RunningView() {
    val session = WakanParty.deck?.session ?: return
    val song by session.currentSong.collectAsState()
    val isPlaying by session.isPlaying.collectAsState()
    val progress by session.progress.collectAsState()
    val moment by WakanParty.moment.collectAsState()
    val searchOpen by WakanParty.searchOpen.collectAsState()
    val browseOpen by WakanParty.browseOpen.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (searchOpen) {
                SearchPanel()
            } else if (browseOpen) {
                BrowsePanel()
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item { TopBar(locking = true) }
                    item { PartButtons(moment) }
                    item { NowPlaying(song, isPlaying, progress, controls = true) }
                    upcomingAndIdeas()
                }
            }
        }
        PreviewDock()
    }
}

/** The big screen: what plays, large, on the left; what comes, the search and the ideas on the right. */
@Composable
private fun WideRunningView() {
    val session = WakanParty.deck?.session ?: return
    val song by session.currentSong.collectAsState()
    val isPlaying by session.isPlaying.collectAsState()
    val progress by session.progress.collectAsState()
    val moment by WakanParty.moment.collectAsState()
    val searchOpen by WakanParty.searchOpen.collectAsState()
    val browseOpen by WakanParty.browseOpen.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopBar(locking = true)
        Row(Modifier.weight(1f).fillMaxWidth()) {
            BoxWithConstraints(Modifier.weight(0.42f).fillMaxHeight()) {
                // A TV is wide but not tall: the cover leaves room for the title and the buttons below it.
                val cover = (maxHeight - 300.dp).coerceIn(120.dp, 460.dp)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    PartButtons(moment)
                    NowPlaying(song, isPlaying, progress, controls = true, large = true, coverMax = cover)
                }
            }
            Box(Modifier.weight(0.58f).fillMaxHeight().noJumpRight()) {
                if (searchOpen) {
                    SearchPanel()
                } else if (browseOpen) {
                    BrowsePanel()
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) { upcomingAndIdeas() }
                }
            }
        }
        PreviewDock()
    }
}

/**
 * The right-hand column of a big screen: Right from its edge has nothing to reach, and does not jump up to the
 * top bar's cross (the way out of the party).
 */
private fun Modifier.noJumpRight(): Modifier =
    focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }.focusGroup()

/** What comes next, the search button and the ideas: the same on a phone and on a big screen. */
private fun LazyListScope.upcomingAndIdeas() {
    item(key = "upcoming") { UpcomingBlock() }
    item(key = "ideas") { IdeasBlock() }
    item(key = "avoid") { AvoidSection() }
}

private enum class PanelOpener { Find, Browse }

/** The button that opened the search or the playlists, for the way back with a remote. */
private var panelOpener: PanelOpener? = null

@Composable
private fun UpcomingBlock() {
    val session = WakanParty.deck?.session ?: return
    val queue by session.queueState.collectAsState()
    val ahead = queue.entries.drop(queue.currentIndex + 1).take(6)
    // With a remote or a keyboard: OK on the handle picks the song up, the arrows move it, OK puts it down.
    var moving by remember { mutableStateOf<Long?>(null) }
    // A moved row is composed anew in its new place: the handle of the song held takes the focus back.
    val handles = remember { mutableMapOf<Long, FocusRequester>() }
    Column {
        SectionTitle(
            stringResource(Res.string.wakan_party_ahead),
            stringResource(if (moving != null) Res.string.wakan_party_move_keys else Res.string.wakan_party_ahead_desc),
        )
        // Held by its handle, a coming song is dragged to its new place.
        ReorderableColumn(
            list = ahead,
            onSettle = { from, to -> if (from != to) WakanParty.moveUpcoming(ahead[from].key, ahead[to].key) },
        ) { index, entry, dragging ->
            key(entry.key) {
                ReorderableItem {
                    AheadRow(
                        entry = entry,
                        dragging = dragging || moving == entry.key,
                        handle =
                            Modifier
                                .draggableHandle()
                                .focusRequester(handles.getOrPut(entry.key) { FocusRequester() })
                                .moveWithKeys(
                                    moving = moving == entry.key,
                                    onToggle = { moving = if (moving == entry.key) null else entry.key },
                                    onMove = { step -> ahead.getOrNull(index + step)?.let { WakanParty.moveUpcoming(entry.key, it.key) } },
                                ),
                    )
                }
            }
        }
        // A song picked up that plays now, or left the list, is put down.
        LaunchedEffect(ahead) {
            if (ahead.none { it.key == moving }) moving = null
            moving?.let { held -> handles[held]?.let { val _ = runCatching { it.requestFocus() } } }
        }
        // Back from a panel, the remote lands on the button that opened it.
        val find = remember { FocusRequester() }
        val browse = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            val opener = panelOpener
            panelOpener = null
            when (opener) {
                PanelOpener.Find -> find
                PanelOpener.Browse -> browse
                null -> null
            }?.let { val _ = runCatching { it.requestFocus() } }
        }
        Button(
            onClick = {
                panelOpener = PanelOpener.Find
                WakanParty.openSearch(true)
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(52.dp)
                    .focusRequester(find)
                    .partyFocus(CircleShape),
        ) {
            Icon(MetrolistIcons.Outlined.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.wakan_party_find), style = MaterialTheme.typography.titleMedium)
        }
        FilledTonalButton(
            onClick = {
                panelOpener = PanelOpener.Browse
                WakanParty.openBrowse(true)
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .height(52.dp)
                    .focusRequester(browse)
                    .partyFocus(CircleShape),
        ) {
            Icon(MetrolistIcons.Filled.LibraryMusic, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.wakan_party_from_playlists), style = MaterialTheme.typography.titleMedium)
        }
        HeadphonesHint()
    }
}

@Composable
private fun IdeasBlock() {
    val session = WakanParty.deck?.session ?: return
    val queue by session.queueState.collectAsState()
    val suggestions by WakanParty.suggestions.collectAsState()
    // A song already lined up is not an idea either, in another upload, spelling or singer's version.
    val lined = queue.entries.mapTo(mutableSetOf()) { WakanParty.titleKey(it.song) }
    val ideas = suggestions.filter { WakanParty.titleKey(it) !in lined }
    if (ideas.isEmpty()) return
    // Without a pre-listen (the computer), only + is offered: the text says nothing of headphones there.
    val hint = if (WakanParty.preview != null) Res.string.wakan_party_fits_desc else Res.string.wakan_party_fits_desc_add
    Column {
        SectionTitle(stringResource(Res.string.wakan_party_fits), stringResource(hint))
        ideas.forEach { found -> key(found.id) { HostSongRow(found) } }
    }
}

/** The host's search: find a song, listen to it in the headphones, add it where it should go. */
@Composable
private fun SearchPanel() {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { WakanParty.openSearch(false) }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.close), tint = PartyText)
            }
            Text(
                stringResource(Res.string.wakan_party_find),
                color = PartyText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        HeadphonesHint()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            searchSection(key = "take", autoFocus = true) { found -> HostSongRow(found) }
        }
    }
}

/** The host's playlists, then the songs of the one opened: listen in the headphones, add with +. */
@Composable
private fun BrowsePanel() {
    val opened by WakanParty.browsing.collectAsState()
    val guest by WakanParty.guest.collectAsState()
    val playlists by produceState<List<WakanPlaylist>?>(null) { value = WakanParty.playlists() }
    val songs by produceState<List<SongItem>?>(null, opened) { value = opened?.let { WakanParty.playlistSongs(it.id) } }
    // The button that opened the panel is gone: the remote starts on the way back.
    val back = remember { FocusRequester() }
    RequestTvFocus(back)
    // With a remote, a playlist opens on the way back, and closes back on its own row.
    val isTv = LocalIsTv.current
    val rows = remember { mutableMapOf<String, FocusRequester>() }
    var left by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(opened) {
        if (!isTv) return@LaunchedEffect
        val open = opened
        withFrameNanos { }
        if (open != null) {
            left = open.id
            val _ = runCatching { back.requestFocus() }
        } else {
            left?.let { id -> rows[id]?.let { val _ = runCatching { it.requestFocus() } } }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { if (opened != null) WakanParty.browse(null) else WakanParty.openBrowse(false) },
                modifier = Modifier.focusRequester(back).partyFocus(CircleShape),
            ) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.close), tint = PartyText)
            }
            Text(
                opened?.title
                    ?: guest?.let { stringResource(Res.string.wakan_party_guest_playlists, it) }
                    ?: stringResource(Res.string.wakan_party_from_playlists),
                color = PartyText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HeadphonesHint()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            val list = if (opened == null) playlists else songs
            when {
                list == null -> {
                    item { PartyLoading() }
                }

                opened == null -> {
                    val all = playlists.orEmpty()
                    if (all.isEmpty()) item { PartyNote(stringResource(Res.string.wakan_party_playlists_empty)) }
                    items(all, key = { "playlist-" + it.id }) { entry ->
                        val row = rows.getOrPut(entry.id) { FocusRequester() }
                        PlaylistRow(entry, selected = false, modifier = Modifier.focusRequester(row)) { WakanParty.browse(entry) }
                    }
                }

                else -> {
                    val found = songs.orEmpty()
                    if (found.isEmpty()) item { PartyNote(stringResource(Res.string.wakan_party_playlist_failed)) }
                    items(found, key = { "song-" + it.id }) { song -> HostSongRow(song) }
                }
            }
        }
    }
}

/**
 * The evening's own playlist: none (the DJ starts from one song), or one of the host's, used with
 * discoveries or alone.
 */
@Composable
private fun PlaylistChoice(
    chosen: WakanPartyPlaylist?,
    mix: WakanPartyMix,
    onChoose: (WakanPartyPlaylist?) -> Unit,
    onMix: (WakanPartyMix) -> Unit,
) {
    val picking by WakanParty.pickingPlaylist.collectAsState()
    val failed by WakanParty.failedPlaylist.collectAsState()
    // With a remote, the list closed by Back hands the focus back to the card that opened it.
    val card = remember { FocusRequester() }
    val isTv = LocalIsTv.current
    var wasPicking by remember { mutableStateOf(false) }
    LaunchedEffect(picking) {
        if (isTv && wasPicking && !picking) {
            withFrameNanos { }
            val _ = runCatching { card.requestFocus() }
        }
        wasPicking = picking
    }
    Column {
        SectionTitle(stringResource(Res.string.wakan_party_playlist), stringResource(Res.string.wakan_party_playlist_desc))
        ChoiceCard(
            title = chosen?.title ?: stringResource(Res.string.wakan_party_playlist_none),
            description =
                if (chosen ==
                    null
                ) {
                    stringResource(Res.string.wakan_party_playlist_none_desc)
                } else {
                    stringResource(Res.string.wakan_party_playlist_other)
                },
            selected = chosen != null,
            modifier = Modifier.focusRequester(card),
            onClick = { WakanParty.pickPlaylist(!picking) },
        )
        if (chosen != null && failed == chosen.id) PartyNote(stringResource(Res.string.wakan_party_playlist_failed))
        if (picking) {
            val playlists by produceState<List<WakanPlaylist>?>(null) { value = WakanParty.playlists() }
            val all = playlists
            when {
                all == null -> {
                    PartyLoading()
                }

                all.isEmpty() -> {
                    PartyNote(stringResource(Res.string.wakan_party_playlists_empty))
                }

                else -> {
                    if (chosen != null) {
                        ChoiceCard(
                            stringResource(Res.string.wakan_party_playlist_none),
                            stringResource(Res.string.wakan_party_playlist_none_desc),
                            selected = false,
                        ) {
                            onChoose(null)
                            WakanParty.pickPlaylist(false)
                        }
                    }
                    all.forEach { entry ->
                        key(entry.id) {
                            PlaylistRow(entry, selected = entry.id == chosen?.id) {
                                onChoose(WakanPartyPlaylist(entry.id, entry.title))
                                WakanParty.pickPlaylist(false)
                            }
                        }
                    }
                }
            }
        }
        if (chosen != null && !picking) {
            WakanPartyMix.entries.forEach { entry ->
                ChoiceCard(stringResource(entry.label), stringResource(entry.description), selected = entry == mix) { onMix(entry) }
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: WakanPlaylist,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .partyFocus(RoundedCornerShape(12.dp))
            .background(if (selected) PartyAccent.copy(alpha = 0.22f) else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(url = playlist.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(width = 80.dp, height = 45.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                playlist.title,
                color = PartyText,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            playlist.countText?.let { Text(it, color = PartyDim, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
        }
    }
}

@Composable
internal fun PartyLoading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

@Composable
internal fun PartyNote(text: String) {
    Text(
        text,
        color = PartyDim,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LockedView() {
    val session = WakanParty.deck?.session ?: return
    val song by session.currentSong.collectAsState()
    val isPlaying by session.isPlaying.collectAsState()
    val progress by session.progress.collectAsState()
    // With a remote, OK held on the button unlocks, as a long press does.
    val unlock = remember { FocusRequester() }
    RequestTvFocus(unlock)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        NowPlaying(song, isPlaying, progress, controls = false)
        Spacer(Modifier.height(32.dp))
        Text(
            stringResource(Res.string.wakan_party_unlock),
            color = PartyDim,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .focusRequester(unlock)
                    .partyFocus(RoundedCornerShape(24.dp))
                    .border(1.dp, PartyDim, RoundedCornerShape(24.dp))
                    .combinedClickable(onClick = {}, onLongClick = { WakanParty.setLocked(false) })
                    .padding(horizontal = 24.dp, vertical = 14.dp),
        )
    }
}

/** One button a part, as the host starts them (brief-soiree.md), and the slows and group dance when the brief has them. */
@Composable
private fun PartButtons(moment: WakanPartyMoment) {
    val catalog by WakanParty.catalogOn.collectAsState()
    if (!catalog) {
        MomentChips(moment)
        return
    }
    val current by WakanParty.part.collectAsState()
    val keySongs by WakanPartyBriefSongs.keySongs.collectAsState()
    val parts =
        WakanPartyPart.main +
            listOfNotNull(
                WakanPartyPart.SLOWS.takeIf { Settings.shared.wakanPartySlows > 0 },
                WakanPartyPart.COLLECTIVE.takeIf { Settings.shared.wakanPartyCollective },
            )
    Text(
        stringResource(Res.string.wakan_party_parts_desc),
        color = PartyDim,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        parts.forEach { entry ->
            FilterChip(
                selected = entry == current,
                onClick = { WakanParty.launchPart(entry) },
                label = { Text(stringResource(entry.label)) },
                leadingIcon = { Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
        // The key moments: their song comes in now, after a fade.
        keySongs.forEach { song ->
            AssistChip(
                onClick = { WakanParty.playNow(song) },
                label = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp), tint = PartyAccent) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
    StyleChips()
}

/** The styles, one at a time, changed whenever the host likes: one row to slide, so the list of songs stays in sight. */
@Composable
private fun StyleChips() {
    val current by WakanParty.style.collectAsState()
    Text(
        stringResource(Res.string.wakan_party_styles_desc),
        color = PartyDim,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    LazyRow(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(listOf(null) + WakanPartyStyle.entries) { style ->
            FilterChip(
                selected = style == current,
                onClick = { WakanParty.launchStyle(style) },
                label = { Text(stringResource(style?.label ?: Res.string.wakan_party_style_all)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** A list of the brief's songs: those chosen, one touch takes one off, and a search to add more. */
private fun LazyListScope.briefSongs(
    key: String,
    title: StringResource,
    description: StringResource,
    songs: StateFlow<List<SongItem>>,
    toggle: (SongItem) -> Unit,
) {
    item(key = "brief-$key") {
        val chosen by songs.collectAsState()
        Column {
            SectionTitle(stringResource(title), stringResource(description))
            chosen.forEach { song -> SongRow(song = song, selected = true, onClick = { toggle(song) }) }
        }
    }
    searchSection(key = key) { found ->
        val chosen by songs.collectAsState()
        SongRow(song = found, selected = chosen.any { it.id == found.id }, onClick = { toggle(found) })
    }
}

/** A row of choices, one selected. */
@Composable
private fun ChipChoice(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onChoose: (Int) -> Unit,
) {
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { i, label ->
            FilterChip(
                selected = i == selected,
                onClick = { onChoose(i) },
                label = { Text(label) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** How many slows a series holds, and whether the group dance has its button. */
@Composable
private fun BriefSeries() {
    var slows by remember { mutableStateOf(Settings.shared.wakanPartySlows) }
    var collective by remember { mutableStateOf(Settings.shared.wakanPartyCollective) }
    val counts = listOf(0, 3, 6)
    Column {
        SectionTitle(stringResource(Res.string.wakan_party_slows), stringResource(Res.string.wakan_party_slows_desc))
        ChipChoice(
            listOf(
                stringResource(Res.string.wakan_party_slows_none),
                stringResource(Res.string.wakan_party_slows_few),
                stringResource(Res.string.wakan_party_slows_many),
            ),
            counts.indexOf(slows).takeIf { it >= 0 } ?: 1,
        ) {
            slows = counts[it]
            Settings.shared.wakanPartySlows = slows
        }
        SectionTitle(stringResource(Res.string.wakan_party_collective), stringResource(Res.string.wakan_party_collective_desc))
        ChipChoice(
            listOf(stringResource(Res.string.wakan_party_yes), stringResource(Res.string.wakan_party_no)),
            if (collective) 0 else 1,
        ) {
            collective = it == 0
            Settings.shared.wakanPartyCollective = collective
        }
    }
}

/** The host's refusals kept for good: one touch gives a song or an artist back. */
@Composable
private fun RefusalsSection() {
    var refusals by remember { mutableStateOf(WakanPartyRefusals.all()) }
    if (refusals.isEmpty()) return
    Column {
        SectionTitle(stringResource(Res.string.wakan_party_refusals), stringResource(Res.string.wakan_party_refusals_desc))
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            refusals.forEach { refusal ->
                FilterChip(
                    selected = true,
                    onClick = {
                        WakanPartyRefusals.remove(refusal)
                        refusals = WakanPartyRefusals.all()
                    },
                    label = {
                        Text(
                            if (refusal.kind == WakanPartyRefusals.ARTIST) {
                                stringResource(Res.string.wakan_party_refusal_artist, refusal.artist)
                            } else {
                                "${refusal.title} · ${refusal.artist}"
                            },
                        )
                    },
                    leadingIcon = { Icon(MetrolistIcons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
                )
            }
        }
    }
}

@Composable
private fun MomentChips(moment: WakanPartyMoment) {
    val kind by WakanParty.kind.collectAsState()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        kind.moments.forEach { entry ->
            FilterChip(
                selected = entry == moment,
                onClick = { WakanParty.setMoment(entry) },
                label = { Text(stringResource(entry.label)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
private fun NowPlaying(
    song: SongItem?,
    isPlaying: Boolean,
    progress: Float,
    controls: Boolean,
    large: Boolean = false,
    coverMax: Dp = if (large) 460.dp else 320.dp,
) {
    val session = WakanParty.deck?.session
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            url = song?.thumbnail,
            contentDescription = song?.title,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(if (large) 0.7f else 0.5f).widthIn(max = coverMax).aspectRatio(1f),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            song?.title.orEmpty(),
            color = PartyText,
            style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            // Beside the list on a TV or a computer, one line: a long title would push the buttons off the screen.
            maxLines = if (large) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(song?.artistNames().orEmpty(), color = PartyDim, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = PartyAccent,
            modifier = Modifier.fillMaxWidth().height(6.dp),
        )
        if (controls && session != null) {
            Spacer(Modifier.height(12.dp))
            // With a remote, the party starts on play/pause.
            val play = remember { FocusRequester() }
            RequestTvFocus(play)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                FilledIconButton(
                    onClick = session::togglePlayPause,
                    modifier = Modifier.size(64.dp).focusRequester(play).partyFocus(CircleShape),
                ) {
                    Icon(
                        if (isPlaying) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = { session.currentQueueEntry()?.let(WakanParty::dislike) }, modifier = Modifier.partyFocus(CircleShape)) {
                    Icon(
                        MetrolistIcons.Outlined.ThumbDown,
                        contentDescription = stringResource(Res.string.wakan_party_dislike),
                        tint = PartyText,
                    )
                }
                IconButton(onClick = { session.currentQueueEntry()?.let(WakanParty::banArtist) }, modifier = Modifier.partyFocus(CircleShape)) {
                    Icon(
                        MetrolistIcons.Outlined.Block,
                        contentDescription = stringResource(Res.string.wakan_party_ban_artist),
                        tint = PartyText,
                    )
                }
                // Pressed before the DJ has the next song: kept, and said so until the song changes.
                val skipPending by WakanParty.skipPending.collectAsState()
                FilledTonalButton(onClick = WakanParty::skip, modifier = Modifier.partyFocus(CircleShape)) {
                    if (skipPending) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(MetrolistIcons.Rounded.SkipNext, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (skipPending) Res.string.wakan_party_skip_pending else Res.string.wakan_party_skip), maxLines = 1)
                }
            }
        }
    }
}

/** Says where the pre-listen plays, or that headphones are needed for it. */
@Composable
private fun HeadphonesHint() {
    val preview = WakanParty.preview ?: return
    val state by preview.state.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(MetrolistIcons.Outlined.Headphones, contentDescription = null, tint = PartyAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            state.headphones?.let {
                stringResource(Res.string.wakan_party_headphones_on, it.ifBlank { stringResource(Res.string.wakan_split_kind_usb) })
            }
                ?: stringResource(Res.string.wakan_party_headphones_none),
            color = PartyDim,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    // Plugging the headphones after the speaker made the phone drop the speaker (17/12, measured on his phone):
    // one touch on it in the phone's output choice gives it back, the headphones staying for the pre-listen.
    state.speakerSetAside?.let { speaker ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
            Text(
                if (speaker.isBlank()) {
                    stringResource(Res.string.wakan_party_speaker_set_aside_unnamed)
                } else {
                    stringResource(Res.string.wakan_party_speaker_set_aside, speaker)
                },
                color = PartyText,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = preview::bringBackSpeaker, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(MetrolistIcons.AutoMirrored.Outlined.VolumeUp, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.wakan_party_speaker_back))
            }
        }
    }
}

/** The pre-listen, docked at the bottom so it stays in reach wherever the host is in the screen. */
@Composable
private fun PreviewDock() {
    val preview = WakanParty.preview ?: return
    val state by preview.state.collectAsState()
    val song = state.song ?: return
    Surface(color = Color(0xFF2A1748), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(MetrolistIcons.Outlined.Headphones, contentDescription = null, tint = PartyAccent)
                Spacer(Modifier.width(10.dp))
                SongTexts(song, Modifier.weight(1f))
                AddButton(song)
                IconButton(onClick = preview::stop, modifier = Modifier.partyFocus(CircleShape)) {
                    Icon(MetrolistIcons.Outlined.Close, contentDescription = stringResource(Res.string.close), tint = PartyText)
                }
            }
            when {
                state.failed -> {
                    Text(
                        stringResource(
                            when (state.problem) {
                                WakanPreviewProblem.NO_FILE -> Res.string.wakan_party_preview_no_file
                                WakanPreviewProblem.NOT_IN_HEADPHONES -> Res.string.wakan_party_preview_not_routed
                                WakanPreviewProblem.CANNOT_PLAY, null -> Res.string.wakan_party_preview_failed
                            },
                        ),
                        color = PartyAccent,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }

                state.loading -> {
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = PartyAccent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(Res.string.wakan_party_preview_loading), color = PartyDim)
                    }
                }

                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = preview::toggle, modifier = Modifier.partyFocus(CircleShape)) {
                            Icon(
                                if (state.playing) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = PartyText,
                            )
                        }
                        Slider(
                            value = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f,
                            onValueChange = { preview.seekTo((it * state.durationMs).toLong()) },
                            modifier = Modifier.weight(1f).partyFocus(RoundedCornerShape(12.dp)),
                        )
                        Text(
                            "${formatTime(state.positionMs)} / ${formatTime(state.durationMs)}",
                            color = PartyDim,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp),
                        )
                    }
                    if (state.headphonesSilent) {
                        Text(
                            stringResource(Res.string.wakan_party_preview_volume_zero),
                            color = PartyAccent,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** "+": where the host's song goes: right after this one, at the end of the list, or now with a fade. */
@Composable
private fun AddButton(song: SongItem) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledIconButton(onClick = { open = true }, modifier = Modifier.partyFocus(CircleShape)) {
            Icon(MetrolistIcons.Filled.Add, contentDescription = stringResource(Res.string.wakan_party_add))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_party_next)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
                onClick = {
                    open = false
                    WakanParty.playNext(song)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_party_add_end)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
                onClick = {
                    open = false
                    WakanParty.addToEnd(song)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_party_now)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
                onClick = {
                    open = false
                    WakanParty.preview?.stop()
                    WakanParty.playNow(song)
                },
            )
        }
    }
}

@Composable
private fun AheadRow(
    entry: MusicQueueEntry,
    dragging: Boolean,
    handle: Modifier,
) {
    val preview =
        WakanParty.preview?.takeIf {
            it.state
                .collectAsState()
                .value.headphones != null
        }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (dragging) PartySurface else Color.Transparent)
            .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            MetrolistIcons.Outlined.DragIndicator,
            contentDescription = stringResource(Res.string.wakan_party_move),
            tint = PartyDim,
            modifier = handle.size(40.dp).padding(8.dp),
        )
        AsyncImage(url = entry.song.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        SongTexts(entry.song, Modifier.weight(1f))
        if (preview != null) {
            IconButton(onClick = { preview.play(entry.song) }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(
                    MetrolistIcons.Outlined.Headphones,
                    contentDescription = stringResource(Res.string.wakan_party_listen),
                    tint = PartyText,
                )
            }
        }
        val replacing by WakanParty.replacing.collectAsState()
        if (entry.key in replacing) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = PartyAccent, strokeWidth = 2.dp)
            }
        } else {
            IconButton(onClick = { WakanParty.remove(entry) }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(
                    MetrolistIcons.Outlined.Refresh,
                    contentDescription = stringResource(Res.string.wakan_party_remove),
                    tint = PartyAccent,
                )
            }
        }
        IconButton(onClick = { WakanParty.dislike(entry) }, modifier = Modifier.partyFocus(CircleShape)) {
            Icon(MetrolistIcons.Outlined.ThumbDown, contentDescription = stringResource(Res.string.wakan_party_dislike), tint = PartyDim)
        }
        IconButton(onClick = { WakanParty.banArtist(entry) }, modifier = Modifier.partyFocus(CircleShape)) {
            Icon(MetrolistIcons.Outlined.Block, contentDescription = stringResource(Res.string.wakan_party_ban_artist), tint = PartyDim)
        }
    }
}

/** A song the host may take: listen in the headphones, then "+" to add it. */
@Composable
private fun HostSongRow(song: SongItem) {
    val preview = WakanParty.preview
    val previewState = preview?.state?.collectAsState()?.value
    val queue =
        WakanParty.deck
            ?.session
            ?.queueState
            ?.collectAsState()
            ?.value
    val added = queue?.entries?.drop(queue.currentIndex.coerceAtLeast(0))?.any { it.song.id == song.id } == true
    val listening = previewState?.song?.id == song.id
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .background(if (listening) PartyAccent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(url = song.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            SongTexts(song, Modifier)
            if (added) Text(stringResource(Res.string.wakan_party_added), color = PartyAccent, style = MaterialTheme.typography.labelMedium)
        }
        if (preview != null && previewState?.headphones != null) {
            IconButton(onClick = { preview.play(song) }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(
                    MetrolistIcons.Outlined.Headphones,
                    contentDescription = stringResource(Res.string.wakan_party_listen),
                    tint = PartyAccent,
                )
            }
        }
        AddButton(song)
    }
}

/** A search field and its song results, each drawn by [row]. */
private fun LazyListScope.searchSection(
    key: String,
    autoFocus: Boolean = false,
    presets: Boolean = false,
    row: @Composable (SongItem) -> Unit,
) {
    item(key = "search-$key") { SearchBlock(autoFocus, presets, row) }
}

/** Ready-made starting points: one tap searches them. */
private val SearchPresets =
    listOf(
        Res.string.wakan_party_preset_christmas,
        Res.string.wakan_party_preset_80s,
        Res.string.wakan_party_preset_french,
        Res.string.wakan_party_preset_hits,
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchBlock(
    autoFocus: Boolean,
    presets: Boolean,
    row: @Composable (SongItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // The search is kept while the host goes back to the party and returns to it.
    // The field's own state: only it lets a remote pass over the field without the keyboard opening.
    val field = rememberTextFieldState(if (autoFocus) WakanParty.lastQuery else "")
    val query = field.text.toString()
    var results by remember { mutableStateOf(if (autoFocus) WakanParty.lastResults else null) }
    val focusRequester = remember { FocusRequester() }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    // With a remote the arrows go past the field; OK on it opens the keyboard.
    val isTv = LocalIsTv.current
    var fieldFocused by remember { mutableStateOf(false) }
    var keyboardRequested by remember { mutableStateOf(false) }

    fun run() {
        val typed = field.text.toString()
        if (typed.isBlank()) return
        // The results are what matters now: the keyboard would hide them.
        keyboard?.hide()
        // With a remote, focus stays on the chip or field pressed: cleared, it would land back on the first column.
        if (isTv) keyboardRequested = false else focus.clearFocus()
        searching = true
        searchJob?.cancel()
        searchJob =
            scope.launch {
                val found = WakanParty.search(typed.trim()).take(12)
                results = found
                if (autoFocus) {
                    WakanParty.lastQuery = typed
                    WakanParty.lastResults = found
                }
                searching = false
            }
    }
    Column {
        if (presets) {
            val labels = SearchPresets.map { stringResource(it) }
            // On lines of their own when they do not fit: a row scrolled sideways hides the last ones from a mouse.
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                labels.forEach { label ->
                    FilterChip(
                        selected = query == label,
                        onClick = {
                            field.setTextAndPlaceCursorAtEnd(label)
                            run()
                        },
                        label = { Text(label) },
                        modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
                    )
                }
            }
        }
        OutlinedTextField(
            state = field,
            lineLimits = TextFieldLineLimits.SingleLine,
            placeholder = { Text(stringResource(Res.string.wakan_party_search)) },
            leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = !isTv || keyboardRequested),
            onKeyboardAction = { run() },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .focusRequester(focusRequester)
                    .partyFocus(RoundedCornerShape(4.dp))
                    .onFocusChanged {
                        fieldFocused = it.isFocused
                        if (!it.hasFocus) keyboardRequested = false
                    }.onPreviewKeyEvent { event ->
                        if (!isTv || !fieldFocused) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionCenter, Key.Enter -> {
                                if (event.type == KeyEventType.KeyUp) {
                                    keyboardRequested = true
                                    keyboard?.show()
                                }
                                true
                            }

                            Key.DirectionUp -> {
                                event.type == KeyEventType.KeyDown && focus.moveFocus(FocusDirection.Up)
                            }

                            Key.DirectionDown -> {
                                event.type == KeyEventType.KeyDown && focus.moveFocus(FocusDirection.Down)
                            }

                            else -> {
                                false
                            }
                        }
                    },
        )
        if (autoFocus && results == null) LaunchedEffect(Unit) { focusRequester.requestFocus() }
        results?.let { found ->
            if (found.isEmpty()) {
                Text(stringResource(Res.string.wakan_party_no_results), color = PartyDim, modifier = Modifier.padding(horizontal = 20.dp))
            }
            found.forEach { song -> row(song) }
        }
    }
}

/** The styles the DJ keeps out, saved for the next parties. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EraSection() {
    val chosen by WakanParty.eras.collectAsState()
    SectionTitle(stringResource(Res.string.wakan_party_eras), stringResource(Res.string.wakan_party_eras_desc))
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WakanPartyEra.entries.forEach { era ->
            val on = era in chosen
            FilterChip(
                selected = on,
                onClick = { WakanParty.setEra(era, !on) },
                label = { Text(stringResource(era.label)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
private fun WantSection() {
    val chosen by WakanParty.wantedGenres.collectAsState()
    SectionTitle(stringResource(Res.string.wakan_party_want), stringResource(Res.string.wakan_party_want_desc))
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WakanPartyGenre.wanted.forEach { genre ->
            val on = genre.deezerId in chosen
            FilterChip(
                selected = on,
                onClick = { WakanParty.setWanted(genre, !on) },
                label = { Text(stringResource(genre.label)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
private fun AvoidSection() {
    val avoided by WakanParty.avoidedGenres.collectAsState()
    SectionTitle(stringResource(Res.string.wakan_party_avoid), stringResource(Res.string.wakan_party_avoid_desc))
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WakanPartyGenre.entries.forEach { genre ->
            val off = genre.deezerId in avoided
            FilterChip(
                selected = off,
                onClick = { WakanParty.setAvoided(genre, !off) },
                label = { Text(stringResource(genre.label)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
                leadingIcon =
                    if (off) {
                        (
                            {
                                Icon(
                                    MetrolistIcons.Outlined.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        )
                    } else {
                        null
                    },
            )
        }
    }
}

@Composable
private fun ChoiceCard(
    title: String,
    description: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .partyFocus(RoundedCornerShape(16.dp))
            .background(if (selected) PartyAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .border(if (selected) 2.dp else 0.dp, if (selected) PartyAccent else Color.Transparent, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Text(title, color = PartyText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(description, color = PartyDim, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SongRow(
    song: SongItem,
    selected: Boolean,
    caption: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .partyFocus(RoundedCornerShape(12.dp))
            .background(if (selected) PartyAccent.copy(alpha = 0.22f) else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(url = song.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            caption?.let { Text(it, color = PartyAccent, style = MaterialTheme.typography.labelMedium) }
            SongTexts(song, Modifier)
        }
    }
}

@Composable
internal fun SongTexts(
    song: SongItem,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(song.title, color = PartyText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            song.artistNames(),
            color = PartyDim,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SectionTitle(
    title: String,
    description: String?,
) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)) {
        Text(title, color = PartyAccent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        description?.let { Text(it, color = PartyDim, style = MaterialTheme.typography.bodyMedium) }
    }
}

internal fun SongItem.artistNames() = artists.joinToString { it.name }

/**
 * A coming song's handle, for a remote or a keyboard: OK picks the song up ([moving]), up and down move it
 * one place ([onMove] with -1 or 1), OK or Back puts it down. A finger drags the same handle.
 */
@Composable
private fun Modifier.moveWithKeys(
    moving: Boolean,
    onToggle: () -> Unit,
    onMove: (Int) -> Unit,
): Modifier =
    partyFocus(CircleShape).onPreviewKeyEvent { event ->
        when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (event.type == KeyEventType.KeyUp) onToggle()
                true
            }

            Key.Back, Key.Escape -> {
                if (!moving) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) onToggle()
                true
            }

            Key.DirectionUp, Key.DirectionDown -> {
                if (!moving) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) onMove(if (event.key == Key.DirectionUp) -1 else 1)
                true
            }

            // A held song keeps the focus: it is put down before going elsewhere.
            Key.DirectionLeft, Key.DirectionRight -> {
                moving
            }

            else -> {
                false
            }
        }
    }.focusable()
