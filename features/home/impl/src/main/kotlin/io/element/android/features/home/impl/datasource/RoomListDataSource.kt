/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.androidutils.diff.DiffCacheUpdater
import io.element.android.libraries.androidutils.diff.MutableListDiffCache
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.roomlist.updateVisibleRange
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PAGE_SIZE = 20
private const val EXTENDED_VISIBILITY_RANGE_SIZE = 40
private const val SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE_IN_MILLIS = 300L
private const val PAGINATION_THRESHOLD = 3 * PAGE_SIZE

@Inject
@SingleIn(SessionScope::class)
class RoomListDataSource(
    private val roomListService: RoomListService,
    private val roomListRoomSummaryFactory: RoomListRoomSummaryFactory,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val notificationSettingsService: NotificationSettingsService,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
    private val dateTimeObserver: DateTimeObserver,
    private val analyticsService: AnalyticsService,
    private val beeperBridgeService: BeeperBridgeService,
) {
    private val roomList = roomListService.createRoomList(
        pageSize = PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope
    )
    private val allRoomsList = roomListService.allRooms
    private val _roomSummariesFlow = MutableSharedFlow<ImmutableList<RoomListRoomSummary>>(replay = 1)

    init {
        observeNotificationSettings()
        observeDateTimeChanges()
        observeBeeperBridgeUpdates()
    }

    private val lock = Mutex()
    private val diffCache = MutableListDiffCache<RoomListRoomSummary>()
    private val diffCacheUpdater = DiffCacheUpdater<RoomSummary, RoomListRoomSummary>(diffCache = diffCache, detectMoves = true) { old, new ->
        old?.roomId == new?.roomId
    }

    val roomSummariesFlow: Flow<ImmutableList<RoomListRoomSummary>> = _roomSummariesFlow

    @OptIn(FlowPreview::class)
    val allUnfilteredRoomsFlow: Flow<ImmutableList<RoomListRoomSummary>> = allRoomsList.summaries
        .debounce(200.milliseconds)
        .conflate()
        .map { summaries ->
            withContext(coroutineDispatchers.computation) {
                summaries.map { roomListRoomSummaryFactory.create(it) }.toImmutableList()
            }
        }

    val loadingState = roomList.loadingState

    fun loadAllRooms() {
        sessionCoroutineScope.launch {
            timber.log.Timber.d("BeeperBridge: Force loading all rooms (0..500)")
            roomList.updateVisibleRange(0..500, PAGINATION_THRESHOLD)
        }
    }

    fun loadAllUnfilteredRooms() {
        sessionCoroutineScope.launch {
            timber.log.Timber.d("BeeperBridge: Refreshing all unfiltered rooms")
            allRoomsList.rebuildSummaries()
        }
    }

    @OptIn(FlowPreview::class)
    fun launchIn(coroutineScope: CoroutineScope): Job {
        return roomList
            .summaries
            .debounce(250.milliseconds)
            .conflate()
            .onEach { roomSummaries ->
                replaceWith(roomSummaries)
            }
            .launchIn(coroutineScope)
    }

    suspend fun updateFilter(filter: RoomListFilter) {
        roomList.updateFilter(filter)
    }

    suspend fun updateVisibleRange(visibleRange: IntRange) = coroutineScope {
        launch {
            roomList.updateVisibleRange(visibleRange, PAGINATION_THRESHOLD)
        }
        launch {
            subscribeToVisibleRoomsIfNeeded(visibleRange)
        }
    }

    private var currentSubscribeToVisibleRoomsJob: Job? = null
    private fun CoroutineScope.subscribeToVisibleRoomsIfNeeded(range: IntRange) {
        currentSubscribeToVisibleRoomsJob?.cancel()
        currentSubscribeToVisibleRoomsJob = launch {
            // Debounce the subscription to avoid subscribing to too many rooms
            delay(SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE_IN_MILLIS)

            if (range.isEmpty()) return@launch
            val currentRoomList = roomSummariesFlow.first()
            // Keep a bounded prefetch window so Sliding Sync stays responsive without starving chat loads
            val midExtendedRangeSize = EXTENDED_VISIBILITY_RANGE_SIZE / 2
            val extendedRange = (range.first - 5).coerceAtLeast(0)..(range.last + midExtendedRangeSize)
            val roomIds = extendedRange.mapNotNull { index ->
                currentRoomList.getOrNull(index)?.roomId
            }.take(30)
            roomListService.subscribeToVisibleRooms(roomIds)
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeNotificationSettings() {
        notificationSettingsService.notificationSettingsChangeFlow
            .debounce(0.5.seconds)
            .onEach {
                roomList.rebuildSummaries()
            }
            .launchIn(sessionCoroutineScope)
    }

    private fun observeDateTimeChanges() {
        dateTimeObserver.changes
            .onEach { event ->
                when (event) {
                    is DateTimeObserver.Event.TimeZoneChanged -> rebuildAllRoomSummaries()
                    is DateTimeObserver.Event.DateChanged -> rebuildAllRoomSummaries()
                }
            }
            .launchIn(sessionCoroutineScope)
    }

    private val pendingCacheUpdateRoomIds = ConcurrentHashMap.newKeySet<String>()

    @OptIn(FlowPreview::class)
    private fun observeBeeperBridgeUpdates() {
        beeperBridgeService.cacheUpdates
            .onEach { updatedRoomId ->
                pendingCacheUpdateRoomIds.add(updatedRoomId)
            }
            .debounce(0.3.seconds)
            .onEach {
                flushBeeperBridgeUpdates()
            }
            .launchIn(sessionCoroutineScope)
    }

    private suspend fun flushBeeperBridgeUpdates() = withContext(coroutineDispatchers.computation) {
        val batch = pendingCacheUpdateRoomIds.toSet()
        if (batch.isEmpty()) return@withContext
        pendingCacheUpdateRoomIds.removeAll(batch)
        if ("m.direct" in batch || "cache_loaded" in batch) {
            rebuildAllRoomSummaries()
            return@withContext
        }
        lock.withLock {
            val roomSummaries = roomList.summaries.replayCache.firstOrNull() ?: return@withLock
            for (idx in diffCache.indices()) {
                if (diffCache.get(idx)?.roomId?.value in batch) {
                    diffCache[idx] = null
                }
            }
            buildAndEmitAllRooms(roomSummaries, useCache = true)
        }
    }

    private suspend fun replaceWith(roomSummaries: List<RoomSummary>) = withContext(coroutineDispatchers.computation) {
        lock.withLock {
            diffCacheUpdater.updateWith(roomSummaries)
            buildAndEmitAllRooms(roomSummaries)
        }
    }

    private suspend fun buildAndEmitAllRooms(roomSummaries: List<RoomSummary>, useCache: Boolean = true) {
        val seenRoomIds = HashSet<RoomId>(diffCache.indices().count())
        var hasDuplicates = false

        val roomListRoomSummaries = diffCache.indices().mapNotNull { index ->
            val item = if (useCache) {
                diffCache.get(index) ?: buildAndCacheItem(roomSummaries, index)
            } else {
                buildAndCacheItem(roomSummaries, index)
            }
            if (item != null) {
                if (!seenRoomIds.add(item.roomId)) {
                    hasDuplicates = true
                }
            }
            item
        }

        if (hasDuplicates) {
            analyticsService.trackError(
                IllegalStateException("Found duplicates in room summaries after a local UI update. This could be a race condition/caching issue of some kind")
            )
            _roomSummariesFlow.emit(roomListRoomSummaries.distinctBy { it.roomId }.toImmutableList())
        } else {
            _roomSummariesFlow.emit(roomListRoomSummaries.toImmutableList())
        }
    }

    private fun buildAndCacheItem(roomSummaries: List<RoomSummary>, index: Int): RoomListRoomSummary? {
        val roomListSummary = roomSummaries.getOrNull(index)?.let { roomListRoomSummaryFactory.create(it) }
        diffCache[index] = roomListSummary
        return roomListSummary
    }

    private suspend fun rebuildAllRoomSummaries() {
        lock.withLock {
            roomList.summaries.replayCache.firstOrNull()?.let { roomSummaries ->
                diffCacheUpdater.updateWith(roomSummaries)
                buildAndEmitAllRooms(roomSummaries, useCache = false)
            }
        }
    }
}
