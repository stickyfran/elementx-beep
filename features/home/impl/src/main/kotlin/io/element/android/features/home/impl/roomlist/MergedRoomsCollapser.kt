/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import dev.zacsweers.metro.Inject
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.home.impl.model.MergedChannelPreview
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.UnifiedAccountAvatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.toImmutableList

@Inject
class MergedRoomsCollapser(
    private val beeperBridgeService: BeeperBridgeService,
) {
    fun collapse(
        rooms: List<RoomListRoomSummary>,
        mergedContacts: Map<String, MergedContact>,
    ): List<RoomListRoomSummary> {
        if (mergedContacts.isEmpty()) return rooms

        val roomIdToContact = mutableMapOf<String, MergedContact>()
        for (contact in mergedContacts.values) {
            for (roomId in contact.roomIds) {
                roomIdToContact[roomId] = contact
            }
        }

        val roomsById = rooms.associateBy { it.id }
        val processedContacts = mutableSetOf<String>()
        val roomOrder = rooms.withIndex().associate { it.value.id to it.index }
        val result = mutableListOf<RoomListRoomSummary>()

        for (room in rooms) {
            val contact = roomIdToContact[room.id]
            if (contact == null) {
                result.add(room)
            } else {
                if (processedContacts.add(contact.id)) {
                    val siblingRooms = contact.roomIds.mapNotNull { roomsById[it] }
                    // Prioritize sibling rooms with unread notifications/messages, then by recency (latest timestamp)
                    val primaryRoom = siblingRooms.maxWithOrNull(
                        compareBy<RoomListRoomSummary> {
                            it.isHighlighted || it.numberOfUnreadNotifications > 0 || it.numberOfUnreadMessages > 0 || it.isMarkedUnread
                        }.thenBy {
                            it.latestEventTimestamp ?: 0L
                        }.thenBy {
                            -(roomOrder[it.id] ?: Int.MAX_VALUE)
                        }
                    ) ?: room

                    val totalUnreadMessages = siblingRooms.sumOf { it.numberOfUnreadMessages }
                    val totalUnreadMentions = siblingRooms.sumOf { it.numberOfUnreadMentions }
                    val totalUnreadNotifications = siblingRooms.sumOf { it.numberOfUnreadNotifications }
                    val hasMarkedUnread = siblingRooms.any { it.isMarkedUnread }

                    val activeNet = primaryRoom.beeperData?.network ?: beeperBridgeService.getNetworkForRoom(primaryRoom.id)
                    val unreadNets = siblingRooms.filter { it.numberOfUnreadMessages > 0 || it.isMarkedUnread }
                        .mapNotNull { it.beeperData?.network ?: beeperBridgeService.getNetworkForRoom(it.id) }
                        .distinct()
                        .toImmutableList()

                    val allNetworks = contact.roomIds.mapNotNull { siblingId ->
                        beeperBridgeService.getNetworkForRoom(siblingId)
                            ?: siblingRooms.find { it.id == siblingId }?.beeperData?.network
                    }.distinct()

                    val sortedAllNetworks = if (activeNet != null && allNetworks.contains(activeNet)) {
                        (listOf(activeNet) + (allNetworks - activeNet)).toImmutableList()
                    } else {
                        allNetworks.toImmutableList()
                    }

                    val avatarData = if (contact.avatarMxc != null) {
                        primaryRoom.avatarData.copy(url = contact.avatarMxc, name = contact.displayName.ifEmpty { primaryRoom.name })
                    } else if (contact.displayName.isNotEmpty()) {
                        primaryRoom.avatarData.copy(name = contact.displayName)
                    } else {
                        primaryRoom.avatarData
                    }

                    val accountAvatars = contact.roomIds.distinct().map { roomIdStr ->
                        val sibling = roomsById[roomIdStr]
                        val bridgeData = beeperBridgeService.getRoomData(roomIdStr)
                        val net = sibling?.beeperData?.network
                            ?: bridgeData?.network
                            ?: beeperBridgeService.getNetworkForRoom(roomIdStr)
                        val avatarUrl = bridgeData?.overrideAvatarUrl ?: sibling?.avatarData?.url ?: contact.avatarMxc
                        val displayName = sibling?.name
                            ?: bridgeData?.overrideDisplayName
                            ?: contact.displayName.ifEmpty { net?.displayName }
                        val itemAvatarData = if (sibling != null) {
                            sibling.avatarData.copy(
                                url = avatarUrl,
                                name = displayName,
                            )
                        } else {
                            AvatarData(
                                id = roomIdStr,
                                name = displayName,
                                url = avatarUrl,
                                size = AvatarSize.RoomListItem,
                            )
                        }
                        UnifiedAccountAvatar(
                            roomId = sibling?.roomId ?: RoomId(roomIdStr),
                            network = net,
                            avatarData = itemAvatarData,
                            hasUnread = sibling?.hasNewContent == true,
                        )
                    }.toImmutableList()

                    val allAvatars = accountAvatars.map { it.avatarData }.toImmutableList()

                    val mergedPreviews = siblingRooms
                        .sortedWith(
                            compareByDescending<RoomListRoomSummary> { !it.latestEvent.content().isNullOrBlank() }
                                .thenByDescending { it.hasNewContent }
                                .thenByDescending { it.latestEventTimestamp ?: 0L }
                        )
                        .take(2)
                        .map { sibling ->
                            val net = sibling.beeperData?.network ?: beeperBridgeService.getNetworkForRoom(sibling.id)
                            val siblingUrl = sibling.beeperData?.overrideAvatarUrl ?: sibling.avatarData.url
                            MergedChannelPreview(
                                roomId = sibling.roomId,
                                network = net,
                                avatarData = sibling.avatarData.copy(
                                    url = siblingUrl,
                                    name = sibling.name ?: contact.displayName.ifEmpty { null },
                                ),
                                lastMessage = sibling.latestEvent.content(),
                                timestamp = sibling.timestamp,
                                hasUnread = sibling.hasNewContent,
                            )
                        }
                        .toImmutableList()

                    val resolvedMergedName = if (contact.displayName.isNotBlank()) {
                        io.element.android.features.beeperbridge.api.DisplayNameSanitizer.formatWithNetworkAlias(
                            primaryName = contact.displayName,
                            networkOriginalName = primaryRoom.name,
                        )
                    } else {
                        primaryRoom.name
                    }

                    val mergedSummary = primaryRoom.copy(
                        name = resolvedMergedName,
                        avatarData = avatarData,
                        numberOfUnreadMessages = totalUnreadMessages,
                        numberOfUnreadMentions = totalUnreadMentions,
                        numberOfUnreadNotifications = totalUnreadNotifications,
                        isMarkedUnread = hasMarkedUnread,
                        mergedContact = contact,
                        siblingRoomIds = contact.roomIds.filter { it != primaryRoom.id }.toImmutableList(),
                        siblingAvatars = allAvatars,
                        mergedNetworks = sortedAllNetworks,
                        activeNetwork = activeNet,
                        unreadNetworks = unreadNets,
                        mergedChannelPreviews = mergedPreviews,
                        unifiedAccountAvatars = accountAvatars,
                    )
                    result.add(mergedSummary)
                }
            }
        }

        return result
    }
}
