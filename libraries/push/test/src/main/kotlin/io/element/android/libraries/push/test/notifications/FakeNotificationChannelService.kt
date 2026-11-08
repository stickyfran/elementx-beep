/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.test.notifications

import android.content.Context
import io.element.android.libraries.push.api.notifications.ChannelLabelData
import io.element.android.libraries.push.api.notifications.NotificationChannelConstants
import io.element.android.libraries.push.api.notifications.NotificationChannelService

class FakeNotificationChannelService(
    var directMessagesChannelIdValue: String = NotificationChannelConstants.DIRECT_MESSAGES_CHANNEL_ID_BASE,
    var groupMessagesChannelIdValue: String = NotificationChannelConstants.GROUPS_CHANNEL_ID_BASE,
) : NotificationChannelService {
    var syncedLabels: List<ChannelLabelData> = emptyList()
    var openedChannelSettingsId: String? = null

    override fun getDirectMessagesChannelId(): String = directMessagesChannelIdValue

    override fun getGroupMessagesChannelId(): String = groupMessagesChannelIdValue

    override fun getChannelIdForLabel(labelId: String): String = "${NotificationChannelConstants.LABEL_CHANNEL_PREFIX}$labelId"

    override fun syncLabelDataChannels(labels: List<ChannelLabelData>) {
        syncedLabels = labels
    }

    override fun openChannelSettings(context: Context, channelId: String) {
        openedChannelSettingsId = channelId
    }

    override fun openDirectMessagesChannelSettings(context: Context) {
        openedChannelSettingsId = directMessagesChannelIdValue
    }

    override fun openGroupMessagesChannelSettings(context: Context) {
        openedChannelSettingsId = groupMessagesChannelIdValue
    }
}
