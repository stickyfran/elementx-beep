/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import androidx.compose.runtime.Immutable

enum class MergeSuggestionReason {
    SAME_PHONE_AS_CONTACT,
    SAME_NAME_AS_CONTACT,
}

@Immutable
data class MergeSuggestion(
    val primaryRoomId: String,
    val candidateRoomId: String,
    val candidateDisplayName: String,
    val candidateNetwork: BeeperNetwork?,
    val matchedContactName: String? = null,
    val confidence: Float,
    val reason: MergeSuggestionReason,
)

interface BeeperMergeSuggestionRepository {
    suspend fun getSuggestionForRoom(roomId: String): MergeSuggestion?
    suspend fun dismissSuggestion(primaryRoomId: String, candidateRoomId: String)
    suspend fun isSuggestionDismissed(primaryRoomId: String, candidateRoomId: String): Boolean
}
