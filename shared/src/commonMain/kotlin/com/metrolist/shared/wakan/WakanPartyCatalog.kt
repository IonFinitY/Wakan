package com.metrolist.shared.wakan

import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_party_part_collective
import com.metrolist.shared.generated.resources.wakan_party_part_dinner
import com.metrolist.shared.generated.resources.wakan_party_part_end
import com.metrolist.shared.generated.resources.wakan_party_part_full
import com.metrolist.shared.generated.resources.wakan_party_part_opening
import com.metrolist.shared.generated.resources.wakan_party_part_slows
import com.metrolist.shared.generated.resources.wakan_party_part_welcome
import com.metrolist.shared.generated.resources.wakan_party_style_dance_90
import com.metrolist.shared.generated.resources.wakan_party_style_disco
import com.metrolist.shared.generated.resources.wakan_party_style_eighties
import com.metrolist.shared.generated.resources.wakan_party_style_electro
import com.metrolist.shared.generated.resources.wakan_party_style_french_rock
import com.metrolist.shared.generated.resources.wakan_party_style_funk
import com.metrolist.shared.generated.resources.wakan_party_style_hard_rock
import com.metrolist.shared.generated.resources.wakan_party_style_latino
import com.metrolist.shared.generated.resources.wakan_party_style_new_wave
import com.metrolist.shared.generated.resources.wakan_party_style_reggae
import com.metrolist.shared.generated.resources.wakan_party_style_rock
import com.metrolist.shared.generated.resources.wakan_party_style_rock_n_roll
import com.metrolist.shared.generated.resources.wakan_party_style_variete
import com.metrolist.shared.generated.resources.wakan_party_style_zouk
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.StringResource
import kotlin.math.ln
import kotlin.random.Random

/**
 * The parts of an evening, as a DJ plays them (~/Wakan-dj/metier-dj.md). The host starts each one with its button:
 * the DJ never changes part on its own, and the change comes at the next song, never in the middle of one.
 * A series of slows and a group dance are played once, then the evening goes back to its part.
 */
enum class WakanPartyPart(
    val label: StringResource,
    val moment: WakanPartyMoment,
    val kind: WakanPartyKind,
    /** Played once ([songs] of it), then back to the part before. */
    val oneOff: Boolean = false,
) {
    WELCOME(Res.string.wakan_party_part_welcome, WakanPartyMoment.WELCOME, WakanPartyKind.QUIET),
    DINNER(Res.string.wakan_party_part_dinner, WakanPartyMoment.DINNER, WakanPartyKind.QUIET),
    OPENING(Res.string.wakan_party_part_opening, WakanPartyMoment.RISING, WakanPartyKind.DANCE),
    FULL(Res.string.wakan_party_part_full, WakanPartyMoment.DANCE, WakanPartyKind.DANCE),
    END(Res.string.wakan_party_part_end, WakanPartyMoment.LATE, WakanPartyKind.DANCE),
    SLOWS(Res.string.wakan_party_part_slows, WakanPartyMoment.LATE, WakanPartyKind.QUIET, oneOff = true),
    COLLECTIVE(Res.string.wakan_party_part_collective, WakanPartyMoment.DANCE, WakanPartyKind.DANCE, oneOff = true),
    ;

    companion object {
        val main = listOf(WELCOME, DINNER, OPENING, FULL, END)
    }
}

/**
 * The styles the host may ask for at any moment. A song is of a style when it keeps coming back in the playlists
 * people named after it (~/Wakan-dj/styles_playlists.py): Deezer's own genres put new wave and hard rock together.
 */
enum class WakanPartyStyle(
    /** Its letter in the catalogue. */
    internal val code: Char,
    val label: StringResource,
) {
    DISCO('o', Res.string.wakan_party_style_disco),
    FUNK('f', Res.string.wakan_party_style_funk),
    EIGHTIES('i', Res.string.wakan_party_style_eighties),
    NEW_WAVE('w', Res.string.wakan_party_style_new_wave),
    ROCK('r', Res.string.wakan_party_style_rock),
    HARD_ROCK('h', Res.string.wakan_party_style_hard_rock),
    FRENCH_ROCK('k', Res.string.wakan_party_style_french_rock),
    ROCK_N_ROLL('t', Res.string.wakan_party_style_rock_n_roll),
    VARIETE('v', Res.string.wakan_party_style_variete),
    LATINO('l', Res.string.wakan_party_style_latino),
    ZOUK('z', Res.string.wakan_party_style_zouk),
    REGGAE('g', Res.string.wakan_party_style_reggae),
    DANCE_90('n', Res.string.wakan_party_style_dance_90),
    ELECTRO('e', Res.string.wakan_party_style_electro),
}

/** One song of the catalogue: how many French party, slow and group-dance playlists hold it. */
internal class WakanCatalogSong(
    val artist: String,
    val title: String,
    val party: Int,
    val slow: Int,
    val group: Int,
    /** d dance hit, l group dance, s slow, b lesser known. */
    val kind: Char,
    val genre: Int?,
    val playlists: IntArray,
    /** The [WakanPartyStyle] letters it belongs to. */
    val styles: String = "",
) {
    /** French pop of the 80s (« Voyage voyage », « Nuit de folie »), French rock aside. */
    val frenchEighties = '8' in styles

    val titleKey = WakanPartyCatalog.norm(title)
    val artistKey = WakanPartyCatalog.mainArtist(artist)
}

/**
 * The songs French people put in their party playlists (Deezer, 2 288 party playlists, 18/12), made by
 * ~/Wakan-dj/catalogue_app.py. The DJ plays from it: hits everyone knows, the closest to the host's own playlist
 * first, measured as ~/Wakan-dj/liste_preparation.py does (« proche ×N »).
 */
object WakanPartyCatalog {
    private val lock = Mutex()
    internal var songs: List<WakanCatalogSong> = emptyList()
        private set
    private var sizes: IntArray = IntArray(0)
    private val byTitle = mutableMapOf<String, MutableList<Int>>()

    @OptIn(ExperimentalResourceApi::class)
    suspend fun load(): Boolean =
        lock.withLock {
            if (songs.isNotEmpty()) return@withLock true
            val text =
                try {
                    Res.readBytes("files/wakan-soiree-catalogue.tsv").decodeToString()
                } catch (_: Exception) {
                    return@withLock false
                }
            parse(text)
            songs.isNotEmpty()
        }

    internal fun parse(text: String) {
        val lines = text.lineSequence().filter { it.isNotEmpty() }.toList()
        sizes = lines.getOrNull(1)?.removePrefix("#")?.split(',')?.map { it.toInt(36) }?.toIntArray() ?: IntArray(0)
        songs =
            lines.drop(2).mapNotNull { line ->
                val f = line.split('\t')
                if (f.size < 8) return@mapNotNull null
                var at = -1
                val playlists =
                    if (f[7].isEmpty()) {
                        IntArray(0)
                    } else {
                        f[7].split(',').map { gap -> (at + 1 + gap.toInt(36)).also { at = it } }.toIntArray()
                    }
                WakanCatalogSong(f[0], f[1], f[2].toInt(), f[3].toInt(), f[4].toInt(), f[5].first(), f[6].toIntOrNull(), playlists, f.getOrElse(8) { "" })
            }
        byTitle.clear()
        songs.forEachIndexed { i, song -> byTitle.getOrPut(song.titleKey) { mutableListOf() } += i }
    }

    private val accents =
        mapOf(
            "àáâãäå" to 'a', "ç" to 'c', "èéêë" to 'e', "ìíîï" to 'i', "ñ" to 'n', "òóôõöø" to 'o', "ùúûü" to 'u', "ýÿ" to 'y',
        ).flatMap { (from, to) -> from.map { it to to } }.toMap()

    /** As norm() of the scripts: no accents, no brackets, no version notes nor « feat. », letters and digits only. */
    fun norm(text: String): String {
        var s =
            text
                .replace("&amp;", "&")
                .lowercase()
                .map { c -> accents[c] ?: c }
                .filter { it.code < 128 }
                .joinToString("")
        s = s.replace(Regex("""\(.*?\)|\[.*?]"""), "")
        s = s.replace(Regex("""\s-\s.*(remix|edit|version|mix|remaster).*$"""), "")
        s = s.replace(Regex("""\b(feat|ft|featuring)\b.*"""), "")
        s = s.replace(Regex("""[^a-z0-9 ]"""), " ")
        return s.replace(Regex("""\s+"""), " ").trim()
    }

    /** The first artist of a credit: « Gala », of « Gala & Molella ». */
    fun mainArtist(artist: String): String = norm(artist.replace("&amp;", "&").split(Regex(""",|&| feat| ft\.| x | et | and """), limit = 2)[0])

    /** The catalogue's song of a YouTube Music song: same title, and an artist in common or the only one of that title. */
    internal fun indexOf(
        title: String,
        artist: String?,
    ): Int? {
        val found = byTitle[norm(WakanParty.cleanTitle(title, artist))] ?: return null
        val a = artist?.let(::mainArtist).orEmpty()
        return found.firstOrNull { i -> a.isNotEmpty() && songs[i].artistKey.let { it.contains(a) || a.contains(it) } }
            ?: found.singleOrNull()
    }

    internal fun indexOf(song: SongItem) = indexOf(song.title, song.artists.firstOrNull()?.name)

    /**
     * How close each song is to the [seeds]: the share of the seeds in the party playlists that hold it, against
     * their share in all of them. 1 is average; the hits of the host's style reach 2 or 3. Without seeds, all are 1.
     */
    internal fun closeness(seeds: Set<Int>): DoubleArray {
        val close = DoubleArray(songs.size) { 1.0 }
        if (seeds.isEmpty() || sizes.isEmpty()) return close
        val inPlaylist = IntArray(sizes.size)
        seeds.forEach { i -> songs[i].playlists.forEach { p -> if (p < inPlaylist.size) inPlaylist[p]++ } }
        val base = inPlaylist.sum().toDouble() / sizes.sum()
        if (base <= 0) return close
        songs.forEachIndexed { i, song ->
            if (song.playlists.isNotEmpty()) {
                close[i] = song.playlists.sumOf { p -> inPlaylist.getOrElse(p) { 0 }.toDouble() / sizes.getOrElse(p) { 1 } } /
                    song.playlists.size / base
            }
        }
        return close
    }

    /**
     * The songs of a part, best first. Only the welcome takes lesser-known ones (18/12: an unknown song empties
     * the dance floor); the dinner has no list of its own and keeps to the DJ's calm radios.
     */
    internal fun pool(
        part: WakanPartyPart,
        close: DoubleArray,
        style: WakanPartyStyle? = null,
    ): List<Int> {
        fun of(
            kinds: String,
            score: (WakanCatalogSong, Double) -> Double,
        ) = songs.indices
            .filter { songs[it].kind in kinds }
            .sortedByDescending { score(songs[it], close[it]) }
        // A style asked for: its best known songs, whatever the part.
        if (style != null && !part.oneOff) {
            return of("db") { s, c -> c.coerceIn(0.5, 2.0) * ln(1.0 + s.party) }.filter { style.code in songs[it].styles }
        }
        return when (part) {
            WakanPartyPart.WELCOME -> {
                // The lesser known of the host's style, between hits of it.
                val known = of("d") { s, c -> c * ln(s.party.toDouble()) }.filter { close[it] >= 1.0 }
                val lesser = of("b") { _, c -> c }.filter { close[it] >= 1.5 }
                known.zip(lesser).flatMap { listOf(it.first, it.second) } + known.drop(lesser.size) + lesser.drop(known.size)
            }
            WakanPartyPart.DINNER -> emptyList()
            WakanPartyPart.OPENING -> of("d") { s, c -> c * ln(s.party.toDouble()) * if (s.party >= 100) 1.5 else 1.0 }
            WakanPartyPart.FULL -> of("d") { s, c -> c * ln(s.party.toDouble()) }
            // The great classics everyone sings. No slow on its own: the host starts those with their button.
            WakanPartyPart.END -> of("d") { s, c -> s.party * c.coerceAtMost(2.0) }.filter { songs[it].party >= 100 }
            WakanPartyPart.SLOWS -> of("s") { s, c -> (s.slow + s.party) * c.coerceIn(0.5, 2.0) }
            WakanPartyPart.COLLECTIVE -> of("l") { s, _ -> s.group.toDouble() }
        }
    }

    /** One of the first songs left: not always the very first, so no two evenings are the same. */
    internal fun pick(
        pool: List<Int>,
        allowed: (Int) -> Boolean,
    ): List<Int> {
        val left = pool.filter(allowed)
        if (left.size <= 1) return left
        val first = left.take(8).shuffled(Random)
        return first + left.drop(8)
    }
}

/**
 * The brief's own songs, kept as found: those to play for sure (15 at most), slipped in from the opening of the
 * floor on, and the key moments' (the cake, the first dance, midnight), each with its button during the evening.
 */
object WakanPartyBriefSongs {
    const val MUST_PLAY_MAX = 15
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(SongItem.serializer())

    private fun read(text: String) = if (text.isBlank()) emptyList() else runCatching { json.decodeFromString(list, text) }.getOrDefault(emptyList())

    private val mutableMustPlay = MutableStateFlow(read(Settings.shared.wakanPartyMustPlay))
    val mustPlay: StateFlow<List<SongItem>> = mutableMustPlay.asStateFlow()
    private val mutableKeySongs = MutableStateFlow(read(Settings.shared.wakanPartyKeySongs))
    val keySongs: StateFlow<List<SongItem>> = mutableKeySongs.asStateFlow()

    private fun toggled(
        songs: List<SongItem>,
        song: SongItem,
        max: Int,
    ) = if (songs.any { it.id == song.id }) songs.filterNot { it.id == song.id } else (songs + song).take(max)

    fun toggleMustPlay(song: SongItem) {
        mutableMustPlay.value = toggled(mutableMustPlay.value, song, MUST_PLAY_MAX)
        Settings.shared.wakanPartyMustPlay = json.encodeToString(list, mutableMustPlay.value)
    }

    fun toggleKeySong(song: SongItem) {
        mutableKeySongs.value = toggled(mutableKeySongs.value, song, MUST_PLAY_MAX)
        Settings.shared.wakanPartyKeySongs = json.encodeToString(list, mutableKeySongs.value)
    }
}

/**
 * The host's « Je n'aime pas », kept for good (18/12: « ne plus proposer ce morceau ») and that the brief screen
 * can undo: songs and artists. Styles are the party's « À éviter » (WakanPartyGenre). Lines: kind TAB artist TAB title.
 */
object WakanPartyRefusals {
    const val SONG = "morceau"
    const val ARTIST = "artiste"

    // The refusals of the preparation list (~/Wakan-dj/preparation/refus.tsv, 18/12), and rap: « surtout pas de rap ».
    private val FIRST =
        listOf(
            "$ARTIST\tGIMS\t",
            "$SONG\tCéline Dion\tJ'irai où tu iras",
            "$SONG\tGIMS\tSapés comme jamais",
            "$SONG\tJean-Pierre Mader\tMacumba",
            "$SONG\tDesireless\tVoyage voyage",
            "$SONG\tSexion d'Assaut\tWati by Night",
            "$SONG\tNaps\tLa kiffance",
            "$SONG\tMoussier Tombola\tLogobitombo (Corde à sauter)",
        )
    private const val RAP = 116

    data class Refusal(
        val kind: String,
        val artist: String,
        val title: String,
    )

    private var lines: List<Refusal> = emptyList()
    private var songKeys: Set<Pair<String, String>> = emptySet()
    private var titleKeys: Set<String> = emptySet()
    private var artistKeys: Set<String> = emptySet()

    init {
        if (!Settings.shared.wakanPartyRefusalsSeeded) {
            Settings.shared.wakanPartyRefusals = (Settings.shared.wakanPartyRefusals.lines().filter { it.isNotBlank() } + FIRST).distinct().joinToString("\n")
            val avoided = Settings.shared.wakanPartyAvoidGenres.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
            Settings.shared.wakanPartyAvoidGenres = (avoided + RAP).joinToString(",")
            Settings.shared.wakanPartyRefusalsSeeded = true
        }
        // 18/12: « on n'est pas fan du tout des classiques genre Voyage voyage, plutôt Self Control ».
        if (!Settings.shared.wakanPartyEightiesSeeded) {
            val avoided = Settings.shared.wakanPartyAvoidGenres.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
            Settings.shared.wakanPartyAvoidGenres = (avoided + WakanPartyGenre.FRENCH_80S.deezerId).joinToString(",")
            Settings.shared.wakanPartyEightiesSeeded = true
        }
        read()
    }

    private fun read() {
        lines =
            Settings.shared.wakanPartyRefusals.lines().mapNotNull { line ->
                val f = line.split('\t')
                if (f.size < 2 || f[1].isBlank()) null else Refusal(f[0], f[1], f.getOrElse(2) { "" })
            }
        songKeys = lines.filter { it.kind == SONG }.mapTo(mutableSetOf()) { WakanPartyCatalog.mainArtist(it.artist) to WakanPartyCatalog.norm(it.title) }
        titleKeys = songKeys.mapTo(mutableSetOf()) { it.second }
        artistKeys = lines.filter { it.kind == ARTIST }.mapTo(mutableSetOf()) { WakanPartyCatalog.mainArtist(it.artist) }
    }

    fun all(): List<Refusal> = lines

    private fun write(list: List<Refusal>) {
        Settings.shared.wakanPartyRefusals = list.distinct().joinToString("\n") { "${it.kind}\t${it.artist}\t${it.title}" }
        read()
    }

    fun add(refusal: Refusal) = write(lines + refusal)

    fun remove(refusal: Refusal) = write(lines - refusal)

    private fun artistRefused(artistKey: String) = artistKey.isNotEmpty() && artistKeys.any { it == artistKey || artistKey.startsWith("$it ") }

    fun refused(
        artist: String,
        title: String,
    ): Boolean {
        val a = WakanPartyCatalog.mainArtist(artist)
        val t = WakanPartyCatalog.norm(title)
        return artistRefused(a) || (a to t) in songKeys || (t in titleKeys && songKeys.any { it.second == t && (a.contains(it.first) || it.first.contains(a)) })
    }

    fun refused(song: SongItem): Boolean {
        val artist = song.artists.firstOrNull()?.name.orEmpty()
        return song.artists.any { artistRefused(WakanPartyCatalog.mainArtist(it.name)) } ||
            refused(artist, WakanParty.cleanTitle(song.title, artist))
    }

    internal fun refused(song: WakanCatalogSong) = artistRefused(song.artistKey) || refused(song.artist, song.title)
}
