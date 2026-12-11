/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan.eq

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.metrolist.android.ui.theme.MetrolistTheme
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.wakan_eq_type_title
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles
import com.metrolist.shared.wakan.eq.DeviceSoundType
import com.metrolist.shared.wakan.eq.label
import com.metrolist.shared.wakan.eq.shownName
import org.jetbrains.compose.resources.stringResource

/**
 * Opened from the "profile created" notification: asks what the device is, or applies AutoEq's other
 * measurement of it. A dialog over whatever is on screen, nothing more.
 */
class DeviceSoundTypeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val deviceId = intent.getStringExtra(EXTRA_DEVICE)
        if (deviceId == null) {
            finish()
            return
        }
        NotificationManagerCompat.from(this).cancel(DeviceSoundAutoSetup.notificationId(deviceId))
        intent.getStringExtra(EXTRA_VARIANT)?.let { path ->
            DeviceSoundAutoSetup.applyVariant(deviceId, path)
            finish()
            return
        }
        setContent {
            MetrolistTheme {
                TypeDialog(deviceId)
            }
        }
    }

    @Composable
    private fun TypeDialog(deviceId: String) {
        var name by remember { mutableStateOf("") }
        var selected by remember { mutableStateOf<DeviceSoundType?>(null) }
        LaunchedEffect(deviceId) {
            val profile = DeviceSoundProfiles.dao()?.get(deviceId)
            if (profile == null) {
                finish()
                return@LaunchedEffect
            }
            name = profile.shownName()
            selected = profile.type
        }
        AlertDialog(
            onDismissRequest = ::finish,
            title = { Text(stringResource(Res.string.wakan_eq_type_title, name)) },
            text = {
                Column {
                    DeviceSoundType.entries.forEach { type ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = type == selected, role = Role.RadioButton) {
                                        DeviceSoundAutoSetup.changeType(deviceId, type)
                                        finish()
                                    }.padding(vertical = 4.dp),
                        ) {
                            RadioButton(selected = type == selected, onClick = null)
                            Text(stringResource(type.label), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = ::finish) { Text(stringResource(Res.string.cancel)) } },
        )
    }

    companion object {
        private const val EXTRA_DEVICE = "device"
        private const val EXTRA_VARIANT = "variant"

        fun intent(
            context: Context,
            deviceId: String,
            variantPath: String?,
        ): PendingIntent {
            val intent =
                Intent(context, DeviceSoundTypeActivity::class.java)
                    .putExtra(EXTRA_DEVICE, deviceId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .apply { variantPath?.let { putExtra(EXTRA_VARIANT, it) } }
            // One request code per device and per button, so the two buttons keep their own extras.
            val code = DeviceSoundAutoSetup.notificationId(deviceId) * 31 + (variantPath?.hashCode() ?: 0)
            return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
