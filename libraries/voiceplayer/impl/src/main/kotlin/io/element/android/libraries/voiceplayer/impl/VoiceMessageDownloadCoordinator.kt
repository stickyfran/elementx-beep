/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voiceplayer.impl

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.mapCatchingExceptions
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

@SingleIn(RoomScope::class)
@Inject
class VoiceMessageDownloadCoordinator(
    private val matrixMediaLoader: MatrixMediaLoader,
) {
    private val mutex = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<Result<File>>>()
    private val prefetchSemaphore = Semaphore(MAX_CONCURRENT_PREFETCHES)

    suspend fun getOrDownload(
        dest: File,
        mediaSource: MediaSource,
        mimeType: String?,
        filename: String?,
        isPrefetch: Boolean,
    ): Result<File> {
        if (dest.exists()) return Result.success(dest)

        val key = dest.path
        var isOwner = false
        val deferred = mutex.withLock {
            inFlight[key] ?: CompletableDeferred<Result<File>>().also {
                inFlight[key] = it
                isOwner = true
            }
        }
        if (!isOwner) {
            return deferred.await()
        }

        val result = try {
            if (isPrefetch) {
                prefetchSemaphore.withPermit {
                    downloadAndPersist(dest, mediaSource, mimeType, filename)
                }
            } else {
                downloadAndPersist(dest, mediaSource, mimeType, filename)
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                mutex.withLock { inFlight.remove(key) }
            }
            deferred.cancel(cancelled)
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
        mutex.withLock { inFlight.remove(key) }
        deferred.complete(result)
        return result
    }

    private suspend fun downloadAndPersist(
        dest: File,
        mediaSource: MediaSource,
        mimeType: String?,
        filename: String?,
    ): Result<File> {
        if (dest.exists()) return Result.success(dest)
        return matrixMediaLoader.downloadMediaFile(
            source = mediaSource,
            mimeType = mimeType,
            filename = filename,
        ).mapCatchingExceptions {
            it.use { mediaFile ->
                dest.parentFile?.mkdirs()
                if (mediaFile.persist(dest.path) || dest.exists()) {
                    dest
                } else {
                    error("Failed to move file to cache.")
                }
            }
        }
    }
}

private const val MAX_CONCURRENT_PREFETCHES = 2
