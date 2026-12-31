/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.zacsweers.metro.Inject
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.features.announcement.api.Announcement
import io.element.android.features.announcement.api.AnnouncementService
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperLabelsRepository
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.beeperbridge.api.spaces.VirtualSpacesProvider
import io.element.android.features.home.impl.datasource.RoomListDataSource
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.filters.into
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.search.GlobalSearchEvent
import io.element.android.features.home.impl.search.GlobalSearchState
import io.element.android.features.home.impl.search.RoomListSearchEvent
import io.element.android.features.home.impl.search.RoomListSearchState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.into
import io.element.android.features.home.impl.spacefilters.selectedFilter
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent.AcceptInvite
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent.DeclineInvite
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.features.preferences.impl.tasks.MarkRoomAsRead
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.api.ShowAllActivityInRoomListFeature
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsState
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.ui.safety.rememberHideInvitesAvatar
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.push.api.battery.BatteryOptimizationState
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analytics.api.watchers.AnalyticsColdStartWatcher
import io.element.android.services.analyticsproviders.api.trackers.captureInteraction
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Inject
class RoomListPresenter(
    private val client: MatrixClient,
    private val leaveRoomPresenter: Presenter<LeaveRoomState>,
    private val roomListDataSource: RoomListDataSource,
    private val filtersPresenter: Presenter<RoomListFiltersState>,
    private val searchPresenter: Presenter<RoomListSearchState>,
    private val analyticsService: AnalyticsService,
    private val acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState>,
    private val fullScreenIntentPermissionsPresenter: Presenter<FullScreenIntentPermissionsState>,
    private val batteryOptimizationPresenter: Presenter<BatteryOptimizationState>,
    private val markRoomAsRead: MarkRoomAsRead,
    private val seenInvitesStore: SeenInvitesStore,
    private val announcementService: AnnouncementService,
    private val coldStartWatcher: AnalyticsColdStartWatcher,
    private val spaceFiltersPresenter: Presenter<SpaceFiltersState>,
    private val globalSearchPresenter: Presenter<GlobalSearchState>,
    private val featureFlagService: FeatureFlagService,
    private val virtualSpacesProvider: VirtualSpacesProvider,
    private val beeperLabelsRepository: BeeperLabelsRepository,
    private val beeperMergeRepository: BeeperMergeRepository,
    private val beeperBridgeService: BeeperBridgeService,
    private val beeperOptimisticReadStore: io.element.android.features.beeperbridge.api.BeeperOptimisticReadStore,
    private val mergedRoomsCollapser: MergedRoomsCollapser,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val sessionStore: SessionStore,
    private val appPreferencesStore: AppPreferencesStore,
) : Presenter<RoomListState> {
    private val encryptionService = client.encryptionService

    @Composable
    override fun present(): RoomListState {
        val coroutineScope = rememberCoroutineScope()
        val leaveRoomState = leaveRoomPresenter.present()
        val filtersState = filtersPresenter.present()
        val searchState = searchPresenter.present()
        val spaceFiltersState = spaceFiltersPresenter.present()
        val acceptDeclineInviteState = acceptDeclineInvitePresenter.present()
        val globalSearchState = globalSearchPresenter.present()

        LaunchedEffect(Unit) {
            roomListDataSource.launchIn(this)
        }

        var securityBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val showNewNotificationSoundBanner by remember {
            announcementService.announcementsToShowFlow().map { announcements ->
                announcements.contains(Announcement.NewNotificationSound)
            }
        }.collectAsState(false)
        val showSwipeAvatarBanner by remember {
            combine(
                announcementService.announcementsToShowFlow(),
                sessionStore.sessionsFlow(),
            ) { announcements, sessions ->
                // The swipe gesture on the avatar is only available when there are several accounts
                sessions.size >= 2 && announcements.contains(Announcement.SwipeAvatarToSwitchAccount)
            }
        }.collectAsState(false)

        // Avatar indicator
        val hideInvitesAvatar by client.rememberHideInvitesAvatar()

        val contextMenu = remember { mutableStateOf<RoomListState.ContextMenu>(RoomListState.ContextMenu.Hidden) }
        val declineInviteMenu = remember { mutableStateOf<RoomListState.DeclineInviteMenu>(RoomListState.DeclineInviteMenu.Hidden) }
        val mergePickerMenu = remember { mutableStateOf<RoomListState.MergePickerMenu>(RoomListState.MergePickerMenu.Hidden) }

        val showAllActivity by produceState(initialValue = false) {
            featureFlagService.isFeatureEnabledFlow(ShowAllActivityInRoomListFeature).collect { value = it }
        }

        fun handleEvent(event: RoomListEvent) {
            when (event) {
                is RoomListEvent.UpdateVisibleRange -> coroutineScope.launch {
                    roomListDataSource.updateVisibleRange(event.range)
                }
                RoomListEvent.DismissRequestVerificationPrompt -> securityBannerDismissed = true
                RoomListEvent.DismissBanner -> securityBannerDismissed = true
                RoomListEvent.DismissNewNotificationSoundBanner -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.NewNotificationSound)
                }
                RoomListEvent.DismissSwipeAvatarBanner -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.SwipeAvatarToSwitchAccount)
                }
                RoomListEvent.ToggleSearchResults -> {
                    if (globalSearchState.isEnabled) {
                        globalSearchState.eventSink(GlobalSearchEvent.ToggleSearchVisibility)
                    } else {
                        searchState.eventSink(RoomListSearchEvent.ToggleSearchVisibility)
                    }
                }
                is RoomListEvent.ShowContextMenu -> {
                    coroutineScope.showContextMenu(event, contextMenu)
                }
                is RoomListEvent.HideContextMenu -> {
                    contextMenu.value = RoomListState.ContextMenu.Hidden
                }
                is RoomListEvent.LeaveRoom -> {
                    leaveRoomState.eventSink(LeaveRoomEvent.LeaveRoom(event.roomId, needsConfirmation = event.needsConfirmation))
                }
                is RoomListEvent.SetRoomIsFavorite -> coroutineScope.setRoomIsFavorite(event.roomId, event.isFavorite)
                is RoomListEvent.MarkAsRead -> {
                    beeperOptimisticReadStore.markAsRead(event.roomId.value)
                    coroutineScope.markAsRead(event.roomId)
                }
                is RoomListEvent.MarkAsUnread -> {
                    beeperOptimisticReadStore.markAsUnread(event.roomId.value)
                    coroutineScope.markAsUnread(event.roomId)
                }
                is RoomListEvent.MarkAsReadFromBadge -> {
                    beeperOptimisticReadStore.markAsRead(event.roomId.value)
                    coroutineScope.launch {
                        markRoomAsRead(event.roomId)
                    }
                }
                is RoomListEvent.AcceptInvite -> {
                    acceptDeclineInviteState.eventSink(
                        AcceptInvite(event.roomSummary.toInviteData())
                    )
                }
                is RoomListEvent.DeclineInvite -> {
                    acceptDeclineInviteState.eventSink(
                        DeclineInvite(event.roomSummary.toInviteData(), blockUser = event.blockUser, shouldConfirm = false)
                    )
                }
                is RoomListEvent.ShowDeclineInviteMenu -> declineInviteMenu.value = RoomListState.DeclineInviteMenu.Shown(event.roomSummary)
                RoomListEvent.HideDeclineInviteMenu -> declineInviteMenu.value = RoomListState.DeclineInviteMenu.Hidden
                is RoomListEvent.ShowMergePicker -> {
                    coroutineScope.launch {
                        val currentRooms = withTimeoutOrNull(1000L) {
                            roomListDataSource.roomSummariesFlow.first()
                        }.orEmpty()
                        val unfilteredRooms = withTimeoutOrNull(1500L) {
                            roomListDataSource.allUnfilteredRoomsFlow.first()
                        }.orEmpty()
                        if (unfilteredRooms.isEmpty()) {
                            roomListDataSource.loadAllUnfilteredRooms()
                        }
                        val allRooms = (unfilteredRooms + currentRooms).distinctBy { it.id }
                        val primaryRoom = allRooms.find { it.id == event.roomId.value }
                        val primaryName = primaryRoom?.name ?: "Chat"
                        val existingContact = beeperMergeRepository.getMergeForRoom(event.roomId.value)
                        val alreadyLinkedIds = existingContact?.roomIds.orEmpty().toSet()
                        val candidates = allRooms
                            .filter { it.id != event.roomId.value && it.id !in alreadyLinkedIds }
                            .sortedByDescending { it.isDm || it.beeperData != null }
                            .toImmutableList()
                        mergePickerMenu.value = RoomListState.MergePickerMenu.Shown(
                            primaryRoomId = event.roomId,
                            primaryRoomName = primaryName,
                            existingMergedContact = existingContact,
                            candidateRooms = candidates,
                        )
                    }
                }
                RoomListEvent.HideMergePicker -> {
                    mergePickerMenu.value = RoomListState.MergePickerMenu.Hidden
                }
                is RoomListEvent.PerformMerge -> {
                    coroutineScope.launch {
                        val targetId = event.targetRoomId.value
                        val siblingId = event.siblingRoomId.value
                        val existing = beeperMergeRepository.getMergeForRoom(targetId)
                            ?: beeperMergeRepository.getMergeForRoom(siblingId)
                        if (existing != null) {
                            beeperMergeRepository.addRoomToMerge(existing.id, siblingId)
                            if (!existing.roomIds.contains(targetId)) {
                                beeperMergeRepository.addRoomToMerge(existing.id, targetId)
                            }
                        } else {
                            val newContact = MergedContact(
                                id = java.util.UUID.randomUUID().toString(),
                                displayName = event.displayName.ifEmpty { "Contacto" },
                                roomIds = listOf(targetId, siblingId),
                                createdAt = System.currentTimeMillis()
                            )
                            beeperMergeRepository.saveMergedContact(newContact)
                        }
                        mergePickerMenu.value = RoomListState.MergePickerMenu.Hidden
                    }
                }
                is RoomListEvent.UnmergeRoom -> {
                    coroutineScope.launch {
                        val roomIdStr = event.roomId.value
                        val contact = beeperMergeRepository.getMergeForRoom(roomIdStr)
                        if (contact != null) {
                            if (contact.roomIds.size <= 2) {
                                beeperMergeRepository.deleteMergedContact(contact.id)
                            } else {
                                beeperMergeRepository.removeRoomFromMerge(contact.id, roomIdStr)
                            }
                        }
                        mergePickerMenu.value = RoomListState.MergePickerMenu.Hidden
                    }
                }
            }
        }

        LaunchedEffect(filtersState.filterSelectionStates, spaceFiltersState.selectedFilter()) {
            val selectedFilters = filtersState.selectedFilters().map { filter -> filter.into() }
            val selectedSpaceFilter = spaceFiltersState.selectedFilter().into()
            val allFilters = RoomListFilter.All(selectedFilters + listOfNotNull(selectedSpaceFilter))
            roomListDataSource.updateFilter(allFilters)
        }

        val canReportRoom by produceState(false) { value = client.canReportRoom() }
        val showUnreadCount by produceState(false) {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.UnreadIndicatorCount).collect { value = it }
        }
        val chatListDensity by appPreferencesStore.getChatListDensityFlow().collectAsState(initial = "compact")
        val networkAvatarBorderStyle by appPreferencesStore.getNetworkAvatarBorderStyleFlow().collectAsState(initial = "off")
        val networkAvatarBorderUnderline by appPreferencesStore.isNetworkAvatarBorderUnderlineFlow().collectAsState(initial = false)
        val unifiedAvatarsLayout by appPreferencesStore.getUnifiedAvatarsLayoutFlow().collectAsState(initial = "side_by_side")
        val showNetworkBadgeDot by appPreferencesStore.isNetworkBadgeDotEnabledFlow().collectAsState(initial = true)
        val isMinimalistChatHeaderEnabled by appPreferencesStore.isMinimalistChatHeaderEnabledFlow().collectAsState(initial = false)

        val isUnreadFilterActive = filtersState.selectedFilters().contains(io.element.android.features.home.impl.filters.RoomListFilter.Unread)
        val contentState = roomListContentState(
            securityBannerDismissed,
            showNewNotificationSoundBanner,
            showSwipeAvatarBanner,
            showUnreadCount,
            showAllActivity,
            isUnreadFilterActive,
        )

        return RoomListState(
            contextMenu = contextMenu.value,
            declineInviteMenu = declineInviteMenu.value,
            leaveRoomState = leaveRoomState,
            filtersState = filtersState,
            searchState = searchState,
            globalSearchState = globalSearchState,
            spaceFiltersState = spaceFiltersState,
            contentState = contentState,
            acceptDeclineInviteState = acceptDeclineInviteState,
            hideInvitesAvatars = hideInvitesAvatar,
            canReportRoom = canReportRoom,
            mergePickerMenu = mergePickerMenu.value,
            chatListDensity = chatListDensity,
            networkAvatarBorderStyle = networkAvatarBorderStyle,
            networkAvatarBorderUnderline = networkAvatarBorderUnderline,
            unifiedAvatarsLayout = unifiedAvatarsLayout,
            showNetworkBadgeDot = showNetworkBadgeDot,
            isMinimalistChatHeaderEnabled = isMinimalistChatHeaderEnabled,
            eventSink = ::handleEvent,
        )
    }

    @Composable
    private fun rememberSecurityBannerState(
        securityBannerDismissed: Boolean,
    ): State<SecurityBannerState> {
        val currentSecurityBannerDismissed by rememberUpdatedState(securityBannerDismissed)
        val recoveryState by encryptionService.recoveryStateStateFlow.collectAsState()
        return remember {
            derivedStateOf {
                calculateBannerState(
                    securityBannerDismissed = currentSecurityBannerDismissed,
                    recoveryState = recoveryState,
                )
            }
        }
    }

    private fun calculateBannerState(
        securityBannerDismissed: Boolean,
        recoveryState: RecoveryState,
    ): SecurityBannerState {
        if (securityBannerDismissed) {
            return SecurityBannerState.None
        }

        when (recoveryState) {
            RecoveryState.DISABLED -> return SecurityBannerState.SetUpRecovery
            RecoveryState.INCOMPLETE -> return SecurityBannerState.RecoveryKeyConfirmation
            RecoveryState.UNKNOWN,
            RecoveryState.WAITING_FOR_SYNC,
            RecoveryState.ENABLED -> Unit
        }

        return SecurityBannerState.None
    }

    @Composable
    private fun roomListContentState(
        securityBannerDismissed: Boolean,
        showNewNotificationSoundBanner: Boolean,
        showSwipeAvatarBanner: Boolean,
        showUnreadCount: Boolean,
        showAllActivity: Boolean,
        isUnreadFilterActive: Boolean,
    ): RoomListContentState {
        val selectedSpace by virtualSpacesProvider.getSelectedSpace().collectAsState()
        val mergedContacts by beeperMergeRepository.mergedContactsFlow.collectAsState()
        val beeperLabels by beeperLabelsRepository.getLabelsFlow().collectAsState(initial = emptyList())

        val roomSummaries by produceState(
            initialValue = AsyncData.Loading(),
            key1 = selectedSpace,
            key2 = mergedContacts,
            key3 = beeperLabels,
        ) {
            combine(
                roomListDataSource.roomSummariesFlow.conflate(),
                beeperOptimisticReadStore.overrides,
            ) { summaries, overrides ->
                summaries to overrides
            }.collect { (summaries, overrides) ->
                val merged = withContext(coroutineDispatchers.computation) {
                    val effectiveSummaries = if (overrides.isEmpty()) {
                        summaries
                    } else {
                        summaries.map { summary ->
                            beeperOptimisticReadStore.reconcile(
                                roomId = summary.id,
                                backendHasNewContent = summary.hasNewContent,
                                backendLatestEventTimestampMs = summary.latestEventTimestamp,
                            )
                            val activeEntry = beeperOptimisticReadStore.overrides.value[summary.id]
                            when (activeEntry?.state) {
                                io.element.android.features.beeperbridge.api.OptimisticReadState.MARKED_READ -> summary.copy(
                                    numberOfUnreadMessages = 0L,
                                    numberOfUnreadMentions = 0L,
                                    numberOfUnreadNotifications = 0L,
                                    isMarkedUnread = false,
                                )
                                io.element.android.features.beeperbridge.api.OptimisticReadState.MARKED_UNREAD -> summary.copy(
                                    isMarkedUnread = true,
                                )
                                null -> summary
                            }
                        }
                    }
                    val filtered = filterRoomsForSpace(effectiveSummaries, selectedSpace, beeperLabels)
                    mergedRoomsCollapser.collapse(filtered, mergedContacts)
                }
                value = AsyncData.Success(merged)
            }
        }
        val hydratedMissingSiblings = remember { mutableSetOf<String>() }
        LaunchedEffect(roomSummaries) {
            val summaries = roomSummaries.dataOrNull().orEmpty()
            val missingRoomIds = summaries
                .asSequence()
                .flatMap { it.unifiedAccountAvatars.asSequence() }
                .filter { it.avatarData.url.isNullOrBlank() }
                .map { it.roomId.value }
                .distinct()
                .filter { hydratedMissingSiblings.add(it) }
                .take(30)
                .toList()
            if (missingRoomIds.isNotEmpty()) {
                withContext(coroutineDispatchers.io) {
                    for (roomId in missingRoomIds) {
                        beeperBridgeService.refreshRoomData(roomId)
                    }
                }
            }
        }
        val loadingState by roomListDataSource.loadingState.collectAsState()
        val showEmpty by remember {
            derivedStateOf {
                (loadingState as? RoomList.LoadingState.Loaded)?.numberOfRooms == 0
            }
        }
        val showSkeleton by remember {
            derivedStateOf {
                loadingState == RoomList.LoadingState.NotLoaded || roomSummaries is AsyncData.Loading
            }
        }
        val seenRoomInvites by remember { seenInvitesStore.seenRoomIds() }.collectAsState(emptySet())
        val securityBannerState by rememberSecurityBannerState(securityBannerDismissed)
        return when {
            showEmpty -> RoomListContentState.Empty(
                securityBannerState = securityBannerState,
            )
            showSkeleton -> RoomListContentState.Skeleton(count = 16)
            else -> {
                coldStartWatcher.onRoomListVisible()
                val rawSummaries = roomSummaries.dataOrNull().orEmpty()
                val displayedSummaries = if (isUnreadFilterActive) {
                    rawSummaries.filter { it.hasNewContent }
                } else {
                    rawSummaries
                }

                RoomListContentState.Rooms(
                    securityBannerState = securityBannerState,
                    showNewNotificationSoundBanner = showNewNotificationSoundBanner,
                    showSwipeAvatarBanner = showSwipeAvatarBanner,
                    showUnreadCount = showUnreadCount,
                    fullScreenIntentPermissionsState = fullScreenIntentPermissionsPresenter.present(),
                    batteryOptimizationState = batteryOptimizationPresenter.present(),
                    summaries = displayedSummaries.toImmutableList(),
                    showAllActivity = showAllActivity,
                    seenRoomInvites = seenRoomInvites.toImmutableSet(),
                )
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun CoroutineScope.showContextMenu(event: RoomListEvent.ShowContextMenu, contextMenuState: MutableState<RoomListState.ContextMenu>) = launch {
        val initialState = RoomListState.ContextMenu.Shown(
            roomId = event.roomSummary.roomId,
            roomName = event.roomSummary.name,
            isDm = event.roomSummary.isDm,
            isFavorite = event.roomSummary.isFavorite,
            hasNewContent = event.roomSummary.hasNewContent,
            isMerged = event.roomSummary.mergedContact != null,
        )
        contextMenuState.value = initialState

        client.getRoom(event.roomSummary.roomId)?.use { room ->

            val isShowingContextMenuFlow = snapshotFlow { contextMenuState.value is RoomListState.ContextMenu.Shown }
                .distinctUntilChanged()

            val isFavoriteFlow = room.roomInfoFlow
                .map { it.isFavorite }
                .distinctUntilChanged()

            isFavoriteFlow
                .onEach { isFavorite ->
                    contextMenuState.value = initialState.copy(isFavorite = isFavorite)
                }
                .flatMapLatest { isShowingContextMenuFlow }
                .takeWhile { isShowingContextMenu -> isShowingContextMenu }
                .collect()
        }
    }

    private fun CoroutineScope.setRoomIsFavorite(roomId: RoomId, isFavorite: Boolean) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setIsFavorite(isFavorite)
                .onSuccess {
                    analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuFavouriteToggle)
                }
        }
    }

    private fun CoroutineScope.markAsRead(roomId: RoomId) = launch {
        markRoomAsRead(roomId)
            .onSuccess {
                analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
            }
    }

    private fun CoroutineScope.markAsUnread(roomId: RoomId) = launch {
        client.getRoom(roomId)?.use { room ->
            room.setUnreadFlag(isUnread = true)
                .onSuccess {
                    analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
                }
        }
    }

    private suspend fun filterRoomsForSpace(
        rooms: List<RoomListRoomSummary>,
        spaceId: io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId,
        labels: List<io.element.android.features.beeperbridge.api.BeeperLabel>,
    ): List<RoomListRoomSummary> {
        val result = when (spaceId) {
            is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats -> {
                val hiddenRoomIds = beeperLabelsRepository.getHiddenRoomIds()
                rooms.filter { room -> !hiddenRoomIds.contains(room.id) }
            }
            is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.NetworkSpace -> {
                rooms.filter { room ->
                    val net = room.beeperData?.network ?: beeperBridgeService.getNetworkForRoom(room.id)
                    net?.name?.equals(spaceId.networkKey, ignoreCase = true) == true
                }
            }
            is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.LabelSpace -> {
                val label = labels.find { it.id == spaceId.labelId }
                if (label != null) {
                    val mergedContactsMap = beeperMergeRepository.getMergedContacts()
                    val labelRoomIds = label.roomIds.toSet()
                    val expandedRoomIds = buildSet {
                        addAll(labelRoomIds)
                        for (contact in mergedContactsMap.values) {
                            if (contact.roomIds.any { it in labelRoomIds }) {
                                addAll(contact.roomIds)
                            }
                        }
                    }
                    rooms.filter { it.id in expandedRoomIds }
                } else {
                    emptyList()
                }
            }
            is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.RealSpace -> {
                rooms
            }
            is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.TagSpace -> {
                rooms
            }
        }
        return result
    }
}
