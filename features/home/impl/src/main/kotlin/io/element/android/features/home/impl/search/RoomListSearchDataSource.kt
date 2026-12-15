/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.search

import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperContactResolver
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.features.home.impl.datasource.RoomListRoomSummaryFactory
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.roomlist.MergedRoomsCollapser
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.updateVisibleRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PAGE_SIZE = 30

@AssistedInject
class RoomListSearchDataSource(
    @Assisted coroutineScope: CoroutineScope,
    roomListService: RoomListService,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val roomSummaryFactory: RoomListRoomSummaryFactory,
    private val beeperMergeRepository: BeeperMergeRepository,
    private val mergedRoomsCollapser: MergedRoomsCollapser,
    private val beeperContactResolver: BeeperContactResolver,
    private val beeperBridgeService: BeeperBridgeService,
) {
    @AssistedFactory
    interface Factory {
        fun create(coroutineScope: CoroutineScope): RoomListSearchDataSource
    }

    private val roomList = roomListService.createRoomList(
        pageSize = PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = coroutineScope
    )

    val loadingState = roomList.loadingState

    private val _contactResults = MutableStateFlow<List<AndroidContactInfo>>(emptyList())
    val contactResults: StateFlow<List<AndroidContactInfo>> = _contactResults.asStateFlow()

    private var lastSearchQuery: String = ""
    private var lastAdditionalFilters: RoomListFilter? = null

    init {
        coroutineScope.launch {
            beeperContactResolver.contactsVersion.collect { version ->
                if (version > 0L && lastSearchQuery.isNotBlank()) {
                    setSearchQuery(lastSearchQuery, lastAdditionalFilters)
                }
            }
        }
    }

    val roomSummaries: Flow<ImmutableList<RoomListRoomSummary>> = combine(
        roomList.summaries,
        beeperMergeRepository.mergedContactsFlow,
    ) { summaries, mergedContacts ->
        val rawSummaries = summaries.map(roomSummaryFactory::create)
        mergedRoomsCollapser.collapse(rawSummaries, mergedContacts).toImmutableList()
    }.flowOn(coroutineDispatchers.computation)

    suspend fun updateVisibleRange(visibleRange: IntRange) {
        roomList.updateVisibleRange(visibleRange)
    }

    suspend fun refreshContacts(searchQuery: String, limit: Int = 50) {
        val matchedContacts = if (beeperContactResolver.hasContactsPermission()) {
            beeperContactResolver.searchContacts(searchQuery, limit = limit)
        } else {
            emptyList()
        }
        _contactResults.value = matchedContacts
    }

    suspend fun setSearchQuery(searchQuery: String, additionalFilters: RoomListFilter?) = coroutineScope {
        lastSearchQuery = searchQuery
        lastAdditionalFilters = additionalFilters
        val filter = if (searchQuery.isBlank()) {
            _contactResults.value = emptyList()
            additionalFilters ?: RoomListFilter.None
        } else {
            val matchingMergedRoomIds = beeperMergeRepository.mergedContactsFlow.value.values
                .filter { contact ->
                    contact.displayName.contains(searchQuery, ignoreCase = true) ||
                        contact.customInstagramHandle?.contains(searchQuery, ignoreCase = true) == true ||
                        contact.customWhatsAppPhone?.contains(searchQuery, ignoreCase = true) == true
                }
                .flatMap { it.roomIds }
                .map { RoomId(it) }
                .toMutableSet()

            val matchedContacts = if (beeperContactResolver.hasContactsPermission()) {
                beeperContactResolver.searchContacts(searchQuery, limit = 25)
            } else {
                emptyList()
            }
            _contactResults.value = matchedContacts

            if (matchedContacts.isNotEmpty()) {
                val contactPhones = matchedContacts.flatMap { it.phoneNumbers }
                    .map { PhoneNormalizer.normalize(it) }
                    .filter { it.isNotEmpty() }

                if (contactPhones.isNotEmpty()) {
                    val currentSummaries = roomList.summaries.replayCache.firstOrNull().orEmpty()
                    for (room in currentSummaries) {
                        val roomData = beeperBridgeService.getRoomData(room.roomId.value)
                        val realContactMxid = roomData?.realContactMxid
                        if (realContactMxid != null) {
                            val digits = PhoneNormalizer.extractDigits(realContactMxid)
                            if (contactPhones.any { PhoneNormalizer.areSamePhone(it, digits) }) {
                                matchingMergedRoomIds.add(room.roomId)
                            }
                        }
                    }
                }
            }

            val queryFilter = if (matchingMergedRoomIds.isNotEmpty()) {
                RoomListFilter.any(
                    RoomListFilter.NormalizedMatchRoomName(searchQuery),
                    RoomListFilter.Identifiers(matchingMergedRoomIds.toList()),
                )
            } else {
                RoomListFilter.NormalizedMatchRoomName(searchQuery)
            }

            if (additionalFilters != null) {
                RoomListFilter.all(additionalFilters, queryFilter)
            } else {
                queryFilter
            }
        }
        roomList.updateFilter(filter)
    }
}
