/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.net.toUri
import com.metrolist.shared.wakan.WakanPartyCueFinder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

/** Decodes a song already on the phone, silently and off the player, to find where its groove comes in. */
internal object WakanPartyCueReader {
    private const val WAIT_US = 10_000L

    /**
     * Where the groove comes in (null for a song with none to dance to) and where it ends (null when it runs to the
     * end), in ms; a failure when the file cannot be read.
     */
    suspend fun read(
        context: Context,
        url: String,
    ): Result<Pair<Long?, Long?>> =
        withContext(Dispatchers.Default) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, url.toUri(), null)
                val track =
                    (0 until extractor.trackCount).first {
                        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
                    }
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME).orEmpty())
                codec = decoder
                decoder.configure(format, null, null, 0)
                decoder.start()
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var finder = WakanPartyCueFinder(format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
                var fed = false
                var floats = false
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                while (true) {
                    ensureActive()
                    if (!inputDone) {
                        val index = decoder.dequeueInputBuffer(WAIT_US)
                        if (index >= 0) {
                            val size = extractor.readSampleData(checkNotNull(decoder.getInputBuffer(index)), 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = decoder.dequeueOutputBuffer(info, WAIT_US)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val output = decoder.outputFormat
                        channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floats = output.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        // The decoder's own rate, before any sound: Opus always plays at 48 kHz.
                        if (!fed) finder = WakanPartyCueFinder(output.getInteger(MediaFormat.KEY_SAMPLE_RATE))
                    }
                    if (index < 0) continue
                    if (info.size > 0) {
                        val buffer = checkNotNull(decoder.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                        buffer.position(info.offset).limit(info.offset + info.size)
                        fed = true
                        if (floats) {
                            val pcm = buffer.asFloatBuffer()
                            while (pcm.remaining() >= channels) {
                                var sum = 0f
                                repeat(channels) { sum += pcm.get() }
                                finder.add(sum / channels)
                            }
                        } else {
                            val pcm = buffer.asShortBuffer()
                            while (pcm.remaining() >= channels) {
                                var sum = 0f
                                repeat(channels) { sum += pcm.get() / 32_768f }
                                finder.add(sum / channels)
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                Result.success(finder.cueMs() to finder.grooveEndMs())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { codec?.stop() }
                codec?.release()
                extractor.release()
            }
        }
}
