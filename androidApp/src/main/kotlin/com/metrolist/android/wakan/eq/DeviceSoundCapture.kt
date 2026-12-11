/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import android.content.Context
import com.metrolist.android.wakan.wakanIptvLog
import com.metrolist.shared.wakan.eq.DeviceSoundProfile
import com.metrolist.shared.wakan.eq.SoundCurve
import com.metrolist.shared.wakan.eq.sound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A measuring tool, idle unless asked: the file [TRIGGER] put in the app's external files folder
 * (adb can) records the next seconds of PCM going in and out of the equalizer per device, as one
 * 4-channel WAV (in left, in right, out left, out right) with the profile beside it in JSON. Nothing
 * needs to be heard: the PCM is taken before the phone's volume.
 */
internal object DeviceSoundCapture {
    private const val TRIGGER = "wakan-eq-capture"
    private const val DEFAULT_SECONDS = 20
    private const val MAX_SECONDS = 120

    private class Recording(
        val seconds: Int,
    ) {
        var sampleRate = 0
        var channels = 0
        var owner: Any? = null
        var input = ShortArray(0)
        var output = ShortArray(0)
        var position = 0
        var normalization = 1f
        var profile: DeviceSoundProfile? = null

        @Volatile var done = false
    }

    @Volatile private var recording: Recording? = null

    /** True while a recording waits for PCM: the processors offer theirs only then. */
    val armed: Boolean get() = recording?.done == false

    fun start(
        context: Context,
        scope: CoroutineScope,
    ) {
        val folder = context.getExternalFilesDir(null) ?: return
        val trigger = File(folder, TRIGGER)
        scope.launch(Dispatchers.IO) {
            while (true) {
                delay(1000)
                val current = recording
                if (current == null) {
                    if (!trigger.exists()) continue
                    val seconds =
                        trigger
                            .readText()
                            .trim()
                            .toIntOrNull()
                            ?.coerceIn(1, MAX_SECONDS) ?: DEFAULT_SECONDS
                    recording = Recording(seconds)
                    wakanIptvLog(context, "eq capture armed for $seconds s")
                } else if (current.done) {
                    val name = "eq-capture-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                    write(current, File(folder, "$name.wav"), File(folder, "$name.json"))
                    trigger.delete()
                    recording = null
                    wakanIptvLog(context, "eq capture written $name")
                }
            }
        }
    }

    /**
     * Called on the audio thread with the PCM a processor took in and gave out, [count] samples each.
     * The first processor to offer owns the recording; the other player's are ignored.
     */
    fun offer(
        owner: Any,
        sampleRate: Int,
        channels: Int,
        input: ShortArray,
        output: ShortArray,
        count: Int,
        normalization: Float,
        profile: DeviceSoundProfile?,
    ) {
        val current = recording ?: return
        if (current.done || channels != 2) return
        if (current.owner == null) {
            current.owner = owner
            current.sampleRate = sampleRate
            current.channels = channels
            current.input = ShortArray(sampleRate * channels * current.seconds)
            current.output = ShortArray(current.input.size)
            current.normalization = normalization
            current.profile = profile
        }
        if (current.owner !== owner || current.sampleRate != sampleRate) return
        val n = minOf(count, current.input.size - current.position)
        input.copyInto(current.input, current.position, 0, n)
        output.copyInto(current.output, current.position, 0, n)
        current.position += n
        if (current.position >= current.input.size) current.done = true
    }

    private fun write(
        recording: Recording,
        wav: File,
        json: File,
    ) {
        val frames = recording.position / 2
        val dataBytes = frames * 4 * 2
        val buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        buffer
            .put("fmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(4)
        buffer
            .putInt(recording.sampleRate)
            .putInt(recording.sampleRate * 8)
            .putShort(8)
            .putShort(16)
        buffer.put("data".toByteArray()).putInt(dataBytes)
        for (f in 0 until frames) {
            buffer.putShort(recording.input[f * 2]).putShort(recording.input[f * 2 + 1])
            buffer.putShort(recording.output[f * 2]).putShort(recording.output[f * 2 + 1])
        }
        RandomAccessFile(wav, "rw").use {
            it.setLength(0)
            it.write(buffer.array())
        }
        val profile = recording.profile
        val curve = profile?.let { SoundCurve.of(it.sound, recording.sampleRate) }
        val description =
            buildJsonObject {
                put("sampleRate", recording.sampleRate)
                put("normalizationBoost", recording.normalization)
                put("deviceId", profile?.deviceId)
                put("displayName", profile?.displayName)
                put("correction", profile?.correction)
                put("makeupGainDb", profile?.makeupGainDb)
                put("curvePreampDb", curve?.preampDb)
                put("curveMakeupDb", curve?.makeupDb)
                put(
                    "filters",
                    JsonPrimitive(
                        profile?.filters.orEmpty().joinToString(";") { "${it.type},${it.frequency},${it.gainDb},${it.q}" },
                    ),
                )
            }
        json.writeText(Json.encodeToString(description))
    }
}
