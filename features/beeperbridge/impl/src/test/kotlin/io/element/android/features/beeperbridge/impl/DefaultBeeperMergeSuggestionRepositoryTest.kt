/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.BeeperRoomData
import io.element.android.features.beeperbridge.api.MergeSuggestionReason
import io.element.android.features.beeperbridge.test.FakeBeeperBridgeService
import io.element.android.features.beeperbridge.test.FakeBeeperContactResolver
import io.element.android.features.beeperbridge.test.FakeBeeperMergeRepository
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultBeeperMergeSuggestionRepositoryTest {

    @Test
    fun `getSuggestionForRoom returns suggestion when contact phone matches and dismissal works`() = runTest {
        val client = FakeMatrixClient()
        val bridgeService = FakeBeeperBridgeService()
        val mergeRepo = FakeBeeperMergeRepository()
        val contactResolver = FakeBeeperContactResolver()
        val scorer = MergeCandidateScorer()
        val dataStoreFactory = FakePreferenceDataStoreFactory()

        val r1 = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomId = RoomId("!wa1:server"),
                initialRoomInfo = aRoomInfo(id = RoomId("!wa1:server"), name = "Juan WA"),
            )
        )
        client.givenGetRoomResult(RoomId("!wa1:server"), r1)

        bridgeService.setRoomData(
            "!wa1:server",
            BeeperRoomData(
                network = BeeperNetwork.WHATSAPP,
                realContactMxid = "@whatsapp_5491112345678:server",
            )
        )
        bridgeService.setRoomData(
            "!wa2:server",
            BeeperRoomData(
                network = BeeperNetwork.WHATSAPP,
                realContactMxid = "@whatsapp_541112345678:server",
            )
        )

        contactResolver.hasPermission = true
        contactResolver.contactToReturn = AndroidContactInfo(
            contactId = 10L,
            displayName = "Juan Pérez",
            phoneNumber = "11 1234-5678",
        )

        val summariesFlow = client.roomListService.allRooms.summaries as MutableStateFlow
        summariesFlow.value = listOf(
            aRoomSummary(
                info = aRoomInfo(id = RoomId("!wa1:server"), name = "Juan WA")
            ),
            aRoomSummary(
                info = aRoomInfo(id = RoomId("!wa2:server"), name = "Juan Personal")
            ),
        )

        val repository = DefaultBeeperMergeSuggestionRepository(
            matrixClient = client,
            beeperBridgeService = bridgeService,
            beeperMergeRepository = mergeRepo,
            beeperContactResolver = contactResolver,
            scorer = scorer,
            dispatchers = testCoroutineDispatchers(),
            preferenceDataStoreFactory = dataStoreFactory,
        )

        val suggestion = repository.getSuggestionForRoom("!wa1:server")
        assertThat(suggestion).isNotNull()
        assertThat(suggestion?.candidateRoomId).isEqualTo("!wa2:server")
        assertThat(suggestion?.reason).isEqualTo(MergeSuggestionReason.SAME_PHONE_AS_CONTACT)

        // Dismiss the suggestion
        repository.dismissSuggestion("!wa1:server", "!wa2:server")
        assertThat(repository.isSuggestionDismissed("!wa1:server", "!wa2:server")).isTrue()

        // After dismissal, should return null
        val afterDismiss = repository.getSuggestionForRoom("!wa1:server")
        assertThat(afterDismiss).isNull()
    }
}
