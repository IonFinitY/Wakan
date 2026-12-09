package com.metrolist.shared.wakan.iptv

import kotlin.test.Test
import kotlin.test.assertEquals

class IptvAccountParseTest {
    @Test
    fun readsTheLinkThePhoneSendsToTheTv() {
        // As "Send to a TV" posts it: the password is not last, so its final "." survives the punctuation trim.
        val sent = "http://provider.example:8080/get.php?username=jean&password=abc.&type=m3u_plus"
        assertEquals(IptvAccount("http://provider.example:8080", "jean", "abc."), IptvAccounts.parse(sent))
    }

    @Test
    fun decodesEscapedCodesAsUtf8() {
        val sent = "http://provider.example/get.php?username=ren%C3%A9e&password=p%40ss+w%C3%B6rd%25&type=m3u_plus"
        assertEquals(IptvAccount("http://provider.example", "renée", "p@ss wörd%"), IptvAccounts.parse(sent))
    }

    @Test
    fun keepsAStrayPercentSign() {
        val sent = "http://provider.example/get.php?username=bob&password=100%+sure&type=m3u_plus"
        assertEquals("100% sure", IptvAccounts.parse(sent)?.password)
    }

    @Test
    fun trimsSentencePunctuationAfterALinkInAMessage() {
        val message = "Votre accès : http://provider.example/get.php?username=bob&password=secret."
        assertEquals(IptvAccount("http://provider.example", "bob", "secret"), IptvAccounts.parse(message))
    }
}
