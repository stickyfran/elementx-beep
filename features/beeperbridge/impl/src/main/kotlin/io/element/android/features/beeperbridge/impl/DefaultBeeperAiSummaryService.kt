/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import android.content.Context
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.AiChatMessage
import io.element.android.features.beeperbridge.api.AiSummaryScope
import io.element.android.features.beeperbridge.api.AiSummaryState
import io.element.android.features.beeperbridge.api.BeeperAiSummaryService
import io.element.android.features.beeperbridge.api.BeeperDossierRepository
import io.element.android.features.beeperbridge.api.ContactDossier
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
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
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperAiSummaryService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val matrixClient: MatrixClient,
    private val sessionStore: SessionStore,
    private val okHttpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
    private val beeperDossierRepository: BeeperDossierRepository,
) : BeeperAiSummaryService {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val states = ConcurrentHashMap<String, MutableStateFlow<AiSummaryState>>()

    private fun getStorageFile(roomId: String): File {
        val dir = File(context.filesDir, "ai_chat").apply { mkdirs() }
        val safeRoomId = roomId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(dir, "ai_chat_$safeRoomId.json")
    }

    private fun loadStateFromDisk(roomId: String): AiSummaryState.Success? {
        return try {
            val file = getStorageFile(roomId)
            if (!file.exists()) return null
            val jsonStr = file.readText()
            val json = JSONObject(jsonStr)
            val summary = json.optString("summary", "")
            val scopeStr = json.optString("scope", AiSummaryScope.WEEK.serializedName)
            val scope = AiSummaryScope.entries.find { it.serializedName == scopeStr } ?: AiSummaryScope.WEEK
            val source = json.optString("source", "gemini")
            val timestamp = json.optLong("timestamp", System.currentTimeMillis())
            val isDismissedFromTimeline = json.optBoolean("isDismissedFromTimeline", false)
            val convArray = json.optJSONArray("conversation") ?: JSONArray()
            val conversation = mutableListOf<AiChatMessage>()
            for (i in 0 until convArray.length()) {
                val msgObj = convArray.getJSONObject(i)
                val roleStr = msgObj.optString("role", "user")
                val role = if (roleStr == "assistant") AiChatMessage.Role.ASSISTANT else AiChatMessage.Role.USER
                val content = msgObj.optString("content", "")
                val msgTimestamp = msgObj.optLong("timestamp", System.currentTimeMillis())
                conversation.add(AiChatMessage(role = role, content = content, timestamp = msgTimestamp))
            }
            AiSummaryState.Success(
                summary = summary,
                scope = scope,
                source = source,
                timestamp = timestamp,
                conversation = conversation,
                isQuerying = false,
                isDismissedFromTimeline = isDismissedFromTimeline,
            )
        } catch (e: Exception) {
            Timber.w(e, "Failed to load AI chat state from disk for room $roomId")
            null
        }
    }

    private fun saveStateToDisk(roomId: String, state: AiSummaryState.Success) {
        try {
            val file = getStorageFile(roomId)
            val json = JSONObject().apply {
                put("summary", state.summary)
                put("scope", state.scope.serializedName)
                put("source", state.source)
                put("timestamp", state.timestamp)
                put("isDismissedFromTimeline", state.isDismissedFromTimeline)
                val convArray = JSONArray()
                state.conversation.forEach { msg ->
                    convArray.put(
                        JSONObject().apply {
                            put("role", if (msg.role == AiChatMessage.Role.USER) "user" else "assistant")
                            put("content", msg.content)
                            put("timestamp", msg.timestamp)
                        }
                    )
                }
                put("conversation", convArray)
            }
            file.writeText(json.toString())
        } catch (e: Exception) {
            Timber.w(e, "Failed to save AI chat state to disk for room $roomId")
        }
    }

    private fun deleteStateFromDisk(roomId: String) {
        try {
            val file = getStorageFile(roomId)
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to delete AI chat state from disk for room $roomId")
        }
    }

    private fun getOrCreateStateFlow(roomId: String): MutableStateFlow<AiSummaryState> {
        return states.computeIfAbsent(roomId) {
            val loaded = loadStateFromDisk(roomId)
            MutableStateFlow(loaded ?: AiSummaryState.Idle)
        }
    }

    override fun getSummaryStateFlow(roomId: String): StateFlow<AiSummaryState> {
        return getOrCreateStateFlow(roomId).asStateFlow()
    }

    override suspend fun dismissSummary(roomId: String) {
        val stateFlow = getOrCreateStateFlow(roomId)
        val current = stateFlow.value
        if (current is AiSummaryState.Success) {
            val updated = current.copy(isDismissedFromTimeline = true)
            stateFlow.value = updated
            saveStateToDisk(roomId, updated)
        } else {
            stateFlow.value = AiSummaryState.Idle
        }
    }

    override suspend fun clearHistory(roomId: String) {
        val stateFlow = getOrCreateStateFlow(roomId)
        stateFlow.value = AiSummaryState.Idle
        deleteStateFromDisk(roomId)
    }

    override suspend fun generateSummary(
        roomId: String,
        roomName: String,
        scope: AiSummaryScope,
        messages: List<String>?,
        knownDossier: ContactDossier?,
    ): Result<String> = withContext(dispatchers.io) {
        val stateFlow = getOrCreateStateFlow(roomId)
        stateFlow.value = AiSummaryState.Loading(scope)

        try {
            val sessionData = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = sessionData?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val url = "$baseUrl/_api/gemini/summarize"

            val dossierToUse = knownDossier ?: beeperDossierRepository.getDossierForRoom(roomId)

            val jsonBody = JSONObject().apply {
                put("roomId", roomId)
                put("roomName", roomName)
                put("scope", scope.serializedName)
                if (!messages.isNullOrEmpty()) {
                    val msgArray = JSONArray()
                    messages.forEach { msgArray.put(it) }
                    put("messages", msgArray)
                }
                if (dossierToUse != null && !dossierToUse.isEmpty) {
                    val dObj = JSONObject().apply {
                        dossierToUse.education?.let { put("education", it) }
                        dossierToUse.occupation?.let { put("occupation", it) }
                        dossierToUse.location?.let { put("location", it) }
                        dossierToUse.birthday?.let { put("birthday", it) }
                        val evArr = JSONArray()
                        dossierToUse.keyEvents.forEach { evArr.put(it) }
                        put("keyEvents", evArr)
                    }
                    put("knownDossier", dObj)
                }
            }

            val requestBuilder = Request.Builder()
                .url(url)
                .post(jsonBody.toString().toRequestBody(jsonMediaType))

            sessionData?.accessToken?.let { token ->
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = okHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val errorMsg = try {
                    JSONObject(bodyString).optString("error", "HTTP error ${response.code}")
                } catch (_: Exception) {
                    "HTTP error ${response.code}"
                }
                Timber.w("Failed to generate AI summary: $errorMsg")
                stateFlow.value = AiSummaryState.Error(errorMsg)
                return@withContext Result.failure(Exception(errorMsg))
            }

            val responseJson = JSONObject(bodyString)
            if (responseJson.optBoolean("ok", false)) {
                val summary = responseJson.optString("summary", "")
                val source = responseJson.optString("source", "gemini")

                // Extract & merge dossier updates if present
                val updatesObj = responseJson.optJSONObject("dossier_updates")
                if (updatesObj != null) {
                    val eventsList = mutableListOf<String>()
                    val eventsArray = updatesObj.optJSONArray("keyEvents")
                        ?: updatesObj.optJSONArray("key_events")
                        ?: updatesObj.optJSONArray("events")
                    if (eventsArray != null) {
                        for (i in 0 until eventsArray.length()) {
                            val ev = eventsArray.optString(i)
                            if (ev.isNotBlank()) eventsList.add(ev)
                        }
                    }
                    val extracted = ContactDossier(
                        id = roomId,
                        education = updatesObj.optString("education").takeIf { it.isNotBlank() },
                        occupation = updatesObj.optString("occupation").takeIf { it.isNotBlank() }
                            ?: updatesObj.optString("work").takeIf { it.isNotBlank() },
                        location = updatesObj.optString("location").takeIf { it.isNotBlank() }
                            ?: updatesObj.optString("city").takeIf { it.isNotBlank() },
                        birthday = updatesObj.optString("birthday").takeIf { it.isNotBlank() },
                        keyEvents = eventsList,
                    )
                    beeperDossierRepository.mergeExtractedFacts(roomId, extracted)
                }

                val successState = AiSummaryState.Success(
                    summary = summary,
                    scope = scope,
                    source = source,
                    conversation = emptyList(),
                    isDismissedFromTimeline = false,
                )
                stateFlow.value = successState
                saveStateToDisk(roomId, successState)
                Timber.d("Generated AI summary for room $roomId via $source")
                Result.success(summary)
            } else {
                val errorMsg = responseJson.optString("error", "Error desconocido al generar resumen.")
                stateFlow.value = AiSummaryState.Error(errorMsg)
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception generating AI summary for room $roomId")
            val msg = e.message ?: "Error de conexión con el servicio de IA"
            stateFlow.value = AiSummaryState.Error(msg)
            Result.failure(e)
        }
    }

    override suspend fun refreshDossier(
        roomId: String,
        roomName: String,
    ): Result<ContactDossier> = withContext(dispatchers.io) {
        val currentDossier = beeperDossierRepository.getDossierForRoom(roomId)
        val summaryRes = generateSummary(
            roomId = roomId,
            roomName = roomName,
            scope = AiSummaryScope.WEEK,
            messages = null,
            knownDossier = currentDossier,
        )
        if (summaryRes.isSuccess) {
            val updated = beeperDossierRepository.getDossierForRoom(roomId) ?: ContactDossier(id = roomId)
            Result.success(updated)
        } else {
            Result.failure(summaryRes.exceptionOrNull() ?: Exception("No se pudo actualizar la ficha con IA"))
        }
    }

    override suspend fun askFollowUp(
        roomId: String,
        roomName: String,
        query: String,
        recentMessages: List<String>?,
    ): Result<String> = withContext(dispatchers.io) {
        val stateFlow = getOrCreateStateFlow(roomId)
        val currentState = stateFlow.value
        val baseSuccessState = currentState as? AiSummaryState.Success ?: AiSummaryState.Success(
            summary = "",
            scope = AiSummaryScope.ALL,
            source = "gemini",
            isDismissedFromTimeline = true,
        )

        val userMessage = AiChatMessage(AiChatMessage.Role.USER, query)
        val updatedConversation = baseSuccessState.conversation + userMessage
        val queryingState = baseSuccessState.copy(
            conversation = updatedConversation,
            isQuerying = true,
        )
        stateFlow.value = queryingState

        try {
            val sessionData = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = sessionData?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val url = "$baseUrl/_api/gemini/chat"

            val historyArray = JSONArray()
            baseSuccessState.conversation.forEach { msg ->
                historyArray.put(
                    JSONObject().apply {
                        put("role", if (msg.role == AiChatMessage.Role.USER) "user" else "assistant")
                        put("content", msg.content)
                    }
                )
            }

            val jsonBody = JSONObject().apply {
                put("roomId", roomId)
                put("roomName", roomName)
                put("context", baseSuccessState.summary)
                put("history", historyArray)
                put("query", query)
                if (!recentMessages.isNullOrEmpty()) {
                    val msgArray = JSONArray()
                    recentMessages.forEach { msgArray.put(it) }
                    put("recentMessages", msgArray)
                }
            }

            val requestBuilder = Request.Builder()
                .url(url)
                .post(jsonBody.toString().toRequestBody(jsonMediaType))

            sessionData?.accessToken?.let { token ->
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = okHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val errorMsg = try {
                    JSONObject(bodyString).optString("error", "HTTP error ${response.code}")
                } catch (_: Exception) {
                    "HTTP error ${response.code}"
                }
                Timber.w("Failed to query AI chat: $errorMsg")
                val assistantErrorMsg = AiChatMessage(AiChatMessage.Role.ASSISTANT, "⚠️ Error: $errorMsg")
                val errState = baseSuccessState.copy(
                    conversation = updatedConversation + assistantErrorMsg,
                    isQuerying = false,
                )
                stateFlow.value = errState
                saveStateToDisk(roomId, errState)
                return@withContext Result.failure(Exception(errorMsg))
            }

            val responseJson = JSONObject(bodyString)
            if (responseJson.optBoolean("ok", false)) {
                val reply = responseJson.optString("reply", "")
                val assistantMessage = AiChatMessage(AiChatMessage.Role.ASSISTANT, reply)
                val successState = baseSuccessState.copy(
                    conversation = updatedConversation + assistantMessage,
                    isQuerying = false,
                )
                stateFlow.value = successState
                saveStateToDisk(roomId, successState)
                Timber.d("Received AI chat reply for room $roomId")
                Result.success(reply)
            } else {
                val errorMsg = responseJson.optString("error", "Error desconocido en consulta.")
                val assistantErrorMsg = AiChatMessage(AiChatMessage.Role.ASSISTANT, "⚠️ Error: $errorMsg")
                val errState = baseSuccessState.copy(
                    conversation = updatedConversation + assistantErrorMsg,
                    isQuerying = false,
                )
                stateFlow.value = errState
                saveStateToDisk(roomId, errState)
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception querying AI chat for room $roomId")
            val msg = e.message ?: "Error de conexión con el servicio de IA"
            val assistantErrorMsg = AiChatMessage(AiChatMessage.Role.ASSISTANT, "⚠️ $msg")
            val errState = baseSuccessState.copy(
                conversation = updatedConversation + assistantErrorMsg,
                isQuerying = false,
            )
            stateFlow.value = errState
            saveStateToDisk(roomId, errState)
            Result.failure(e)
        }
    }

    override suspend fun suggestMerges(): Result<List<io.element.android.features.beeperbridge.api.SuggestedMergeCandidate>> = withContext(dispatchers.io) {
        try {
            val sessionData = sessionStore.getSession(matrixClient.sessionId.value)
            val baseUrl = sessionData?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
            val url = "$baseUrl/_api/gemini/suggest-merges"

            val requestBuilder = Request.Builder()
                .url(url)
                .post("{}".toRequestBody(jsonMediaType))
            sessionData?.accessToken?.let { token ->
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            val response = okHttpClient.newCall(requestBuilder.build()).execute()
            val bodyString = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                val errorMsg = try {
                    JSONObject(bodyString).optString("error", "HTTP error ${response.code}")
                } catch (_: Exception) {
                    "HTTP error ${response.code}"
                }
                return@withContext Result.failure(Exception(errorMsg))
            }

            val json = JSONObject(bodyString)
            val candidatesArray = json.optJSONArray("candidates") ?: JSONArray()
            val candidates = mutableListOf<io.element.android.features.beeperbridge.api.SuggestedMergeCandidate>()
            for (i in 0 until candidatesArray.length()) {
                val item = candidatesArray.optJSONObject(i) ?: continue
                candidates.add(
                    io.element.android.features.beeperbridge.api.SuggestedMergeCandidate(
                        primaryRoomId = item.optString("primaryRoomId"),
                        primaryName = item.optString("primaryName"),
                        secondaryRoomId = item.optString("secondaryRoomId"),
                        secondaryName = item.optString("secondaryName"),
                        confidence = item.optDouble("confidence", 0.0).toFloat(),
                        reason = item.optString("reason"),
                    )
                )
            }
            Result.success(candidates)
        } catch (e: Exception) {
            Timber.e(e, "Exception requesting merge suggestions from Gemini")
            Result.failure(e)
        }
    }
}
