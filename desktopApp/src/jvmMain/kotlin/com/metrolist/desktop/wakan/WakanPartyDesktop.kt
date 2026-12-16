package com.metrolist.desktop.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.metrolist.desktop.state.app.AppState
import com.metrolist.desktop.state.app.UiState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.desktop.ui.components.DesktopTitleBarHeight
import com.metrolist.desktop.ui.components.LocalCaptionBarInsets
import com.metrolist.desktop.utils.AppLogger
import com.metrolist.desktop.utils.WindowDragHandle
import com.metrolist.desktop.window.DesktopWindowScope
import com.metrolist.desktop.window.asComposeWindowScope
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.PlayerSession
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.navigation.NavigationBackHandler
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.ui.playback.PlaybackControllerPlayerSession
import com.metrolist.shared.utils.OsUtil
import com.metrolist.shared.wakan.WakanParty
import com.metrolist.shared.wakan.WakanPartyDeck
import com.metrolist.shared.wakan.WakanPartyScreen

/** The PC's player for the party: no pre-listen here, the DJ leaves songs with a fade of the volume. */
private class DesktopPartyDeck(
    private val controller: PlaybackController,
) : WakanPartyDeck {
    override val session: PlayerSession = PlaybackControllerPlayerSession(controller, AppState.scope)

    override fun start(
        songs: List<SongItem>,
        title: String,
        startIndex: Int,
    ) = controller.playQueue(songs, startIndex = startIndex, queueTitle = title)

    override fun setGain(gain: Float) = PlayerState.setWakanPartyGain(gain)

    override fun log(line: String) = AppLogger.info("WakanParty", line)

    override fun prepare(song: SongItem) = Unit

    override fun onActiveChanged(active: Boolean) = Unit

    // Nothing played before the party: its last song leaves the mini-player instead of staying there paused.
    override fun endWithoutMusic() = PlayerState.stop()
}

// The top of the party's own background: the band under the window's buttons runs into it without a seam.
private val PartyCaptionColor = Color(0xFF1A0B2E)

/** Lends the PC's player to the party mode and shows its screen over the whole window while it is open. */
@Composable
fun DesktopWindowScope.WakanPartyDesktopHost(
    controller: PlaybackController,
    onMaximized: () -> Unit,
) {
    remember(controller) { DesktopPartyDeck(controller).also { WakanParty.deck = it } }
    val open by WakanParty.open.collectAsState()
    if (!open) return
    // Escape is the window's back: it asks before leaving the party, as the phone's back does.
    NavigationBackHandler { WakanParty.askLeave(true) }
    // Tab and the arrows stay in the party: the app's screens beneath it are hidden, so the keyboard must not
    // wander into them, and the party's own white ring shows where it is. The focus comes back in when the view
    // holding it is replaced, as the choices are when the party starts.
    val party = remember { FocusRequester() }
    var focusInside by remember { mutableStateOf(false) }
    val running by WakanParty.running.collectAsState()
    val editing by WakanParty.editing.collectAsState()
    val locked by WakanParty.locked.collectAsState()
    val searchOpen by WakanParty.searchOpen.collectAsState()
    val browseOpen by WakanParty.browseOpen.collectAsState()
    val browsing by WakanParty.browsing.collectAsState()
    LaunchedEffect(party, running, editing, locked, searchOpen, browseOpen, browsing) {
        // A view replaced by another takes its focused control with it a frame later.
        withFrameNanos { }
        withFrameNanos { }
        if (!focusInside) {
            val _ = runCatching { party.requestFocus() }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(PartyCaptionColor)
            // The party's empty places would otherwise let a click through to the hidden screen beneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        if (hasCustomCaption()) PartyCaptionBand(onMaximized)
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onFocusChanged { focusInside = it.hasFocus }
                .focusRequester(party)
                .focusProperties {
                    // Past the last control Tab comes back to the first, as in a dialog; nothing else leaves the party.
                    onExit = {
                        cancelFocusChange()
                        if (requestedFocusDirection == FocusDirection.Next) {
                            val _ = runCatching { party.requestFocus() }
                        }
                    }
                }.focusGroup(),
        ) {
            WakanPartyScreen()
        }
    }
}

/** The window draws its own minimise, maximise and close buttons (and macOS its traffic lights) at the top. */
@Composable
private fun hasCustomCaption(): Boolean {
    val insets = LocalCaptionBarInsets.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val reserved = insets.getTop(density) > 0 || insets.getRight(density, direction) > 0
    return reserved || (OsUtil.isMac && !Settings.shared.enableSystemWindowFrame && !UiState.isNativeFullscreen)
}

/** A strip the height of the app's title bar, left free for the window's buttons and for dragging the window. */
@Composable
private fun DesktopWindowScope.PartyCaptionBand(onMaximized: () -> Unit) {
    val band: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().height(DesktopTitleBarHeight)) }
    if (OsUtil.isLinux) {
        WindowDragHandle(isMaximized = UiState.isMaximized, onRestoreFromMaximized = onMaximized, content = band)
    } else {
        // Windows' own caption cannot be used here: the hidden title bar's controls beneath would claim the clicks.
        asComposeWindowScope()?.WindowDraggableArea(content = band) ?: band()
    }
}
