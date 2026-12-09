package com.metrolist.shared.wakan

import kotlin.test.Test
import kotlin.test.assertEquals

class WakanReleaseNotesTest {
    @Test
    fun dropsTheCommitTypeAndKeepsTheBullet() {
        assertEquals("- Phone songs stay on the phone", WakanReleaseNotes.readable("- fix(wakan): phone songs stay on the phone"))
        assertEquals("- Equalizer one tap away", WakanReleaseNotes.readable("- feat(wakan)!: equalizer one tap away"))
        assertEquals("- Plain line", WakanReleaseNotes.readable("- chore: plain line"))
    }

    @Test
    fun leavesOtherLinesAlone() {
        assertEquals("Wakan 14.1.1730", WakanReleaseNotes.readable("Wakan 14.1.1730"))
        assertEquals("- Mise à jour de Metrolist", WakanReleaseNotes.readable("- Mise à jour de Metrolist"))
        assertEquals("Note: keep this", WakanReleaseNotes.readable("Note: keep this"))
    }
}
