/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.announcement.api.Announcement
import io.element.android.features.announcement.api.AnnouncementService
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListState
import io.element.android.features.home.impl.spaces.HomeSpacesState
import io.element.android.features.rageshake.api.RageshakeFeatureAvailability
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
class HomePresenter(
    private val client: MatrixClient,
    private val syncService: SyncService,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val indicatorService: IndicatorService,
    private val roomListPresenter: Presenter<RoomListState>,
    private val homeSpacesPresenter: Presenter<HomeSpacesState>,
    private val rageshakeFeatureAvailability: RageshakeFeatureAvailability,
    private val sessionStore: SessionStore,
    private val virtualSpacesProvider: io.element.android.features.beeperbridge.api.spaces.VirtualSpacesProvider,
    private val beeperLabelsRepository: io.element.android.features.beeperbridge.api.BeeperLabelsRepository,
    private val beeperSyncService: io.element.android.features.beeperbridge.api.BeeperSyncService,
    private val beeperMergeRepository: io.element.android.features.beeperbridge.api.BeeperMergeRepository,
    private val beeperMcpControlService: io.element.android.features.beeperbridge.api.BeeperMcpControlService,
    private val mergedRoomsCollapser: io.element.android.features.home.impl.roomlist.MergedRoomsCollapser,
    private val roomListDataSource: io.element.android.features.home.impl.datasource.RoomListDataSource? = null,
    private val roomListSearchDataSourceFactory: io.element.android.features.home.impl.search.RoomListSearchDataSource.Factory,
    private val announcementService: AnnouncementService,
    private val featureFlagService: FeatureFlagService,
    @AppCoroutineScope
    private val appCoroutineScope: CoroutineScope,
) : Presenter<HomeState> {
    private val currentUserWithNeighborsBuilder = CurrentUserWithNeighborsBuilder()

    @Composable
    override fun present(): HomeState {
        val coroutineScope = rememberCoroutineScope()
        val matrixUser by client.userProfile.collectAsState()
        val totalUnreadCount by client.totalUnreadCountFlow.collectAsState()
        val currentUserAndNeighbors by remember {
            combine(
                client.userProfile,
                sessionStore.sessionsFlow(),
                currentUserWithNeighborsBuilder::build,
            ).distinctUntilChanged()
        }.collectAsState(initial = persistentListOf(matrixUser))
        val isOnline by syncService.isOnline.collectAsState()
        val canReportBug by remember { rageshakeFeatureAvailability.isAvailable() }.collectAsState(false)
        val showMultiAccountAnnouncement by remember {
            combine(
                announcementService.announcementsToShowFlow(),
                featureFlagService.isFeatureEnabledFlow(FeatureFlags.MultiAccount),
                sessionStore.sessionsFlow(),
            ) { announcements, isMultiAccountEnabled, sessions ->
                // Do not announce the feature to users who already have several accounts
                isMultiAccountEnabled && sessions.size == 1 && announcements.contains(Announcement.MultiAccount)
            }
        }.collectAsState(false)
        LaunchedEffect(Unit) {
            // The user already uses several accounts, so the feature does not need to be announced anymore,
            // even if they later remove accounts.
            combine(
                announcementService.announcementsToShowFlow(),
                sessionStore.sessionsFlow(),
            ) { announcements, sessions ->
                announcements.contains(Announcement.MultiAccount) && sessions.size > 1
            }
                .filter { it }
                .collect {
                    announcementService.onAnnouncementDismissed(Announcement.MultiAccount)
                }
        }
        val roomListState = roomListPresenter.present()
        val homeSpacesState = homeSpacesPresenter.present()
        var currentHomeNavigationBarItemOrdinal by rememberSaveable { mutableIntStateOf(HomeNavigationBarItem.Chats.ordinal) }
        val currentHomeNavigationBarItem by remember {
            derivedStateOf {
                HomeNavigationBarItem.from(currentHomeNavigationBarItemOrdinal)
            }
        }
        val selectedVirtualSpaceId by virtualSpacesProvider.getSelectedSpace().collectAsState()
        val beeperLabelsList by beeperLabelsRepository.getLabelsFlow().collectAsState(initial = emptyList())
        val beeperLabels = remember(beeperLabelsList) {
            beeperLabelsList.filter { it.isShownInInbox }.toImmutableList()
        }
        val showSpacesTab by beeperLabelsRepository.isSpacesTabVisibleFlow().collectAsState(initial = false)

        LaunchedEffect(Unit) {
            // Force a refresh of the profile
            client.getUserProfile()
        }
        // Avatar indicator
        val showAvatarIndicator by indicatorService.showRoomListTopBarIndicator()

        var isManagingLabelContacts by remember { mutableStateOf(false) }

        fun handleEvent(event: HomeEvent) {
            when (event) {
                is HomeEvent.SelectHomeNavigationBarItem -> {
                    currentHomeNavigationBarItemOrdinal = event.item.ordinal
                }
                is HomeEvent.SelectVirtualSpace -> {
                    virtualSpacesProvider.selectSpace(event.spaceId)
                    if (event.spaceId is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.LabelSpace ||
                        event.spaceId is io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats) {
                        currentHomeNavigationBarItemOrdinal = HomeNavigationBarItem.Chats.ordinal
                    }
                }
                is HomeEvent.SetShowSpacesTab -> coroutineScope.launch {
                    beeperLabelsRepository.setSpacesTabVisible(event.show)
                }
                is HomeEvent.SwitchToAccount -> coroutineScope.launch {
                    sessionStore.setLatestSession(event.sessionId.value)
                }
                // The user is switching account, which destroys this presenter, so use the app scope to not be cancelled.
                HomeEvent.DismissSwipeAvatarAnnouncement -> appCoroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.SwipeAvatarToSwitchAccount)
                }
                HomeEvent.DismissMultiAccountAnnouncement -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.MultiAccount)
                }
                HomeEvent.TriggerSmartSync -> coroutineScope.launch {
                    val result = beeperSyncService.syncAll(backfillDays = 60)
                    roomListDataSource?.loadAllRooms()
                    result.onSuccess {
                        snackbarDispatcher.post(
                            SnackbarMessage(io.element.android.libraries.ui.strings.CommonStrings.common_success)
                        )
                    }.onFailure {
                        snackbarDispatcher.post(
                            SnackbarMessage(io.element.android.libraries.ui.strings.CommonStrings.common_error)
                        )
                    }
                }
                HomeEvent.PrepareManageLabelContacts -> {
                    isManagingLabelContacts = true
                }
                HomeEvent.CloseManageLabelContacts -> {
                    isManagingLabelContacts = false
                }
                is HomeEvent.UpdateLabelContacts -> coroutineScope.launch {
                    isManagingLabelContacts = false
                    val labels = beeperLabelsRepository.getLabels()
                    val label = labels.find { it.id == event.labelId } ?: return@launch
                    beeperLabelsRepository.saveLabel(label.copy(roomIds = event.roomIds))
                }
                is HomeEvent.DeleteLabel -> coroutineScope.launch {
                    isManagingLabelContacts = false
                    beeperLabelsRepository.deleteLabel(event.labelId)
                    virtualSpacesProvider.selectSpace(io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats)
                }
            }
        }

        val allRooms by produceState<ImmutableList<RoomListRoomSummary>>(
            initialValue = persistentListOf(),
            key1 = isManagingLabelContacts,
        ) {
            if (!isManagingLabelContacts) {
                value = persistentListOf()
                return@produceState
            }
            val searchDataSource = roomListSearchDataSourceFactory.create(this)
            searchDataSource.setSearchQuery(
                searchQuery = "",
                additionalFilters = io.element.android.libraries.matrix.api.roomlist.RoomListFilter.Joined,
            )
            searchDataSource.updateVisibleRange(0..500)
            searchDataSource.roomSummaries.collect { summaries ->
                timber.log.Timber.d("BeeperBridge: ManageLabelContacts loaded ${summaries.size} rooms")
                value = summaries
            }
        }
        val beeperSyncState by beeperSyncService.syncState.collectAsState()
        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()
        return HomeState(
            currentUserAndNeighbors = currentUserAndNeighbors,
            showAvatarIndicator = showAvatarIndicator,
            hasNetworkConnection = isOnline,
            currentHomeNavigationBarItem = currentHomeNavigationBarItem,
            selectedVirtualSpaceId = selectedVirtualSpaceId,
            beeperLabels = beeperLabels,
            showSpacesTab = showSpacesTab,
            allRooms = allRooms,
            roomListState = roomListState,
            homeSpacesState = homeSpacesState,
            snackbarMessage = snackbarMessage,
            canReportBug = canReportBug,
            beeperSyncState = beeperSyncState,
            beeperMcpControlService = beeperMcpControlService,
            showMultiAccountAnnouncement = showMultiAccountAnnouncement,
            totalUnreadCount = totalUnreadCount,
            eventSink = ::handleEvent,
        )
    }
}
