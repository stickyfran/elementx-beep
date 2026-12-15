/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2022-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.model

import androidx.compose.runtime.Immutable
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperRoomData
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.invite.api.InviteData
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.user.DisplayedStatus
import io.element.android.libraries.matrix.ui.model.InviteSender
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class RoomListRoomSummary(
    val id: String,
    val displayType: RoomSummaryDisplayType,
    val roomId: RoomId,
    val name: String?,
    val canonicalAlias: RoomAlias?,
    val numberOfUnreadMessages: Long,
    val numberOfUnreadMentions: Long,
    val numberOfUnreadNotifications: Long,
    val isMarkedUnread: Boolean,
    val timestamp: String?,
    val latestEventTimestamp: Long? = null,
    val latestEvent: LatestEvent,
    val avatarData: AvatarData,
    val userDefinedNotificationMode: RoomNotificationMode?,
    val hasRoomCall: Boolean,
    val activeCallIntent: CallIntent?,
    val isDirect: Boolean,
    val isDm: Boolean,
    val isFavorite: Boolean,
    val inviteSender: InviteSender?,
    val isTombstoned: Boolean,
    val heroes: ImmutableList<AvatarData>,
    val isSpace: Boolean,
    val dmUserStatus: DisplayedStatus?,
    val beeperData: BeeperRoomData? = null,
    val mergedContact: MergedContact? = null,
    val siblingRoomIds: ImmutableList<String> = persistentListOf(),
    val siblingAvatars: ImmutableList<AvatarData> = persistentListOf(),
    val mergedNetworks: ImmutableList<BeeperNetwork> = persistentListOf(),
    val activeNetwork: BeeperNetwork? = null,
    val unreadNetworks: ImmutableList<BeeperNetwork> = persistentListOf(),
    val mergedChannelPreviews: ImmutableList<MergedChannelPreview> = persistentListOf(),
    val unifiedAccountAvatars: ImmutableList<UnifiedAccountAvatar> = persistentListOf(),
) {
    val isHighlighted = userDefinedNotificationMode != RoomNotificationMode.MUTE &&
        (numberOfUnreadNotifications > 0 || numberOfUnreadMentions > 0) ||
        isMarkedUnread

    val hasNewContent = numberOfUnreadMessages > 0 ||
        numberOfUnreadMentions > 0 ||
        numberOfUnreadNotifications > 0 ||
        isMarkedUnread

    fun toInviteData() = InviteData(
        roomId = roomId,
        roomName = name ?: roomId.value,
        isDm = isDm,
    )
}

@Immutable
data class MergedChannelPreview(
    val roomId: RoomId,
    val network: BeeperNetwork?,
    val avatarData: AvatarData,
    val lastMessage: CharSequence?,
    val timestamp: String?,
    val hasUnread: Boolean,
)

@Immutable
data class UnifiedAccountAvatar(
    val roomId: RoomId,
    val network: BeeperNetwork?,
    val avatarData: AvatarData,
    val hasUnread: Boolean,
)
