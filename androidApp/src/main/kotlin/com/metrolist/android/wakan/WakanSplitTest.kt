/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_split_desc
import com.metrolist.shared.generated.resources.wakan_split_headphones
import com.metrolist.shared.generated.resources.wakan_split_kind_bluetooth
import com.metrolist.shared.generated.resources.wakan_split_kind_phone
import com.metrolist.shared.generated.resources.wakan_split_kind_usb
import com.metrolist.shared.generated.resources.wakan_split_none
import com.metrolist.shared.generated.resources.wakan_split_plays_on
import com.metrolist.shared.generated.resources.wakan_split_speaker
import com.metrolist.shared.generated.resources.wakan_split_start
import com.metrolist.shared.generated.resources.wakan_split_stop
import com.metrolist.shared.generated.resources.wakan_split_title
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.sin

/**
 * Party test: can the phone play two different sounds at once, one on the Bluetooth speaker and one
 * in wired (USB-C) headphones? A melody goes to the speaker and beeps to the headphones, each asked
 * for its own output; the screen shows where Android really sends each one.
 */
@Composable
fun WakanSplitTestDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var outputs by remember { mutableStateOf(outputs(audio)) }
    var test by remember { mutableStateOf<SplitTest?>(null) }
    var routed by remember { mutableStateOf<Pair<AudioDeviceInfo?, AudioDeviceInfo?>>(null to null) }
    DisposableEffect(Unit) { onDispose { test?.stop() } }
    LaunchedEffect(test) {
        while (true) {
            outputs = outputs(audio)
            test?.let { routed = it.routed() }
            delay(500)
        }
    }
    val speaker = outputs.firstOrNull { it.type in BLUETOOTH }
    val headphones = outputs.firstOrNull { it.type in WIRED }
    val none = stringResource(Res.string.wakan_split_none)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.wakan_split_title)) },
        text = {
            Column {
                Text(stringResource(Res.string.wakan_split_desc), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(Res.string.wakan_split_speaker, speaker?.productName?.toString() ?: none),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 16.dp),
                )
                routed.first?.let {
                    Text(
                        stringResource(Res.string.wakan_split_plays_on, deviceLabel(it)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    stringResource(Res.string.wakan_split_headphones, headphones?.productName?.toString() ?: none),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
                routed.second?.let {
                    Text(
                        stringResource(Res.string.wakan_split_plays_on, deviceLabel(it)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            if (test == null) {
                TextButton(
                    onClick = { test = SplitTest(context, speaker, headphones).also { it.start() } },
                    enabled = speaker != null && headphones != null,
                ) { Text(stringResource(Res.string.wakan_split_start)) }
            } else {
                TextButton(onClick = {
                    test?.stop()
                    test = null
                    routed = null to null
                }) { Text(stringResource(Res.string.wakan_split_stop)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

/** "MEGABOOM 3 (Bluetooth)": the name and the kind of output, so the phone's own speaker is recognised. */
@Composable
private fun deviceLabel(device: AudioDeviceInfo): String {
    val kind =
        when (device.type) {
            in BLUETOOTH -> stringResource(Res.string.wakan_split_kind_bluetooth)
            in WIRED -> stringResource(Res.string.wakan_split_kind_usb)
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> stringResource(Res.string.wakan_split_kind_phone)
            else -> device.type.toString()
        }
    return "${device.productName} ($kind)"
}

private val BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET)

private val WIRED =
    setOf(
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
    )

private fun outputs(audio: AudioManager): List<AudioDeviceInfo> = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

private class SplitTest(
    private val context: Context,
    private val speaker: AudioDeviceInfo?,
    private val headphones: AudioDeviceInfo?,
) {
    private val tracks = mutableListOf<AudioTrack>()

    @Volatile private var running = false

    fun start() {
        running = true
        // The speaker: a calm two-note melody; the headphones: short high beeps. Easy to tell apart.
        tracks += play(speaker) { t -> 0.25 * sin(2 * PI * (if ((t * 2).toInt() % 2 == 0) 440.0 else 523.25) * t) }
        tracks += play(headphones) { t -> if ((t * 4).toInt() % 2 == 0) 0.2 * sin(2 * PI * 880.0 * t) else 0.0 }
        wakanIptvLog(context, "split test: speaker=${speaker?.productName} headphones=${headphones?.productName}")
    }

    private var logged = ""

    fun routed(): Pair<AudioDeviceInfo?, AudioDeviceInfo?> {
        val devices = tracks.map { it.routedDevice }
        val line = devices.joinToString { "${it?.productName}/${it?.type}" }
        if (line != logged) {
            logged = line
            wakanIptvLog(context, "split test routed (speaker, headphones): $line")
        }
        return devices.getOrNull(0) to devices.getOrNull(1)
    }

    fun stop() {
        running = false
        tracks.forEach {
            runCatching { it.stop() }
            it.release()
        }
        tracks.clear()
    }

    private fun play(
        device: AudioDeviceInfo?,
        wave: (Double) -> Double,
    ): AudioTrack {
        val rate = 48_000
        val track =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(
                            AudioAttributes.USAGE_MEDIA,
                        ).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                ).setAudioFormat(
                    AudioFormat
                        .Builder()
                        .setSampleRate(
                            rate,
                        ).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build(),
                ).setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        track.setPreferredDevice(device)
        track.play()
        Thread {
            val frames = rate / 10
            val buffer = ShortArray(frames * 2)
            var n = 0L
            while (running) {
                for (i in 0 until frames) {
                    val value = (wave((n + i).toDouble() / rate) * Short.MAX_VALUE).toInt().toShort()
                    buffer[2 * i] = value
                    buffer[2 * i + 1] = value
                }
                n += frames
                if (track.write(buffer, 0, buffer.size) < 0) break
            }
        }.apply { isDaemon = true }.start()
        return track
    }
}
