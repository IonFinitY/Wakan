/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.metrolist.shared.generated.resources.wakan_party_avoid_desc
import com.metrolist.shared.generated.resources.wakan_party_change
import com.metrolist.shared.generated.resources.wakan_party_dislike
import com.metrolist.shared.generated.resources.wakan_party_find
import com.metrolist.shared.generated.resources.wakan_party_fits
import com.metrolist.shared.generated.resources.wakan_party_fits_desc
import com.metrolist.shared.generated.resources.wakan_party_fits_desc_add
import com.metrolist.shared.generated.resources.wakan_party_from_playing
import com.metrolist.shared.generated.resources.wakan_party_from_playlists
import com.metrolist.shared.generated.resources.wakan_party_headphones_none
import com.metrolist.shared.generated.resources.wakan_party_headphones_on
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
import com.metrolist.shared.generated.resources.wakan_party_remove
import com.metrolist.shared.generated.resources.wakan_party_search
import com.metrolist.shared.generated.resources.wakan_party_seed
import com.metrolist.shared.generated.resources.wakan_party_seed_desc
import com.metrolist.shared.generated.resources.wakan_party_seed_optional
import com.metrolist.shared.generated.resources.wakan_party_skip
import com.metrolist.shared.generated.resources.wakan_party_start
import com.metrolist.shared.generated.resources.wakan_party_stay
import com.metrolist.shared.generated.resources.wakan_party_title
import com.metrolist.shared.generated.resources.wakan_party_unlock
import com.metrolist.shared.generated.resources.wakan_split_kind_usb
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.MusicQueueEntry
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.icons.materialSymbol
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableColumn

private val PartyBackground = Brush.verticalGradient(listOf(Color(0xFF1A0B2E), Color(0xFF0B0B14)))
private val PartyAccent = Color(0xFFFFB627)
private val PartyText = Color.White
private val PartyDim = Color.White.copy(alpha = 0.65f)
private val PartySurface = Color.White.copy(alpha = 0.08f)
private val WIDE_LAYOUT = 840.dp

/** Material Symbols "celebration": the party mode's own mark. */
val WakanPartyIcon: ImageVector by lazy {
    materialSymbol(
        name = "Outlined.Celebration",
        pathData =
            "m80-80 200-560 360 360L80-80Zm132-132 282-100-182-182-100 282Zm370-246-42-42 224-224q32-32 77-32t77 32l24 24-42 42-24-24q-14-14-35-14t-35 14L582-458ZM422-618l-42-42 24-24q14-14 14-34t-14-34l-26-26 42-42 26 26q32 32 32 76t-32 76l-24 24Zm80 80-42-42 144-144q14-14 14-35t-14-35l-64-64 42-42 64 64q32 32 32 77t-32 77L502-538Zm160 160-42-42 64-64q32-32 77-32t77 32l64 64-42 42-64-64q-14-14-35-14t-35 14l-64 64ZM212-212Z",
    )
}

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
    BoxWithConstraints(Modifier.fillMaxSize().background(PartyBackground).safeDrawingPadding()) {
        // A computer or a tablet: what plays on one side, everything else on the other, nothing to scroll to.
        val wide = maxWidth >= WIDE_LAYOUT
        when {
            locked -> LockedView()
            running && editing -> SetupView(wide)
            running && wide -> WideRunningView()
            running -> RunningView()
            else -> SetupView(wide)
        }
    }
    if (leaveAsked) {
        AlertDialog(
            onDismissRequest = { WakanParty.askLeave(false) },
            title = { Text(stringResource(Res.string.wakan_party_leave)) },
            text = { Text(stringResource(Res.string.wakan_party_leave_desc)) },
            confirmButton = { TextButton(onClick = { WakanParty.leave() }) { Text(stringResource(Res.string.wakan_party_leave_confirm)) } },
            dismissButton = { TextButton(onClick = { WakanParty.askLeave(false) }) { Text(stringResource(Res.string.wakan_party_stay)) } },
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
            IconButton(onClick = { WakanParty.editEvening(true) }) {
                Icon(MetrolistIcons.Outlined.Tune, contentDescription = stringResource(Res.string.wakan_party_change), tint = PartyText)
            }
            IconButton(onClick = { WakanParty.setLocked(true) }) {
                Icon(MetrolistIcons.Rounded.Lock, contentDescription = stringResource(Res.string.wakan_party_lock), tint = PartyText)
            }
        }
        // The evening's choices during the party close back to the party; otherwise the cross leaves it.
        IconButton(onClick = { if (running && !locking) WakanParty.editEvening(false) else WakanParty.askLeave() }) {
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
    var playlist by remember { mutableStateOf(WakanParty.playlist.value) }
    var mix by remember { mutableStateOf(WakanParty.mix.value) }
    // With a playlist, the DJ opens with one of its songs unless the host picks one.
    var seed by remember { mutableStateOf(if (playlist == null) playing else null) }
    var kind by remember { mutableStateOf(WakanParty.kind.value) }
    var moment by remember {
        mutableStateOf(
            WakanParty.moment.value.takeIf { it in WakanParty.kind.value.moments } ?: kind.moments.first(),
        )
    }
    val startButton: @Composable () -> Unit = {
        Button(
            onClick = { WakanParty.start(seed, kind, moment, playlist, mix) },
            enabled = (seed != null || playlist != null) && !busy && WakanParty.deck != null,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(56.dp),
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
    val evening: LazyListScope.() -> Unit = {
        item { SectionTitle(stringResource(Res.string.wakan_party_kind), stringResource(Res.string.wakan_party_kind_hint)) }
        items(WakanPartyKind.entries) { entry ->
            ChoiceCard(stringResource(entry.label), stringResource(entry.description), selected = entry == kind) {
                kind = entry
                moment = entry.moments.first()
            }
        }
        item { SectionTitle(stringResource(Res.string.wakan_party_moment), stringResource(Res.string.wakan_party_moment_hint)) }
        items(kind.moments, key = { "moment-${it.name}" }) { entry ->
            ChoiceCard(stringResource(entry.label), stringResource(entry.description), selected = entry == moment) { moment = entry }
        }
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
                    onClick = { seed = playing },
                )
            }
        }
        seed?.takeIf { it.id != playing?.id }?.let { chosen ->
            item { SongRow(song = chosen, selected = true, onClick = {}) }
        }
        searchSection(key = "seed", presets = true) { found ->
            SongRow(song = found, selected = seed?.id == found.id, onClick = {
                seed =
                    found
            })
        }
        item { AvoidSection() }
        // On a big screen the button stays in view below the column, however long the results.
        if (!wide) item { startButton() }
    }
    if (wide) {
        Column(Modifier.fillMaxSize()) {
            TopBar(locking = false)
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 32.dp), content = evening)
                Column(Modifier.weight(1f).fillMaxHeight()) {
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
                    item { MomentChips(moment) }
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
            Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                MomentChips(moment)
                NowPlaying(song, isPlaying, progress, controls = true, large = true)
            }
            Box(Modifier.weight(0.58f).fillMaxHeight()) {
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

/** What comes next, the search button and the ideas: the same on a phone and on a big screen. */
private fun LazyListScope.upcomingAndIdeas() {
    item(key = "upcoming") { UpcomingBlock() }
    item(key = "ideas") { IdeasBlock() }
    item(key = "avoid") { AvoidSection() }
}

@Composable
private fun UpcomingBlock() {
    val session = WakanParty.deck?.session ?: return
    val queue by session.queueState.collectAsState()
    val ahead = queue.entries.drop(queue.currentIndex + 1).take(6)
    Column {
        SectionTitle(stringResource(Res.string.wakan_party_ahead), stringResource(Res.string.wakan_party_ahead_desc))
        // Held by its handle, a coming song is dragged to its new place.
        ReorderableColumn(
            list = ahead,
            onSettle = { from, to -> if (from != to) WakanParty.moveUpcoming(ahead[from].key, ahead[to].key) },
        ) { _, entry, dragging ->
            key(entry.key) {
                ReorderableItem {
                    AheadRow(entry, dragging, Modifier.draggableHandle())
                }
            }
        }
        Button(
            onClick = { WakanParty.openSearch(true) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
        ) {
            Icon(MetrolistIcons.Outlined.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.wakan_party_find), style = MaterialTheme.typography.titleMedium)
        }
        FilledTonalButton(
            onClick = { WakanParty.openBrowse(true) },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).height(52.dp),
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
            IconButton(onClick = { WakanParty.openSearch(false) }) {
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
    var opened by remember { mutableStateOf<WakanPlaylist?>(null) }
    val playlists by produceState<List<WakanPlaylist>?>(null) { value = WakanParty.playlists() }
    val songs by produceState<List<SongItem>?>(null, opened) { value = opened?.let { WakanParty.playlistSongs(it.id) } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (opened != null) opened = null else WakanParty.openBrowse(false) }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.close), tint = PartyText)
            }
            Text(
                opened?.title ?: stringResource(Res.string.wakan_party_from_playlists),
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
                    items(all, key = { "playlist-" + it.id }) { entry -> PlaylistRow(entry, selected = false) { opened = entry } }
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
    var picking by remember { mutableStateOf(false) }
    val failed by WakanParty.failedPlaylist.collectAsState()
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
            onClick = { picking = !picking },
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
                            picking = false
                        }
                    }
                    all.forEach { entry ->
                        key(entry.id) {
                            PlaylistRow(entry, selected = entry.id == chosen?.id) {
                                onChoose(WakanPartyPlaylist(entry.id, entry.title))
                                picking = false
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
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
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
private fun PartyLoading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

@Composable
private fun PartyNote(text: String) {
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
                    .border(1.dp, PartyDim, RoundedCornerShape(24.dp))
                    .combinedClickable(onClick = {}, onLongClick = { WakanParty.setLocked(false) })
                    .padding(horizontal = 24.dp, vertical = 14.dp),
        )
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
) {
    val session = WakanParty.deck?.session
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            url = song?.thumbnail,
            contentDescription = song?.title,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(if (large) 0.7f else 0.5f).widthIn(max = if (large) 460.dp else 320.dp).aspectRatio(1f),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            song?.title.orEmpty(),
            color = PartyText,
            style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                FilledIconButton(onClick = session::togglePlayPause, modifier = Modifier.size(64.dp)) {
                    Icon(
                        if (isPlaying) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = { session.currentQueueEntry()?.let(WakanParty::dislike) }) {
                    Icon(
                        MetrolistIcons.Outlined.ThumbDown,
                        contentDescription = stringResource(Res.string.wakan_party_dislike),
                        tint = PartyText,
                    )
                }
                FilledTonalButton(onClick = WakanParty::skip) {
                    Icon(MetrolistIcons.Rounded.SkipNext, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.wakan_party_skip))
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
                IconButton(onClick = preview::stop) {
                    Icon(MetrolistIcons.Outlined.Close, contentDescription = stringResource(Res.string.close), tint = PartyText)
                }
            }
            when {
                state.failed -> {
                    Text(
                        stringResource(Res.string.wakan_party_preview_failed),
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
                        IconButton(onClick = preview::toggle) {
                            Icon(
                                if (state.playing) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = PartyText,
                            )
                        }
                        Slider(
                            value = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f,
                            onValueChange = { preview.seekTo((it * state.durationMs).toLong()) },
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${formatTime(state.positionMs)} / ${formatTime(state.durationMs)}",
                            color = PartyDim,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp, end = 8.dp),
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
        FilledIconButton(onClick = { open = true }) {
            Icon(MetrolistIcons.Filled.Add, contentDescription = stringResource(Res.string.wakan_party_add))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_party_next)) },
                onClick = {
                    open = false
                    WakanParty.playNext(song)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_party_add_end)) },
                onClick = {
                    open = false
                    WakanParty.addToEnd(song)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wakan_party_now)) },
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
            IconButton(onClick = { preview.play(entry.song) }) {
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
            IconButton(onClick = { WakanParty.remove(entry) }) {
                Icon(
                    MetrolistIcons.Outlined.Refresh,
                    contentDescription = stringResource(Res.string.wakan_party_remove),
                    tint = PartyAccent,
                )
            }
        }
        IconButton(onClick = { WakanParty.dislike(entry) }) {
            Icon(MetrolistIcons.Outlined.ThumbDown, contentDescription = stringResource(Res.string.wakan_party_dislike), tint = PartyDim)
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
    val added = queue?.entries?.drop(queue.currentIndex)?.any { it.song.id == song.id } == true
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
            IconButton(onClick = { preview.play(song) }) {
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

@Composable
private fun SearchBlock(
    autoFocus: Boolean,
    presets: Boolean,
    row: @Composable (SongItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // The search is kept while the host goes back to the party and returns to it.
    var query by remember { mutableStateOf(if (autoFocus) WakanParty.lastQuery else "") }
    var results by remember { mutableStateOf(if (autoFocus) WakanParty.lastResults else null) }
    val focusRequester = remember { FocusRequester() }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    fun run() {
        if (query.isBlank()) return
        // The results are what matters now: the keyboard would hide them.
        keyboard?.hide()
        focus.clearFocus()
        searching = true
        searchJob?.cancel()
        searchJob =
            scope.launch {
                val found = WakanParty.search(query.trim()).take(12)
                results = found
                if (autoFocus) {
                    WakanParty.lastQuery = query
                    WakanParty.lastResults = found
                }
                searching = false
            }
    }
    Column {
        if (presets) {
            val labels = SearchPresets.map { stringResource(it) }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                labels.forEach { label ->
                    FilterChip(
                        selected = query == label,
                        onClick = {
                            query = label
                            run()
                        },
                        label = { Text(label) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text(stringResource(Res.string.wakan_party_search)) },
            leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focusRequester),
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
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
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
private fun SongTexts(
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
private fun SectionTitle(
    title: String,
    description: String?,
) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)) {
        Text(title, color = PartyAccent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        description?.let { Text(it, color = PartyDim, style = MaterialTheme.typography.bodyMedium) }
    }
}

private fun SongItem.artistNames() = artists.joinToString { it.name }
