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
    private val knownNetworks = setOf(
        "whatsapp", "instagram", "telegram", "signal", "discord",
        "facebook", "messenger", "slack", "google chat", "google messages",
        "twitter", "x", "sms", "imessage", "android sms", "matrix"
    )

    /**
     * Checks if the given string represents only a network name or network tag (e.g. "WhatsApp", "(Instagram)").
     */
    fun isNetworkIndicator(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val clean = raw.trim().removeSurrounding("(", ")").trim().lowercase()
        return knownNetworks.contains(clean)
    }

    /**
     * Sanitizes display names by removing trailing phone numbers or network tags (e.g. "Name (+549...)" -> "Name", "Name (WhatsApp)" -> "Name"),
     * while preserving bare phone numbers (e.g. "+54911...") for unsaved contacts.
     */
    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        if (isNetworkIndicator(trimmed)) return ""
        if (!trimmed.contains('(') && !trimmed.contains('+')) {
            return trimmed
        }
        var current = trimmed
        for (i in 0 until 3) {
            val prev = current
            current = current.replace(networkSuffixRegex, "").trim()
            val afterPhone = current.replace(phoneSuffixRegex, "").trim()
            if (afterPhone.isNotEmpty() && hasLettersRegex.containsMatchIn(afterPhone)) {
                current = afterPhone
            }
            if (current == prev) break
        }
        if (isNetworkIndicator(current)) return ""
        if (current.isEmpty()) return ""
        return current.replace("++", "+")
    }
}
