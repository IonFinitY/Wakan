/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan.iptv

import java.io.File

/** The catalogs as files in one folder of the app's own storage. */
class IptvFileStorage(
    private val directory: File,
) : IptvStorage {
    override fun read(name: String): String? = File(directory, name).takeIf { it.isFile }?.readText()

    override fun write(
        name: String,
        text: String,
    ) {
        directory.mkdirs()
        // Written aside then moved, so a catalog is never left half written.
        val part = File(directory, "$name.part")
        part.writeText(text)
        check(part.renameTo(File(directory, name))) { "Could not save $name" }
    }

    override fun clear() {
        directory.listFiles()?.forEach { it.delete() }
    }
}
