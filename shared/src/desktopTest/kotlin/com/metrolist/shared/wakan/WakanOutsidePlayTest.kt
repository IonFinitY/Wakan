package com.metrolist.shared.wakan

import com.metrolist.shared.wakan.WakanOutsidePlay.Source
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakanOutsidePlayTest {
    private val minute = 60_000L

    @Test
    fun musicAlwaysPlays() {
        Source.entries.forEach { source -> assertTrue(WakanOutsidePlay.allows(false, source, pictureShown = false, sincePauseMs = null)) }
    }

    @Test
    fun aVideoPausedAMomentAgoResumesFromTheEarbuds() {
        assertTrue(WakanOutsidePlay.allows(true, Source.PLAY, pictureShown = false, sincePauseMs = 2 * minute))
        assertTrue(WakanOutsidePlay.allows(true, Source.PLAY, pictureShown = false, sincePauseMs = 0))
    }

    @Test
    fun theMorningVideoNeverRestartsByItselfAtNoon() {
        assertFalse(WakanOutsidePlay.allows(true, Source.PLAY, pictureShown = false, sincePauseMs = 3 * 60 * minute))
        assertFalse(WakanOutsidePlay.allows(true, Source.PLAY, pictureShown = false, sincePauseMs = 11 * minute))
        // Not played since the app started (a media key starting the app).
        assertFalse(WakanOutsidePlay.allows(true, Source.PLAY, pictureShown = false, sincePauseMs = null))
    }

    @Test
    fun aVideoOnScreenAlwaysAnswersThePlayKey() {
        assertTrue(WakanOutsidePlay.allows(true, Source.PLAY, pictureShown = true, sincePauseMs = null))
    }

    @Test
    fun systemResumptionAndBluetoothConnectNeverBringBackAVideo() {
        listOf(Source.RESUMPTION, Source.BLUETOOTH_CONNECT).forEach { source ->
            assertFalse(WakanOutsidePlay.allows(true, source, pictureShown = true, sincePauseMs = minute))
            assertFalse(WakanOutsidePlay.allows(true, source, pictureShown = false, sincePauseMs = 0))
        }
    }
}
