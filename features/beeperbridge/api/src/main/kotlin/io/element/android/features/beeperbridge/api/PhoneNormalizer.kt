/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

object PhoneNormalizer {
    /**
     * Extracts only digit characters from a phone number string.
     */
    fun extractDigits(phone: String?): String {
        if (phone == null) return ""
        return phone.filter { it.isDigit() }
    }

    /**
     * Normalizes an international/local phone number to a comparable base:
     * - Strips non-digits
     * - If starts with '00', strips leading '00'
     * - For Argentine numbers (country code 54):
     *   Normalizes mobile prefix 549... to 54... so 5491112345678 and 541112345678 match.
     */
    fun normalize(phone: String?): String {
        val digits = extractDigits(phone)
        val stripped = if (digits.startsWith("00")) digits.removePrefix("00") else digits
        val local = if (!digits.startsWith("00") && stripped.startsWith("0") && stripped.length >= 11) {
            stripped.removePrefix("0")
        } else {
            stripped
        }
        if (local.length == 12 && !local.startsWith("54")) {
            if (local.startsWith("1115")) {
                return "11" + local.substring(4)
            }
            if (digits.startsWith("0")) {
                for (areaLen in 3..4) {
                    if (local.substring(areaLen, areaLen + 2) == "15") {
                        return local.take(areaLen) + local.substring(areaLen + 2)
                    }
                }
            }
        }
        return if (local.startsWith("549") && local.length >= 12) {
            "54" + local.substring(3)
        } else {
            local
        }
    }

    /**
     * Compares two phone numbers to see if they refer to the same person.
     * Takes into account Argentine mobile 549 prefix, national leading 0 / 15,
     * and minimum significant suffix length (last 8-10 digits).
     */
    fun areSamePhone(phoneA: String?, phoneB: String?): Boolean {
        if (phoneA.isNullOrBlank() || phoneB.isNullOrBlank()) return false
        val normA = normalize(phoneA)
        val normB = normalize(phoneB)
        if (normA.isEmpty() || normB.isEmpty()) return false
        if (normA == normB) return true

        // If both have at least 8 digits, check if the last 8-10 significant digits match
        val minLen = minOf(normA.length, normB.length)
        if (minLen >= 8) {
            val suffixA = normA.takeLast(8)
            val suffixB = normB.takeLast(8)
            if (suffixA == suffixB) {
                val coreA = if (normA.length > 8) normA.takeLast(minOf(normA.length, 10)) else normA
                val coreB = if (normB.length > 8) normB.takeLast(minOf(normB.length, 10)) else normB
                if (coreA.endsWith(coreB) || coreB.endsWith(coreA)) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Formats a phone number for elegant human display (e.g. +54 9 11 2246-6999 or +1 234 567 8900).
     */
    fun formatForDisplay(phone: String?): String? {
        if (phone.isNullOrBlank()) return null
        val digits = extractDigits(phone)
        if (digits.length < 7) return phone.trim()

        // Argentine numbers with mobile prefix: 54911xxxxxxxx (13 digits) or 549341xxxxxxx
        if (digits.startsWith("549") && digits.length in 12..13) {
            val areaLength = if (digits.startsWith("54911")) 2 else 3
            val area = digits.substring(3, 3 + areaLength)
            val rest = digits.substring(3 + areaLength)
            val half = rest.length / 2
            val part1 = rest.substring(0, half)
            val part2 = rest.substring(half)
            return "+54 9 $area $part1-$part2"
        }
        // Argentine numbers without 9 prefix: 5411xxxxxxxx (12 digits)
        if (digits.startsWith("54") && digits.length in 10..12) {
            val areaLength = if (digits.startsWith("5411")) 2 else 3
            val area = digits.substring(2, 2 + areaLength)
            val rest = digits.substring(2 + areaLength)
            val half = rest.length / 2
            return "+54 $area ${rest.substring(0, half)}-${rest.substring(half)}"
        }

        // Generic international: prefix with + if not present
        return if (phone.trim().startsWith("+")) phone.trim() else "+$digits"
    }

    /**
     * Deduplicates a list of raw phone numbers that represent the same number
     * across multiple Android/WebDAV accounts, preferring '+' formatted numbers.
     */
    fun deduplicatePhones(phones: List<String>): List<String> {
        val result = mutableListOf<String>()
        for (raw in phones) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val existingIdx = result.indexOfFirst { areSamePhone(it, trimmed) }
            if (existingIdx == -1) {
                result.add(trimmed)
            } else {
                val existing = result[existingIdx]
                val shouldReplace = (!existing.startsWith("+") && trimmed.startsWith("+")) ||
                    (existing.startsWith("+") == trimmed.startsWith("+") &&
                        extractDigits(trimmed).length > extractDigits(existing).length)
                if (shouldReplace) {
                    result[existingIdx] = trimmed
                }
            }
        }
        return result
    }
}
