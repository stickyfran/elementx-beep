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
import io.element.android.features.home.impl.model.RoomListRoomSummary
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

                    val allAvatars = rooms.mapNotNull { r ->
                        val url = r.beeperData?.overrideAvatarUrl ?: r.avatarData.url
                        if (url != null) {
                            r.avatarData.copy(url = url, name = r.name ?: contact.displayName)
                        } else {
                            null
                        }
                    }.let { list ->
                        if (contact.avatarMxc != null && !list.any { it.url == contact.avatarMxc }) {
                            listOf(primaryRoom.avatarData.copy(url = contact.avatarMxc, name = contact.displayName)) + list
                        } else {
                            list
                        }
                    }.distinctBy { it.url }.toImmutableList()

                    val mergedSummary = primaryRoom.copy(
                        name = contact.displayName.ifEmpty { primaryRoom.name },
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
                    )
                    result.add(mergedSummary)
                }
            }
        }

        return result
    }
}
