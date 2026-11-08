/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.voicetranscription.impl

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.element.android.features.voicetranscription.api.TranscriptionError
import io.element.android.features.voicetranscription.api.VoiceTranscriptionService
import io.element.android.features.voicetranscription.api.VoiceTranscriptionServiceFactory
import io.element.android.features.voicetranscription.api.VoiceTranscriptionState
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class DefaultVoiceTranscriptionService(
    @ApplicationContext private val context: Context,
    private val sessionStore: SessionStore,
    private val sessionId: SessionId,
    private val okHttpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
) : VoiceTranscriptionService {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val cacheDir = File(context.filesDir, "voice_transcriptions").apply { mkdirs() }
    private val stateCache = ConcurrentHashMap<String, MutableStateFlow<VoiceTranscriptionState>>()
    private val serviceScope = CoroutineScope(dispatchers.io + SupervisorJob())
    private val networkSemaphore = Semaphore(2)
    private val audioHttpClient = okHttpClient.newBuilder()
        .callTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun isTranscriptionFailure(text: String): Boolean {
        if (text.isBlank()) return true
        val lower = text.lowercase()
        return lower.contains("no se ha adjuntado") ||
            lower.contains("no se encuentra adjunto") ||
            lower.contains("ningún archivo de audio") ||
            lower.contains("ningun archivo de audio") ||
            lower.contains("no es posible escuchar ni transcribir") ||
            lower.contains("no puedo escuchar") ||
            lower.contains("no fue posible transcribir") ||
            lower.contains("texto binario en bruto") ||
            lower.contains("error al procesar el audio") ||
            lower.contains("error al procesar el archivo") ||
            lower.contains("alta demanda") ||
            lower.contains("límite diario") ||
            lower.contains("limite diario") ||
            lower.contains("reintenta en unos instantes") ||
            lower.contains("no pude descargar") ||
            lower.contains("no se pudo descargar") ||
            lower.contains("acompañamiento integral") ||
            lower.contains("para nosotros fue un gran orgullo poder acompañarte")
    }

    private fun eventIdToFileName(eventId: String): String {
        return eventId.replace("!", "_r_").replace(":", "__") + ".json"
    }

    private fun loadFromDisk(eventId: String): VoiceTranscriptionState.Success? {
        return try {
            val fileName = eventIdToFileName(eventId)
            val file = File(cacheDir, fileName)
            if (!file.exists() || !file.isFile) return null
            val content = file.readText().trim()
            if (content.isBlank() || isTranscriptionFailure(content)) {
                file.delete()
                return null
            }
            if (content.startsWith("{")) {
                val json = JSONObject(content)
                val text = json.optString("text", "")
                if (text.isBlank() || isTranscriptionFailure(text)) {
                    file.delete()
                    return null
                }
                val summaryArray = json.optJSONArray("summary")
                val summaryList = if (summaryArray != null) {
                    (0 until summaryArray.length()).map { summaryArray.getString(it) }.toPersistentList()
                } else null
                VoiceTranscriptionState.Success(
                    text = text,
                    summary = summaryList,
                    isExpanded = summaryList.isNullOrEmpty(),
                )
            } else {
                VoiceTranscriptionState.Success(
                    text = content,
                    summary = null,
                    isExpanded = true,
                )
            }
        } catch (e: Exception) {
            Timber.w(e, "Error loading transcription cache from disk for event: $eventId")
            null
        }
    }

    private fun saveToDisk(eventId: String, text: String, summary: List<String>?) {
        try {
            evictOldCacheIfNeeded()
            val fileName = eventIdToFileName(eventId)
            val file = File(cacheDir, fileName)
            val json = JSONObject().apply {
                put("v", 2)
                put("text", text)
                if (summary != null) {
                    put("summary", org.json.JSONArray(summary))
                }
            }
            file.writeText(json.toString())
        } catch (e: Exception) {
            Timber.w(e, "Error saving voice transcription for event: $eventId")
        }
    }

    private fun deleteFromDisk(eventId: String) {
        try {
            val fileName = eventIdToFileName(eventId)
            val file = File(cacheDir, fileName)
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Exception) {
            Timber.w(e, "Error deleting voice transcription for event: $eventId")
        }
    }

    private fun evictOldCacheIfNeeded() {
        try {
            val files = cacheDir.listFiles() ?: return
            if (files.size >= 500) {
                val sorted = files.sortedBy { it.lastModified() }
                val toDelete = files.size - 450
                for (i in 0 until toDelete) {
                    sorted.getOrNull(i)?.delete()
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Error evicting old voice transcription cache")
        }
    }

    private fun parseHttpError(code: Int, bodyString: String): Pair<TranscriptionError, String> {
        val json = try { JSONObject(bodyString) } catch (_: Exception) { null }
        val errorCode = json?.optString("error_code")
        val msg = json?.optString("error") ?: "HTTP $code"
        val errType = when {
            errorCode == "AUDIO_UNAVAILABLE" -> TranscriptionError.AUDIO_UNAVAILABLE
            errorCode == "RATE_LIMITED" || code == 429 -> TranscriptionError.RATE_LIMITED
            errorCode == "UPSTREAM_ERROR" -> TranscriptionError.UPSTREAM_ERROR
            code == 408 || code == 504 -> TranscriptionError.TIMEOUT
            code in 502..503 -> TranscriptionError.SERVER_UNREACHABLE
            else -> TranscriptionError.UNKNOWN
        }
        return errType to msg
    }

    override fun getTranscriptionState(eventId: String): StateFlow<VoiceTranscriptionState> {
        return stateCache.computeIfAbsent(eventId) {
            val flow = MutableStateFlow<VoiceTranscriptionState>(VoiceTranscriptionState.Idle)
            serviceScope.launch(dispatchers.io) {
                val cached = loadFromDisk(eventId)
                if (cached != null) {
                    flow.value = cached
                }
            }
            flow
        }.asStateFlow()
    }

    override fun getCachedTranscription(eventId: String): String? {
        val inMemory = stateCache[eventId]?.value
        if (inMemory is VoiceTranscriptionState.Success) {
            return inMemory.text
        }
        return loadFromDisk(eventId)?.text
    }

    override suspend fun transcribeAudio(
        roomId: String,
        eventId: String,
        audioMxcUrl: String,
        durationMs: Long?,
        force: Boolean,
    ): Result<String> = withContext(dispatchers.io) {
        val stateFlow = stateCache.computeIfAbsent(eventId) {
            MutableStateFlow(VoiceTranscriptionState.Idle)
        }
        if (stateFlow.value is VoiceTranscriptionState.Loading) {
            return@withContext Result.failure(IllegalStateException("Transcription already in progress"))
        }

        if (!force) {
            val cached = loadFromDisk(eventId)
            if (cached != null) {
                stateFlow.value = cached
                return@withContext Result.success(cached.text)
            }
        }

        stateFlow.value = VoiceTranscriptionState.Loading

        networkSemaphore.withPermit {
            try {
                val sessionData = sessionStore.getSession(sessionId.value)
            val baseUrl = sessionData?.homeserverUrl?.let { it.trimEnd('/') }
            if (baseUrl.isNullOrBlank()) {
                val errState = VoiceTranscriptionState.Error(
                    error = TranscriptionError.SERVER_UNREACHABLE,
                    message = "Servidor no configurado",
                    canRetry = false,
                )
                stateFlow.value = errState
                return@withContext Result.failure(IllegalStateException("No homeserver URL configured"))
            }

            val shouldSummarize = durationMs != null && durationMs > 30_000
            val jsonBody = JSONObject().apply {
                put("query", "Transcribe este audio palabra por palabra")
                put("room_id", roomId)
                put("audio_mxc", audioMxcUrl)
                put("temporary", true)
                if (shouldSummarize) {
                    put("task", "transcribe_summarize")
                }
                if (force) {
                    put("force", true)
                }
            }

            val primaryUrl = "$baseUrl/_api/gemini/chat"
            val requestBuilder = Request.Builder()
                .url(primaryUrl)
                .post(jsonBody.toString().toRequestBody(jsonMediaType))

            if (sessionData.accessToken.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer ${sessionData.accessToken}")
            }

            val call = audioHttpClient.newCall(requestBuilder.build())
            coroutineContext.job.invokeOnCompletion {
                if (it is CancellationException) {
                    call.cancel()
                }
            }

            var response = call.execute()

            // Si el endpoint con prefijo _api da 404, fallback al endpoint raíz /chat
            if (response.code == 404) {
                response.close()
                val fallbackUrl = "$baseUrl/chat"
                val fallbackRequest = requestBuilder.url(fallbackUrl).build()
                val fallbackCall = audioHttpClient.newCall(fallbackRequest)
                coroutineContext.job.invokeOnCompletion {
                    if (it is CancellationException) {
                        fallbackCall.cancel()
                    }
                }
                response = fallbackCall.execute()
            }

            response.use { resp ->
                val bodyString = resp.body.string()

                if (!resp.isSuccessful) {
                    val (errType, errorMsg) = parseHttpError(resp.code, bodyString)
                    Timber.w("Failed to transcribe audio for event $eventId: HTTP ${resp.code}")
                    val errState = VoiceTranscriptionState.Error(
                        error = errType,
                        message = errorMsg,
                        canRetry = errType != TranscriptionError.AUDIO_UNAVAILABLE,
                    )
                    stateFlow.value = errState
                    return@withContext Result.failure(Exception(errorMsg))
                }

                val responseJson = JSONObject(bodyString)
                if (responseJson.optBoolean("ok", false)) {
                    val transcription = responseJson.optString("transcription", "")
                        .takeIf { it.isNotBlank() }
                        ?: responseJson.optString("reply", "")

                    if (isTranscriptionFailure(transcription)) {
                        val errorMsg = "No se pudo transcribir el audio"
                        val errState = VoiceTranscriptionState.Error(
                            error = TranscriptionError.UPSTREAM_ERROR,
                            message = errorMsg,
                            canRetry = true,
                        )
                        stateFlow.value = errState
                        deleteFromDisk(eventId)
                        Timber.w("Detected failed transcription response for event $eventId")
                        Result.failure(Exception(errorMsg))
                    } else {
                        val summaryArray = responseJson.optJSONArray("summary")
                        val summaryList = if (summaryArray != null) {
                            (0 until summaryArray.length()).map { summaryArray.getString(it) }.toPersistentList()
                        } else null

                        val successState = VoiceTranscriptionState.Success(
                            text = transcription,
                            summary = summaryList,
                            isExpanded = summaryList.isNullOrEmpty(),
                        )
                        stateFlow.value = successState
                        saveToDisk(eventId, transcription, summaryList)
                        Timber.d("Received audio transcription for event $eventId (cached: ${responseJson.optBoolean("cached", false)})")
                        Result.success(transcription)
                    }
                } else {
                    val errorCode = responseJson.optString("error_code")
                    val errorMsg = responseJson.optString("error", "Error desconocido al transcribir")
                    val errType = when (errorCode) {
                        "AUDIO_UNAVAILABLE" -> TranscriptionError.AUDIO_UNAVAILABLE
                        "RATE_LIMITED" -> TranscriptionError.RATE_LIMITED
                        "UPSTREAM_ERROR" -> TranscriptionError.UPSTREAM_ERROR
                        else -> TranscriptionError.UNKNOWN
                    }
                    val errState = VoiceTranscriptionState.Error(
                        error = errType,
                        message = errorMsg,
                        canRetry = errType != TranscriptionError.AUDIO_UNAVAILABLE,
                    )
                    stateFlow.value = errState
                    deleteFromDisk(eventId)
                    Timber.w("Server returned error for event $eventId: $errorCode")
                    Result.failure(Exception(errorMsg))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Timber.e(e, "Exception transcribing audio for event $eventId")
            val errType = when (e) {
                is java.net.SocketTimeoutException -> TranscriptionError.TIMEOUT
                is java.net.UnknownHostException -> TranscriptionError.SERVER_UNREACHABLE
                is java.io.IOException -> TranscriptionError.OFFLINE
                else -> TranscriptionError.UNKNOWN
            }
            val errorMsg = e.localizedMessage ?: "Error de red"
            stateFlow.value = VoiceTranscriptionState.Error(
                error = errType,
                message = errorMsg,
                canRetry = true,
            )
            deleteFromDisk(eventId)
            Result.failure(e)
        }
        }
    }

    override fun toggleExpanded(eventId: String) {
        val stateFlow = stateCache.computeIfAbsent(eventId) {
            MutableStateFlow(VoiceTranscriptionState.Idle)
        }
        val current = stateFlow.value
        if (current is VoiceTranscriptionState.Success) {
            stateFlow.value = current.copy(isExpanded = !current.isExpanded)
        }
    }
}

@Inject
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultVoiceTranscriptionServiceFactory(
    @ApplicationContext private val context: Context,
    private val sessionStore: SessionStore,
    private val okHttpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
) : VoiceTranscriptionServiceFactory {
    private val instances = ConcurrentHashMap<SessionId, VoiceTranscriptionService>()

    override fun get(sessionId: SessionId): VoiceTranscriptionService {
        return instances.computeIfAbsent(sessionId) {
            DefaultVoiceTranscriptionService(
                context = context,
                sessionStore = sessionStore,
                sessionId = sessionId,
                okHttpClient = okHttpClient,
                dispatchers = dispatchers,
            )
        }
    }
}

@BindingContainer
@ContributesTo(SessionScope::class)
object VoiceTranscriptionBindingContainer {
    @Provides
    fun providesVoiceTranscriptionService(
        factory: VoiceTranscriptionServiceFactory,
        sessionId: SessionId,
    ): VoiceTranscriptionService {
        return factory.get(sessionId)
    }
}
