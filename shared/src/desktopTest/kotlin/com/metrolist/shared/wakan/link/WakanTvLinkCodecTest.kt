package com.metrolist.shared.wakan.link

import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.wakan.WakanPartyControl
import com.metrolist.shared.wakan.WakanPartyHandoff
import com.metrolist.shared.wakan.WakanPartyHandoffPlaylist
import com.metrolist.shared.wakan.WakanPartyRemoteEntry
import com.metrolist.shared.wakan.WakanPartyRemoteState
import com.metrolist.shared.wakan.forTransfer
import com.metrolist.shared.wakan.iptv.IptvAccount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WakanTvLinkCodecTest {
    private val payload =
        WakanTvLinkPayload(
            google =
                WakanTvLinkGoogle(
                    cookie = "SAPISID=abc; __Secure-3PAPISID=def",
                    visitorData = "Cgt2aXNpdG9y",
                    dataSyncId = "123||456",
                    authUser = "1",
                ),
            iptv = IptvAccount("http://provider.example:8080", "jean", "p@ss wörd."),
        )

    private val phone = WakanTvLinkPeer("phone-id", "Nubia")
    private val message =
        WakanTvLinkMessage(
            WakanTvLinkTypes.SETUP,
            phone,
            WakanTvLinkCodec.json.encodeToJsonElement(WakanTvLinkPayload.serializer(), payload),
        )

    private fun payloadOf(opened: WakanTvLinkMessage?) =
        opened?.body?.let { WakanTvLinkCodec.json.decodeFromJsonElement(WakanTvLinkPayload.serializer(), it) }

    @Test
    fun theCodeTheTvShowsOpensWhatThePhoneSealed() {
        val salt = WakanTvLinkCodec.newSalt()
        val sealed = WakanTvLinkCodec.sealMessage(message, WakanTvLinkCodec.codeKey("482913", salt))
        val opened = WakanTvLinkCodec.openMessage(sealed, WakanTvLinkCodec.codeKey("482 913", salt))
        assertEquals(WakanTvLinkTypes.SETUP, opened?.type)
        assertEquals(phone, opened?.from)
        assertEquals(payload, payloadOf(opened))
    }

    @Test
    fun anotherCodeOrSaltOpensNothing() {
        val salt = WakanTvLinkCodec.newSalt()
        val sealed = WakanTvLinkCodec.sealMessage(message, WakanTvLinkCodec.codeKey("482913", salt))
        assertNull(WakanTvLinkCodec.openMessage(sealed, WakanTvLinkCodec.codeKey("482914", salt)))
        assertNull(WakanTvLinkCodec.openMessage(sealed, WakanTvLinkCodec.codeKey("482913", WakanTvLinkCodec.newSalt())))
    }

    @Test
    fun aPairedPhoneTalksWithTheKeyItWasGivenAndNoOtherOne() {
        val salt = WakanTvLinkCodec.newSalt()
        val codeKey = WakanTvLinkCodec.codeKey("482913", salt)
        val trust = WakanTvLinkTrust(WakanTvLinkPeer("tv-id", "Freebox"), WakanTvLinkCodec.newTrustKey())
        // The TV's answer to the pairing carries the phone's own key, sealed with the code.
        val reply = WakanTvLinkCodec.openReply(WakanTvLinkCodec.sealReply(WakanTvLinkReply(trust = trust), codeKey), codeKey)
        assertEquals(trust, reply?.trust)
        val key = assertNotNull(WakanTvLinkCodec.trustKey(trust.key))
        val later = WakanTvLinkMessage("party.control", phone)
        val sealed = WakanTvLinkCodec.sealMessage(later, key, phone.id)
        assertEquals(phone.id, sealed.phone)
        assertEquals(later, WakanTvLinkCodec.openMessage(sealed, key))
        assertNull(WakanTvLinkCodec.openMessage(sealed, assertNotNull(WakanTvLinkCodec.trustKey(WakanTvLinkCodec.newTrustKey()))))
        assertNull(WakanTvLinkCodec.trustKey("too short"))
    }

    @Test
    fun theCodesNeverTravelInTheClear() {
        val sealed = WakanTvLinkCodec.sealMessage(message, WakanTvLinkCodec.codeKey("000000", WakanTvLinkCodec.newSalt()))
        val wire = WakanTvLinkCodec.json.encodeToString(WakanTvLinkSealed.serializer(), sealed)
        assertFalse("SAPISID" in wire || "jean" in wire || "provider.example" in wire || "setup" in wire)
    }

    @Test
    fun aDamagedMessageOpensNothing() {
        val key = WakanTvLinkCodec.codeKey("482913", WakanTvLinkCodec.newSalt())
        val sealed = WakanTvLinkCodec.sealMessage(message, key)
        val flipped = sealed.data.let { (if (it[0] == 'A') 'B' else 'A') + it.substring(1) }
        assertNull(WakanTvLinkCodec.openMessage(sealed.copy(data = flipped), key))
        assertNull(WakanTvLinkCodec.openMessage(sealed.copy(iv = "short"), key))
    }

    @Test
    fun onlyHomeNetworkAddressesAreAccepted() {
        assertEquals(WakanTvLinkEndpoint("192.168.1.20", WakanTvLinkCodec.DEFAULT_PORT), WakanTvLink.parseEndpoint(" 192.168.1.20 "))
        assertEquals(WakanTvLinkEndpoint("10.0.2.2", 5000), WakanTvLink.parseEndpoint("10.0.2.2:5000"))
        assertNull(WakanTvLink.parseEndpoint("8.8.8.8"))
        assertNull(WakanTvLink.parseEndpoint("example.com"))
        assertNull(WakanTvLink.parseEndpoint("192.168.1.20:99999"))
    }

    private val song =
        SongItem(
            id = "dQw4w9WgXcQ",
            title = "Never Gonna Give You Up",
            thumbnail = "https://lh3.googleusercontent.com/cover=w120",
            artists = listOf(ArtistTiny(id = "UCuAXFkgsw1L7xaCfnd5JJOw", name = "Rick Astley")),
            album = AlbumTiny(id = "MPREb_album", name = "Whenever You Need Somebody"),
            duration = 213,
            musicVideoType = "MUSIC_VIDEO_TYPE_ATV",
            libraryAddToken = "ACCOUNT-ADD-TOKEN",
            libraryRemoveToken = "ACCOUNT-REMOVE-TOKEN",
            playlistSetVideoId = "ACCOUNT-SET-VIDEO-ID",
        )

    private fun trustKey() = assertNotNull(WakanTvLinkCodec.trustKey(WakanTvLinkCodec.newTrustKey()))

    @Test
    fun aHandedOverPartyArrivesWholeWithoutThePhonesAccountTokens() {
        val shared = song.forTransfer()
        val handoff =
            WakanPartyHandoff(
                kind = "DANCE",
                moment = "RISING",
                mix = "MINE_ONLY",
                playlist = WakanPartyHandoffPlaylist("PL-mine", "Soirée 80"),
                mine = listOf(shared),
                played = listOf("a", "b"),
                playedTitles = listOf("nevergonnagiveyouup"),
                dropped = listOf("c"),
                chosenByDj = listOf("d"),
                avoidedGenres = listOf(116),
                current = shared,
                positionMs = 61_500,
                playing = false,
                upcoming = listOf(shared.copy(id = "next-1"), shared.copy(id = "next-2")),
                playlists = listOf(WakanPartyHandoffPlaylist("PL-other", "Dimanche", "https://thumb", listOf(shared))),
                phone = "Nubia",
            )
        val key = trustKey()
        val message =
            WakanTvLinkMessage(WakanTvLinkTypes.PARTY_HANDOFF, phone, WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyHandoff.serializer(), handoff))
        val sealed = WakanTvLinkCodec.sealMessage(message, key, phone.id)
        // The other account's tokens stay on the phone; what plays and shows the song travels.
        assertFalse(WakanTvLinkCodec.json.encodeToString(WakanPartyHandoff.serializer(), handoff).contains("ACCOUNT-"))
        val opened = assertNotNull(WakanTvLinkCodec.openMessage(sealed, key))
        assertEquals(WakanTvLinkTypes.PARTY_HANDOFF, opened.type)
        val arrived = WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyHandoff.serializer(), assertNotNull(opened.body))
        assertEquals(handoff, arrived)
        assertEquals(song.id, arrived.current?.id)
        assertEquals(song.artists, arrived.current?.artists)
        assertEquals(song.album, arrived.current?.album)
        assertEquals(213L, arrived.current?.duration)
        assertNull(arrived.current?.libraryAddToken)
    }

    @Test
    fun aRemotesPressAndTheTvsAnswerRoundTripAcrossVersions() {
        val key = trustKey()
        val control = WakanPartyControl(WakanPartyControl.Actions.MOVE, key = 41, toKey = 43)
        val add = WakanPartyControl(WakanPartyControl.Actions.PLAY_NEXT, song = song.forTransfer())
        for (sent in listOf(control, add)) {
            val message =
                WakanTvLinkMessage(WakanTvLinkTypes.PARTY_CONTROL, phone, WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyControl.serializer(), sent))
            val opened = assertNotNull(WakanTvLinkCodec.openMessage(WakanTvLinkCodec.sealMessage(message, key, phone.id), key))
            assertEquals(sent, WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyControl.serializer(), assertNotNull(opened.body)))
        }
        val state =
            WakanPartyRemoteState(
                running = true,
                kind = "QUIET",
                moment = "DINNER",
                current = WakanPartyRemoteEntry(40, song.forTransfer()),
                positionMs = 12_000,
                durationMs = 213_000,
                playing = true,
                upcoming = listOf(WakanPartyRemoteEntry(41, song.forTransfer().copy(id = "x"))),
            )
        val reply = WakanTvLinkReply(WakanTvLinkCodec.json.encodeToJsonElement(WakanPartyRemoteState.serializer(), state))
        val answered = assertNotNull(WakanTvLinkCodec.openReply(WakanTvLinkCodec.sealReply(reply, key), key))
        assertEquals(state, WakanTvLinkCodec.json.decodeFromJsonElement(WakanPartyRemoteState.serializer(), assertNotNull(answered.body)))
        // A newer TV may say more: an older phone still reads what it knows.
        val newer = """{"running":true,"moment":"LATE","upcoming":[],"lyrics":"la la","current":{"key":1,"song":{"id":"z","title":"Z","thumbnail":null,"artists":[],"album":null,"mood":"x"}}}"""
        val read = WakanTvLinkCodec.json.decodeFromString(WakanPartyRemoteState.serializer(), newer)
        assertTrue(read.running)
        assertEquals("LATE", read.moment)
        assertEquals("z", read.current?.song?.id)
    }
}
