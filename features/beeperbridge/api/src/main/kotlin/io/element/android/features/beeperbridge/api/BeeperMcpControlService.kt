/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.StateFlow

data class McpControlStatus(
    val ok: Boolean,
    val mode: String,
    val cookieStatus: String,
    val lastError: String?,
    val lastSuccessSource: String?,
    val hasPsid: Boolean,
    val hasPsidts: Boolean,
    val homeserverUrl: String,
    val userId: String,
    val accessToken: String,
    val webModel: String = "helium",
    val thinkingLevel: String = "low",
)

data class AgentToolTrace(
    val tool: String,
    val summary: String,
)

data class PendingAgentAction(
    val tool: String,
    val argsJson: String,
    val title: String,
    val preview: String,
)

data class AgentChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val toolsUsed: List<AgentToolTrace> = emptyList(),
    val requiresGoogleLogin: Boolean = false,
    val pendingAction: PendingAgentAction? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

interface BeeperMcpControlService {
    val conversationFlow: StateFlow<List<AgentChatMessage>>
    val isQueryingFlow: StateFlow<Boolean>

    suspend fun fetchStatus(): Result<McpControlStatus>

    suspend fun updateGoogleCookies(
        psid: String,
        psidts: String,
        psidcc: String = "",
        rawCookieHeader: String? = null,
    ): Result<McpControlStatus>

    suspend fun updateModelConfig(
        webModel: String,
        thinkingLevel: String,
    ): Result<McpControlStatus>

    suspend fun askAgent(
        query: String,
        allowWriteActions: Boolean = true,
        confirmWriteActions: Boolean = true,
    ): Result<AgentChatMessage>

    suspend fun confirmPendingAction(
        messageId: String,
        action: PendingAgentAction,
    ): Result<AgentChatMessage>

    fun dismissPendingAction(messageId: String)

    suspend fun requestDailyBriefing(): Result<AgentChatMessage>

    fun clearAgentConversation()
}

val LocalBeeperMcpControlService = staticCompositionLocalOf<BeeperMcpControlService?> { null }
