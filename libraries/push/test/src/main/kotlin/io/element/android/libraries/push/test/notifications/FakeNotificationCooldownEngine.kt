/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.test.notifications

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.push.api.notifications.NotificationCooldownEngine

class FakeNotificationCooldownEngine(
    var shouldAlertResult: Boolean = true,
) : NotificationCooldownEngine {
    override fun shouldAlertForRoom(roomId: RoomId, isDm: Boolean, requestedBing: Boolean): Boolean =
        if (!requestedBing) false else shouldAlertResult

    override fun resetCooldownForRoom(roomId: RoomId) = Unit
}
