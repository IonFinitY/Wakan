package com.metrolist.shared.wakan.link

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.move_down
import com.metrolist.shared.generated.resources.move_up
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.wakan_party_add
import com.metrolist.shared.generated.resources.wakan_party_add_end
import com.metrolist.shared.generated.resources.wakan_party_added
import com.metrolist.shared.generated.resources.wakan_party_ahead
import com.metrolist.shared.generated.resources.wakan_party_ban_artist
import com.metrolist.shared.generated.resources.wakan_party_dislike
import com.metrolist.shared.generated.resources.wakan_party_from_playlists
import com.metrolist.shared.generated.resources.wakan_party_moment
import com.metrolist.shared.generated.resources.wakan_party_next
import com.metrolist.shared.generated.resources.wakan_party_no_results
import com.metrolist.shared.generated.resources.wakan_party_now
import com.metrolist.shared.generated.resources.wakan_party_playlist_failed
import com.metrolist.shared.generated.resources.wakan_party_playlists_empty
import com.metrolist.shared.generated.resources.wakan_party_remote_add
import com.metrolist.shared.generated.resources.wakan_party_remote_stop
import com.metrolist.shared.generated.resources.wakan_party_remote_stop_desc
import com.metrolist.shared.generated.resources.wakan_party_remote_title
import com.metrolist.shared.generated.resources.wakan_party_remote_unreachable
import com.metrolist.shared.generated.resources.wakan_party_remote_waiting
import com.metrolist.shared.generated.resources.wakan_party_search
import com.metrolist.shared.generated.resources.wakan_party_skip
import com.metrolist.shared.generated.resources.wakan_party_stay
import com.metrolist.shared.generated.resources.wakan_party_take_back
import com.metrolist.shared.generated.resources.wakan_party_take_back_failed
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.PartyAccent
import com.metrolist.shared.wakan.PartyBackground
import com.metrolist.shared.wakan.PartyDim
import com.metrolist.shared.wakan.PartyLoading
import com.metrolist.shared.wakan.PartyNote
import com.metrolist.shared.wakan.PartySurface
import com.metrolist.shared.wakan.PartyText
import com.metrolist.shared.wakan.SectionTitle
import com.metrolist.shared.wakan.SongTexts
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.WakanPartyControl
import com.metrolist.shared.wakan.WakanPartyKind
import com.metrolist.shared.wakan.WakanPartyMoment
import com.metrolist.shared.wakan.WakanPartyRemoteEntry
import com.metrolist.shared.wakan.WakanPartyRemoteState
import com.metrolist.shared.wakan.WakanPlaylist
import com.metrolist.shared.wakan.forTransfer
import com.metrolist.shared.wakan.partyFocus
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The phone's remote of the party it handed to a TV: what plays there, what comes, and the TV's buttons. */
@Composable
fun WakanPartyRemoteScreen() {
    MaterialTheme(colorScheme = darkColorScheme(), typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        val adding by WakanPartyRemote.adding.collectAsState()
        Box(Modifier.fillMaxSize().background(PartyBackground).safeDrawingPadding()) {
            if (adding) AddPanel() else RemoteView()
        }
    }
}

@Composable
private fun RemoteView() {
    val tv by WakanPartyRemote.tv.collectAsState()
    val state by WakanPartyRemote.state.collectAsState()
    val reachable by WakanPartyRemote.reachable.collectAsState()
    val scope = rememberCoroutineScope()
    var stopAsked by remember { mutableStateOf(false) }
    var takingBack by remember { mutableStateOf(false) }
    var takeBackFailed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(Res.string.wakan_party_remote_title, tv?.tv?.name.orEmpty())) { WakanPartyRemote.hide() }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (!reachable) item { PartyNote(stringResource(Res.string.wakan_party_remote_unreachable)) }
            val shown = state
            if (shown == null) {
                item { PartyNote(stringResource(Res.string.wakan_party_remote_waiting)) }
                item { PartyLoading() }
            } else {
                item { NowPlaying(shown) }
                item { Moments(shown) }
                item {
                    Button(
                        onClick = { WakanPartyRemote.openAdding(true) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).partyFocus(CircleShape),
                    ) {
                        Icon(MetrolistIcons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.wakan_party_remote_add))
                    }
                }
                item { SectionTitle(stringResource(Res.string.wakan_party_ahead), null) }
                val upcoming = shown.upcoming
                items(upcoming, key = { "ahead-" + it.key }) { entry ->
                    val index = upcoming.indexOf(entry)
                    ComingRow(entry, previous = upcoming.getOrNull(index - 1), next = upcoming.getOrNull(index + 1))
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (takeBackFailed) Text(stringResource(Res.string.wakan_party_take_back_failed), color = PartyDim)
                    OutlinedButton(
                        onClick = {
                            takingBack = true
                            takeBackFailed = false
                            scope.launch {
                                takeBackFailed = !WakanPartyRemote.takeBack()
                                takingBack = false
                            }
                        },
                        enabled = !takingBack,
                        modifier = Modifier.fillMaxWidth().partyFocus(CircleShape),
                    ) { Text(stringResource(Res.string.wakan_party_take_back)) }
                    TextButton(onClick = { stopAsked = true }, modifier = Modifier.fillMaxWidth().partyFocus(CircleShape)) {
                        Text(stringResource(Res.string.wakan_party_remote_stop), color = PartyAccent)
                    }
                }
            }
        }
    }
    if (stopAsked) {
        AlertDialog(
            onDismissRequest = { stopAsked = false },
            title = { Text(stringResource(Res.string.wakan_party_remote_stop)) },
            text = { Text(stringResource(Res.string.wakan_party_remote_stop_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    stopAsked = false
                    WakanPartyRemote.stop()
                }) { Text(stringResource(Res.string.wakan_party_remote_stop)) }
            },
            dismissButton = { TextButton(onClick = { stopAsked = false }) { Text(stringResource(Res.string.wakan_party_stay)) } },
        )
    }
}

@Composable
private fun Header(
    title: String,
    onBack: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.partyFocus(CircleShape)) {
            Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.close), tint = PartyText)
        }
        Text(
            title,
            color = PartyText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NowPlaying(state: WakanPartyRemoteState) {
    val current = state.current ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(url = current.song.thumbnail, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(96.dp))
            Spacer(Modifier.width(16.dp))
            SongTexts(current.song, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
            color = PartyAccent,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FilledIconButton(
                onClick = {
                    val action = if (state.playing) WakanPartyControl.Actions.PAUSE else WakanPartyControl.Actions.RESUME
                    WakanPartyRemote.control(WakanPartyControl(action))
                },
                modifier = Modifier.size(56.dp).partyFocus(CircleShape),
            ) {
                Icon(
                    if (state.playing) MetrolistIcons.Rounded.Pause else MetrolistIcons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (state.playing) Res.string.pause else Res.string.play),
                )
            }
            IconButton(
                onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.DISLIKE, key = current.key)) },
                modifier = Modifier.partyFocus(CircleShape),
            ) {
                Icon(MetrolistIcons.Outlined.ThumbDown, contentDescription = stringResource(Res.string.wakan_party_dislike), tint = PartyText)
            }
            IconButton(
                onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.BAN_ARTIST, key = current.key)) },
                modifier = Modifier.partyFocus(CircleShape),
            ) {
                Icon(MetrolistIcons.Outlined.Block, contentDescription = stringResource(Res.string.wakan_party_ban_artist), tint = PartyText)
            }
            Button(
                onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.SKIP)) },
                modifier = Modifier.partyFocus(CircleShape),
            ) {
                Icon(MetrolistIcons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.wakan_party_skip))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Moments(state: WakanPartyRemoteState) {
    val kind = WakanPartyKind.entries.firstOrNull { it.name == state.kind } ?: return
    SectionTitle(stringResource(Res.string.wakan_party_moment), null)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        kind.moments.forEach { moment: WakanPartyMoment ->
            FilterChip(
                selected = moment.name == state.moment,
                onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.MOMENT, moment = moment.name)) },
                label = { Text(stringResource(moment.label)) },
                modifier = Modifier.partyFocus(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
private fun ComingRow(
    entry: WakanPartyRemoteEntry,
    previous: WakanPartyRemoteEntry?,
    next: WakanPartyRemoteEntry?,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(url = entry.song.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        SongTexts(entry.song, Modifier.weight(1f))
        IconButton(
            onClick = { previous?.let { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.MOVE, key = entry.key, toKey = it.key)) } },
            enabled = previous != null,
            modifier = Modifier.partyFocus(CircleShape),
        ) { Icon(MetrolistIcons.Outlined.KeyboardArrowUp, contentDescription = stringResource(Res.string.move_up), tint = PartyText) }
        IconButton(
            onClick = { next?.let { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.MOVE, key = entry.key, toKey = it.key)) } },
            enabled = next != null,
            modifier = Modifier.partyFocus(CircleShape),
        ) { Icon(MetrolistIcons.Outlined.KeyboardArrowDown, contentDescription = stringResource(Res.string.move_down), tint = PartyText) }
        IconButton(
            onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.PLAY_NOW, song = entry.song)) },
            modifier = Modifier.partyFocus(CircleShape),
        ) { Icon(MetrolistIcons.Rounded.PlayArrow, contentDescription = stringResource(Res.string.wakan_party_now), tint = PartyText) }
        IconButton(
            onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.DISLIKE, key = entry.key)) },
            modifier = Modifier.partyFocus(CircleShape),
        ) { Icon(MetrolistIcons.Outlined.ThumbDown, contentDescription = stringResource(Res.string.wakan_party_dislike), tint = PartyDim) }
        IconButton(
            onClick = { WakanPartyRemote.control(WakanPartyControl(WakanPartyControl.Actions.BAN_ARTIST, key = entry.key)) },
            modifier = Modifier.partyFocus(CircleShape),
        ) { Icon(MetrolistIcons.Outlined.Block, contentDescription = stringResource(Res.string.wakan_party_ban_artist), tint = PartyDim) }
    }
}

/** Songs picked on the phone, with its own account: its search and its playlists. */
@Composable
private fun AddPanel() {
    val browsing by WakanPartyRemote.browsing.collectAsState()
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf("") }
    val results by produceState<List<SongItem>?>(null, searched) { value = searched.takeIf { it.isNotBlank() }?.let { WakanParty.search(it).take(20) } }
    val playlists by produceState<List<WakanPlaylist>?>(null) { value = WakanParty.playlists() }
    val songs by produceState<List<SongItem>?>(null, browsing) { value = browsing?.let { WakanParty.playlistSongs(it.id) } }
    var added by remember { mutableStateOf(emptySet<String>()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val onAdded: (SongItem) -> Unit = { added = added + it.id }
    Column(Modifier.fillMaxSize()) {
        Header(browsing?.title ?: stringResource(Res.string.wakan_party_remote_add)) { WakanPartyRemote.back() }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            val opened = browsing
            if (opened == null) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(Res.string.wakan_party_search)) },
                        leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions =
                            KeyboardActions(onSearch = {
                                searched = query.trim()
                                keyboard?.hide()
                            }),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                if (searched.isNotBlank()) {
                    val found = results
                    when {
                        found == null -> item { PartyLoading() }
                        found.isEmpty() -> item { PartyNote(stringResource(Res.string.wakan_party_no_results)) }
                        else -> items(found, key = { "found-" + it.id }) { song -> AddRow(song, song.id in added, onAdded) }
                    }
                }
                item { SectionTitle(stringResource(Res.string.wakan_party_from_playlists), null) }
                val lists = playlists
                when {
                    lists == null -> item { PartyLoading() }
                    lists.isEmpty() -> item { PartyNote(stringResource(Res.string.wakan_party_playlists_empty)) }
                    else -> items(lists, key = { "list-" + it.id }) { list -> PlaylistLine(list) }
                }
            } else {
                val found = songs
                when {
                    found == null -> item { PartyLoading() }
                    found.isEmpty() -> item { PartyNote(stringResource(Res.string.wakan_party_playlist_failed)) }
                    else -> items(found, key = { "song-" + it.id }) { song -> AddRow(song, song.id in added, onAdded) }
                }
            }
        }
    }
}

@Composable
private fun PlaylistLine(list: WakanPlaylist) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .partyFocus(RoundedCornerShape(12.dp))
            .clickable { WakanPartyRemote.browse(list) }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(url = list.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(list.title, color = PartyText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            list.countText?.let { Text(it, color = PartyDim, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
        }
    }
}

@Composable
private fun AddRow(
    song: SongItem,
    added: Boolean,
    onAdded: (SongItem) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    fun send(action: String) {
        open = false
        WakanPartyRemote.control(WakanPartyControl(action, song = song.forTransfer()))
        onAdded(song)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .background(if (added) PartySurface else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(url = song.thumbnail, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (added) Text(stringResource(Res.string.wakan_party_added), color = PartyAccent, style = MaterialTheme.typography.labelMedium)
            SongTexts(song, Modifier)
        }
        Box {
            FilledIconButton(onClick = { open = true }, modifier = Modifier.partyFocus(CircleShape)) {
                Icon(MetrolistIcons.Filled.Add, contentDescription = stringResource(Res.string.wakan_party_add))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(stringResource(Res.string.wakan_party_next)) }, onClick = { send(WakanPartyControl.Actions.PLAY_NEXT) })
                DropdownMenuItem(text = { Text(stringResource(Res.string.wakan_party_add_end)) }, onClick = { send(WakanPartyControl.Actions.ADD_TO_END) })
                DropdownMenuItem(text = { Text(stringResource(Res.string.wakan_party_now)) }, onClick = { send(WakanPartyControl.Actions.PLAY_NOW) })
            }
        }
    }
}
