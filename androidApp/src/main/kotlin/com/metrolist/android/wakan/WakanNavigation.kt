/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.shared.wakan.iptv.IptvSubtitles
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
            onOpenSearch = { WakanSearch.open(navigator, WakanSearchType.VIDEOS) },
        )
    }
    entry<Screen.Tv>(metadata = navTabMetadata) {
        TvScreen(
            onOpenChannel = { navigator.navigate(Screen.TvPlayer(it.key)) },
            onOpenShow = { navigator.navigate(Screen.TvShow(it.id, it.isSeries)) },
            onOpenSetup = { navigator.navigate(Screen.TvSetup) },
            onOpenSearch = { WakanSearch.open(navigator, WakanSearchType.TV) },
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
            onPlay = { id, episode, extension, title, subtitles -> navigator.navigate(Screen.TvVodPlayer(id, episode, extension, title, subtitles)) },
        )
    }
    entry<Screen.TvVodPlayer>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        TvVodPlayerScreen(
            id = route.id,
            episode = route.episode,
            extension = route.extension,
            title = route.title,
            subtitles = route.subtitles ?: IptvSubtitles.Ref.movie(route.id, null).takeIf { !route.episode },
            onNavigateBack = { navigator.goBack() },
            onOpenEpisode = { id, extension, title, subtitles ->
                // In place of the one ending: back from the next episode is the series' sheet.
                navigator.goBack()
                navigator.navigate(Screen.TvVodPlayer(id, true, extension, title, subtitles))
            },
        )
    }
    entry<Screen.TvPlayer>(metadata = navTabMetadata + detailViewModelMetadata) { route ->
        TvPlayerScreen(channelKey = route.channelKey, onNavigateBack = { navigator.goBack() })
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
    entry<Screen.TvSetup>(metadata = navTabMetadata + detailViewModelMetadata) {
        TvSetupScreen(
            onNavigateBack = { navigator.goBack() },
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
        )
    }
}
