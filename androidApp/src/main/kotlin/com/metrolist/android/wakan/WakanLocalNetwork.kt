/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cast_permission_required
import org.jetbrains.compose.resources.stringResource

/**
 * From Android 17 the home network (TVs, the other phone, the computer's name) needs the "local network"
 * permission: the returned action asks for it when missing, then runs [onReady]. Without it, [onReady]
 * still runs when [required] is false (something can work without it); otherwise the user is told why
 * nothing happens.
 */
@Composable
internal fun rememberLocalNetworkGate(
    required: Boolean = true,
    onReady: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val ready by rememberUpdatedState(onReady)
    val refused = stringResource(Res.string.cast_permission_required)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted || !required) {
                ready()
            } else {
                Toast.makeText(context, refused, Toast.LENGTH_SHORT).show()
            }
        }
    return {
        if (Build.VERSION.SDK_INT < 37 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        ) {
            ready()
        } else {
            launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
}
