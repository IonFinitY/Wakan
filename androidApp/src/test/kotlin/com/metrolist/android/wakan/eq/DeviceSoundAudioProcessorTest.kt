/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.metrolist.shared.playback.normalizationBoostPcm16
import com.metrolist.shared.wakan.eq.DeviceSoundPresets
import com.metrolist.shared.wakan.eq.DeviceSoundProfile
import com.metrolist.shared.wakan.eq.DeviceSoundType
import com.metrolist.shared.wakan.eq.withSound
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

class DeviceSoundAudioProcessorTest {
    private val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
    private val air5 =
        DeviceSoundProfile("bt:00:11:22:33:44:55", "Air5", DeviceSoundType.SEMI_IN_EAR)
            .withSound(DeviceSoundPresets.byId(DeviceSoundPresets.AIR5)!!, "preset:air5")

    private fun processor(
        boost: Float,
        profile: () -> DeviceSoundProfile?,
    ) = DeviceSoundAudioProcessor(boost = { boost }, profile = profile).apply {
        configure(format)
        flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    private fun DeviceSoundAudioProcessor.pass(samples: ShortArray): ShortArray {
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        input.asShortBuffer().put(samples)
        queueInput(input)
        val output = getOutput()
        val result = ShortArray(output.remaining() / 2)
        output.asShortBuffer().get(result)
        output.position(output.limit())
        return result
    }

    private val music = Random(5).let { random -> ShortArray(4096) { random.nextInt(-32768, 32768).toShort() } }

    @Test
    fun withoutProfileTheSoundIsTheNormalizationsOwn() {
        assertArrayEquals(music, processor(1f) { null }.pass(music))
        val boosted = processor(1.4f) { null }.pass(music)
        assertArrayEquals(ShortArray(music.size) { normalizationBoostPcm16(music[it], 1.4f) }, boosted)
    }

    @Test
    fun switchedOffDuringPlaybackTheSoundComesBackExactly() {
        var profile: DeviceSoundProfile? = air5
        val processor = processor(1.2f) { profile }
        repeat(20) { assertNotEquals(music.toList(), processor.pass(music).toList()) }
        profile = null
        // The 50 ms fade (2400 frames) ends within the next two buffers of 2048 frames.
        repeat(2) { processor.pass(music) }
        val expected = ShortArray(music.size) { normalizationBoostPcm16(music[it], 1.2f) }
        repeat(5) { assertArrayEquals(expected, processor.pass(music)) }
    }
}
