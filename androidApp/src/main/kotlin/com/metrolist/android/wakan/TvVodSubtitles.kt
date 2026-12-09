/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_sub_sync_desc
import com.metrolist.shared.generated.resources.wakan_sub_sync_earlier
import com.metrolist.shared.generated.resources.wakan_sub_sync_later
import com.metrolist.shared.generated.resources.wakan_sub_sync_reset
import com.metrolist.shared.generated.resources.wakan_sub_sync_title
import com.metrolist.shared.generated.resources.wakan_sub_sync_value
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

/** The shift chosen for each film's internet subtitles, kept while the app runs. */
internal object WakanSubtitleShift {
    private val shifts = HashMap<String, Long>()

    fun of(
        id: Long,
        episode: Boolean,
    ): Long = shifts["$episode:$id"] ?: 0L

    fun set(
        id: Long,
        episode: Boolean,
        shiftMs: Long,
    ) {
        shifts["$episode:$id"] = shiftMs
    }
}

/** Moves the subtitles earlier or later by half seconds; applied when closed (the film reloads once). */
@Composable
internal fun SubtitleSyncDialog(
    shiftMs: Long,
    onDone: (Long) -> Unit,
) {
    var shift by remember { mutableLongStateOf(shiftMs) }
    AlertDialog(
        onDismissRequest = { onDone(shift) },
        title = { Text(stringResource(Res.string.wakan_sub_sync_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.wakan_sub_sync_desc), style = MaterialTheme.typography.bodyMedium)
                val seconds = (if (shift > 0) "+" else "") + String.format(Locale.getDefault(), "%.1f", shift / 1000.0)
                Text(
                    stringResource(Res.string.wakan_sub_sync_value, seconds),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    FilledTonalButton(onClick = { shift -= SUB_SHIFT_STEP_MS }) { Text(stringResource(Res.string.wakan_sub_sync_earlier)) }
                    FilledTonalButton(onClick = { shift += SUB_SHIFT_STEP_MS }) { Text(stringResource(Res.string.wakan_sub_sync_later)) }
                }
                if (shift != 0L) {
                    TextButton(onClick = { shift = 0 }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(Res.string.wakan_sub_sync_reset))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(shift) }) { Text(stringResource(Res.string.close)) } },
    )
}

private const val SUB_SHIFT_STEP_MS = 500L
