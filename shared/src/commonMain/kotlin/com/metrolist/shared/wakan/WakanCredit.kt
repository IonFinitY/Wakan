/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_based_on_metrolist
import com.metrolist.shared.generated.resources.wakan_copyright
import org.jetbrains.compose.resources.stringResource

const val METROLIST_URL = "https://github.com/MetrolistGroup/Metrolist"

/** Wakan's copyright, then the credit to Metrolist it is built on (GPL-3.0), under the app name. */
@Composable
fun WakanCredit(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(Res.string.wakan_copyright),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = stringResource(Res.string.wakan_based_on_metrolist),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            textDecoration = TextDecoration.Underline,
            modifier =
                Modifier
                    .padding(top = 2.dp)
                    .clickable { runCatching { uriHandler.openUri(METROLIST_URL) } },
        )
    }
}
