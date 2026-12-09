/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.equalizer
import com.metrolist.shared.ui.components.playerControlBlend
import com.metrolist.shared.ui.haptics.HapticEvent
import com.metrolist.shared.ui.haptics.rememberMetrolistHaptics
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.stringResource

/**
 * The equalizer one tap away in the music player: its button opens the player menu straight on the
 * equalizer, the same one as the menu's entry.
 */
object WakanPlayerEq {
    private var requested = false

    fun request() {
        requested = true
    }

    /** Whether the menu now opening should go straight to the equalizer; asked once per opening. */
    fun take(): Boolean = requested.also { requested = false }
}

/** A small round button beside the player's cast button, in its colours. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WakanPlayerEqButton(
    containerColor: Color,
    contentColor: Color,
    blend: Boolean,
    onClick: () -> Unit,
) {
    val haptics = rememberMetrolistHaptics()
    FilledIconButton(
        onClick = {
            haptics.perform(HapticEvent.PRESS)
            WakanPlayerEq.request()
            onClick()
        },
        shapes = IconButtonDefaults.shapes(shape = CircleShape),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = containerColor, contentColor = contentColor),
        modifier = Modifier.size(36.dp).then(if (blend) Modifier.playerControlBlend() else Modifier),
    ) {
        Icon(MetrolistIcons.Outlined.BarChart, contentDescription = stringResource(Res.string.equalizer), modifier = Modifier.size(20.dp))
    }
}
