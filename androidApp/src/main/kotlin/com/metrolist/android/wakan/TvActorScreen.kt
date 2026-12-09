/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.wakan_iptv_actor_error
import com.metrolist.shared.generated.resources.wakan_iptv_actor_none
import com.metrolist.shared.generated.resources.wakan_iptv_actor_unknown
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.iptv.IptvAccounts
import com.metrolist.shared.wakan.iptv.IptvActor
import com.metrolist.shared.wakan.iptv.IptvActors
import com.metrolist.shared.wakan.iptv.IptvLive
import com.metrolist.shared.wakan.iptv.IptvShow
import com.metrolist.shared.wakan.iptv.IptvVod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.util.Locale

/** An actor: their photo and the films and series of the subscription they play in. */
@Composable
fun TvActorScreen(
    name: String,
    onNavigateBack: () -> Unit,
    onOpenShow: (IptvShow) -> Unit,
) {
    val account = remember { IptvAccounts.current() } ?: return
    val language = remember { Locale.getDefault().language }
    val context = LocalContext.current
    // Raised by "Retry" when Wikidata could not be reached and nothing was found without it.
    var attempt by remember { mutableIntStateOf(0) }
    val result by produceState<ActorPage?>(null, name, attempt) {
        value = null
        // Each step apart: Wikidata out of reach still leaves the cast lists of series to search.
        val lookup =
            runCatching { IptvActors.find(name, language) }
                .onFailure { wakanIptvLog(context, "actor lookup failed: ${it::class.simpleName}") }
        val actor = lookup.getOrNull()
        val shows =
            runCatching {
                val countries = IptvVod.chosenCountries(IptvLive.chosenCountries(IptvLive.catalog(account)))
                val catalogs = listOf(IptvVod.movies(account), IptvVod.series(account))
                // Both whole catalogs are gone through: not on the main thread.
                withContext(Dispatchers.Default) {
                    catalogs.flatMap { catalog -> IptvVod.visibleShows(catalog, IptvVod.visibleShelves(catalog, countries), countries) }
                }
            }.onFailure { wakanIptvLog(context, "actor catalog failed: ${it::class.simpleName}") }
                .getOrDefault(emptyList())
        val found =
            withContext(Dispatchers.Default) {
                if (actor != null) IptvActors.matches(actor, shows) else shows.filter { it.cast?.contains(name, ignoreCase = true) == true }
            }
        wakanIptvLog(context, "actor works=${actor?.workCount} searched=${shows.size} found=${found.size} lang=$language")
        value = ActorPage(actor, found, lookupFailed = lookup.isFailure)
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The remote has its own Back: on a TV, OK on a first-focused arrow would just close the page.
            val onTv = LocalIsTv.current
            IconButton(onClick = onNavigateBack, modifier = Modifier.focusProperties { canFocus = !onTv }) {
                Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
            }
            Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        val loaded = result
        if (loaded == null) {
            WakanLoading()
            return@Column
        }
        val (actor, shows) = loaded
        if (loaded.lookupFailed && shows.isEmpty()) {
            // Not "unknown": the actor could not be looked up (offline, Wikidata out of reach).
            WakanRetry(stringResource(Res.string.wakan_iptv_actor_error)) { attempt++ }
            return@Column
        }
        PosterGrid(shows, onOpenShow, 0.dp, showEmpty = false) {
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actor?.photo?.let { photo ->
                    Box(Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        TvImage(url = photo, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                when {
                    actor == null && shows.isEmpty() -> Text(stringResource(Res.string.wakan_iptv_actor_unknown))
                    shows.isEmpty() -> Text(stringResource(Res.string.wakan_iptv_actor_none))
                }
            }
        }
    }
}

private data class ActorPage(
    val actor: IptvActor?,
    val shows: List<IptvShow>,
    val lookupFailed: Boolean,
)
