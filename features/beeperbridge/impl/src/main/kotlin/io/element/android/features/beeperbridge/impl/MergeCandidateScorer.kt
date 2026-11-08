/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import dev.zacsweers.metro.Inject
import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.features.beeperbridge.api.MergeSuggestion
import io.element.android.features.beeperbridge.api.MergeSuggestionReason
import io.element.android.features.beeperbridge.api.PhoneNormalizer

class MergeCandidateScorer @Inject constructor() {

    data class CandidateRoom(
        val roomId: String,
        val displayName: String,
        val network: BeeperNetwork?,
        val realContactMxid: String?,
        val avatarUrl: String? = null,
    )

    fun score(
        primaryRoom: CandidateRoom,
        otherRoom: CandidateRoom,
        contacts: List<AndroidContactInfo> = emptyList(),
    ): MergeSuggestion? {
        if (primaryRoom.roomId == otherRoom.roomId) return null

        val primaryPhone = primaryRoom.realContactMxid?.let { PhoneNormalizer.extractDigits(it) }?.takeIf { it.isNotEmpty() }
        val otherPhone = otherRoom.realContactMxid?.let { PhoneNormalizer.extractDigits(it) }?.takeIf { it.isNotEmpty() }

        // Signal 1: Strong - one of the rooms has WhatsApp phone and matches a contact in address book
        if (primaryPhone != null) {
            val matchingContact = contacts.firstOrNull { contact ->
                contact.phoneNumbers.any { PhoneNormalizer.areSamePhone(it, primaryPhone) }
            }
            if (matchingContact != null) {
                val otherPhoneMatches = otherPhone != null && (
                    PhoneNormalizer.areSamePhone(primaryPhone, otherPhone) ||
                    matchingContact.phoneNumbers.any { PhoneNormalizer.areSamePhone(it, otherPhone) }
                )
                if (otherPhoneMatches) {
                    return MergeSuggestion(
                        primaryRoomId = primaryRoom.roomId,
                        candidateRoomId = otherRoom.roomId,
                        candidateDisplayName = otherRoom.displayName,
                        candidateNetwork = otherRoom.network,
                        matchedContactName = matchingContact.displayName,
                        confidence = 0.95f,
                        reason = MergeSuggestionReason.SAME_PHONE_AS_CONTACT,
                    )
                }

                val sanitizedOther = DisplayNameSanitizer.sanitize(otherRoom.displayName).trim().lowercase()
                val sanitizedContact = DisplayNameSanitizer.sanitize(matchingContact.displayName).trim().lowercase()
                val normOther = sanitizedOther.replace(Regex("""[\s._\-]+"""), "")
                val normContact = sanitizedContact.replace(Regex("""[\s._\-]+"""), "")
                val otherIgHandle = otherRoom.network?.takeIf { it == BeeperNetwork.INSTAGRAM }?.let {
                    BeeperAppLauncher.extractInstagramUserOrId(senderMxid = otherRoom.realContactMxid, roomName = otherRoom.displayName)
                }?.lowercase()?.replace(Regex("""[\s._\-]+"""), "")

                if ((sanitizedOther.isNotEmpty() && (sanitizedOther == sanitizedContact || normOther == normContact)) ||
                    (otherIgHandle != null && (otherIgHandle == normContact || normContact.contains(otherIgHandle)))) {
                    return MergeSuggestion(
                        primaryRoomId = primaryRoom.roomId,
                        candidateRoomId = otherRoom.roomId,
                        candidateDisplayName = otherRoom.displayName,
                        candidateNetwork = otherRoom.network,
                        matchedContactName = matchingContact.displayName,
                        confidence = 0.85f,
                        reason = MergeSuggestionReason.SAME_NAME_AS_CONTACT,
                    )
                }
            }
        }

        if (otherPhone != null) {
            val matchingContact = contacts.firstOrNull { contact ->
                contact.phoneNumbers.any { PhoneNormalizer.areSamePhone(it, otherPhone) }
            }
            if (matchingContact != null) {
                val sanitizedPrimary = DisplayNameSanitizer.sanitize(primaryRoom.displayName).trim().lowercase()
                val sanitizedContact = DisplayNameSanitizer.sanitize(matchingContact.displayName).trim().lowercase()
                val normPrimary = sanitizedPrimary.replace(Regex("""[\s._\-]+"""), "")
                val normContact = sanitizedContact.replace(Regex("""[\s._\-]+"""), "")
                val primaryIgHandle = primaryRoom.network?.takeIf { it == BeeperNetwork.INSTAGRAM }?.let {
                    BeeperAppLauncher.extractInstagramUserOrId(senderMxid = primaryRoom.realContactMxid, roomName = primaryRoom.displayName)
                }?.lowercase()?.replace(Regex("""[\s._\-]+"""), "")

                if ((sanitizedPrimary.isNotEmpty() && (sanitizedPrimary == sanitizedContact || normPrimary == normContact)) ||
                    (primaryIgHandle != null && (primaryIgHandle == normContact || normContact.contains(primaryIgHandle)))) {
                    return MergeSuggestion(
                        primaryRoomId = primaryRoom.roomId,
                        candidateRoomId = otherRoom.roomId,
                        candidateDisplayName = otherRoom.displayName,
                        candidateNetwork = otherRoom.network,
                        matchedContactName = matchingContact.displayName,
                        confidence = 0.85f,
                        reason = MergeSuggestionReason.SAME_NAME_AS_CONTACT,
                    )
                }
            }
        }

        // Signal 2: Medium - identical sanitized names with address book confirmation or identical avatar
        val cleanA = DisplayNameSanitizer.sanitize(primaryRoom.displayName).trim().lowercase()
        val cleanB = DisplayNameSanitizer.sanitize(otherRoom.displayName).trim().lowercase()
        val normA = cleanA.replace(Regex("""[\s._\-]+"""), "")
        val normB = cleanB.replace(Regex("""[\s._\-]+"""), "")
        if (normA.length >= 3 && (cleanA == cleanB || normA == normB) && !isGenericName(cleanA)) {
            val matchingContact = contacts.firstOrNull {
                val contactClean = DisplayNameSanitizer.sanitize(it.displayName).trim().lowercase()
                val contactNorm = contactClean.replace(Regex("""[\s._\-]+"""), "")
                contactClean == cleanA || contactNorm == normA
            }
            val sameAvatar = !primaryRoom.avatarUrl.isNullOrEmpty() && primaryRoom.avatarUrl == otherRoom.avatarUrl

            if (matchingContact != null || sameAvatar) {
                return MergeSuggestion(
                    primaryRoomId = primaryRoom.roomId,
                    candidateRoomId = otherRoom.roomId,
                    candidateDisplayName = otherRoom.displayName,
                    candidateNetwork = otherRoom.network,
                    matchedContactName = matchingContact?.displayName,
                    confidence = 0.75f,
                    reason = MergeSuggestionReason.SAME_NAME_AS_CONTACT,
                )
            }
        }

        return null
    }

    private fun isGenericName(name: String): Boolean {
        val generic = setOf("admin", "soporte", "support", "bot", "info", "ventas", "contacto")
        return generic.contains(name)
    }
}
