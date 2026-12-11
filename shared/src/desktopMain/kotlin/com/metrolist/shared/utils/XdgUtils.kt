/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.utils

import java.io.File

object XdgUtils {
    // Wakan: everything it keeps lives under its own folder, so an installed Metrolist never shares its data.
    private const val APP_ROOT = "wakan"

    fun getXdgDataHome(): File = portable("data") ?: File(getSystemXdgDataHome(), APP_ROOT)

    /** The user's real data home, for desktop integration that must stay visible to the system in portable mode. */
    fun getSystemXdgDataHome(): File = xdgHome("XDG_DATA_HOME", ".local/share")

    fun getXdgCacheHome(): File = portable("cache") ?: File(xdgHome("XDG_CACHE_HOME", ".cache"), APP_ROOT)

    fun getXdgStateHome(): File = portable("state") ?: getSystemXdgStateHome()

    /** The user's real state home, for data that must not live on portable media. */
    fun getSystemXdgStateHome(): File = File(xdgHome("XDG_STATE_HOME", ".local/state"), APP_ROOT)

    fun getXdgConfigHome(): File = portable("config") ?: File(xdgHome("XDG_CONFIG_HOME", ".config"), APP_ROOT)

    private fun portable(name: String): File? = PortableMode.directory?.let { File(it, name) }

    private fun xdgHome(
        variable: String,
        fallback: String,
    ): File {
        val env = System.getenv(variable)
        return if (env != null && File(env).isAbsolute) {
            File(env)
        } else {
            File(System.getProperty("user.home"), fallback)
        }
    }
}
