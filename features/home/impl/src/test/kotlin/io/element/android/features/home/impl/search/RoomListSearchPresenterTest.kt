/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.search

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.datasource.aRoomListRoomSummaryFactory
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.lambda.assert
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.beeperbridge.test.FakeBeeperBridgeService
import io.element.android.features.beeperbridge.test.FakeBeeperMergeRepository
import io.element.android.features.home.impl.roomlist.MergedRoomsCollapser
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RoomListSearchPresenterTest {
    @Test
    fun `present - initial state`() = runTest {
        val presenter = createRoomListSearchPresenter()
        presenter.test {
            awaitItem().let { state ->
                assertThat(state.isSearchActive).isFalse()
                assertThat(state.query.text.toString()).isEmpty()
                assertThat(state.results).isEmpty()
            }
        }
    }

    @Test
    fun `present - toggle search visibility`() = runTest {
        val presenter = createRoomListSearchPresenter()
        presenter.test {
            awaitItem().let { state ->
                assertThat(state.isSearchActive).isFalse()
                state.eventSink(RoomListSearchEvent.ToggleSearchVisibility)
            }
            awaitItem().let { state ->
                assertThat(state.isSearchActive).isTrue()
                state.eventSink(RoomListSearchEvent.ToggleSearchVisibility)
            }
            awaitItem().let { state ->
                assertThat(state.isSearchActive).isFalse()
            }
        }
    }

    @Test
    fun `present - query search changes`() = runTest {
        val roomList = FakeDynamicRoomList()
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val presenter = createRoomListSearchPresenter(roomListService)
        presenter.test {
            awaitItem().let { state ->
                assertThat(
                    roomList.currentFilter.value
                ).isEqualTo(
                    RoomListFilter.None
                )
                state.query.edit { append("Search") }
            }
            awaitItem().let { state ->
                assertThat(state.query.text).isEqualTo("Search")
                assertThat(
                    roomList.currentFilter.value
                ).isEqualTo(
                    RoomListFilter.NormalizedMatchRoomName("Search")
                )
                state.eventSink(RoomListSearchEvent.ClearQuery)
            }
            awaitItem().let { state ->
                assertThat(state.query.text.toString()).isEmpty()
                assertThat(
                    roomList.currentFilter.value
                ).isEqualTo(
                    RoomListFilter.None
                )
            }
        }
    }

    @Test
    fun `present - room list changes`() = runTest {
        val roomList = FakeDynamicRoomList()
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val presenter = createRoomListSearchPresenter(roomListService)
        presenter.test {
            awaitItem().let { state ->
                assertThat(state.results).isEmpty()
            }
            roomList.summaries.emit(
                listOf(aRoomSummary())
            )
            awaitItem().let { state ->
                assertThat(state.results).hasSize(1)
            }
            roomList.summaries.emit(emptyList())
            awaitItem().let { state ->
                assertThat(state.results).isEmpty()
            }
        }
    }

    @Test
    fun `present - searching for merged contact display name includes room ids in filter`() = runTest {
        val roomList = FakeDynamicRoomList()
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val mergeRepo = FakeBeeperMergeRepository()
        mergeRepo.saveMergedContact(
            MergedContact(
                id = "c1",
                displayName = "Familia",
                roomIds = listOf("!room_fam_1:server", "!room_fam_2:server"),
                createdAt = 1000L,
            )
        )
        val presenter = createRoomListSearchPresenter(
            roomListService = roomListService,
            beeperMergeRepository = mergeRepo,
        )
        presenter.test {
            awaitItem().let { state ->
                state.query.edit { append("Familia") }
            }
            awaitItem().let {
                val filter = roomList.currentFilter.value
                assertThat(filter).isEqualTo(
                    RoomListFilter.any(
                        RoomListFilter.NormalizedMatchRoomName("Familia"),
                        RoomListFilter.Identifiers(listOf(RoomId("!room_fam_1:server"), RoomId("!room_fam_2:server"))),
                    )
                )
            }
        }
    }

    @Test
    fun `present - searching for contact book name matches bridged phone room`() = runTest {
        val roomList = FakeDynamicRoomList()
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val contactResolver = io.element.android.features.beeperbridge.test.FakeBeeperContactResolver().apply {
            hasPermission = true
            contactsToReturnForSearch = listOf(
                io.element.android.features.beeperbridge.api.AndroidContactInfo(
                    contactId = 1L,
                    displayName = "Mamá",
                    phoneNumber = "+54 9 11 1234 5678",
                )
            )
        }
        val bridgeService = FakeBeeperBridgeService().apply {
            setRoomData(
                "!room_wa:server",
                io.element.android.features.beeperbridge.api.BeeperRoomData(
                    network = io.element.android.features.beeperbridge.api.BeeperNetwork.WHATSAPP,
                    realContactMxid = "@whatsapp_5491112345678:server"
                )
            )
        }
        val presenter = createRoomListSearchPresenter(
            roomListService = roomListService,
            beeperContactResolver = contactResolver,
            beeperBridgeService = bridgeService,
        )
        presenter.test {
            awaitItem().let { state ->
                roomList.summaries.emit(listOf(aRoomSummary(roomId = RoomId("!room_wa:server"))))
                state.query.edit { append("Mamá") }
            }
            skipItems(1)
            val filter = roomList.currentFilter.value
            assertThat(filter).isEqualTo(
                RoomListFilter.any(
                    RoomListFilter.NormalizedMatchRoomName("Mamá"),
                    RoomListFilter.Identifiers(listOf(RoomId("!room_wa:server"))),
                )
            )
        }
    }


    @Test
    fun `present - UpdateVisibleRange triggers pagination when near end`() = runTest {
        val loadMoreLambda = lambdaRecorder<Unit> { }
        val roomList = FakeDynamicRoomList(loadMoreLambda = loadMoreLambda)
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val presenter = createRoomListSearchPresenter(roomListService)
        presenter.test {
            val initialState = awaitItem()
            // Post some rooms to simulate loaded content
            val rooms = (1..10).map { aRoomSummary() }
            roomList.summaries.emit(rooms)
            skipItems(1)

            // UpdateVisibleRange near end should trigger loadMore
            initialState.eventSink(RoomListSearchEvent.UpdateVisibleRange(IntRange(0, 9)))
            // Give time for the coroutine to complete
            testScheduler.advanceUntilIdle()

            assert(loadMoreLambda).isCalledOnce()
        }
    }
}

fun TestScope.createRoomListSearchPresenter(
    roomListService: RoomListService = FakeRoomListService(),
    beeperMergeRepository: BeeperMergeRepository = FakeBeeperMergeRepository(),
    beeperBridgeService: io.element.android.features.beeperbridge.api.BeeperBridgeService = FakeBeeperBridgeService(),
    beeperContactResolver: io.element.android.features.beeperbridge.api.BeeperContactResolver = io.element.android.features.beeperbridge.test.FakeBeeperContactResolver(),
    mergedRoomsCollapser: MergedRoomsCollapser = MergedRoomsCollapser(beeperBridgeService),
): RoomListSearchPresenter {
    return RoomListSearchPresenter(
        dataSourceFactory = object : RoomListSearchDataSource.Factory {
            override fun create(coroutineScope: kotlinx.coroutines.CoroutineScope): RoomListSearchDataSource {
                return RoomListSearchDataSource(
                    roomListService = roomListService,
                    roomSummaryFactory = aRoomListRoomSummaryFactory(
                        dateFormatter = FakeDateFormatter(),
                        roomLatestEventFormatter = FakeRoomLatestEventFormatter(),
                    ),
                    coroutineDispatchers = testCoroutineDispatchers(),
                    coroutineScope = coroutineScope,
                    beeperMergeRepository = beeperMergeRepository,
                    mergedRoomsCollapser = mergedRoomsCollapser,
                    beeperContactResolver = beeperContactResolver,
                    beeperBridgeService = beeperBridgeService,
                )
            }
        }
    )
}

