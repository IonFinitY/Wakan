package com.metrolist.shared.wakan

import com.metrolist.shared.model.SongItem
import kotlinx.serialization.Serializable

/**
 * A party handed from a phone to a TV: everything the TV needs to carry on alone. The songs travel as data, so
 * the TV, signed into another account, never reads the phone's private playlists itself.
 */
@Serializable
data class WakanPartyHandoff(
    /** The [WakanPartyKind], [WakanPartyMoment] and [WakanPartyMix] names. */
    val kind: String,
    val moment: String,
    val mix: String,
    val playlist: WakanPartyHandoffPlaylist? = null,
    /** The songs of [playlist] the DJ draws from. */
    val mine: List<SongItem> = emptyList(),
    val played: List<String> = emptyList(),
    val playedTitles: List<String> = emptyList(),
    val dropped: List<String> = emptyList(),
    val chosenByDj: List<String> = emptyList(),
    val avoidedGenres: List<Int> = emptyList(),
    val wantedGenres: List<Int> = emptyList(),
    /** The decades kept to, by their first year. */
    val eras: List<Int> = emptyList(),
    /** Songs of those decades and styles, found by the phone. */
    val theme: List<SongItem> = emptyList(),
    val current: SongItem? = null,
    val positionMs: Long = 0L,
    val playing: Boolean = true,
    val upcoming: List<SongItem> = emptyList(),
    /** The phone's other playlists, for "From my playlists" on the TV. */
    val playlists: List<WakanPartyHandoffPlaylist> = emptyList(),
    /** The phone's name, shown on the TV over the phone's playlists. */
    val phone: String = "",
)

@Serializable
data class WakanPartyHandoffPlaylist(
    val id: String,
    val title: String,
    val thumbnail: String? = null,
    val songs: List<SongItem> = emptyList(),
)

/** What a phone's remote shows of a party running on a TV. */
@Serializable
data class WakanPartyRemoteState(
    val running: Boolean,
    val kind: String = "",
    val moment: String = "",
    val current: WakanPartyRemoteEntry? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val upcoming: List<WakanPartyRemoteEntry> = emptyList(),
    /** The TV's name. */
    val tv: String = "",
)

/** A song of the TV's party list: [key] names it in a later [WakanPartyControl]. */
@Serializable
data class WakanPartyRemoteEntry(
    val key: Long,
    val song: SongItem,
)

/** A phone's remote control of a party on a TV. [action] is one of [WakanPartyControl.Actions]. */
@Serializable
data class WakanPartyControl(
    val action: String,
    val song: SongItem? = null,
    val key: Long? = null,
    val toKey: Long? = null,
    val moment: String? = null,
) {
    object Actions {
        const val SKIP = "skip"
        const val PLAY_NOW = "play_now"
        const val PLAY_NEXT = "play_next"
        const val ADD_TO_END = "add_to_end"
        const val MOVE = "move"
        const val MOMENT = "moment"
        const val PAUSE = "pause"
        const val RESUME = "resume"
        const val DISLIKE = "dislike"
        const val BAN_ARTIST = "ban_artist"
        const val REMOVE = "remove"
        const val STOP = "stop"
        const val TAKE_BACK = "take_back"
    }
}

/** A song as it travels between devices: what plays it and shows it, without the account's own tokens. */
fun SongItem.forTransfer(): SongItem =
    SongItem(
        id = id,
        title = title,
        thumbnail = thumbnail,
        artists = artists,
        album = album,
        duration = duration,
        isExplicit = isExplicit,
        musicVideoType = musicVideoType,
        year = year,
        genre = genre,
    )
