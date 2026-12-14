/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import com.metrolist.android.playback.EqualizerAudioProcessor
import com.metrolist.android.playback.NormalizationAudioProcessor
import com.metrolist.android.playback.SilenceDetectorAudioProcessor
import com.metrolist.android.playback.musicAudioProcessorChain
import com.metrolist.shared.wakan.eq.DeviceSoundPresets
import com.metrolist.shared.wakan.eq.DeviceSoundProfile
import com.metrolist.shared.wakan.eq.DeviceSoundType
import com.metrolist.shared.wakan.eq.withSound
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow

/**
 * Offline render of Wakan's real music chain on the PC (never plays a sound): the same Media3
 * processors, built the same way as ExoPlaybackPlayer.createPlayer, fed 16-bit PCM in blocks as the
 * libopus renderer does. Skipped unless WAKAN_CHAIN_JOBS names a job file, or
 * androidApp/build/wakan-bench/chain-jobs.tsv exists (used once, then deleted; run with --rerun).
 * One render per line,
 * tab-separated key=value pairs:
 *
 * - in: any file ffmpeg reads, decoded to 16-bit PCM (rate: default 48000); out: a 24-bit WAV holding
 *   the chain's 16-bit output exactly (low byte 0);
 * - boostDb: the normalization boost for this song, 0 to 3 (default 0: normalization off or a loud song);
 * - preset: a device profile from DeviceSoundPresets (default none: the equalizer per device off, his setting);
 * - remaster: « Remaster auto » intensity in % (default 0: off);
 * - then: a second song played right after the first (ids `firstId` / `thenId`, default a / b), the
 *   player telling of the change `lateMs` after it reaches the chain (default 300, the audio buffered
 *   ahead). The remaster's band gains go once a second to `<out>.gains.tsv`;
 * - block: frames per buffer (default 960, 20 ms of Opus).
 *
 * Not rendered: the decoder itself (ffmpeg here, libopus on the phone), Media3's gapless trimming, and
 * what happens after the PCM is written: the player volume (his volume, the normalization's cut for
 * loud songs, fades) and any system effect.
 */
class ChainRenderBench {
    @Test
    fun render() {
        // The configuration cache can keep the environment of an earlier build: a file in build/ works too.
        val asked = System.getenv("WAKAN_CHAIN_JOBS")?.let(::File)
        val jobs = asked ?: File("build/wakan-bench/chain-jobs.tsv")
        assumeTrue("no job file", jobs.isFile)
        val lines = jobs.readLines()
        // Used once: a later full test run must not render again.
        if (asked == null) jobs.delete()
        lines.filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            run(line.split('\t').associate { it.substringBefore('=') to it.substringAfter('=') })
        }
    }

    private fun run(job: Map<String, String>) {
        val rate = job["rate"]?.toInt() ?: 48_000
        val channels = 2
        val input = decode(job.getValue("in"), rate, channels)
        val boost = 10.0.pow((job["boostDb"]?.toDouble() ?: 0.0) / 20.0).toFloat()
        val profile =
            job["preset"]?.let { id ->
                DeviceSoundProfile("bench:$id", id, DeviceSoundType.SEMI_IN_EAR)
                    .withSound(checkNotNull(DeviceSoundPresets.byId(id)) { "no preset $id" }, "preset:$id")
            }
        val block = job["block"]?.toInt() ?: 960
        val remaster = (job["remaster"]?.toDouble() ?: 0.0) / 100.0

        // As ExoPlaybackPlayer.createPlayer and SilenceSkippingSupport.buildAudioSink build it.
        val normalization = NormalizationAudioProcessor(appliesBoost = false) { boost.coerceAtLeast(1f) }
        normalization.refreshGain()
        val deviceSound =
            DeviceSoundAudioProcessor(
                boost = { normalization.streamBoost },
                profile = { profile },
                comparing = { false },
                remaster = { remaster },
            )
        val chain = musicAudioProcessorChain(EqualizerAudioProcessor(), normalization, deviceSound, SilenceDetectorAudioProcessor())
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        pipeline.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val first = input.size
        val then = job["then"]?.let { decode(it, rate, channels) }
        val all = if (then == null) input else input + then
        val late = (job["lateMs"]?.toInt() ?: 300) * rate / 1000 * channels
        val gains = StringBuilder()
        var nextSecond = 0
        var told = then == null
        deviceSound.newSong(job["firstId"] ?: "a")

        val output = ShortArray(all.size)
        var written = 0

        fun drain() {
            while (true) {
                val out = pipeline.getOutput()
                if (!out.hasRemaining()) return
                val shorts = out.asShortBuffer()
                val n = shorts.remaining()
                shorts.get(output, written, n)
                written += n
                out.position(out.limit())
            }
        }

        var position = 0
        while (position < all.size) {
            if (!told && position >= first + late) {
                deviceSound.newSong(job["thenId"] ?: "b")
                told = true
            }
            if (position >= nextSecond * rate * channels) {
                gains.append(nextSecond).append('\t').append(deviceSound.remasterGainsDb.joinToString("\t")).append('\n')
                nextSecond++
            }
            val count = minOf(block * channels, all.size - position)
            // A fresh buffer each time: pass-through processors hand the same memory downstream.
            val buffer = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder())
            buffer.asShortBuffer().put(all, position, count)
            while (true) {
                drain()
                if (!buffer.hasRemaining()) break
                pipeline.queueInput(buffer)
            }
            position += count
        }
        pipeline.queueEndOfStream()
        while (!pipeline.isEnded) drain()
        drain()

        val out = File(job.getValue("out"))
        out.parentFile?.mkdirs()
        write24(out, output, written, rate, channels)
        File(out.path + ".gains.tsv").writeText("# junction ${first / channels / rate.toDouble()} s\n$gains")
        var differing = 0
        var largest = 0
        for (i in 0 until minOf(written, input.size)) {
            val d = abs(output[i] - input[i])
            if (d != 0) differing++
            if (d > largest) largest = d
        }
        println(
            "chain ${out.name}: ${written / channels} of ${input.size / channels} frames out; " +
                "samples different from the decoded input: $differing (largest $largest LSB)",
        )
    }

    private fun decode(
        path: String,
        rate: Int,
        channels: Int,
    ): ShortArray {
        val process =
            ProcessBuilder("ffmpeg", "-v", "error", "-i", path, "-f", "s16le", "-ac", "$channels", "-ar", "$rate", "-")
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
        val bytes = ByteArrayOutputStream().also { process.inputStream.copyTo(it) }.toByteArray()
        check(process.waitFor() == 0) { "ffmpeg failed on $path" }
        val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(shorts.remaining()).also { shorts.get(it) }
    }

    private fun write24(
        file: File,
        samples: ShortArray,
        count: Int,
        rate: Int,
        channels: Int,
    ) {
        val data = count * 3
        val bytes = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray())
        bytes.putInt(36 + data)
        bytes.put("WAVE".toByteArray())
        bytes.put("fmt ".toByteArray())
        bytes.putInt(16)
        bytes.putShort(1)
        bytes.putShort(channels.toShort())
        bytes.putInt(rate)
        bytes.putInt(rate * channels * 3)
        bytes.putShort((channels * 3).toShort())
        bytes.putShort(24)
        bytes.put("data".toByteArray())
        bytes.putInt(data)
        for (i in 0 until count) {
            val v = samples[i].toInt() shl 8
            bytes.put(v.toByte()).put((v shr 8).toByte()).put((v shr 16).toByte())
        }
        file.writeBytes(bytes.array())
    }
}
