/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.runtime.Composable
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.wakan_conn_eq_title
import com.metrolist.shared.generated.resources.wakan_connections_title
import com.metrolist.shared.generated.resources.wakan_hidden_channels_title
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import com.metrolist.shared.generated.resources.wakan_local_videos_title
import com.metrolist.shared.generated.resources.wakan_pc_entry
import com.metrolist.shared.generated.resources.wakan_settings_iptv_language
import com.metrolist.shared.generated.resources.wakan_settings_overview
import com.metrolist.shared.generated.resources.wakan_settings_sponsorblock
import com.metrolist.shared.generated.resources.wakan_settings_sponsorblock_desc
import com.metrolist.shared.generated.resources.wakan_settings_title
import com.metrolist.shared.generated.resources.wakan_settings_video_quality
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.settings.SettingsPageId
import com.metrolist.shared.ui.settings.SettingsTone
import com.metrolist.shared.ui.settings.SettingsUiRegistryBuilder
import com.metrolist.shared.ui.settings.SharedSettingsHost
import org.jetbrains.compose.resources.stringResource

/** The "Wakan" page, first in the settings: the platform that offers it draws it (see SettingsPageId.WAKAN). */
@Composable
internal fun SettingsUiRegistryBuilder.registerWakanSettings(host: SharedSettingsHost) {
    if (SettingsPageId.WAKAN !in host.availablePages) return
    val title = stringResource(Res.string.wakan_settings_title)
    customPage(
        SettingsPageId.WAKAN,
        title,
        stringResource(Res.string.wakan_settings_overview),
        MetrolistIcons.Outlined.SmartDisplay,
        SettingsTone.GOLD,
        searchTerms =
            listOf(
                stringResource(Res.string.wakan_settings_video_quality),
                stringResource(Res.string.wakan_settings_sponsorblock),
                stringResource(Res.string.wakan_settings_sponsorblock_desc),
                stringResource(Res.string.wakan_hidden_channels_title),
                stringResource(Res.string.wakan_local_videos_title),
                stringResource(Res.string.wakan_iptv_setup_title),
                stringResource(Res.string.wakan_settings_iptv_language),
                stringResource(Res.string.wakan_conn_eq_title),
                stringResource(Res.string.wakan_connections_title),
                stringResource(Res.string.wakan_pc_entry),
            ),
    )
    rootGroup(title, SettingsPageId.WAKAN)
}
