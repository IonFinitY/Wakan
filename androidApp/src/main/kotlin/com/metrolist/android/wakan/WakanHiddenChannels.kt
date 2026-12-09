/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.shape.RoundedCornerShape
import com.metrolist.shared.ui.tv.tvFocusHighlight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.wakan_hidden_channels_entry
import com.metrolist.shared.generated.resources.wakan_hidden_channels_title
import com.metrolist.shared.generated.resources.wakan_unhide_channel
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** A link to the hidden channels, shown in the video home only while some channel is hidden. */
fun LazyListScope.wakanHiddenChannelsEntry(
    count: Int,
    onClick: () -> Unit,
) {
    if (count == 0) return
    item(key = "wakan-hidden-channels") {
        TextButton(onClick = onClick, modifier = Modifier.padding(horizontal = 4.dp)) {
            Icon(MetrolistIcons.Outlined.Block, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.wakan_hidden_channels_entry, count))
        }
    }
}

/**
 * The channels hidden from the feeds and Shorts, each with a button to show it again. This is the
 * way back for any channel, including those that only post Shorts and so are hard to reach.
 */
@Composable
fun WakanHiddenChannelsDialog(onDismiss: () -> Unit) {
    var channels by remember { mutableStateOf<List<WakanHiddenChannel>?>(null) }
    LaunchedEffect(Unit) { channels = withContext(Dispatchers.IO) { WakanVideoHistory.hiddenChannelList() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.wakan_hidden_channels_title)) },
        text = {
            LazyColumn {
                items(channels.orEmpty(), key = { it.id }) { channel ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = channel.name ?: channel.id,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
                            onClick = {
                                WakanVideoHistory.unhideChannel(channel.id)
                                channels = channels?.filterNot { it.id == channel.id }
                                if (channels.isNullOrEmpty()) onDismiss()
                            },
                        ) { Text(stringResource(Res.string.wakan_unhide_channel)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(Res.string.close))
            }
        },
    )
}
