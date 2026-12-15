/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperRoomData
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.beeperbridge.test.FakeBeeperBridgeService
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import org.junit.Test

class MergedRoomsCollapserTest {

    private val fakeBridgeService = FakeBeeperBridgeService()
    private val collapser = MergedRoomsCollapser(fakeBridgeService)

    @Test
    fun `collapse - empty merged contacts returns original list`() {
        val rooms = listOf(
            aRoomListRoomSummary(id = "!room1:server", name = "Room 1"),
            aRoomListRoomSummary(id = "!room2:server", name = "Room 2"),
        )
        val result = collapser.collapse(rooms, emptyMap())
        assertThat(result).isEqualTo(rooms)
    }

    @Test
    fun `collapse - merges sibling rooms and aggregates unread counts`() {
        val contact = MergedContact(
            id = "c1",
            displayName = "Juan Pérez",
            roomIds = listOf("!room1:server", "!room2:server"),
            createdAt = 1000L,
        )

        val room1 = aRoomListRoomSummary(
            id = "!room1:server",
            name = "Juan (WhatsApp)",
            numberOfUnreadMessages = 2,
            numberOfUnreadNotifications = 1,
            latestEventTimestamp = 2000L,
            beeperData = BeeperRoomData(network = BeeperNetwork.WHATSAPP),
        )
        val room2 = aRoomListRoomSummary(
            id = "!room2:server",
            name = "Juan (Instagram)",
            numberOfUnreadMessages = 3,
            numberOfUnreadNotifications = 0,
            latestEventTimestamp = 1500L,
            beeperData = BeeperRoomData(network = BeeperNetwork.INSTAGRAM),
        )

        val result = collapser.collapse(listOf(room1, room2), mapOf(contact.id to contact))
        assertThat(result).hasSize(1)
        val merged = result.first()
        assertThat(merged.id).isEqualTo("!room1:server")
        assertThat(merged.name).isEqualTo("Juan Pérez (Juan)")
        assertThat(merged.numberOfUnreadMessages).isEqualTo(5)
        assertThat(merged.numberOfUnreadNotifications).isEqualTo(1)
        assertThat(merged.siblingRoomIds).containsExactly("!room2:server")
        assertThat(merged.mergedNetworks).containsExactly(BeeperNetwork.WHATSAPP, BeeperNetwork.INSTAGRAM)
        assertThat(merged.siblingAvatars).hasSize(2)
    }

    @Test
    fun `collapse - collects up to 2 channel previews for unified view`() {
        val contact = MergedContact(
            id = "c2",
            displayName = "Lucía",
            roomIds = listOf("!wa:server", "!ig:server"),
            createdAt = 1000L,
        )

        val waRoom = aRoomListRoomSummary(
            id = "!wa:server",
            name = "Lucía",
            latestEvent = LatestEvent.Synced("Nos vemos a las 8"),
            latestEventTimestamp = 3000L,
            beeperData = BeeperRoomData(network = BeeperNetwork.WHATSAPP),
        )
        val igRoom = aRoomListRoomSummary(
            id = "!ig:server",
            name = "@lucia.ok",
            latestEvent = LatestEvent.Synced("Te mandé el reel"),
            latestEventTimestamp = 2500L,
            beeperData = BeeperRoomData(network = BeeperNetwork.INSTAGRAM),
        )

        val result = collapser.collapse(listOf(waRoom, igRoom), mapOf(contact.id to contact))
        assertThat(result).hasSize(1)
        val merged = result.first()
        assertThat(merged.mergedChannelPreviews).hasSize(2)
        assertThat(merged.mergedChannelPreviews.map { it.network }).containsExactly(
            BeeperNetwork.WHATSAPP,
            BeeperNetwork.INSTAGRAM,
        ).inOrder()
    }

    @Test
    fun `collapse - preserves all unified account avatars even with identical avatar URL`() {
        val contact = MergedContact(
            id = "c3",
            displayName = "Sofía",
            roomIds = listOf("!wa1:server", "!wa2:server", "!ig1:server"),
            createdAt = 1000L,
        )
        val sharedAvatar = AvatarData(id = "shared", name = "Sofía", url = "mxc://same/avatar", size = AvatarSize.RoomListItem)
        val rooms = listOf(
            aRoomListRoomSummary(
                id = "!wa1:server",
                name = "Sofía WA 1",
                avatarData = sharedAvatar,
                latestEventTimestamp = 3000L,
                beeperData = BeeperRoomData(network = BeeperNetwork.WHATSAPP),
            ),
            aRoomListRoomSummary(
                id = "!wa2:server",
                name = "Sofía WA 2",
                avatarData = sharedAvatar,
                latestEventTimestamp = 2000L,
                beeperData = BeeperRoomData(network = BeeperNetwork.WHATSAPP),
            ),
            aRoomListRoomSummary(
                id = "!ig1:server",
                name = "@sofia",
                avatarData = sharedAvatar,
                latestEventTimestamp = 1000L,
                beeperData = BeeperRoomData(network = BeeperNetwork.INSTAGRAM),
            ),
        )

        val result = collapser.collapse(rooms, mapOf(contact.id to contact))
        assertThat(result).hasSize(1)
        val merged = result.first()
        assertThat(merged.unifiedAccountAvatars.map { it.roomId.value }).containsExactly(
            "!wa1:server",
            "!wa2:server",
            "!ig1:server",
        ).inOrder()
        assertThat(merged.unifiedAccountAvatars.map { it.network }).containsExactly(
            BeeperNetwork.WHATSAPP,
            BeeperNetwork.WHATSAPP,
            BeeperNetwork.INSTAGRAM,
        ).inOrder()
        assertThat(merged.siblingAvatars).hasSize(3)
    }

    @Test
    fun `collapse - prioritizes room with unread messages as primary even if older`() {
        val contact = MergedContact(
            id = "c1",
            displayName = "María",
            roomIds = listOf("!room1:server", "!room2:server"),
            createdAt = 1000L,
        )

        val room1 = aRoomListRoomSummary(
            id = "!room1:server",
            name = "María WA",
            numberOfUnreadMessages = 0,
            latestEventTimestamp = 5000L,
        )
        val room2 = aRoomListRoomSummary(
            id = "!room2:server",
            name = "María IG",
            numberOfUnreadMessages = 1,
            latestEventTimestamp = 1000L,
        )

        val result = collapser.collapse(listOf(room1, room2), mapOf(contact.id to contact))
        assertThat(result).hasSize(1)
        assertThat(result.first().id).isEqualTo("!room2:server")
    }

    @Test
    fun `collapse - keeps non-merged rooms intact`() {
        val contact = MergedContact(
            id = "c1",
            displayName = "Merged",
            roomIds = listOf("!room1:server", "!room2:server"),
            createdAt = 1000L,
        )

        val room1 = aRoomListRoomSummary(id = "!room1:server", name = "R1")
        val room2 = aRoomListRoomSummary(id = "!room2:server", name = "R2")
        val room3 = aRoomListRoomSummary(id = "!room3:server", name = "Standalone")

        val result = collapser.collapse(listOf(room1, room3, room2), mapOf(contact.id to contact))
        assertThat(result).hasSize(2)
        assertThat(result.map { it.id }).containsExactly("!room1:server", "!room3:server")
    }
}
