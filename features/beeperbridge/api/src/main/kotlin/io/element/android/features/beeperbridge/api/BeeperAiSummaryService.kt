/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import kotlinx.coroutines.flow.StateFlow

enum class AiSummaryScope(val serializedName: String) {
    UNREAD("unread"),
    WEEK("week"),
    ALL("all"),
}

data class AiChatMessage(
    val role: Role,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
) {
    enum class Role {
        USER,
        ASSISTANT,
    }
}

sealed interface AiSummaryState {
    data object Idle : AiSummaryState
    data class Loading(val scope: AiSummaryScope) : AiSummaryState
    data class Success(
        val summary: String,
        val scope: AiSummaryScope,
        val source: String,
        val timestamp: Long = System.currentTimeMillis(),
        val conversation: List<AiChatMessage> = emptyList(),
        val isQuerying: Boolean = false,
        val isDismissedFromTimeline: Boolean = false,
    ) : AiSummaryState
    data class Error(val message: String) : AiSummaryState
}

data class SuggestedMergeCandidate(
    val primaryRoomId: String,
    val primaryName: String,
    val secondaryRoomId: String,
    val secondaryName: String,
    val confidence: Float,
    val reason: String,
)

interface BeeperAiSummaryService {
    suspend fun generateSummary(
        roomId: String,
        roomName: String,
        scope: AiSummaryScope,
        messages: List<String>? = null,
        knownDossier: ContactDossier? = null,
    ): Result<String>

    suspend fun refreshDossier(
        roomId: String,
        roomName: String,
    ): Result<ContactDossier>

    suspend fun askFollowUp(
        roomId: String,
        roomName: String,
        query: String,
        recentMessages: List<String>? = null,
    ): Result<String>

    suspend fun suggestMerges(): Result<List<SuggestedMergeCandidate>>

    fun getSummaryStateFlow(roomId: String): StateFlow<AiSummaryState>
    suspend fun dismissSummary(roomId: String)
    suspend fun clearHistory(roomId: String)
}
