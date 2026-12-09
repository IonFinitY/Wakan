/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

/** The update dialog's "what's new": commit subjects, without the "fix(wakan): " jargon in front. */
object WakanReleaseNotes {
    private val commitType = Regex("""^([-*]\s+)?[a-z]+(\([^)]*\))?!?:\s+""")

    fun readable(line: String): String {
        val match = commitType.find(line) ?: return line
        val rest = line.substring(match.range.last + 1)
        return match.groupValues[1] + rest.replaceFirstChar { it.uppercaseChar() }
    }
}
