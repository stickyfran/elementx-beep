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
import io.element.android.features.beeperbridge.api.BeeperInstagramReelResolver
import io.element.android.features.beeperbridge.api.InstagramReelMedia
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val REEL_CACHE_TTL_MS = 15 * 60 * 1000L
private const val MAX_CONCURRENT_REEL_RESOLVES = 2

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperInstagramReelResolver @Inject constructor(
    private val matrixClient: MatrixClient,
    private val sessionStore: SessionStore,
    okHttpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
) : BeeperInstagramReelResolver {
    private data class CachedReel(
        val expiresAtMs: Long,
        val media: InstagramReelMedia,
    )

    private val reelHttpClient = okHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, CachedReel>()
    private val resolveSemaphore = Semaphore(MAX_CONCURRENT_REEL_RESOLVES)
    private val inFlightMutex = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<Result<InstagramReelMedia>>>()

    override suspend fun resolveReel(url: String): Result<InstagramReelMedia> = withContext(dispatchers.io) {
        val normalizedKey = url.substringBefore("?").trimEnd('/')
        val now = System.currentTimeMillis()
        cache[normalizedKey]?.let { entry ->
            if (now < entry.expiresAtMs) {
                return@withContext Result.success(entry.media)
            }
            cache.remove(normalizedKey)
        }

        var isOwner = false
        val deferred = inFlightMutex.withLock {
            inFlight[normalizedKey] ?: CompletableDeferred<Result<InstagramReelMedia>>().also {
                inFlight[normalizedKey] = it
                isOwner = true
            }
        }
        if (!isOwner) {
            return@withContext deferred.await()
        }

        val result = try {
            resolveSemaphore.withPermit {
                fetchReel(url = url, normalizedKey = normalizedKey, now = now)
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                inFlightMutex.withLock { inFlight.remove(normalizedKey) }
            }
            deferred.cancel(cancelled)
            throw cancelled
        } catch (e: Exception) {
            Timber.w(e, "BeeperInstagramReelResolver: exception resolving %s", normalizedKey)
            Result.failure(e)
        }
        inFlightMutex.withLock { inFlight.remove(normalizedKey) }
        deferred.complete(result)
        result
    }

    private suspend fun fetchReel(
        url: String,
        normalizedKey: String,
        now: Long,
    ): Result<InstagramReelMedia> {
        val sessionData = sessionStore.getSession(matrixClient.sessionId.value)
        val baseUrl = sessionData?.homeserverUrl?.trimEnd('/') ?: "https://francomusco.duckdns.org"
        val encoded = URLEncoder.encode(url, "UTF-8")
        val requestBuilder = Request.Builder()
            .url("$baseUrl/_api/ig/reel-resolve?url=$encoded")
            .get()

        sessionData?.accessToken?.let { token ->
            requestBuilder.addHeader("Authorization", "Bearer $token")
        }

        return reelHttpClient.newCall(requestBuilder.build()).execute().use { response ->
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(bodyString).optString("error", "HTTP ${response.code}")
                }.getOrDefault("HTTP ${response.code}")
                Timber.w("BeeperInstagramReelResolver: failed to resolve reel (%s): %s", normalizedKey, errMsg)
                return@use Result.failure(Exception(errMsg))
            }

            val json = JSONObject(bodyString)
            if (!json.optBoolean("ok", false)) {
                return@use Result.failure(Exception(json.optString("error", "No se pudo resolver el Reel")))
            }

            val videoUrl = json.optString("videoUrl").takeIf { it.isNotBlank() }
                ?: return@use Result.failure(Exception("Respuesta sin videoUrl"))

            val media = InstagramReelMedia(
                shortcode = json.optString("shortcode"),
                originalUrl = url,
                videoUrl = videoUrl,
                thumbnailUrl = json.optString("thumbnailUrl").takeIf { it.isNotBlank() && it != "null" },
                author = json.optString("author").takeIf { it.isNotBlank() && it != "null" },
                width = json.optInt("width").takeIf { it > 0 },
                height = json.optInt("height").takeIf { it > 0 },
            )
            cache[normalizedKey] = CachedReel(expiresAtMs = now + REEL_CACHE_TTL_MS, media = media)
            Result.success(media)
        }
    }
}
