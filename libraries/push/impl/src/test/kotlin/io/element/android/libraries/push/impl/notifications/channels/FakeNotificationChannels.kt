/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications.channels

import android.content.Context
import io.element.android.features.beeperbridge.api.BeeperLabel
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.NotificationSound
import io.element.android.libraries.push.api.notifications.ChannelLabelData
import io.element.android.libraries.push.api.notifications.NotificationChannelConstants
import io.element.android.tests.testutils.lambda.lambdaError

class FakeNotificationChannels(
    var channelForIncomingCall: (ring: Boolean) -> String = { _ -> "" },
    var channelIdForMessage: (sessionId: SessionId, noisy: Boolean) -> String = { _, _ -> "" },
    var channelIdForRoomLambda: (sessionId: SessionId, roomId: RoomId, isDm: Boolean, noisy: Boolean) -> String = { _, _, _, _ -> "" },
    var channelIdForTest: () -> String = { "" },
    var recreateNoisyChannelLambda: (sound: NotificationSound, version: Int) -> Unit = { _, _ -> lambdaError() },
    var recreateRingingCallChannelLambda: (sound: NotificationSound, version: Int) -> Unit = { _, _ -> lambdaError() },
    var readNoisyChannelSoundLambda: () -> NotificationSound? = { null },
    var readRingingCallChannelSoundLambda: () -> NotificationSound? = { null },
) : NotificationChannels {
    var syncedLabels: List<BeeperLabel> = emptyList()
    var syncedLabelData: List<ChannelLabelData> = emptyList()
    var openedChannelSettingsId: String? = null

    override fun getChannelForIncomingCall(ring: Boolean): String {
        return channelForIncomingCall(ring)
    }

    override fun getChannelIdForMessage(sessionId: SessionId, noisy: Boolean): String {
        return channelIdForMessage(sessionId, noisy)
    }

    override fun getChannelIdForRoom(sessionId: SessionId, roomId: RoomId, isDm: Boolean, noisy: Boolean): String {
        return channelIdForRoomLambda(sessionId, roomId, isDm, noisy).ifEmpty {
            channelIdForMessage(sessionId, noisy)
        }
    }

    override fun getChannelIdForTest(): String {
        return channelIdForTest()
    }

    override fun getDirectMessagesChannelId(): String = NotificationChannelConstants.DIRECT_MESSAGES_CHANNEL_ID_BASE

    override fun getGroupMessagesChannelId(): String = NotificationChannelConstants.GROUPS_CHANNEL_ID_BASE

    override fun getChannelIdForLabel(labelId: String): String = "${NotificationChannelConstants.LABEL_CHANNEL_PREFIX}$labelId"

    override fun syncLabelChannels(labels: List<BeeperLabel>) {
        syncedLabels = labels
    }

    override fun syncLabelDataChannels(labels: List<ChannelLabelData>) {
        syncedLabelData = labels
    }

    override fun openChannelSettings(context: Context, channelId: String) {
        openedChannelSettingsId = channelId
    }

    override fun openDirectMessagesChannelSettings(context: Context) {
        openedChannelSettingsId = getDirectMessagesChannelId()
    }

    override fun openGroupMessagesChannelSettings(context: Context) {
        openedChannelSettingsId = getGroupMessagesChannelId()
    }

    override fun recreateNoisyChannel(sound: NotificationSound, version: Int) {
        recreateNoisyChannelLambda(sound, version)
    }

    override fun recreateRingingCallChannel(sound: NotificationSound, version: Int) {
        recreateRingingCallChannelLambda(sound, version)
    }

    override suspend fun readNoisyChannelSound(): NotificationSound? = readNoisyChannelSoundLambda()

    override suspend fun readRingingCallChannelSound(): NotificationSound? = readRingingCallChannelSoundLambda()
}
