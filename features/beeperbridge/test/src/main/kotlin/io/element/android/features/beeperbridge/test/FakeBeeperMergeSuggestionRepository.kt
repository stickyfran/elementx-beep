/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.BeeperMergeSuggestionRepository
import io.element.android.features.beeperbridge.api.MergeSuggestion

class FakeBeeperMergeSuggestionRepository : BeeperMergeSuggestionRepository {
    var suggestionToReturn: MergeSuggestion? = null
    val dismissedPairs = mutableSetOf<String>()

    private fun key(a: String, b: String): String {
        return if (a < b) "$a:$b" else "$b:$a"
    }

    override suspend fun getSuggestionForRoom(roomId: String): MergeSuggestion? {
        val suggestion = suggestionToReturn ?: return null
        if (isSuggestionDismissed(suggestion.primaryRoomId, suggestion.candidateRoomId)) {
            return null
        }
        return suggestion
    }

    override suspend fun dismissSuggestion(primaryRoomId: String, candidateRoomId: String) {
        dismissedPairs.add(key(primaryRoomId, candidateRoomId))
    }

    override suspend fun isSuggestionDismissed(primaryRoomId: String, candidateRoomId: String): Boolean {
        return dismissedPairs.contains(key(primaryRoomId, candidateRoomId))
    }
}
