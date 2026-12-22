/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.add
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.delete
import com.metrolist.shared.generated.resources.wakan_profile_add
import com.metrolist.shared.generated.resources.wakan_profile_delete
import com.metrolist.shared.generated.resources.wakan_profile_delete_desc
import com.metrolist.shared.generated.resources.wakan_profile_delete_pick
import com.metrolist.shared.generated.resources.wakan_profile_delete_title
import com.metrolist.shared.generated.resources.wakan_profile_family
import com.metrolist.shared.generated.resources.wakan_profile_name
import com.metrolist.shared.generated.resources.wakan_profile_who
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.iptv.IptvProfile
import com.metrolist.shared.wakan.iptv.IptvProfiles
import org.jetbrains.compose.resources.stringResource

private val ProfileColors = listOf(Color(0xFF3D6FD9), Color(0xFFB8457A), Color(0xFF2E8B6A), Color(0xFFB8722C), Color(0xFF7A55C7), Color(0xFF3A8CA8))

@Composable
internal fun profileName(profile: IptvProfile): String = if (profile.isFamily) stringResource(Res.string.wakan_profile_family) else profile.name

/** « Qui regarde ? »: one press on oneself. The remote is already on the last one who watched. */
@Composable
internal fun TvProfilePicker(onDone: () -> Unit) {
    val profiles = IptvProfiles.all()
    val active = IptvProfiles.active()
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf<IptvProfile?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(profiles.size) { runCatching { focus.requestFocus() } }
    BackHandler { if (removing) removing = false else onDone() }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(36.dp, Alignment.CenterVertically),
    ) {
        Text(
            stringResource(if (removing) Res.string.wakan_profile_delete_pick else Res.string.wakan_profile_who),
            style = MaterialTheme.typography.headlineLarge,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            profiles.forEachIndexed { index, profile ->
                if (removing && profile.isFamily) return@forEachIndexed
                ProfileCard(
                    name = profileName(profile),
                    color = ProfileColors[index % ProfileColors.size],
                    icon = if (profile.isFamily) MetrolistIcons.Filled.Person else null,
                    modifier = if (profile.id == active.id) Modifier.focusRequester(focus) else Modifier,
                ) {
                    if (removing) {
                        leaving = profile
                    } else {
                        IptvProfiles.switchTo(profile.id)
                        onDone()
                    }
                }
            }
            if (!removing) {
                ProfileCard(stringResource(Res.string.wakan_profile_add), MaterialTheme.colorScheme.surfaceVariant, MetrolistIcons.Filled.PersonAdd) { adding = true }
            }
        }
        if (profiles.size > 1) {
            TextButton(onClick = { removing = !removing }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(if (removing) Res.string.cancel else Res.string.wakan_profile_delete))
            }
        }
    }
    if (adding) {
        AddProfileDialog(onDismiss = { adding = false }) { name ->
            // A name already there is that person: they are picked rather than refused.
            val id = IptvProfiles.add(name)?.id ?: IptvProfiles.idOf(name)
            adding = false
            IptvProfiles.switchTo(id)
            onDone()
        }
    }
    leaving?.let { profile ->
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(stringResource(Res.string.wakan_profile_delete_title, profile.name)) },
            text = { Text(stringResource(Res.string.wakan_profile_delete_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        IptvProfiles.remove(profile.id)
                        leaving = null
                        removing = false
                    },
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp)),
                ) { Text(stringResource(Res.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { leaving = null }, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun ProfileCard(
    name: String,
    color: Color,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.tvFocusHighlight(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(16.dp).width(120.dp),
    ) {
        Box(Modifier.size(96.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
            } else {
                Text(name.take(1).uppercase(), style = MaterialTheme.typography.displayMedium, color = Color.White)
            }
        }
        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AddProfileDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun add() {
        if (name.any(Char::isLetterOrDigit)) onAdd(name)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.wakan_profile_add)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(IptvProfiles.NAME_LENGTH) },
                label = { Text(stringResource(Res.string.wakan_profile_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = ::add, enabled = name.any(Char::isLetterOrDigit), modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) {
                Text(stringResource(Res.string.add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusHighlight(RoundedCornerShape(20.dp))) { Text(stringResource(Res.string.cancel)) }
        },
    )
}
