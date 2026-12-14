/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.playback.ffmpeg

import com.metrolist.shared.equalizer.EqualizerConfiguration
import org.junit.Assume.assumeTrue
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.SourceDataLine
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Plays real tracks through the desktop player (ffmpeg decoder, its threads, [AudioRenderer] with
 * « Remaster auto »), with a line that records instead of the sound card: nothing is heard. Skipped
 * unless `build/wakan-bench/playback-jobs.tsv` exists (deleted once read). One line per track,
 * tab-separated: `in=<file>`, `out=<16-bit wav>`, `remaster=<%>` (0 = off).
 */
class RemasterPlaybackBench {
    @Test
    fun play() {
        val jobs = File("build/wakan-bench/playback-jobs.tsv")
        assumeTrue("no job file", jobs.isFile)
        val lines = jobs.readLines()
        jobs.delete()
        lines.filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val job = line.split('\t').associate { it.substringBefore('=') to it.substringAfter('=') }
            run(job.getValue("in"), File(job.getValue("out")), (job["remaster"]?.toDouble() ?: 0.0) / 100.0)
        }
    }

    private fun run(
        path: String,
        out: File,
        intensity: Double,
    ) {
        val recorded = ByteArrayOutputStream()
        var format: AudioFormat? = null
        var failure: Throwable? = null
        val done = CountDownLatch(1)
        val player =
            AudioPlayer(
                onPlaybackCompleted = { done.countDown() },
                onPlaybackFailed = { _, error ->
                    failure = error
                    done.countDown()
                },
                rendererFactory = { rate, channels, _ ->
                    AudioRenderer(
                        rate,
                        channels,
                        { lineFormat, _ ->
                            format = lineFormat
                            recordingLine(lineFormat, recorded)
                        },
                        { EqualizerConfiguration(null, 0.0) },
                        { false to false },
                        null,
                        { intensity },
                    )
                },
            )
        assertTrue(player.prepareFile(path, startPaused = false), "prepare $path")
        player.play()
        val finished = done.await(10, TimeUnit.MINUTES)
        player.close()
        assertNull(failure, "playback failed: $failure")
        assertTrue(finished, "no end of playback")
        val pcm = synchronized(recorded) { recorded.toByteArray() }
        val lineFormat = checkNotNull(format)
        writeWav(out, pcm, lineFormat.sampleRate.toInt(), lineFormat.channels)
        println("$path remaster ${intensity * 100} %: ${pcm.size / lineFormat.frameSize} frames -> $out")
        assertTrue(pcm.isNotEmpty())
    }

    /** A line that keeps what is written and says it played it at once. */
    private fun recordingLine(
        format: AudioFormat,
        sink: ByteArrayOutputStream,
    ): SourceDataLine {
        val line = Recording(format, sink)
        return Proxy.newProxyInstance(SourceDataLine::class.java.classLoader, arrayOf(SourceDataLine::class.java)) { _, method, args ->
            when (method.name) {
                "open" -> line.setOpen(true)
                "close" -> line.setOpen(false)
                "start" -> line.setRunning(true)
                "stop" -> line.setRunning(false)
                "isOpen" -> line.open
                "isActive", "isRunning" -> line.running
                "getBufferSize", "available" -> BUFFER_BYTES
                "getFormat" -> format
                "getLongFramePosition" -> line.frames()
                "getFramePosition" -> line.frames().toInt()
                "getMicrosecondPosition" -> line.frames() * 1_000_000L / format.sampleRate.toLong()
                "write" -> line.write(args[0] as ByteArray, args[1] as Int, args[2] as Int)
                "getLevel" -> -1f
                "hashCode" -> System.identityHashCode(line)
                "equals" -> false
                "toString" -> "recording line"
                else -> if (method.returnType == Boolean::class.javaPrimitiveType) false else null
            }
        } as SourceDataLine
    }

    private class Recording(
        private val format: AudioFormat,
        private val sink: ByteArrayOutputStream,
    ) {
        var open = false
            private set
        var running = false
            private set
        private var written = 0L

        fun setOpen(value: Boolean) {
            open = value
        }

        fun setRunning(value: Boolean) {
            running = value
        }

        fun frames(): Long = written / format.frameSize

        fun write(
            data: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            synchronized(sink) { sink.write(data, offset, length) }
            written += length
            return length
        }
    }

    private fun writeWav(
        file: File,
        pcm: ByteArray,
        rate: Int,
        channels: Int,
    ) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray())
            header.putInt(36 + pcm.size)
            header.put("WAVEfmt ".toByteArray())
            header.putInt(16)
            header.putShort(1)
            header.putShort(channels.toShort())
            header.putInt(rate)
            header.putInt(rate * channels * 2)
            header.putShort((channels * 2).toShort())
            header.putShort(16)
            header.put("data".toByteArray())
            header.putInt(pcm.size)
            out.write(header.array())
            out.write(pcm)
        }
    }

    private companion object {
        const val BUFFER_BYTES = 1 shl 16
    }
}
