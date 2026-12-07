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

    fun save(account: IptvAccount) {
        Settings.shared.wakanIptvAccount = json.encodeToString(IptvAccount.serializer(), account)
    }

    fun forget() {
        Settings.shared.wakanIptvAccount = ""
    }

    /**
     * Reads an account out of whatever the provider sent: an M3U or player_api link
     * ("http://host:port/get.php?username=…&password=…"), or a message listing the address,
     * the user name and the password. Null when one of the three is missing.
     */
    fun parse(text: String): IptvAccount? {
        val trimmed = text.trim()
        val url = urlPattern.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', '"', '\'')
        if (url != null) {
            val query = url.substringAfter('?', "")
            val params =
                query.split('&').mapNotNull { pair ->
                    val key = pair.substringBefore('=', "").lowercase()
                    val value = pair.substringAfter('=', "")
                    if (key.isBlank() || value.isBlank()) null else key to decode(value)
                }.toMap()
            val user = params["username"]
            val pass = params["password"]
            if (user != null && pass != null) return IptvAccount(origin(url), user, pass)
        }
        val user = labelled(trimmed, userLabels)
        val pass = labelled(trimmed, passwordLabels)
        val server = url?.let(::origin) ?: labelled(trimmed, serverLabels)?.let { if ("://" in it) origin(it) else "http://$it" }
        if (server != null && user != null && pass != null) return IptvAccount(server, user, pass)
        return null
    }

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
            Regex("""(?im)^\s*[^\w\n]*$label\s*[:=]\s*(\S+)""").find(text)?.groupValues?.get(1)
        }

    private fun decode(value: String): String =
        buildString {
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c == '%' && i + 2 < value.length) {
                    val code = value.substring(i + 1, i + 3).toIntOrNull(16)
                    if (code != null) {
                        append(code.toChar())
                        i += 3
                        continue
                    }
                }
                append(if (c == '+') ' ' else c)
                i++
            }
        }

    private val urlPattern = Regex("""https?://[^\s<>]+""", RegexOption.IGNORE_CASE)
    private val userLabels = listOf("user(?:name)?", "utilisateur", "login", "identifiant", "nom d'utilisateur")
    private val passwordLabels = listOf("pass(?:word)?", "mot de passe", "mdp", "pwd")
    private val serverLabels = listOf("url", "server", "serveur", "host", "portal", "dns", "adresse")
}
