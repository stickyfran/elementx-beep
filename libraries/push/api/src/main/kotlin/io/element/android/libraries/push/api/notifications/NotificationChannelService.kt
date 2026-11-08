/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.api.notifications

import android.content.Context

data class ChannelLabelData(
    val id: String,
    val title: String,
    val emoji: String? = null,
    val roomIds: List<String> = emptyList(),
)

interface NotificationChannelService {
    fun getDirectMessagesChannelId(): String
    fun getGroupMessagesChannelId(): String
    fun getChannelIdForLabel(labelId: String): String
    fun syncLabelDataChannels(labels: List<ChannelLabelData>)
    fun openChannelSettings(context: Context, channelId: String)
    fun openDirectMessagesChannelSettings(context: Context)
    fun openGroupMessagesChannelSettings(context: Context)
}

object NotificationChannelConstants {
    const val DIRECT_MESSAGES_CHANNEL_ID_BASE = "DEFAULT_NOISY_NOTIFICATION_CHANNEL_ID_V2"
    const val GROUPS_CHANNEL_ID_BASE = "DEFAULT_GROUPS_NOTIFICATION_CHANNEL_ID_V2"
    const val SILENT_CHANNEL_ID = "DEFAULT_SILENT_NOTIFICATION_CHANNEL_ID_V2"
    const val CALL_NOTIFICATION_CHANNEL_ID = "CALL_NOTIFICATION_CHANNEL_ID_V3"
    const val RINGING_CALL_NOTIFICATION_CHANNEL_ID_BASE = "RINGING_CALL_NOTIFICATION_CHANNEL_ID"
    const val LABEL_CHANNEL_PREFIX = "LABEL_CHANNEL_"
    const val CHANNEL_GROUP_GENERAL = "beeper_general_group"
    const val CHANNEL_GROUP_LABELS = "beeper_labels_group"
}
