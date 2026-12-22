/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import com.metrolist.shared.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** An Xtream Codes subscription: the provider's address and the user's codes. */
@Serializable
data class IptvAccount(
    val server: String,
    val username: String,
    val password: String,
) {
    /** "http://host:port", without a trailing slash. */
    val base: String get() = server.trimEnd('/')
}

object IptvAccounts {
    private val json = Json { ignoreUnknownKeys = true }

    fun current(): IptvAccount? =
        Settings.shared.wakanIptvAccount
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { json.decodeFromString(IptvAccount.serializer(), it) }.getOrNull() }

    // The account changes in the settings first: an update of the old one still writing then sees it
    // and leaves the device alone once it was cleared (see IptvCatalogs.download).
    fun save(account: IptvAccount) {
        val previous = current()
        val changed = previous != account
        Settings.shared.wakanIptvAccount = json.encodeToString(IptvAccount.serializer(), account)
        if (changed) {
            IptvUpdater.cancel()
            IptvCatalogs.forget()
            // A backup server of the same subscription shares its film ids: only other codes lose them.
            if (previous != null && (previous.username != account.username || previous.password != account.password)) {
                forgetStreamIdData()
            }
        }
    }

    fun forget() {
        Settings.shared.wakanIptvAccount = ""
        IptvUpdater.cancel()
        IptvCatalogs.forget()
        forgetStreamIdData()
    }

    // Kept by the provider's stream ids, which mean other films with another subscription. Live
    // favourites are kept: they go by channel name.
    private fun forgetStreamIdData() {
        Settings.shared.wakanIptvResume = ""
        Settings.shared.wakanIptvVodFavorites = ""
        Settings.shared.wakanIptvSubtitleShifts = ""
        IptvProfiles.forgetStreamIds()
        // Emptied here, not by the user: the other TVs must not take it for a removal.
        Settings.shared.wakanTvSync = ""
    }

    /**
     * Reads the account out of whatever the provider sent: an M3U or player_api link
     * ("http://host:port/get.php?username=…&password=…"), or a message listing the address,
     * the user name and the password. A message often lists several addresses (backup servers):
     * one account each, in the order they appear, for the user to pick from.
     */
    fun parseAll(text: String): List<IptvAccount> {
        val trimmed = text.trim()
        val urls = urlPattern.findAll(trimmed).map { it.value.trimEnd('.', ',', ';', ')', '"', '\'') }.toList()
        val user = labelled(trimmed, userLabels)
        val pass = labelled(trimmed, passwordLabels)
        val accounts =
            urls
                .mapNotNull { url ->
                    val params =
                        url
                            .substringAfter('?', "")
                            .split('&')
                            .mapNotNull { pair ->
                                val key = pair.substringBefore('=', "").lowercase()
                                val value = pair.substringAfter('=', "")
                                if (key.isBlank() || value.isBlank()) null else key to decode(value)
                            }.toMap()
                    val linkUser = params["username"] ?: user
                    val linkPass = params["password"] ?: pass
                    if (linkUser != null && linkPass != null) IptvAccount(origin(url), linkUser, linkPass) else null
                }.toMutableList()
        if (accounts.isEmpty() && user != null && pass != null) {
            labelled(trimmed, serverLabels)?.let { server ->
                accounts += IptvAccount(if ("://" in server) origin(server) else "http://$server", user, pass)
            }
        }
        return accounts.distinct()
    }

    fun parse(text: String): IptvAccount? = parseAll(text).firstOrNull()

    /** "http://host:port/anything?x" → "http://host:port". */
    private fun origin(url: String): String {
        val scheme = url.substringBefore("://")
        val rest = url.substringAfter("://")
        val host = rest.substringBefore('/').substringBefore('?')
        return "$scheme://$host"
    }

    private fun labelled(
        text: String,
        labels: List<String>,
    ): String? =
        labels.firstNotNullOfOrNull { label ->
            // Text read off a picture often puts the value on the line under its label, or drops the colon.
            Regex("""(?im)^\s*[^\w\n]*$label\s*[:=]?[ \t]*(?:\n\s*)?([^\s:=]\S*)""").find(text)?.groupValues?.get(1)
        }

    // "%C3%A9" is one "é": the escaped bytes are UTF-8, read together.
    private fun decode(value: String): String {
        val bytes =
            buildList {
                var i = 0
                while (i < value.length) {
                    val hex = if (value[i] == '%' && i + 2 < value.length) value.substring(i + 1, i + 3) else null
                    if (hex != null && hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                        add(hex.toInt(16).toByte())
                        i += 3
                        continue
                    }
                    val end = value.indexOf('%', i + 1).takeIf { it >= 0 } ?: value.length
                    addAll(
                        value
                            .substring(i, end)
                            .replace('+', ' ')
                            .encodeToByteArray()
                            .asList(),
                    )
                    i = end
                }
            }
        return bytes.toByteArray().decodeToString()
    }

    private val urlPattern = Regex("""https?://[^\s<>]+""", RegexOption.IGNORE_CASE)
    private val userLabels = listOf("user(?:name)?", "utilisateur", "login", "identifiant", "nom d'utilisateur")
    private val passwordLabels = listOf("pass(?:word)?", "mot de passe", "mdp", "pwd")
    private val serverLabels = listOf("url", "server", "serveur", "host", "portal", "dns", "adresse")
}
