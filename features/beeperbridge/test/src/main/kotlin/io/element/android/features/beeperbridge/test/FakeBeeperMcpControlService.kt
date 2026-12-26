/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.AgentChatMessage
import io.element.android.features.beeperbridge.api.BeeperMcpControlService
import io.element.android.features.beeperbridge.api.McpControlStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeBeeperMcpControlService : BeeperMcpControlService {
    private val _conversationFlow = MutableStateFlow<List<AgentChatMessage>>(emptyList())
    override val conversationFlow: StateFlow<List<AgentChatMessage>> = _conversationFlow.asStateFlow()

    private val _isQueryingFlow = MutableStateFlow(false)
    override val isQueryingFlow: StateFlow<Boolean> = _isQueryingFlow.asStateFlow()

    var statusResult: Result<McpControlStatus> = Result.success(
        McpControlStatus(
            ok = true,
            mode = "web",
            cookieStatus = "valid",
            lastError = null,
            lastSuccessSource = "web",
            hasPsid = true,
            hasPsidts = true,
            homeserverUrl = "https://francomusco.duckdns.org",
            userId = "@franco:francomusco.duckdns.org",
            accessToken = "fake-token",
        )
    )

    override suspend fun fetchStatus(): Result<McpControlStatus> = statusResult

    override suspend fun updateGoogleCookies(
        psid: String,
        psidts: String,
        psidcc: String,
        rawCookieHeader: String?,
    ): Result<McpControlStatus> = statusResult

    override suspend fun updateModelConfig(
        webModel: String,
        thinkingLevel: String,
    ): Result<McpControlStatus> = statusResult.map { it.copy(webModel = webModel, thinkingLevel = thinkingLevel) }

    override suspend fun askAgent(
        query: String,
        allowWriteActions: Boolean,
        confirmWriteActions: Boolean,
    ): Result<AgentChatMessage> {
        val reply = AgentChatMessage(id = "fake-reply", isUser = false, text = "Fake reply for: $query")
        _conversationFlow.value = _conversationFlow.value + AgentChatMessage(id = "fake-user", isUser = true, text = query) + reply
        return Result.success(reply)
    }

    override suspend fun confirmPendingAction(
        messageId: String,
        action: io.element.android.features.beeperbridge.api.PendingAgentAction,
    ): Result<AgentChatMessage> {
        val reply = AgentChatMessage(id = "fake-confirmed", isUser = false, text = "Confirmed ${action.tool}")
        return Result.success(reply)
    }

    override fun dismissPendingAction(messageId: String) = Unit

    override suspend fun requestDailyBriefing(): Result<AgentChatMessage> {
        val reply = AgentChatMessage(id = "fake-briefing", isUser = false, text = "Fake briefing")
        return Result.success(reply)
    }

    override fun clearAgentConversation() {
        _conversationFlow.value = emptyList()
    }
}
