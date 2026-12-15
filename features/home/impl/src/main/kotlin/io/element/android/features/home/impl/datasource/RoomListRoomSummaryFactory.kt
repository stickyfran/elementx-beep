/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperRoomData
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.libraries.core.extensions.orEmpty
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.matrix.api.room.CallIntentConsensus
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.ui.model.dmUserStatus
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.model.toInviteSender
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope

@Inject
class RoomListRoomSummaryFactory(
    private val dateFormatter: DateFormatter,
    private val roomLatestEventFormatter: RoomLatestEventFormatter,
    private val beeperBridgeService: BeeperBridgeService,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) {
    fun create(roomSummary: RoomSummary): RoomListRoomSummary {
        val roomInfo = roomSummary.info
        var beeperData = beeperBridgeService.getRoomData(roomSummary.roomId.value)

        if (beeperData == null) {
            val quickNetwork = roomInfo.heroes.firstNotNullOfOrNull { hero ->
                beeperBridgeService.getNetworkForRoom(hero.userId.value)
            } ?: beeperBridgeService.getNetworkForRoom(roomSummary.roomId.value)
              ?: roomInfo.canonicalAlias?.let { beeperBridgeService.getNetworkForRoom(it.value) }

            if (quickNetwork != null && quickNetwork != BeeperNetwork.UNKNOWN) {
                val resolvedData = BeeperRoomData(
                    network = quickNetwork,
                    isFakeDm = beeperBridgeService.isFakeDm(roomSummary.roomId.value),
                    networkKey = quickNetwork.name.lowercase(),
                    fromCache = true,
                )
                beeperBridgeService.setRoomData(roomSummary.roomId.value, resolvedData)
                beeperData = resolvedData
            }
        }

        val rawName = beeperData?.overrideDisplayName?.takeIf { it.isNotBlank() }
            ?: roomInfo.name?.takeIf { it.isNotBlank() }
            ?: roomInfo.rawName?.takeIf { it.isNotBlank() }
            ?: "Empty Room"
        val nameOverride = DisplayNameSanitizer.sanitize(rawName).ifEmpty { rawName }

        var avatarData = roomInfo.getAvatarData(size = AvatarSize.RoomListItem)
        if (beeperData?.overrideAvatarUrl != null) {
            avatarData = avatarData.copy(url = beeperData.overrideAvatarUrl, name = nameOverride)
        } else if (nameOverride != roomInfo.name) {
            avatarData = avatarData.copy(name = nameOverride)
        }

        if (beeperData != null &&
            ((beeperData.overrideAvatarUrl.isNullOrBlank() && !roomInfo.avatarUrl.isNullOrBlank()) ||
                (beeperData.overrideDisplayName.isNullOrBlank() && !roomInfo.name.isNullOrBlank()))
        ) {
            val enriched = beeperData.copy(
                overrideAvatarUrl = beeperData.overrideAvatarUrl ?: roomInfo.avatarUrl,
                overrideDisplayName = beeperData.overrideDisplayName ?: nameOverride.takeIf { it != "Empty Room" },
            )
            beeperBridgeService.setRoomData(roomSummary.roomId.value, enriched)
            beeperData = enriched
        }

        return RoomListRoomSummary(
            id = roomSummary.roomId.value,
            roomId = roomSummary.roomId,
            name = nameOverride,
            numberOfUnreadMessages = roomInfo.numUnreadMessages,
            numberOfUnreadMentions = roomInfo.numUnreadMentions,
            numberOfUnreadNotifications = roomInfo.numUnreadNotifications,
            isMarkedUnread = roomInfo.isMarkedUnread,
            timestamp = dateFormatter.format(
                timestamp = roomSummary.latestEventTimestamp,
                mode = DateFormatterMode.TimeOrDate,
                useRelative = true,
            ),
            latestEventTimestamp = roomSummary.latestEventTimestamp,
            latestEvent = computeLatestEvent(roomSummary.latestEvent, roomInfo.hasOnlyTwoMembers()),
            avatarData = avatarData,
            userDefinedNotificationMode = roomInfo.userDefinedNotificationMode,
            hasRoomCall = roomInfo.hasRoomCall,
            activeCallIntent = when (val consensus = roomInfo.activeCallIntentConsensus) {
                is CallIntentConsensus.Full -> consensus.callIntent
                is CallIntentConsensus.Partial -> consensus.callIntent
                CallIntentConsensus.None -> null
            },
            isDirect = roomInfo.isDirect || beeperData?.isFakeDm == true,
            isFavorite = roomInfo.isFavorite,
            inviteSender = roomInfo.inviter?.toInviteSender(),
            isDm = roomInfo.isDm,
            canonicalAlias = roomInfo.canonicalAlias,
            displayType = when (roomInfo.currentUserMembership) {
                CurrentUserMembership.INVITED -> {
                    RoomSummaryDisplayType.INVITE
                }
                CurrentUserMembership.KNOCKED -> {
                    RoomSummaryDisplayType.KNOCKED
                }
                CurrentUserMembership.JOINED,
                CurrentUserMembership.LEFT,
                CurrentUserMembership.BANNED -> {
                    RoomSummaryDisplayType.ROOM
                }
            },
            heroes = roomInfo.heroes.map { user ->
                user.getAvatarData(size = AvatarSize.RoomListItem)
            }.toImmutableList(),
            isTombstoned = roomInfo.successorRoom != null,
            isSpace = roomInfo.isSpace,
            dmUserStatus = roomInfo.dmUserStatus(),
            beeperData = beeperData,
        )
    }

    private fun RoomInfo.hasOnlyTwoMembers(): Boolean {
        return isDm || activeMembersCount <= 2
    }

    private fun computeLatestEvent(latestEvent: LatestEventValue, dm: Boolean): LatestEvent {
        return when (latestEvent) {
            is LatestEventValue.None -> {
                LatestEvent.None
            }
            is LatestEventValue.Local -> {
                if (latestEvent.isSending) {
                    val content = roomLatestEventFormatter.format(latestEvent, dm).orEmpty()
                    LatestEvent.Sending(
                        content = content,
                    )
                } else {
                    LatestEvent.Error
                }
            }
            is LatestEventValue.Remote -> {
                val content = roomLatestEventFormatter.format(latestEvent, dm).orEmpty()
                LatestEvent.Synced(
                    content = content,
                )
            }
            is LatestEventValue.RoomInvite -> LatestEvent.None
        }
    }
}
