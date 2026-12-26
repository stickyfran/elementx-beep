/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.AgentChatMessage
import io.element.android.features.beeperbridge.api.AgentToolTrace
import io.element.android.features.beeperbridge.api.BeeperMcpControlService
import io.element.android.features.beeperbridge.api.McpControlStatus
import io.element.android.features.beeperbridge.api.PendingAgentAction
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.TimeUnit

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperMcpControlService @Inject constructor(
    private val matrixClient: MatrixClient,
    private val sessionStore: SessionStore,
    okHttpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
) : BeeperMcpControlService {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val agentHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    private val _conversationFlow = MutableStateFlow<List<AgentChatMessage>>(emptyList())
    override val conversationFlow: StateFlow<List<AgentChatMessage>> = _conversationFlow.asStateFlow()

    private val _isQueryingFlow = MutableStateFlow(false)
    override val isQueryingFlow: StateFlow<Boolean> = _isQueryingFlow.asStateFlow()

    override suspend fun fetchStatus(): Result<McpControlStatus> = withContext(dispatchers.io) {
        try {
            val session = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = session?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val userId = session?.userId ?: matrixClient.sessionId.value
            val token = session?.accessToken.orEmpty()

            val requestBuilder = Request.Builder()
                .url("$baseUrl/_api/gemini/control-status")
                .get()
            if (token.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = agentHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(bodyString).optString("error", "HTTP ${response.code}")
                }.getOrDefault("HTTP ${response.code}")
                return@withContext Result.success(
                    McpControlStatus(
                        ok = false,
                        mode = "web",
                        cookieStatus = "error",
                        lastError = errMsg,
                        lastSuccessSource = null,
                        hasPsid = false,
                        hasPsidts = false,
                        homeserverUrl = baseUrl,
                        userId = userId,
                        accessToken = token,
                    )
                )
            }

            val json = JSONObject(bodyString)
            Result.success(
                McpControlStatus(
                    ok = json.optBoolean("ok", false),
                    mode = json.optString("mode", "web"),
                    cookieStatus = json.optString("cookie_status", "not_configured"),
                    lastError = json.optString("last_error").takeIf { it.isNotBlank() && it != "null" },
                    lastSuccessSource = json.optString("last_success_source").takeIf { it.isNotBlank() && it != "null" },
                    hasPsid = json.optBoolean("has_psid", false),
                    hasPsidts = json.optBoolean("has_psidts", false),
                    homeserverUrl = json.optString("homeserver", baseUrl).ifBlank { baseUrl },
                    userId = json.optString("user_id", userId).ifBlank { userId },
                    accessToken = token,
                    webModel = json.optString("web_model", "helium").ifBlank { "helium" },
                    thinkingLevel = json.optString("thinking_level", "low").ifBlank { "low" },
                )
            )
        } catch (e: Exception) {
            Timber.w(e, "BeeperMcpControlService: fetchStatus failed")
            Result.failure(e)
        }
    }

    override suspend fun updateGoogleCookies(
        psid: String,
        psidts: String,
        psidcc: String,
        rawCookieHeader: String?,
    ): Result<McpControlStatus> = withContext(dispatchers.io) {
        try {
            val session = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = session?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val userId = session?.userId ?: matrixClient.sessionId.value
            val token = session?.accessToken.orEmpty()

            val payload = JSONObject().apply {
                if (psid.isNotBlank()) put("psid", psid.trim())
                if (psidts.isNotBlank()) put("psidts", psidts.trim())
                if (psidcc.isNotBlank()) put("psidcc", psidcc.trim())
                if (!rawCookieHeader.isNullOrBlank()) put("rawCookieHeader", rawCookieHeader)
            }

            val requestBuilder = Request.Builder()
                .url("$baseUrl/_api/gemini/cookies")
                .post(payload.toString().toRequestBody(jsonMediaType))
            if (token.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = agentHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyString) }.getOrNull()

            if (!response.isSuccessful && json == null) {
                return@withContext Result.failure(Exception("HTTP ${response.code}"))
            }

            val status = McpControlStatus(
                ok = json?.optBoolean("ok", false) == true,
                mode = json?.optString("mode", "web") ?: "web",
                cookieStatus = json?.optString("cookie_status", "expired") ?: "expired",
                lastError = json?.optString("last_error")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: json?.optString("error")?.takeIf { it.isNotBlank() && it != "null" },
                lastSuccessSource = json?.optString("last_success_source")?.takeIf { it.isNotBlank() && it != "null" },
                hasPsid = json?.optBoolean("has_psid", false) == true,
                hasPsidts = json?.optBoolean("has_psidts", false) == true,
                homeserverUrl = json?.optString("homeserver", baseUrl)?.ifBlank { baseUrl } ?: baseUrl,
                userId = json?.optString("user_id", userId)?.ifBlank { userId } ?: userId,
                accessToken = token,
                webModel = json?.optString("web_model", "helium")?.ifBlank { "helium" } ?: "helium",
                thinkingLevel = json?.optString("thinking_level", "low")?.ifBlank { "low" } ?: "low",
            )
            Result.success(status)
        } catch (e: Exception) {
            Timber.w(e, "BeeperMcpControlService: updateGoogleCookies failed")
            Result.failure(e)
        }
    }

    override suspend fun updateModelConfig(
        webModel: String,
        thinkingLevel: String,
    ): Result<McpControlStatus> = withContext(dispatchers.io) {
        try {
            val session = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = session?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val userId = session?.userId ?: matrixClient.sessionId.value
            val token = session?.accessToken.orEmpty()

            val payload = JSONObject().apply {
                put("web_model", webModel)
                put("thinking_level", thinkingLevel)
            }

            val requestBuilder = Request.Builder()
                .url("$baseUrl/_api/gemini/model-config")
                .post(payload.toString().toRequestBody(jsonMediaType))
            if (token.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = agentHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyString) }.getOrNull()
            if (!response.isSuccessful || json == null) {
                val errMsg = json?.optString("error", "HTTP ${response.code}") ?: "HTTP ${response.code}"
                return@withContext Result.failure(Exception(errMsg))
            }

            Result.success(
                McpControlStatus(
                    ok = json.optBoolean("ok", false),
                    mode = json.optString("mode", "web"),
                    cookieStatus = json.optString("cookie_status", "not_configured"),
                    lastError = json.optString("last_error").takeIf { it.isNotBlank() && it != "null" },
                    lastSuccessSource = json.optString("last_success_source").takeIf { it.isNotBlank() && it != "null" },
                    hasPsid = json.optBoolean("has_psid", false),
                    hasPsidts = json.optBoolean("has_psidts", false),
                    homeserverUrl = json.optString("homeserver", baseUrl).ifBlank { baseUrl },
                    userId = json.optString("user_id", userId).ifBlank { userId },
                    accessToken = token,
                    webModel = json.optString("web_model", webModel).ifBlank { webModel },
                    thinkingLevel = json.optString("thinking_level", thinkingLevel).ifBlank { thinkingLevel },
                )
            )
        } catch (e: Exception) {
            Timber.w(e, "BeeperMcpControlService: updateModelConfig failed")
            Result.failure(e)
        }
    }

    override suspend fun askAgent(
        query: String,
        allowWriteActions: Boolean,
        confirmWriteActions: Boolean,
    ): Result<AgentChatMessage> = withContext(dispatchers.io) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(Exception("Consulta vacía"))
        }

        val userMsg = AgentChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed,
        )
        val historySnapshot = _conversationFlow.value
        _conversationFlow.value = historySnapshot + userMsg
        _isQueryingFlow.value = true

        try {
            val session = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = session?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val token = session?.accessToken.orEmpty()

            val historyJson = JSONArray()
            historySnapshot.takeLast(6).forEach { msg ->
                historyJson.put(
                    JSONObject().apply {
                        put("isUser", msg.isUser)
                        put("text", msg.text)
                    }
                )
            }

            val payload = JSONObject().apply {
                put("query", trimmed)
                put("allowWriteActions", allowWriteActions)
                put("confirmWriteActions", confirmWriteActions)
                put("history", historyJson)
            }

            val requestBuilder = Request.Builder()
                .url("$baseUrl/_api/gemini/agent")
                .post(payload.toString().toRequestBody(jsonMediaType))
            if (token.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = agentHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyString) }.getOrNull()

            if (json?.optBoolean("ok", false) == true) {
                val toolsArr = json.optJSONArray("toolsUsed") ?: JSONArray()
                val tools = buildList {
                    for (i in 0 until toolsArr.length()) {
                        val obj = toolsArr.optJSONObject(i) ?: continue
                        add(
                            AgentToolTrace(
                                tool = obj.optString("tool"),
                                summary = obj.optString("summary"),
                            )
                        )
                    }
                }
                val pendingObj = json.optJSONObject("pendingAction")
                val pendingAction = pendingObj?.let { pObj ->
                    PendingAgentAction(
                        tool = pObj.optString("tool"),
                        argsJson = (pObj.optJSONObject("args") ?: JSONObject()).toString(),
                        title = pObj.optString("title", "Confirmar acción"),
                        preview = pObj.optString("preview"),
                    )
                }
                val replyMsg = AgentChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = json.optString("reply", "Listo."),
                    toolsUsed = tools,
                    pendingAction = pendingAction,
                )
                _conversationFlow.value = _conversationFlow.value + replyMsg
                Result.success(replyMsg)
            } else {
                val errorCode = json?.optString("error_code").orEmpty()
                val needsLogin = errorCode == "GOOGLE_AUTH_REQUIRED" || response.code == 503
                val errText = json?.optString("error")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: "HTTP ${response.code}"
                val errMsg = AgentChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = errText,
                    requiresGoogleLogin = needsLogin,
                )
                _conversationFlow.value = _conversationFlow.value + errMsg
                Result.success(errMsg)
            }
        } catch (e: Exception) {
            Timber.w(e, "BeeperMcpControlService: askAgent failed")
            val errMsg = AgentChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = "Error de conexión: ${e.message ?: "sin respuesta del servidor"}",
            )
            _conversationFlow.value = _conversationFlow.value + errMsg
            Result.failure(e)
        } finally {
            _isQueryingFlow.value = false
        }
    }

    override suspend fun confirmPendingAction(
        messageId: String,
        action: PendingAgentAction,
    ): Result<AgentChatMessage> = withContext(dispatchers.io) {
        _isQueryingFlow.value = true
        try {
            val session = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = session?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val token = session?.accessToken.orEmpty()

            val payload = JSONObject().apply {
                put("tool", action.tool)
                put("args", runCatching { JSONObject(action.argsJson) }.getOrDefault(JSONObject()))
            }
            val requestBuilder = Request.Builder()
                .url("$baseUrl/_api/gemini/agent/confirm")
                .post(payload.toString().toRequestBody(jsonMediaType))
            if (token.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = agentHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyString) }.getOrNull()
            val replyText = json?.optString("reply")?.takeIf { it.isNotBlank() }
                ?: json?.optString("summary")?.takeIf { it.isNotBlank() }
                ?: "Acción completada."
            val resultMsg = AgentChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = replyText,
                toolsUsed = listOf(AgentToolTrace(action.tool, replyText)),
            )
            _conversationFlow.value = _conversationFlow.value.map {
                if (it.id == messageId) it.copy(pendingAction = null) else it
            } + resultMsg
            Result.success(resultMsg)
        } catch (e: Exception) {
            Timber.w(e, "BeeperMcpControlService: confirmPendingAction failed")
            Result.failure(e)
        } finally {
            _isQueryingFlow.value = false
        }
    }

    override fun dismissPendingAction(messageId: String) {
        _conversationFlow.value = _conversationFlow.value.map {
            if (it.id == messageId) it.copy(pendingAction = null, text = "${it.text}\n\n(Acción cancelada)") else it
        }
    }

    override suspend fun requestDailyBriefing(): Result<AgentChatMessage> = withContext(dispatchers.io) {
        val userMsg = AgentChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = "¿Cómo viene mi día?",
        )
        _conversationFlow.value = _conversationFlow.value + userMsg
        _isQueryingFlow.value = true
        try {
            val session = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = session?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val token = session?.accessToken.orEmpty()

            val requestBuilder = Request.Builder()
                .url("$baseUrl/_api/gemini/briefing")
                .post("{}".toRequestBody(jsonMediaType))
            if (token.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = agentHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(bodyString) }.getOrNull()
            if (json?.optBoolean("ok", false) == true) {
                val toolsArr = json.optJSONArray("toolsUsed") ?: JSONArray()
                val tools = buildList {
                    for (i in 0 until toolsArr.length()) {
                        val obj = toolsArr.optJSONObject(i) ?: continue
                        add(AgentToolTrace(obj.optString("tool"), obj.optString("summary")))
                    }
                }
                val replyMsg = AgentChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = json.optString("reply", "Sin novedades para hoy."),
                    toolsUsed = tools,
                )
                _conversationFlow.value = _conversationFlow.value + replyMsg
                Result.success(replyMsg)
            } else {
                val errMsg = AgentChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = json?.optString("error") ?: "HTTP ${response.code}",
                    requiresGoogleLogin = json?.optString("error_code") == "GOOGLE_AUTH_REQUIRED" || response.code == 503,
                )
                _conversationFlow.value = _conversationFlow.value + errMsg
                Result.success(errMsg)
            }
        } catch (e: Exception) {
            Timber.w(e, "BeeperMcpControlService: requestDailyBriefing failed")
            Result.failure(e)
        } finally {
            _isQueryingFlow.value = false
        }
    }

    override fun clearAgentConversation() {
        _conversationFlow.value = emptyList()
    }
}
