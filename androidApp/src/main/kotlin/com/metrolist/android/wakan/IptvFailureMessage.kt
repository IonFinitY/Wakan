/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_iptv_screens_busy
import com.metrolist.shared.generated.resources.wakan_iptv_stream_failed
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvApi
import com.metrolist.shared.wakan.iptv.IptvSubscription
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Why a stream will not play. Most often the subscription's screens are all in use elsewhere (the
 * provider then cuts one of them): the account says so, and the user is told instead of a black screen.
 */
@Composable
fun IptvFailureMessage(
    modifier: Modifier = Modifier,
    /** What is said when the screens are not the cause: a channel by default, a film or an episode. */
    failed: StringResource = Res.string.wakan_iptv_stream_failed,
) {
    val subscription by produceState<IptvSubscription?>(null) {
        value = IptvAccounts.current()?.let { account -> runCatching { IptvApi(account).subscription() }.getOrNull() }
    }
    val busy = subscription?.takeIf { it.allScreensBusy }
    Text(
        text =
            if (busy != null) {
                pluralStringResource(Res.plurals.wakan_iptv_screens_busy, busy.maxConnections ?: 1, busy.maxConnections ?: 1)
            } else {
                stringResource(failed)
            },
        color = Color.White,
        modifier = modifier,
    )
}
