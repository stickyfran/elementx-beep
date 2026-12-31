/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class OptimisticReadState {
    MARKED_READ,
    MARKED_UNREAD,
}

data class OptimisticReadEntry(
    val state: OptimisticReadState,
    val markedAtMs: Long,
    val latestEventTimestampMs: Long? = null,
)

/**
 * Shared in-memory store holding optimistic read/unread overrides so room list
 * and timeline stay synchronized immediately while Matrix network calls finish.
 */
interface BeeperOptimisticReadStore {
    val overrides: StateFlow<Map<String, OptimisticReadEntry>>

    fun markAsRead(
        roomId: String,
        latestEventTimestampMs: Long? = null,
    )

    fun markAsUnread(
        roomId: String,
        latestEventTimestampMs: Long? = null,
    )

    fun reconcile(
        roomId: String,
        backendHasNewContent: Boolean,
        backendLatestEventTimestampMs: Long?,
    )

    fun clear(roomId: String)
}

object NoopBeeperOptimisticReadStore : BeeperOptimisticReadStore {
    override val overrides: StateFlow<Map<String, OptimisticReadEntry>> = MutableStateFlow(emptyMap())

    override fun markAsRead(roomId: String, latestEventTimestampMs: Long?) = Unit

    override fun markAsUnread(roomId: String, latestEventTimestampMs: Long?) = Unit

    override fun reconcile(
        roomId: String,
        backendHasNewContent: Boolean,
        backendLatestEventTimestampMs: Long?,
    ) = Unit

    override fun clear(roomId: String) = Unit
}
