/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications.cooldown

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.push.api.notifications.NotificationCooldownEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultNotificationCooldownEngine @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
) : NotificationCooldownEngine {

    private val cachedCooldownMinutes = AtomicInteger(0)
    @Volatile private var cachedExemptions: Set<String> = emptySet()
    private val lastAlertTimestamps = ConcurrentHashMap<String, Long>()

    init {
        appPreferencesStore.getGroupNotificationCooldownMinutesFlow()
            .distinctUntilChanged()
            .onEach { cachedCooldownMinutes.set(it) }
            .launchIn(coroutineScope)

        appPreferencesStore.getRoomCooldownExemptionsFlow()
            .distinctUntilChanged()
            .onEach { cachedExemptions = it }
            .launchIn(coroutineScope)
    }

    override fun shouldAlertForRoom(roomId: RoomId, isDm: Boolean, requestedBing: Boolean): Boolean {
        if (!requestedBing) return false
        // Cooldown only applies to group chats, DMs always alert
        if (isDm) return true

        val cooldownMinutes = cachedCooldownMinutes.get()
        if (cooldownMinutes <= 0) return true

        // Check if room is specifically exempt from cooldown
        if (cachedExemptions.contains(roomId.value)) return true

        val now = System.currentTimeMillis()
        val cooldownMs = cooldownMinutes * 60 * 1000L
        val lastAlert = lastAlertTimestamps[roomId.value] ?: 0L

        return if (now - lastAlert >= cooldownMs) {
            lastAlertTimestamps[roomId.value] = now
            true
        } else {
            false
        }
    }

    override fun resetCooldownForRoom(roomId: RoomId) {
        lastAlertTimestamps.remove(roomId.value)
    }
}
