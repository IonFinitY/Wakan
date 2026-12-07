/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import com.metrolist.shared.listentogether.ListenTogetherPlayback
import com.metrolist.shared.listentogether.PlaybackReadiness
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.MusicQueueSnapshot
import com.metrolist.shared.wakan.iptv.IptvAccounts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Listen Together's view of playback in Wakan: the music player, or the IPTV player while one is open
 * (see [WakanTvTogether]). A host publishes what it watches; a guest opens what the host watches.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private const val VIDEO_MARK = "#wakan-video"

class WakanTogetherPlayback(
    private val music: ListenTogetherPlayback,
    private val scope: CoroutineScope,
) : ListenTogetherPlayback {
    private val tv get() = WakanTvTogether.session.value

    private fun <T> either(
        fromMusic: StateFlow<T>,
        fromTv: (WakanTvTogether.Session) -> StateFlow<T>,
    ): StateFlow<T> =
        WakanTvTogether.session
            .flatMapLatest { session -> session?.let(fromTv) ?: fromMusic }
            .stateIn(scope, SharingStarted.Eagerly, tv?.let(fromTv)?.value ?: fromMusic.value)

    override val connected = music.connected
    override val currentSong: StateFlow<SongItem?> =
        combine(music.currentSong, WakanTvTogether.session) { song, session -> session?.song ?: song?.forRoom() }
            .stateIn(scope, SharingStarted.Eagerly, tv?.song ?: music.currentSong.value?.forRoom())
    override val playing = either(music.playing) { it.playing }
    override val positionMs = either(music.positionMs) { it.positionMs }
    override val durationMs = either(music.durationMs) { it.durationMs }
    override val volume = music.volume
    override val queue: StateFlow<List<SongItem>> =
        combine(music.queue, WakanTvTogether.session) { songs, session -> session?.let { listOf(it.song) } ?: songs.map { it.forRoom() } }
            .stateIn(scope, SharingStarted.Eagerly, tv?.let { listOf(it.song) } ?: music.queue.value.map { it.forRoom() })
    override val readiness = either(music.readiness) { it.readiness }

    override fun currentPositionMs(): Long = tv?.positionMs?.value ?: music.currentPositionMs()

    override fun currentQueueTitle(): String? = if (tv != null) null else music.currentQueueTitle()

    override fun currentQueueIndex(): Int? = if (tv != null) 0 else music.currentQueueIndex()

    override fun currentQueueSnapshot(): MusicQueueSnapshot =
        tv?.let { MusicQueueSnapshot(displayedItems = listOf(it.song), currentIndex = 0) }
            ?: music.currentQueueSnapshot().let { it.copy(displayedItems = it.displayedItems.map { song -> song.forRoom() }) }

    override fun playbackSpeed(): Float = if (tv != null) 1f else music.playbackSpeed()

    override fun playbackInstanceId(): Long? = if (tv != null) null else music.playbackInstanceId()

    override suspend fun playQueueFromRemote(
        songs: List<SongItem>,
        startIndex: Int,
        title: String?,
    ): String? {
        val song = songs.getOrNull(startIndex)
        val target = song?.id?.let(WakanTvTogether::parse)
        if (target == null) {
            // Back to music: the IPTV player gives the screen back first.
            if (tv != null) WakanTvTogether.close.emit(Unit)
            return music.playQueueFromRemote(songs.map(::asVideoWhenMarked), startIndex, title)
        }
        // Without a subscription there is nothing to open.
        if (IptvAccounts.current() == null) return null
        music.setPlayingFromRemote(false)
        withContext(Dispatchers.Main) {
            val current = tv
            val switched =
                current != null && current.target is WakanTvTogether.Target.Live && target is WakanTvTogether.Target.Live &&
                    WakanTvTogether.switchLive?.invoke(target.channelKey) == true
            if (!switched && current?.target != target) WakanTvTogether.open.emit(WakanTvTogether.routeFor(target, song.title))
        }
        val ready =
            withTimeoutOrNull(30.seconds) {
                WakanTvTogether.session
                    .flatMapLatest { session ->
                        if (session?.target == target) session.readiness else flowOf(PlaybackReadiness.IDLE)
                    }.first { it == PlaybackReadiness.READY }
            }
        return if (ready != null) target.id else null
    }

    // The room only carries a track's ID, title, artist and picture. A Wakan host marks the picture of a
    // video it shows (a fragment: the address, and the picture, stay the same) and a Wakan guest shows it too.
    private fun SongItem.forRoom(): SongItem =
        if (isWakanVideo && thumbnail?.endsWith(VIDEO_MARK) != true) {
            copy(thumbnail = (thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg").substringBefore('#') + VIDEO_MARK)
        } else {
            this
        }

    private fun asVideoWhenMarked(song: SongItem): SongItem =
        if (song.thumbnail?.endsWith(VIDEO_MARK) == true && !song.isWakanVideo) song.copy(musicVideoType = MUSIC_VIDEO_TYPE_UGC) else song

    override fun setQueueTitleFromRemote(title: String?) = music.setQueueTitleFromRemote(title)

    override suspend fun replaceUpcomingQueueFromRemote(songs: List<SongItem>) {
        if (tv == null) music.replaceUpcomingQueueFromRemote(songs)
    }

    override suspend fun addToQueueFromRemote(song: SongItem) {
        if (tv == null) music.addToQueueFromRemote(song)
    }

    override suspend fun skipToNextFromRemote() {
        if (tv == null) music.skipToNextFromRemote()
    }

    override suspend fun skipToPreviousFromRemote() {
        if (tv == null) music.skipToPreviousFromRemote()
    }

    override suspend fun setPlayingFromRemote(playing: Boolean) {
        val session = tv ?: return music.setPlayingFromRemote(playing)
        withContext(Dispatchers.Main) {
            session.player.playWhenReady = playing
            session.refresh()
        }
    }

    override suspend fun seekToFromRemote(positionMs: Long) {
        val session = tv ?: return music.seekToFromRemote(positionMs)
        if (session.target is WakanTvTogether.Target.Live) return
        withContext(Dispatchers.Main) {
            session.player.seekTo(positionMs)
            session.refresh()
        }
    }

    override suspend fun setPlaybackSpeedFromRemote(speed: Float) {
        if (tv == null) music.setPlaybackSpeedFromRemote(speed)
    }

    override suspend fun setVolumeFromRemote(volume: Float) = music.setVolumeFromRemote(volume)
}
