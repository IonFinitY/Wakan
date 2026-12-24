/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.metrolist.android.BuildConfig
import com.metrolist.android.ui.screens.settings.SettingsSubScreen
import com.metrolist.android.ui.screens.settings.SettingsSubScreenGroup
import com.metrolist.android.ui.screens.settings.SettingsSubScreenItem
import com.metrolist.android.ui.screens.settings.listChooserSettingsItem
import com.metrolist.android.ui.screens.settings.switchSettingsItem
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.music_video_quality_auto
import com.metrolist.shared.generated.resources.music_video_quality_resolution
import com.metrolist.shared.generated.resources.wakan_access_devices
import com.metrolist.shared.generated.resources.wakan_access_devices_desc
import com.metrolist.shared.generated.resources.wakan_conn_iptv_none
import com.metrolist.shared.generated.resources.wakan_conn_iptv_provider
import com.metrolist.shared.generated.resources.wakan_conn_iptv_updated
import com.metrolist.shared.generated.resources.wakan_connections_menu_desc
import com.metrolist.shared.generated.resources.wakan_connections_title
import com.metrolist.shared.generated.resources.wakan_hidden_channels_entry
import com.metrolist.shared.generated.resources.wakan_iptv_language_all
import com.metrolist.shared.generated.resources.wakan_iptv_language_channels
import com.metrolist.shared.generated.resources.wakan_iptv_setup_title
import com.metrolist.shared.generated.resources.wakan_iptv_update_failed
import com.metrolist.shared.generated.resources.wakan_iptv_updating_guide
import com.metrolist.shared.generated.resources.wakan_iptv_updating_live
import com.metrolist.shared.generated.resources.wakan_iptv_updating_movies
import com.metrolist.shared.generated.resources.wakan_iptv_updating_series
import com.metrolist.shared.generated.resources.wakan_local_videos_desc
import com.metrolist.shared.generated.resources.wakan_local_videos_title
import com.metrolist.shared.generated.resources.wakan_link_entry
import com.metrolist.shared.generated.resources.wakan_link_entry_desc
import com.metrolist.shared.generated.resources.wakan_link_tv_entry
import com.metrolist.shared.generated.resources.wakan_link_tv_entry_desc
import com.metrolist.shared.generated.resources.wakan_pc_entry
import com.metrolist.shared.generated.resources.wakan_pc_entry_desc
import com.metrolist.shared.generated.resources.wakan_settings_hidden_desc
import com.metrolist.shared.generated.resources.wakan_settings_iptv_language
import com.metrolist.shared.generated.resources.wakan_settings_iptv_update
import com.metrolist.shared.generated.resources.wakan_settings_sponsorblock
import com.metrolist.shared.generated.resources.wakan_settings_sponsorblock_desc
import com.metrolist.shared.generated.resources.wakan_settings_title
import com.metrolist.shared.generated.resources.wakan_settings_video_quality
import com.metrolist.shared.generated.resources.wakan_sound_now
import com.metrolist.shared.generated.resources.wakan_sound_phone
import com.metrolist.shared.generated.resources.wakan_sound_title
import com.metrolist.shared.generated.resources.wakan_split_entry_desc
import com.metrolist.shared.generated.resources.wakan_split_title
import com.metrolist.shared.generated.resources.wakan_tv
import com.metrolist.shared.generated.resources.wakan_videos
import com.metrolist.shared.settings.MusicVideoQuality
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.LocalNavigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.settings.SettingsPageId
import com.metrolist.shared.wakan.access.WakanAccess
import com.metrolist.shared.wakan.access.WakanAccessDevicesDialog
import com.metrolist.shared.wakan.eq.DeviceSoundDialog
import com.metrolist.shared.wakan.eq.DeviceSoundProfiles
import com.metrolist.shared.wakan.eq.shownName
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvCatalogs
import com.metrolist.shared.wakan.iptv.IptvSection
import com.metrolist.shared.wakan.iptv.IptvUpdateStep
import com.metrolist.shared.wakan.iptv.IptvUpdater
import com.metrolist.shared.wakan.iptv.IptvVod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val FOLLOW_CHANNELS = ""
private const val ALL_LANGUAGES = "*"

/**
 * Settings › Wakan: what Wakan adds, gathered in one place. Every option is the one the rest of the
 * app uses (same stored setting), also found where it was before.
 */
@Composable
fun WakanSettingsScreen(
    onNavigateBack: () -> Unit,
    /** The settings' own pages; null when opened on its own (from the connections), where the equalizer opens over it. */
    onNavigate: ((SettingsPageId) -> Unit)? = null,
) {
    val navigator = LocalNavigator.current
    var showEqualizer by remember { mutableStateOf(false) }
    var showSplitTest by remember { mutableStateOf(false) }
    var showAccess by remember { mutableStateOf(false) }
    if (showAccess) WakanAccessDevicesDialog(onDismiss = { showAccess = false })
    if (showSplitTest) WakanSplitTestDialog(onDismiss = { showSplitTest = false })
    if (showEqualizer) {
        DeviceSoundDialog(onDismiss = { showEqualizer = false })
    }
    SettingsSubScreen(title = stringResource(Res.string.wakan_settings_title), onNavigateBack = onNavigateBack) {
        VideoSettings(onOpenLocalVideos = { navigator.navigate(Screen.LocalVideos()) })
        IptvSettings(onOpenSetup = { navigator.navigate(Screen.TvSetup) })
        HeadphoneSettings(
            equalizerShown = showEqualizer,
            onOpenEqualizer = { onNavigate?.invoke(SettingsPageId.EQUALIZER) ?: run { showEqualizer = true } },
        )
        SettingsSubScreenGroup(
            title = stringResource(Res.string.wakan_connections_title),
            items =
                listOfNotNull(
                    // On the administrator's phone only.
                    if (WakanAccess.admin != null) {
                        SettingsSubScreenItem(
                            title = stringResource(Res.string.wakan_access_devices),
                            description = stringResource(Res.string.wakan_access_devices_desc),
                            icon = MetrolistIcons.Outlined.Devices,
                            onClick = { showAccess = true },
                        )
                    } else {
                        null
                    },
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.wakan_connections_title),
                        description = stringResource(Res.string.wakan_connections_menu_desc),
                        icon = MetrolistIcons.Outlined.Devices,
                        onClick = { navigator.openOrReturnTo(Screen.WakanConnections) },
                    ),
                    SettingsSubScreenItem(
                        title = stringResource(if (LocalIsTv.current) Res.string.wakan_link_tv_entry else Res.string.wakan_link_entry),
                        description =
                            stringResource(if (LocalIsTv.current) Res.string.wakan_link_tv_entry_desc else Res.string.wakan_link_entry_desc),
                        icon = MetrolistIcons.Outlined.PhoneAndroid,
                        onClick = { navigator.navigate(Screen.WakanTvLink) },
                    ),
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.wakan_pc_entry),
                        description = stringResource(Res.string.wakan_pc_entry_desc),
                        icon = MetrolistIcons.Outlined.Computer,
                        onClick = { navigator.navigate(Screen.WakanPc) },
                    ),
                    // A diagnosis that plays tones over whatever plays: for development only.
                    if (BuildConfig.DEBUG) {
                        SettingsSubScreenItem(
                            title = stringResource(Res.string.wakan_split_title),
                            description = stringResource(Res.string.wakan_split_entry_desc),
                            icon = MetrolistIcons.Outlined.Headphones,
                            onClick = { showSplitTest = true },
                        )
                    } else {
                        null
                    },
                ),
        )
    }
}

@Composable
private fun VideoSettings(onOpenLocalVideos: () -> Unit) {
    var sponsorBlock by remember { mutableStateOf(Settings.shared.sponsorBlockEnabled) }
    var quality by remember { mutableStateOf(Settings.shared.musicVideoQuality) }
    var showHidden by remember { mutableStateOf(false) }
    // Counted again once the list closes: a channel may have been shown again.
    val hiddenCount by produceState(0, showHidden) {
        if (!showHidden) value = WakanVideoHistory.hiddenChannelCount()
    }
    if (showHidden) WakanHiddenChannelsDialog(onDismiss = { showHidden = false })
    val autoLabel = stringResource(Res.string.music_video_quality_auto)
    SettingsSubScreenGroup(
        title = stringResource(Res.string.wakan_videos),
        items =
            buildList {
                add(
                    switchSettingsItem(
                        title = stringResource(Res.string.wakan_settings_sponsorblock),
                        description = stringResource(Res.string.wakan_settings_sponsorblock_desc),
                        checked = sponsorBlock,
                        onCheckedChange = {
                            Settings.shared.sponsorBlockEnabled = it
                            sponsorBlock = it
                        },
                    ),
                )
                add(
                    listChooserSettingsItem(
                        title = stringResource(Res.string.wakan_settings_video_quality),
                        options = MusicVideoQuality.entries,
                        selectedOption = quality,
                        optionToString = {
                            if (it == MusicVideoQuality.AUTO) {
                                autoLabel
                            } else {
                                stringResource(Res.string.music_video_quality_resolution, it.name.drop(1))
                            }
                        },
                        onOptionSelected = {
                            Settings.shared.musicVideoQuality = it
                            quality = it
                        },
                    ),
                )
                add(
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.wakan_hidden_channels_entry, hiddenCount),
                        description = stringResource(Res.string.wakan_settings_hidden_desc),
                        icon = MetrolistIcons.Outlined.Block,
                        enabled = hiddenCount > 0,
                        onClick = { showHidden = true },
                    ),
                )
                add(
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.wakan_local_videos_title),
                        description = stringResource(Res.string.wakan_local_videos_desc),
                        icon = MetrolistIcons.Outlined.PhoneAndroid,
                        onClick = onOpenLocalVideos,
                    ),
                )
            },
    )
}

@Composable
private fun IptvSettings(onOpenSetup: () -> Unit) {
    val account = remember { IptvAccounts.current() }
    val step by IptvUpdater.step.collectAsState()
    val failed by IptvUpdater.failed.collectAsState()
    val version by IptvUpdater.version.collectAsState()
    // Read from the device's storage, off the main thread.
    val updated by produceState<Long?>(null, version) { value = withContext(Dispatchers.IO) { IptvCatalogs.updatedAt() } }
    // The films' languages are read from the catalog, off the main thread: until then, the two general choices.
    // Only a catalog on the device: looking at the settings never downloads the films (the update does).
    val languages by produceState(emptyList<String>(), account, version) {
        if (account != null && withContext(Dispatchers.IO) { IptvCatalogs.has(IptvSection.MOVIES) }) {
            value = runCatching { IptvVod.languages(IptvVod.movies(account)) }.getOrDefault(emptyList())
        }
    }
    var languageRevision by remember { mutableIntStateOf(0) }
    val language =
        remember(languageRevision) {
            when (val chosen = Settings.shared.wakanIptvVodCountries) {
                FOLLOW_CHANNELS, ALL_LANGUAGES -> chosen
                else -> chosen.substringBefore(',')
            }
        }
    val followLabel = stringResource(Res.string.wakan_iptv_language_channels)
    val allLabel = stringResource(Res.string.wakan_iptv_language_all)
    SettingsSubScreenGroup(
        title = stringResource(Res.string.wakan_tv),
        items =
            buildList {
                add(
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.wakan_iptv_setup_title),
                        // The provider's address only: the user name and password stay out of sight.
                        description =
                            account?.let { stringResource(Res.string.wakan_conn_iptv_provider, it.base.substringAfter("://")) }
                                ?: stringResource(Res.string.wakan_conn_iptv_none),
                        icon = MetrolistIcons.Filled.Tv,
                        onClick = onOpenSetup,
                    ),
                )
                if (account == null) return@buildList
                add(
                    listChooserSettingsItem(
                        title = stringResource(Res.string.wakan_settings_iptv_language),
                        options = (listOf(FOLLOW_CHANNELS, ALL_LANGUAGES) + languages + language).distinct(),
                        selectedOption = language,
                        optionToString = {
                            when (it) {
                                FOLLOW_CHANNELS -> followLabel
                                ALL_LANGUAGES -> allLabel
                                else -> iptvLanguageName(it)
                            }
                        },
                        onOptionSelected = {
                            IptvVod.setChosenCountries(
                                when (it) {
                                    FOLLOW_CHANNELS -> null
                                    ALL_LANGUAGES -> emptySet()
                                    else -> setOf(it)
                                },
                            )
                            languageRevision++
                        },
                    ),
                )
                val running = step
                add(
                    SettingsSubScreenItem(
                        title = stringResource(Res.string.wakan_settings_iptv_update),
                        description =
                            when {
                                running != null -> {
                                    stringResource(
                                        when (running) {
                                            IptvUpdateStep.LIVE -> Res.string.wakan_iptv_updating_live
                                            IptvUpdateStep.MOVIES -> Res.string.wakan_iptv_updating_movies
                                            IptvUpdateStep.SERIES -> Res.string.wakan_iptv_updating_series
                                            IptvUpdateStep.GUIDE -> Res.string.wakan_iptv_updating_guide
                                        },
                                    )
                                }

                                failed -> {
                                    stringResource(Res.string.wakan_iptv_update_failed)
                                }

                                else -> {
                                    updated?.let {
                                        stringResource(Res.string.wakan_conn_iptv_updated, relativeTime(it))
                                    }
                                }
                            },
                        icon = MetrolistIcons.Filled.Refresh,
                        enabled = running == null,
                        onClick = { IptvUpdater.start(account) },
                    ),
                )
            },
    )
}

@Composable
private fun HeadphoneSettings(
    equalizerShown: Boolean,
    onOpenEqualizer: () -> Unit,
) {
    val profile by DeviceSoundProfiles.current.collectAsState(null)
    val phone = stringResource(Res.string.wakan_sound_phone)
    val name by produceState(phone, profile, phone) { value = profile?.shownName() ?: phone }
    SettingsSubScreenGroup(
        title = stringResource(Res.string.wakan_sound_title),
        items =
            listOf(
                SettingsSubScreenItem(
                    title = stringResource(Res.string.wakan_sound_title),
                    description = stringResource(Res.string.wakan_sound_now, name),
                    icon = MetrolistIcons.Outlined.Headphones,
                    onClick = onOpenEqualizer,
                ),
            ),
    )
}
