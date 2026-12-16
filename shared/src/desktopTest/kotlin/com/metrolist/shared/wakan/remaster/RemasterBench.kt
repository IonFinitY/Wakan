/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.remaster

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Bench render of [Remaster], off the app (PC only, never plays a sound). Skipped unless
 * WAKAN_REMASTER_JOBS names a job file, or shared/build/wakan-bench/remaster-jobs.tsv exists (used
 * once, then deleted; run with --rerun: Gradle does not see the job file change). One render per
 * line, tab-separated key=value pairs:
 *
 * - in: any file ffmpeg reads, decoded to 48 kHz float like the bench's mesure.py; out: a 32-bit
 *   float WAV (the correction can pass 0 dBFS: no limiter here);
 * - intensity (0 to 1, default 0.6), or schedule "seconds:intensity,..." to move it during the song;
 * - analysis: stream (learnt as it plays, as in the app) or fixed (the whole song's balance first,
 *   as the prototype); full: false for the prototype's weighted mode (default true, his choice);
 *   densify: true adds [RemasterDensifier] after it; block: frames per call (default 960);
 * - channels: 2 (default) or 1.
 *
 * Next to each output, a JSON: CPU time per second of audio, final gains, and the correction aimed
 * at, once per second.
 */
class RemasterBench {
    @Test
    fun render() {
        // The configuration cache can keep the environment of an earlier build: a file in build/ works too.
        val asked = System.getenv("WAKAN_REMASTER_JOBS")?.let(::File)
        val jobs = asked ?: File("build/wakan-bench/remaster-jobs.tsv")
        assumeTrue("no job file", jobs.isFile)
        val lines = jobs.readLines()
        // Used once: a later full test run must not render again.
        if (asked == null) jobs.delete()
        lines.filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val job = line.split('\t').associate { it.substringBefore('=') to it.substringAfter('=') }
            run(job)
        }
    }

    private fun run(job: Map<String, String>) {
        val channels = job["channels"]?.toInt() ?: 2
        val sampleRate = 48_000
        val path = job.getValue("in")
        val full = job["full"]?.toBoolean() ?: true
        val block = job["block"]?.toInt() ?: 960
        val buffer = DoubleArray(block * channels)
        val source =
            if (job["analysis"] == "fixed") {
                val analyzer = RemasterAnalyzer(sampleRate, Double.POSITIVE_INFINITY)
                decode(path, sampleRate, channels, buffer) { count -> analyzer.accept(buffer, 0, count, channels) }
                analyzer.curve()
            } else {
                null
            }
        val remaster = Remaster(sampleRate, channels, full, source, keepLoudness = job["level"]?.toBoolean() ?: true)
        remaster.profile = job["profile"]?.let(RemasterProfile::of)
        val densifier = if (job["densify"] == "true") RemasterDensifier(sampleRate, channels).apply { enabled = true } else null
        val schedule =
            job["schedule"]?.split(',')?.map { it.substringBefore(':').toDouble() to it.substringAfter(':').toDouble() }
                ?: listOf(0.0 to (job["intensity"]?.toDouble() ?: 0.6))
        val out = File(job.getValue("out"))
        out.parentFile?.mkdirs()
        val timeline = StringBuilder()
        var nanos = 0L
        var nextSecond = 0
        var position = 0L
        val bytes = ByteBuffer.allocate(block * channels * 4).order(ByteOrder.LITTLE_ENDIAN)
        RandomAccessFile(out, "rw").use { file ->
            file.setLength(0)
            file.write(ByteArray(44))
            decode(path, sampleRate, channels, buffer) { count ->
                val seconds = position.toDouble() / sampleRate
                remaster.intensity = schedule.last { it.first <= seconds || it === schedule.first() }.second
                val t0 = System.nanoTime()
                remaster.process(buffer, count)
                densifier?.process(buffer, count)
                nanos += System.nanoTime() - t0
                bytes.clear()
                for (i in 0 until count * channels) bytes.putFloat(buffer[i].toFloat())
                file.write(bytes.array(), 0, bytes.position())
                position += count
                if (position >= nextSecond.toLong() * sampleRate) {
                    if (timeline.isNotEmpty()) timeline.append(",\n")
                    timeline.append("  [$nextSecond, ${remaster.correctionDb.joinToString(",") { "%.3f".format(it) }}]")
                    nextSecond++
                }
            }
            val data = (position * channels * 4).toInt()
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray())
            header.putInt(36 + data)
            header.put("WAVE".toByteArray())
            header.put("fmt ".toByteArray())
            header.putInt(16)
            header.putShort(3)
            header.putShort(channels.toShort())
            header.putInt(sampleRate)
            header.putInt(sampleRate * channels * 4)
            header.putShort((channels * 4).toShort())
            header.putShort(32)
            header.put("data".toByteArray())
            header.putInt(data)
            file.seek(0)
            file.write(header.array())
        }
        val audioSeconds = position.toDouble() / sampleRate
        val cpu = nanos / 1e6 / audioSeconds
        File(out.path + ".json").writeText(
            buildString {
                append("{\n \"cpu_ms_par_s\": ${"%.3f".format(cpu)},\n")
                append(" \"secondes\": ${"%.2f".format(audioSeconds)},\n")
                append(" \"bandes_hz\": [${remaster.bandCentres.joinToString(",")}],\n")
                append(" \"gains_finaux_db\": [${remaster.gainsDb.joinToString(",") { "%.3f".format(it) }}],\n")
                append(" \"courbe_source\": ${source?.joinToString(",", "[", "]") { "%.3f".format(it) } ?: "null"},\n")
                append(" \"correction_par_seconde\": [\n$timeline\n ]\n}\n")
            },
        )
        println("remaster ${out.name}: ${"%.2f".format(cpu)} ms CPU per second of audio over ${"%.0f".format(audioSeconds)} s")
    }

    /** Streams [path] through ffmpeg as float PCM, [block] frames at a time into [buffer]. */
    private fun decode(
        path: String,
        sampleRate: Int,
        channels: Int,
        buffer: DoubleArray,
        block: (Int) -> Unit,
    ) {
        val process =
            ProcessBuilder("ffmpeg", "-v", "error", "-i", path, "-f", "f32le", "-ac", "$channels", "-ar", "$sampleRate", "-")
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
        val input = BufferedInputStream(process.inputStream, 1 shl 16)
        val frameBytes = channels * 4
        val bytes = ByteArray(buffer.size * 4)
        val floats = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (true) {
            val read = input.readNBytes(bytes, 0, bytes.size)
            val frames = read / frameBytes
            if (frames == 0) break
            floats.clear()
            for (i in 0 until frames * channels) buffer[i] = floats.getFloat(i * 4).toDouble()
            block(frames)
            if (read < bytes.size) break
        }
        check(process.waitFor() == 0) { "ffmpeg failed on $path" }
    }
}
