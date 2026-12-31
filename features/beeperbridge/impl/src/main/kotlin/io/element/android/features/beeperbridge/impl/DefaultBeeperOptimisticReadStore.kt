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
import io.element.android.features.beeperbridge.api.BeeperOptimisticReadStore
import io.element.android.features.beeperbridge.api.OptimisticReadEntry
import io.element.android.features.beeperbridge.api.OptimisticReadState
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultBeeperOptimisticReadStore @Inject constructor(
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : BeeperOptimisticReadStore {
    private val _overrides = MutableStateFlow<Map<String, OptimisticReadEntry>>(emptyMap())
    override val overrides: StateFlow<Map<String, OptimisticReadEntry>> = _overrides.asStateFlow()

    private val expiryJobs = ConcurrentHashMap<String, Job>()

    override fun markAsRead(
        roomId: String,
        latestEventTimestampMs: Long?,
    ) {
        val entry = OptimisticReadEntry(
            state = OptimisticReadState.MARKED_READ,
            markedAtMs = System.currentTimeMillis(),
            latestEventTimestampMs = latestEventTimestampMs,
        )
        _overrides.update { it + (roomId to entry) }
        scheduleExpiry(roomId, entry.markedAtMs)
    }

    override fun markAsUnread(
        roomId: String,
        latestEventTimestampMs: Long?,
    ) {
        val entry = OptimisticReadEntry(
            state = OptimisticReadState.MARKED_UNREAD,
            markedAtMs = System.currentTimeMillis(),
            latestEventTimestampMs = latestEventTimestampMs,
        )
        _overrides.update { it + (roomId to entry) }
        scheduleExpiry(roomId, entry.markedAtMs)
    }

    override fun reconcile(
        roomId: String,
        backendHasNewContent: Boolean,
        backendLatestEventTimestampMs: Long?,
    ) {
        val entry = _overrides.value[roomId] ?: return
        val shouldClear = when (entry.state) {
            OptimisticReadState.MARKED_READ -> {
                val markedLatestTimestampMs = entry.latestEventTimestampMs
                val hasNewerMessage = markedLatestTimestampMs != null &&
                    backendLatestEventTimestampMs != null &&
                    backendLatestEventTimestampMs > markedLatestTimestampMs
                !backendHasNewContent || hasNewerMessage
            }
            OptimisticReadState.MARKED_UNREAD -> backendHasNewContent
        }
        if (shouldClear) {
            clearIfSameTimestamp(roomId, entry.markedAtMs)
        }
    }

    override fun clear(roomId: String) {
        expiryJobs.remove(roomId)?.cancel()
        _overrides.update { current ->
            if (roomId in current) current - roomId else current
        }
    }

    private fun scheduleExpiry(roomId: String, markedAtMs: Long) {
        expiryJobs.remove(roomId)?.cancel()
        expiryJobs[roomId] = sessionCoroutineScope.launch {
            delay(OPTIMISTIC_ENTRY_TTL_MS)
            clearIfSameTimestamp(roomId, markedAtMs)
        }
    }

    private fun clearIfSameTimestamp(roomId: String, markedAtMs: Long) {
        var cleared = false
        _overrides.update { current ->
            val existing = current[roomId]
            if (existing != null && existing.markedAtMs == markedAtMs) {
                cleared = true
                current - roomId
            } else {
                current
            }
        }
        if (cleared) {
            expiryJobs.remove(roomId)
        }
    }
}

private const val OPTIMISTIC_ENTRY_TTL_MS = 15_000L
