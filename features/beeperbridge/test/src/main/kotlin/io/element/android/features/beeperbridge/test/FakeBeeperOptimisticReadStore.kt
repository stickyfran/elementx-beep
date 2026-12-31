/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.test

import io.element.android.features.beeperbridge.api.BeeperOptimisticReadStore
import io.element.android.features.beeperbridge.api.OptimisticReadEntry
import io.element.android.features.beeperbridge.api.OptimisticReadState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeBeeperOptimisticReadStore : BeeperOptimisticReadStore {
    private val _overrides = MutableStateFlow<Map<String, OptimisticReadEntry>>(emptyMap())
    override val overrides: StateFlow<Map<String, OptimisticReadEntry>> = _overrides.asStateFlow()

    val markedReadRoomIds = mutableListOf<String>()
    val markedUnreadRoomIds = mutableListOf<String>()

    override fun markAsRead(roomId: String, latestEventTimestampMs: Long?) {
        markedReadRoomIds += roomId
        _overrides.update {
            it + (roomId to OptimisticReadEntry(OptimisticReadState.MARKED_READ, 1L, latestEventTimestampMs))
        }
    }

    override fun markAsUnread(roomId: String, latestEventTimestampMs: Long?) {
        markedUnreadRoomIds += roomId
        _overrides.update {
            it + (roomId to OptimisticReadEntry(OptimisticReadState.MARKED_UNREAD, 1L, latestEventTimestampMs))
        }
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
        if (shouldClear) clear(roomId)
    }

    override fun clear(roomId: String) {
        _overrides.update { current -> current - roomId }
    }
}
