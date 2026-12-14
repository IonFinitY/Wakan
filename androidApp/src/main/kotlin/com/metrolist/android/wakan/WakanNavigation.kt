/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.ui.detailViewModelMetadata
import com.metrolist.shared.ui.navigation.Navigator
import com.metrolist.shared.ui.navigation.Screen

/** Wakan's video destinations, registered from Metrolist's entry provider with a single call. */
fun EntryProviderScope<NavKey>.wakanVideoEntries(
    navigator: Navigator,
    navTabMetadata: Map<String, Any>,
) {
    entry<Screen.Videos>(metadata = navTabMetadata) {
        VideosScreen(
            onOpenVideo = { navigator.navigate(Screen.VideoWatch(it)) },
            onOpenShorts = { navigator.navigate(Screen.VideoShorts(it)) },
            onOpenChannel = { navigator.navigate(Screen.VideoChannel(it)) },
            onSignIn = { navigator.navigate(Screen.Login) },
            onOpenWrapped = { navigator.navigate(Screen.VideoWrapped) },
            onOpenPlaylist = { id, title -> navigator.navigate(Screen.VideoPlaylist(id, title)) },
        )
    }
    entry<Screen.Tv>(metadata = navTabMetadata) {
        TvScreen(
            onOpenChannel = { navigator.navigate(Screen.TvPlayer(it.key)) },
            onOpenShow = { navigator.navigate(Screen.TvShow(it.id, it.isSeries)) },
            onOpenSetup = { navigator.navigate(Screen.TvSetup) },
        )
    }
    entry<Screen.TvActor>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        TvActorScreen(
            name = route.name,
            onNavigateBack = { navigator.goBack() },
            onOpenShow = { navigator.navigate(Screen.TvShow(it.id, it.isSeries)) },
        )
    }
    entry<Screen.TvShow>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        TvShowScreen(
            id = route.id,
            series = route.series,
            onNavigateBack = { navigator.goBack() },
            onOpenActor = { navigator.navigate(Screen.TvActor(it)) },
            onPlay = {
                id,
                episode,
                extension,
                title,
                subtitles,
                ->
                val target = Screen.TvVodPlayer(id, episode, extension, title, subtitles)
                // The same film, left playing or paused out of sight: it plays on, without a second tap.
                val reopening = WakanTvPlaying.route == target
                navigator.navigate(target)
                if (reopening) WakanTvPlaying.resume()
            },
        )
    }
    // The TV players are drawn above the pages by WakanTvOverlay, which keeps them playing elsewhere.
    entry<Screen.TvVodPlayer>(metadata = navTabMetadata + detailViewModelMetadata) {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
    entry<Screen.TvPlayer>(metadata = navTabMetadata + detailViewModelMetadata) {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
    entry<Screen.WakanPc>(metadata = navTabMetadata + detailViewModelMetadata) {
        WakanPcScreen(onNavigateBack = { navigator.goBack() })
    }
    entry<Screen.WakanConnections>(metadata = navTabMetadata + detailViewModelMetadata) {
        WakanConnectionsScreen(onNavigateBack = { navigator.goBack() }, onNavigate = { navigator.navigate(it) })
    }
    // Settings › Wakan on its own, out of the settings' pages: one Back returns where it was opened from.
    entry<Screen.WakanSettings>(metadata = navTabMetadata + detailViewModelMetadata) {
        WakanSettingsScreen(onNavigateBack = { navigator.goBack() })
    }
    entry<Screen.WakanTvLink>(metadata = navTabMetadata + detailViewModelMetadata) {
        WakanTvLinkScreen(onNavigateBack = { navigator.goBack() })
    }
    entry<Screen.TvSetup>(metadata = navTabMetadata + detailViewModelMetadata) {
        TvSetupScreen(
            onNavigateBack = { navigator.goBack() },
            onOpenTvLink = { navigator.navigate(Screen.WakanTvLink) },
            onConnected = {
                navigator.goBack()
                navigator.navigate(Screen.Tv)
            },
        )
    }
    entry<Screen.VideoWatch>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        VideoWatchScreen(
            videoId = route.videoId,
            onNavigateBack = { navigator.goBack() },
            onOpenChannel = { navigator.navigate(Screen.VideoChannel(it)) },
        )
    }
    entry<Screen.VideoChannel>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        VideoChannelScreen(
            channelId = route.channelId,
            onNavigateBack = { navigator.goBack() },
            onOpenVideo = { navigator.navigate(Screen.VideoWatch(it)) },
            onOpenShorts = { navigator.navigate(Screen.VideoShorts(it)) },
        )
    }
    entry<Screen.VideoPlaylist>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        VideoPlaylistScreen(
            playlistId = route.playlistId,
            title = route.title,
            onNavigateBack = { navigator.goBack() },
            onOpenVideo = { navigator.navigate(Screen.VideoWatch(it)) },
            onOpenShorts = { navigator.navigate(Screen.VideoShorts(it)) },
            onOpenChannel = { navigator.navigate(Screen.VideoChannel(it)) },
        )
    }
    entry<Screen.VideoShorts>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        ShortsScreen(
            startVideoId = route.startVideoId,
            onNavigateBack = { navigator.goBack() },
            onOpenChannel = { navigator.navigate(Screen.VideoChannel(it)) },
        )
    }
    entry<Screen.LocalVideos>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        val treeUri = route.treeUri
        val documentId = route.documentId
        val folder = if (treeUri != null && documentId != null) WakanLocalFolder(treeUri, documentId, route.name.orEmpty()) else null
        LocalVideosScreen(
            folder = folder,
            onNavigateBack = { navigator.goBack() },
            onOpenFolder = { navigator.navigate(Screen.LocalVideos(it.treeUri, it.documentId, it.name, route.music)) },
            onOpenPlayer = { navigator.navigate(Screen.LocalVideoWatch) },
            kind = if (route.music) WakanLocalKind.MUSIC else WakanLocalKind.VIDEO,
        )
    }
    entry<Screen.LocalVideoWatch>(metadata = navTabMetadata + detailViewModelMetadata) {
        LocalVideoWatchScreen(onNavigateBack = { navigator.goBack() })
    }
    entry<Screen.VideoWrapped>(metadata = navTabMetadata + detailViewModelMetadata) {
        val playerConnection = LocalPlayerConnection.current
        WakanVideoWrappedScreen(
            onNavigateBack = { navigator.goBack() },
            onOpenVideo = { video ->
                playerConnection?.playVideos(listOf(video))
                navigator.navigate(Screen.VideoWatch(video.id))
            },
            onOpenChannel = { navigator.navigate(Screen.VideoChannel(it)) },
        )
    }
}
