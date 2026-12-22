/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Someone watching the TV. The family's profile has no name of its own: the screen gives it one. */
@Serializable
data class IptvProfile(
    val id: String,
    val name: String,
) {
    val isFamily: Boolean get() = id == IptvProfiles.FAMILY
}

/** What each profile keeps to itself; the subscription, the languages and the subtitles' timing are everyone's. */
enum class IptvProfileList {
    LIVE_FAVORITES,
    LIVE_RECENTS,
    VOD_FAVORITES,
    VOD_RESUME,
    SEARCHES,
}

/**
 * On a TV, who is watching: each profile has its own favourites, recents, films started and searches. Those of the
 * profile watching are the app's own settings, as if there were no profiles; the others' wait aside meanwhile.
 * Until someone is added there is only the family, with what the TV already held.
 */
object IptvProfiles {
    const val FAMILY = "family"
    const val NAME_LENGTH = 20

    @Serializable
    private data class Stored(
        val active: String = FAMILY,
        val others: List<IptvProfile> = emptyList(),
        /** The lists of the profiles not watching: profile id, list name, then the setting as it was. */
        val aside: Map<String, Map<String, String>> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val family = IptvProfile(FAMILY, "")

    private var stored: Stored
        get() = Settings.shared.wakanTvProfiles.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(Stored.serializer(), it) }.getOrNull() } ?: Stored()
        set(value) {
            Settings.shared.wakanTvProfiles = json.encodeToString(Stored.serializer(), value)
        }

    /** The family first, then the others as they were added. */
    fun all(): List<IptvProfile> = listOf(family) + stored.others

    fun active(): IptvProfile = stored.let { now -> now.others.firstOrNull { it.id == now.active } ?: family }

    /** From the name, so "Papa" added on two TVs is one person. */
    fun idOf(name: String): String = "p-" + IptvNames.fold(name)

    /** Adds someone, with nothing in their lists yet; null when the name is empty or already there. */
    fun add(name: String): IptvProfile? {
        val clean = name.trim().take(NAME_LENGTH)
        val profile = IptvProfile(idOf(clean), clean)
        val now = stored
        if (IptvNames.fold(clean).isEmpty() || now.others.any { it.id == profile.id }) return null
        stored = now.copy(others = now.others + profile)
        return profile
    }

    /** Their lists go with them; whoever was watching as them is on the family's again. */
    fun remove(id: String) {
        if (id == FAMILY) return
        if (active().id == id) switchTo(FAMILY)
        val now = stored
        stored = now.copy(others = now.others.filterNot { it.id == id }, aside = now.aside - id)
    }

    /** Everyone but the family, as the TVs agreed: who stays keeps their lists, even under another spelling ("Lea", "Léa"). */
    internal fun setOthers(people: List<IptvProfile>) {
        val others = people.filter { it.id.startsWith("p-") && it.name.isNotBlank() }.distinctBy { it.id }
        val ids = others.map { it.id }
        stored.others.filterNot { it.id in ids }.forEach { remove(it.id) }
        stored = stored.copy(others = others)
    }

    fun switchTo(id: String) {
        val now = stored
        val from = active().id
        if (id == from || (id != FAMILY && now.others.none { it.id == id })) return
        val leaving = IptvProfileList.entries.associate { it.name to setting(it) }
        val arriving = now.aside[id].orEmpty()
        IptvProfileList.entries.forEach { set(it, arriving[it.name].orEmpty()) }
        stored = now.copy(active = id, aside = now.aside - id + (from to leaving))
    }

    fun read(
        id: String,
        list: IptvProfileList,
    ): String = if (id == active().id) setting(list) else stored.aside[id]?.get(list.name).orEmpty()

    fun write(
        id: String,
        list: IptvProfileList,
        value: String,
    ) {
        if (id == active().id) return set(list, value)
        val now = stored
        stored = now.copy(aside = now.aside + (id to now.aside[id].orEmpty() + (list.name to value)))
    }

    /** With another subscription, the film ids kept aside mean other films (see IptvAccounts). */
    internal fun forgetStreamIds() {
        val now = stored
        if (now.aside.isEmpty()) return
        val byStream = setOf(IptvProfileList.VOD_FAVORITES.name, IptvProfileList.VOD_RESUME.name)
        stored = now.copy(aside = now.aside.mapValues { it.value - byStream })
    }

    private fun setting(list: IptvProfileList): String =
        with(Settings.shared) {
            when (list) {
                IptvProfileList.LIVE_FAVORITES -> wakanIptvFavorites
                IptvProfileList.LIVE_RECENTS -> wakanIptvRecents
                IptvProfileList.VOD_FAVORITES -> wakanIptvVodFavorites
                IptvProfileList.VOD_RESUME -> wakanIptvResume
                IptvProfileList.SEARCHES -> wakanTvSearches
            }
        }

    private fun set(
        list: IptvProfileList,
        value: String,
    ) = with(Settings.shared) {
        when (list) {
            IptvProfileList.LIVE_FAVORITES -> wakanIptvFavorites = value
            IptvProfileList.LIVE_RECENTS -> wakanIptvRecents = value
            IptvProfileList.VOD_FAVORITES -> wakanIptvVodFavorites = value
            IptvProfileList.VOD_RESUME -> wakanIptvResume = value
            IptvProfileList.SEARCHES -> wakanTvSearches = value
        }
    }
}
