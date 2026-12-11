package com.metrolist.desktop.wakan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.metrolist.desktop.state.app.AppState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.desktop.utils.AppLogger
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.PlayerSession
import com.metrolist.shared.ui.navigation.NavigationBackHandler
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.ui.playback.PlaybackControllerPlayerSession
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
}

/** Lends the PC's player to the party mode and shows its screen over the whole window while it is open. */
@Composable
fun WakanPartyDesktopHost(controller: PlaybackController) {
    remember(controller) { DesktopPartyDeck(controller).also { WakanParty.deck = it } }
    val open by WakanParty.open.collectAsState()
    if (!open) return
    // Escape is the window's back: it asks before leaving the party, as the phone's back does.
    NavigationBackHandler { WakanParty.askLeave(true) }
    Box(Modifier.fillMaxSize()) { WakanPartyScreen() }
}
