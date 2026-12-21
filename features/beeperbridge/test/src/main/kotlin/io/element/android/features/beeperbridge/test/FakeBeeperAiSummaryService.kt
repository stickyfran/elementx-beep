/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.AiSummaryScope
import io.element.android.features.beeperbridge.api.AiSummaryState
import io.element.android.features.beeperbridge.api.BeeperAiSummaryService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeBeeperAiSummaryService : BeeperAiSummaryService {
    private val states = mutableMapOf<String, MutableStateFlow<AiSummaryState>>()
    var resultToReturn: Result<String> = Result.success("Fake summary")

    private fun getState(roomId: String): MutableStateFlow<AiSummaryState> {
        return states.getOrPut(roomId) { MutableStateFlow(AiSummaryState.Idle) }
    }

    var dossierToReturn: Result<io.element.android.features.beeperbridge.api.ContactDossier> =
        Result.success(io.element.android.features.beeperbridge.api.ContactDossier(id = "fake_id"))

    override suspend fun generateSummary(
        roomId: String,
        roomName: String,
        scope: AiSummaryScope,
        messages: List<String>?,
        knownDossier: io.element.android.features.beeperbridge.api.ContactDossier?,
    ): Result<String> {
        val flow = getState(roomId)
        flow.value = AiSummaryState.Loading(scope)
        return resultToReturn.onSuccess {
            flow.value = AiSummaryState.Success(
                summary = it,
                scope = scope,
                source = "fake",
            )
        }.onFailure {
            flow.value = AiSummaryState.Error(it.message ?: "Error")
        }
    }

    override suspend fun refreshDossier(
        roomId: String,
        roomName: String,
    ): Result<io.element.android.features.beeperbridge.api.ContactDossier> {
        return dossierToReturn
    }

    override fun getSummaryStateFlow(roomId: String): StateFlow<AiSummaryState> {
        return getState(roomId).asStateFlow()
    }

    var mergeSuggestionsToReturn: Result<List<io.element.android.features.beeperbridge.api.SuggestedMergeCandidate>> =
        Result.success(emptyList())

    override suspend fun askFollowUp(
        roomId: String,
        roomName: String,
        query: String,
        recentMessages: List<String>?,
    ): Result<String> {
        val flow = getState(roomId)
        val current = flow.value
        val baseState = current as? AiSummaryState.Success ?: AiSummaryState.Success(
            summary = "",
            scope = AiSummaryScope.ALL,
            source = "fake",
            isDismissedFromTimeline = true,
        )
        val updated = baseState.conversation +
            io.element.android.features.beeperbridge.api.AiChatMessage(
                role = io.element.android.features.beeperbridge.api.AiChatMessage.Role.USER,
                content = query,
            ) +
            io.element.android.features.beeperbridge.api.AiChatMessage(
                role = io.element.android.features.beeperbridge.api.AiChatMessage.Role.ASSISTANT,
                content = "Fake reply for $query",
            )
        flow.value = baseState.copy(conversation = updated)
        return Result.success("Fake reply for $query")
    }

    override suspend fun suggestMerges(): Result<List<io.element.android.features.beeperbridge.api.SuggestedMergeCandidate>> {
        return mergeSuggestionsToReturn
    }

    override suspend fun dismissSummary(roomId: String) {
        val flow = getState(roomId)
        val current = flow.value
        if (current is AiSummaryState.Success) {
            flow.value = current.copy(isDismissedFromTimeline = true)
        } else {
            flow.value = AiSummaryState.Idle
        }
    }

    override suspend fun clearHistory(roomId: String) {
        getState(roomId).value = AiSummaryState.Idle
    }

    fun emitState(roomId: String, state: AiSummaryState) {
        getState(roomId).value = state
    }
}
