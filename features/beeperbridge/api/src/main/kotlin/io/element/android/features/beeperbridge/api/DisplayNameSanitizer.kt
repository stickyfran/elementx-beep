/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.api

object DisplayNameSanitizer {
    private val phoneSuffixRegex = Regex("""\s*\(?\+{1,2}[0-9\s.\-]+\)?$""")
    private val networkSuffixRegex = Regex(
        """\s*\((?:whatsapp|instagram|telegram|signal|discord|facebook(?: messenger)?|messenger|slack|google chat|google messages|twitter|x|sms|imessage|android sms)\)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val hasLettersRegex = Regex("""\p{L}""")

    /**
     * Sanitizes display names by removing trailing phone numbers or network tags (e.g. "Name (+549...)" -> "Name", "Name (WhatsApp)" -> "Name"),
     * while preserving bare phone numbers (e.g. "+54911...") for unsaved contacts.
     */
    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        if (!trimmed.contains('(') && !trimmed.contains('+')) {
            return trimmed
        }
        var current = trimmed
        for (i in 0 until 2) {
            val prev = current
            current = current.replace(networkSuffixRegex, "").trim()
            current = current.replace(phoneSuffixRegex, "").trim()
            if (current == prev) break
        }
        if (current.isNotEmpty() && hasLettersRegex.containsMatchIn(current)) {
            return current.replace("++", "+")
        }
        return trimmed.replace("++", "+")
    }
}
