/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.toInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperLabel
import io.element.android.features.beeperbridge.api.components.GlobalAiMcpBottomSheet
import io.element.android.features.beeperbridge.api.components.McpAiControlCenterDialog
import io.element.android.features.beeperbridge.api.components.aiSparkleIcon
import io.element.android.features.home.impl.components.HomeTopBar
import io.element.android.features.home.impl.components.ManageLabelContactsBottomSheet
import io.element.android.features.home.impl.components.MultiAccountAnnouncementBottomSheet
import io.element.android.features.home.impl.components.RoomListContentView
import io.element.android.features.home.impl.components.RoomListMenuAction
import io.element.android.features.home.impl.filters.RoomListFilter
import io.element.android.features.home.impl.filters.RoomListFiltersEvent
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListContextMenu
import io.element.android.features.home.impl.roomlist.RoomListDeclineInviteMenu
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.features.home.impl.roomlist.RoomListState
import io.element.android.features.home.impl.search.GlobalSearchEvent
import io.element.android.features.home.impl.search.GlobalSearchView
import io.element.android.features.home.impl.search.RoomListSearchView
import io.element.android.features.home.impl.spacefilters.SpaceFiltersEvent
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersView
import io.element.android.features.home.impl.spaces.HomeSpacesEvent
import io.element.android.features.home.impl.spaces.HomeSpacesView
import io.element.android.libraries.androidutils.throttler.FirstThrottler
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.appearance.LocalCustomAppearance
import io.element.android.libraries.designsystem.theme.appearance.appearanceAppCanvasBackground
import io.element.android.libraries.designsystem.theme.components.FloatingActionButton
import io.element.android.libraries.designsystem.theme.components.HorizontalFloatingToolbar
import io.element.android.libraries.designsystem.theme.components.HorizontalFloatingToolbarItem
import io.element.android.libraries.designsystem.theme.components.HorizontalFloatingToolbarSeparator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.ui.strings.CommonStrings
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
fun HomeView(
    homeState: HomeState,
    onRoomClick: (RoomId, EventId?) -> Unit,
    onSettingsClick: () -> Unit,
    onAddAccountClick: () -> Unit,
    onSwitchToAccount: (SessionId) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onStartChatClick: () -> Unit,
    onCreateSpaceClick: () -> Unit,
    onRoomSettingsClick: (roomId: RoomId) -> Unit,
    onMenuActionClick: (RoomListMenuAction) -> Unit,
    onReportRoomClick: (roomId: RoomId) -> Unit,
    onDeclineInviteAndBlockUser: (roomSummary: RoomListRoomSummary) -> Unit,
    acceptDeclineInviteView: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leaveRoomView: @Composable () -> Unit,
) {
    val state: RoomListState = homeState.roomListState
    val coroutineScope = rememberCoroutineScope()
    val firstThrottler = remember { FirstThrottler(300, coroutineScope) }
    Box(modifier) {
        if (state.contextMenu is RoomListState.ContextMenu.Shown) {
            RoomListContextMenu(
                contextMenu = state.contextMenu,
                canReportRoom = state.canReportRoom,
                eventSink = state.eventSink,
                onRoomSettingsClick = onRoomSettingsClick,
                onReportRoomClick = onReportRoomClick,
            )
        }
        if (state.declineInviteMenu is RoomListState.DeclineInviteMenu.Shown) {
            RoomListDeclineInviteMenu(
                menu = state.declineInviteMenu,
                canReportRoom = state.canReportRoom,
                eventSink = state.eventSink,
                onDeclineAndBlockClick = onDeclineInviteAndBlockUser,
            )
        }
        if (state.mergePickerMenu is RoomListState.MergePickerMenu.Shown) {
            io.element.android.features.home.impl.components.MergeContactPickerBottomSheet(
                state = state.mergePickerMenu,
                onDismiss = { state.eventSink(RoomListEvent.HideMergePicker) },
                onMergeSelect = { siblingRoomId, contactName ->
                    state.eventSink(
                        RoomListEvent.PerformMerge(
                            targetRoomId = state.mergePickerMenu.primaryRoomId,
                            siblingRoomId = siblingRoomId,
                            displayName = contactName,
                        )
                    )
                },
                onUnmergeRoom = { roomId ->
                    state.eventSink(RoomListEvent.UnmergeRoom(roomId))
                },
            )
        }

        if (homeState.showMultiAccountAnnouncement) {
            MultiAccountAnnouncementBottomSheet(
                onDismiss = { homeState.eventSink(HomeEvent.DismissMultiAccountAnnouncement) },
                onAddAccountClick = { if (firstThrottler.canHandle()) onAddAccountClick() },
            )
        }

        leaveRoomView()

        HomeScaffold(
            state = homeState,
            onSetUpRecoveryClick = onSetUpRecoveryClick,
            onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
            onRoomClick = { roomId -> if (firstThrottler.canHandle()) onRoomClick(roomId, null) },
            onOpenSettings = { if (firstThrottler.canHandle()) onSettingsClick() },
            onStartChatClick = { if (firstThrottler.canHandle()) onStartChatClick() },
            onCreateSpaceClick = { if (firstThrottler.canHandle()) onCreateSpaceClick() },
            onMenuActionClick = onMenuActionClick,
            onSwitchToAccount = onSwitchToAccount,
        )

        if (state.globalSearchState.isEnabled) {
            GlobalSearchView(
                state = state.globalSearchState,
                hideInvitesAvatars = state.hideInvitesAvatars,
                showUnreadCount = (state.contentState as? io.element.android.features.home.impl.roomlist.RoomListContentState.Rooms)?.showUnreadCount ?: false,
                showAllActivity = (state.contentState as? io.element.android.features.home.impl.roomlist.RoomListContentState.Rooms)?.showAllActivity ?: false,
                chatListDensity = state.chatListDensity,
                networkAvatarBorderStyle = state.networkAvatarBorderStyle,
                networkAvatarBorderUnderline = state.networkAvatarBorderUnderline,
                unifiedAvatarsLayout = state.unifiedAvatarsLayout,
                showNetworkBadgeDot = state.showNetworkBadgeDot,
                onAccountAvatarClick = { targetRoomId -> if (firstThrottler.canHandle()) onRoomClick(targetRoomId, null) },
                roomListEventSink = state.eventSink,
                onSelectSearchResult = { roomId, eventId -> if (firstThrottler.canHandle()) onRoomClick(roomId, eventId) },
                modifier = Modifier
                    .fillMaxSize()
                    .appearanceAppCanvasBackground(),
            )
        } else {
            // This overlaid view will only be visible when state.displaySearchResults is true
            RoomListSearchView(
                state = state.searchState,
                eventSink = state.eventSink,
                hideInvitesAvatars = state.hideInvitesAvatars,
                onRoomClick = { roomId -> if (firstThrottler.canHandle()) onRoomClick(roomId, null) },
                modifier = Modifier
                    .fillMaxSize()
                    .appearanceAppCanvasBackground()
            )
        }

        acceptDeclineInviteView()
    }
}

@Composable
private fun HomeScaffold(
    state: HomeState,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomId) -> Unit,
    onOpenSettings: () -> Unit,
    onStartChatClick: () -> Unit,
    onCreateSpaceClick: () -> Unit,
    onMenuActionClick: (RoomListMenuAction) -> Unit,
    onSwitchToAccount: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
    initialMinimalHeaderRevealed: Boolean = false,
) {
    fun onRoomClick(room: RoomListRoomSummary) {
        onRoomClick(room.roomId)
    }

    val appBarState = rememberTopAppBarState()
    val enterAlwaysScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(appBarState)
    val pinnedScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(appBarState)
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    val roomListState: RoomListState = state.roomListState
    val isMinimalistHeaderActive = roomListState.isMinimalistChatHeaderEnabled &&
        state.currentHomeNavigationBarItem == HomeNavigationBarItem.Chats
    val scrollBehavior = if (isMinimalistHeaderActive) pinnedScrollBehavior else enterAlwaysScrollBehavior
    var isMinimalHeaderRevealed by rememberSaveable(roomListState.isMinimalistChatHeaderEnabled, initialMinimalHeaderRevealed) {
        mutableStateOf(initialMinimalHeaderRevealed)
    }
    LaunchedEffect(isMinimalistHeaderActive) {
        if (!isMinimalistHeaderActive) {
            isMinimalHeaderRevealed = false
        }
    }

    BackHandler(enabled = state.isBackHandlerEnabled) {
        if (state.currentHomeNavigationBarItem != HomeNavigationBarItem.Chats) {
            state.eventSink(HomeEvent.SelectHomeNavigationBarItem(HomeNavigationBarItem.Chats))
        } else {
            val spaceFiltersState = state.roomListState.spaceFiltersState
            if (spaceFiltersState is SpaceFiltersState.Selected) {
                spaceFiltersState.eventSink(SpaceFiltersEvent.Selected.ClearSelection)
            } else if (state.selectedVirtualSpaceId != io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats) {
                state.eventSink(HomeEvent.SelectVirtualSpace(io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats))
            }
        }
    }

    val roomsLazyListState = rememberLazyListState()
    val currentActiveLazyListState = remember { mutableStateOf(roomsLazyListState) }
    val spacesLazyListState = rememberLazyListState()
    val density = LocalDensity.current
    val headerHaptic = LocalHapticFeedback.current
    val revealThresholdPx = remember(density) { with(density) { 44.dp.toPx() } }
    val hideThresholdPx = remember(density) { with(density) { 32.dp.toPx() } }
    val minimalHeaderNestedScrollConnection = remember(currentActiveLazyListState, revealThresholdPx, hideThresholdPx, headerHaptic) {
        object : NestedScrollConnection {
            private var overscrollPullDownPx = 0f
            private var scrollDownHidePx = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (isMinimalHeaderRevealed && available.y < 0f) {
                    scrollDownHidePx += -available.y
                    overscrollPullDownPx = 0f
                    if (scrollDownHidePx >= hideThresholdPx) {
                        isMinimalHeaderRevealed = false
                        scrollDownHidePx = 0f
                    }
                } else if (available.y > 0f) {
                    scrollDownHidePx = 0f
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val activeListState = currentActiveLazyListState.value
                val isAtTop = activeListState.firstVisibleItemIndex == 0 &&
                    activeListState.firstVisibleItemScrollOffset == 0
                if (!isMinimalHeaderRevealed && isAtTop && available.y > 0f) {
                    overscrollPullDownPx += available.y
                    if (overscrollPullDownPx >= revealThresholdPx) {
                        isMinimalHeaderRevealed = true
                        overscrollPullDownPx = 0f
                        headerHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                } else if (!isAtTop || available.y < 0f) {
                    overscrollPullDownPx = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                overscrollPullDownPx = 0f
                scrollDownHidePx = 0f
                return Velocity.Zero
            }
        }
    }
    var activeManagingLabelId by remember { mutableStateOf<String?>(null) }
    val activeManagingLabel = state.beeperLabels.find { it.id == activeManagingLabelId }
    var showGlobalAiSheet by remember { mutableStateOf(false) }
    var showMcpControlCenter by remember { mutableStateOf(false) }
    var openGoogleLoginDirectly by remember { mutableStateOf(false) }
    var allowAgentWriteActions by remember { mutableStateOf(true) }

    val mcpService = state.beeperMcpControlService
    if (showGlobalAiSheet && mcpService != null) {
        GlobalAiMcpBottomSheet(
            service = mcpService,
            allowWriteActions = allowAgentWriteActions,
            onOpenControlCenter = { openGoogle ->
                openGoogleLoginDirectly = openGoogle
                showMcpControlCenter = true
            },
            onDismiss = { showGlobalAiSheet = false },
        )
    }

    if (showMcpControlCenter && mcpService != null) {
        McpAiControlCenterDialog(
            service = mcpService,
            allowWriteActions = allowAgentWriteActions,
            onAllowWriteActionsChange = { allowAgentWriteActions = it },
            initialOpenGoogleLogin = openGoogleLoginDirectly,
            onDismiss = {
                showMcpControlCenter = false
                openGoogleLoginDirectly = false
            },
        )
    }

    LaunchedEffect(activeManagingLabelId) {
        if (activeManagingLabelId != null) {
            state.eventSink(HomeEvent.PrepareManageLabelContacts)
        }
    }

    activeManagingLabel?.let { label ->
        ManageLabelContactsBottomSheet(
            label = label,
            allRooms = state.allRooms,
            onDismiss = {
                activeManagingLabelId = null
                state.eventSink(HomeEvent.CloseManageLabelContacts)
            },
            onSave = { roomIds ->
                state.eventSink(HomeEvent.UpdateLabelContacts(label.id, roomIds))
                activeManagingLabelId = null
            },
            onDeleteLabel = {
                state.eventSink(HomeEvent.DeleteLabel(label.id))
                activeManagingLabelId = null
            },
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            AnimatedVisibility(
                visible = !isMinimalistHeaderActive || isMinimalHeaderRevealed,
                enter = expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                ) + fadeIn(
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                ),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                ) + fadeOut(
                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                ),
            ) {
                HomeTopBar(
                    selectedNavigationItem = state.currentHomeNavigationBarItem,
                    selectedVirtualSpaceId = state.selectedVirtualSpaceId,
                    beeperLabels = state.beeperLabels,
                    currentUserAndNeighbors = state.currentUserAndNeighbors,
                    showAvatarIndicator = state.showAvatarIndicator,
                    areSearchResultsDisplayed = if (roomListState.globalSearchState.isEnabled) {
                        roomListState.globalSearchState.isSearchActive
                    } else {
                        roomListState.searchState.isSearchActive
                    },
                    onToggleSearch = {
                        if (roomListState.globalSearchState.isEnabled) {
                            roomListState.globalSearchState.eventSink(GlobalSearchEvent.ToggleSearchVisibility)
                        } else {
                            roomListState.eventSink(RoomListEvent.ToggleSearchResults)
                        }
                    },
                    onStartChatClick = onStartChatClick,
                    onMenuActionClick = onMenuActionClick,
                    onOpenSettings = onOpenSettings,
                    onAccountSwitch = { sessionId ->
                        // The user has switched account by swiping their avatar, so they know the gesture.
                        state.eventSink(HomeEvent.DismissSwipeAvatarAnnouncement)
                        onSwitchToAccount(sessionId)
                    },
                    scrollBehavior = scrollBehavior,
                    displayFilters = state.displayRoomListFilters,
                    filtersState = roomListState.filtersState,
                    spaceFiltersState = roomListState.spaceFiltersState,
                    canReportBug = state.canReportBug,
                    onSyncClick = { state.eventSink(HomeEvent.TriggerSmartSync) },
                    isSyncing = state.beeperSyncState is io.element.android.features.beeperbridge.api.BeeperSyncState.Syncing,
                    onAiClick = if (mcpService != null) {
                        { showGlobalAiSheet = true }
                    } else {
                        null
                    },
                    onLabelEditClick = { label ->
                        activeManagingLabelId = label.id
                    },
                    modifier = Modifier
                )
            }
        },
        floatingActionButton = {
            val coroutineScope = rememberCoroutineScope()
            Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                HomeBottomBar(
                    // The Scaffold uses top-only insets so the scrollable content can go edge-to-edge behind the
                    // navigation bar, so the floating toolbar has to apply the bottom inset itself to avoid overlapping it.
                    currentHomeNavigationBarItem = state.currentHomeNavigationBarItem,
                    selectedVirtualSpaceId = state.selectedVirtualSpaceId,
                    beeperLabels = state.beeperLabels,
                    onLabelLongClick = { label ->
                        activeManagingLabelId = label.id
                    },
                    onItemClick = { item ->
                        // scroll to top if selecting the same item
                        if (item == state.currentHomeNavigationBarItem) {
                            val lazyListStateTarget = when (item) {
                                HomeNavigationBarItem.Chats -> roomsLazyListState
                                HomeNavigationBarItem.Spaces -> spacesLazyListState
                            }
                            coroutineScope.launch {
                                if (lazyListStateTarget.firstVisibleItemIndex > 10) {
                                    lazyListStateTarget.scrollToItem(10)
                                }
                                // Also reset the scrollBehavior height offset as it's not triggered by programmatic scrolls
                                scrollBehavior.state.heightOffset = 0f
                                lazyListStateTarget.animateScrollToItem(0)
                            }
                        } else {
                            state.eventSink(HomeEvent.SelectHomeNavigationBarItem(item))
                        }
                    },
                    showSpacesTab = state.showSpacesTab,
                    onSelectVirtualSpace = { spaceId ->
                        state.eventSink(HomeEvent.SelectVirtualSpace(spaceId))
                    },
                    floatingActionButton = {
                        when (state.currentHomeNavigationBarItem) {
                            HomeNavigationBarItem.Chats -> {
                                HomeFloatingActionButton(
                                    onClick = {
                                        if (roomListState.globalSearchState.isEnabled) {
                                            roomListState.globalSearchState.eventSink(GlobalSearchEvent.ToggleSearchVisibility)
                                        } else {
                                            roomListState.eventSink(RoomListEvent.ToggleSearchResults)
                                        }
                                    },
                                    contentDescription = CommonStrings.action_search,
                                    icon = CompoundIcons.Search(),
                                )
                            }
                            HomeNavigationBarItem.Spaces -> {
                                HomeFloatingActionButton(
                                    onClick = onCreateSpaceClick,
                                    contentDescription = CommonStrings.action_create_space,
                                    icon = CompoundIcons.Plus(),
                                )
                            }
                        }
                    },
                    totalUnreadCount = state.totalUnreadCount.toInt(),
                )
                if (state.currentHomeNavigationBarItem == HomeNavigationBarItem.Chats && mcpService != null) {
                    FloatingActionButton(
                        onClick = { showGlobalAiSheet = true },
                    ) {
                        Icon(
                            imageVector = remember { aiSparkleIcon() },
                            contentDescription = "Asistente IA MCP",
                        )
                    }
                }
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
        contentWindowInsets = scaffoldScrollableContentInsets,
        content = { padding ->
            val outerPadding = PaddingValues(
                start = padding.calculateStartPadding(LocalLayoutDirection.current),
                end = padding.calculateEndPadding(LocalLayoutDirection.current),
                // Remove these two lines once https://issuetracker.google.com/issues/436432313 has been fixed
                bottom = padding.calculateBottomPadding(),
                top = padding.calculateTopPadding()
            )
            val contentPadding = PaddingValues(
                bottom = 96.dp,
            )
            // The nested scroll connection is set on the content and not on the Scaffold, else the top bar would
            // consume the scroll events of its own content.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isMinimalistHeaderActive) {
                            Modifier.nestedScroll(minimalHeaderNestedScrollConnection)
                        } else {
                            Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                        }
                    )
            ) {
                when (state.currentHomeNavigationBarItem) {
                    HomeNavigationBarItem.Chats -> {
                        val currentFiltersState by rememberUpdatedState(roomListState.filtersState)
                        val hapticFeedback = LocalHapticFeedback.current
                        val swipeThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
                        val dragOffsetX = remember { androidx.compose.animation.core.Animatable(0f) }
                        val swipeScope = rememberCoroutineScope()
                        val currentLabel = (state.selectedVirtualSpaceId as? io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.LabelSpace)
                            ?.let { labelSpace -> state.beeperLabels.find { it.id == labelSpace.labelId } }
                        val activeFilterStep = SWIPE_FILTER_ORDER.indexOf(
                            roomListState.filtersState.selectedFilters().singleOrNull()
                        ).let { if (it == -1) 0 else it }
                        val filterLazyListStates = remember { mutableMapOf<Int, androidx.compose.foundation.lazy.LazyListState>() }
                        val filterContentCache = remember(state.selectedVirtualSpaceId, roomListState.spaceFiltersState) {
                            mutableMapOf<Int, io.element.android.features.home.impl.roomlist.RoomListContentState>()
                        }
                        filterContentCache[activeFilterStep] = roomListState.contentState
                        val activeListState = filterLazyListStates.getOrPut(activeFilterStep) {
                            if (activeFilterStep == 0) roomsLazyListState else androidx.compose.foundation.lazy.LazyListState()
                        }
                        androidx.compose.runtime.SideEffect {
                            currentActiveLazyListState.value = activeListState
                        }
                        var swipeSlideDirection by remember { mutableStateOf<Int?>(null) }
                        val layoutDirection = LocalLayoutDirection.current
                        val statusBarTopPadding = WindowInsets.safeDrawing
                            .only(WindowInsetsSides.Top)
                            .asPaddingValues()
                            .calculateTopPadding()
                        val effectiveOuterPadding = if (isMinimalistHeaderActive) {
                            PaddingValues(
                                start = outerPadding.calculateStartPadding(layoutDirection),
                                end = outerPadding.calculateEndPadding(layoutDirection),
                                top = (outerPadding.calculateTopPadding() - statusBarTopPadding).coerceAtLeast(0.dp),
                                bottom = outerPadding.calculateBottomPadding(),
                            )
                        } else {
                            outerPadding
                        }
                        val effectiveListContentPadding = if (isMinimalistHeaderActive) {
                            lazyColumnContentPadding + PaddingValues(
                                top = statusBarTopPadding,
                                bottom = 96.dp,
                            )
                        } else {
                            lazyColumnContentPadding + contentPadding
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(effectiveOuterPadding)
                                .consumeWindowInsets(effectiveOuterPadding)
                                .pointerInput(Unit) {
                                    var totalDragX = 0f
                                    var hasTriggered = false
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            totalDragX = 0f
                                            hasTriggered = false
                                        },
                                        onDragEnd = {
                                            val finalDrag = totalDragX
                                            var didSwitch = false
                                            if (!hasTriggered && abs(finalDrag) >= swipeThresholdPx) {
                                                val swipedRight = finalDrag > 0f
                                                swipeSlideDirection = if (swipedRight) -1 else 1
                                                didSwitch = switchFilterOnSwipe(currentFiltersState, swipedRight)
                                                if (didSwitch) {
                                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else {
                                                    swipeSlideDirection = null
                                                }
                                            }
                                            swipeScope.launch {
                                                if (didSwitch) {
                                                    dragOffsetX.snapTo(0f)
                                                } else {
                                                    dragOffsetX.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = androidx.compose.animation.core.spring(
                                                            dampingRatio = 0.82f,
                                                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                                                        ),
                                                    )
                                                }
                                            }
                                            totalDragX = 0f
                                            hasTriggered = false
                                        },
                                        onDragCancel = {
                                            swipeScope.launch {
                                                dragOffsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = androidx.compose.animation.core.spring(
                                                        dampingRatio = 0.82f,
                                                        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                                                    ),
                                                )
                                            }
                                            totalDragX = 0f
                                            hasTriggered = false
                                        },
                                        onHorizontalDrag = { _, dragAmount ->
                                            if (hasTriggered) return@detectHorizontalDragGestures
                                            totalDragX += dragAmount
                                            val clamped = (totalDragX * 0.35f).coerceIn(-swipeThresholdPx * 1.4f, swipeThresholdPx * 1.4f)
                                            swipeScope.launch {
                                                dragOffsetX.snapTo(clamped)
                                            }
                                        },
                                    )
                                },
                        ) {
                            LaunchedEffect(activeFilterStep) {
                                swipeSlideDirection = null
                            }
                            AnimatedContent(
                                modifier = Modifier.graphicsLayer {
                                    translationX = dragOffsetX.value
                                },
                                targetState = activeFilterStep,
                                transitionSpec = {
                                    val forward = swipeSlideDirection?.let { it > 0 } ?: (targetState > initialState)
                                    val enter = slideInHorizontally(
                                        animationSpec = tween(
                                            durationMillis = 250,
                                            easing = FastOutSlowInEasing,
                                        ),
                                    ) { width ->
                                        if (forward) (width * 0.28f).toInt() else -(width * 0.28f).toInt()
                                    } + fadeIn(animationSpec = tween(220))
                                    val exit = slideOutHorizontally(
                                        animationSpec = tween(
                                            durationMillis = 210,
                                            easing = FastOutSlowInEasing,
                                        ),
                                    ) { width ->
                                        if (forward) -(width * 0.24f).toInt() else (width * 0.24f).toInt()
                                    } + fadeOut(animationSpec = tween(150))
                                    enter togetherWith exit
                                },
                                label = "RoomListFilterTransition",
                            ) { step ->
                                val stepContentState = if (step == activeFilterStep) {
                                    roomListState.contentState
                                } else {
                                    filterContentCache[step] ?: roomListState.contentState
                                }
                                val stepLazyListState = filterLazyListStates.getOrPut(step) {
                                    if (step == activeFilterStep) activeListState else androidx.compose.foundation.lazy.LazyListState()
                                }
                                RoomListContentView(
                                    contentState = stepContentState,
                                    filtersState = roomListState.filtersState,
                                    spaceFiltersState = roomListState.spaceFiltersState,
                                    lazyListState = stepLazyListState,
                                    hideInvitesAvatars = roomListState.hideInvitesAvatars,
                                    chatListDensity = roomListState.chatListDensity,
                                    networkAvatarBorderStyle = roomListState.networkAvatarBorderStyle,
                                    networkAvatarBorderUnderline = roomListState.networkAvatarBorderUnderline,
                                    unifiedAvatarsLayout = roomListState.unifiedAvatarsLayout,
                                    showNetworkBadgeDot = roomListState.showNetworkBadgeDot,
                                    onAccountAvatarClick = { targetRoomId -> onRoomClick(targetRoomId) },
                                    activeLabelTitle = currentLabel?.title,
                                    onManageCurrentLabelClick = currentLabel?.let { label ->
                                        { activeManagingLabelId = label.id }
                                    },
                                    eventSink = roomListState.eventSink,
                                    onSetUpRecoveryClick = onSetUpRecoveryClick,
                                    onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                                    onRoomClick = ::onRoomClick,
                                    onCreateRoomClick = onStartChatClick,
                                    contentPadding = effectiveListContentPadding,
                                )
                            }
                            AnimatedVisibility(
                                visible = isMinimalistHeaderActive && !isMinimalHeaderRevealed,
                                enter = fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                                exit = fadeOut(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .zIndex(1f),
                            ) {
                                val scrimBaseColor = LocalCustomAppearance.current?.appCanvasTopColor
                                    ?: ElementTheme.colors.bgCanvasDefault
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(statusBarTopPadding + 18.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to scrimBaseColor.copy(alpha = 0.86f),
                                                0.55f to scrimBaseColor.copy(alpha = 0.56f),
                                                1.0f to Color.Transparent,
                                            )
                                        )
                                )
                            }
                        }
                        SpaceFiltersView(roomListState.spaceFiltersState)
                    }
                    HomeNavigationBarItem.Spaces -> {
                        HomeSpacesView(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(outerPadding)
                                .consumeWindowInsets(outerPadding),
                            contentPadding = lazyColumnContentPadding + contentPadding,
                            state = state.homeSpacesState,
                            lazyListState = spacesLazyListState,
                            onSpaceClick = { spaceId ->
                                state.homeSpacesState.eventSink(HomeSpacesEvent.SelectSpace(spaceId))
                                state.eventSink(HomeEvent.SelectHomeNavigationBarItem(HomeNavigationBarItem.Chats))
                            },
                            onCreateSpaceClick = onCreateSpaceClick,
                            // TODO use actual callbacks for this
                            onExploreClick = {},
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    )
}

private val SWIPE_FILTER_ORDER = listOf<RoomListFilter?>(
    null, // Todos
    RoomListFilter.Unread,
    RoomListFilter.Rooms,
    RoomListFilter.People,
    RoomListFilter.Favourites,
)

private fun switchFilterOnSwipe(
    filtersState: RoomListFiltersState,
    swipedRight: Boolean,
): Boolean {
    val selected = filtersState.selectedFilters().singleOrNull()
    val currentIndex = SWIPE_FILTER_ORDER.indexOf(selected).let { if (it == -1) 0 else it }
    val nextIndex = if (swipedRight) {
        (currentIndex - 1 + SWIPE_FILTER_ORDER.size) % SWIPE_FILTER_ORDER.size
    } else {
        (currentIndex + 1) % SWIPE_FILTER_ORDER.size
    }
    val target = SWIPE_FILTER_ORDER[nextIndex]
    if (target == null) {
        filtersState.eventSink(RoomListFiltersEvent.ClearSelectedFilters)
    } else {
        filtersState.eventSink(RoomListFiltersEvent.SelectExclusiveFilter(target))
    }
    return true
}

@Composable
private fun HomeFloatingActionButton(
    onClick: () -> Unit,
    contentDescription: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector = CompoundIcons.Search(),
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(id = contentDescription),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HomeBottomBar(
    totalUnreadCount: Int,
    currentHomeNavigationBarItem: HomeNavigationBarItem,
    selectedVirtualSpaceId: io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId,
    beeperLabels: kotlinx.collections.immutable.ImmutableList<io.element.android.features.beeperbridge.api.BeeperLabel>,
    showSpacesTab: Boolean,
    onItemClick: (HomeNavigationBarItem) -> Unit,
    onSelectVirtualSpace: (io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId) -> Unit,
    onLabelLongClick: (io.element.android.features.beeperbridge.api.BeeperLabel) -> Unit,
    modifier: Modifier = Modifier,
    floatingActionButton: (@Composable () -> Unit)?,
) {
    HorizontalFloatingToolbar(
        floatingActionButton = floatingActionButton,
        modifier = modifier
            .zIndex(1f),
    ) {
        val isChatsSelected = currentHomeNavigationBarItem == HomeNavigationBarItem.Chats &&
            selectedVirtualSpaceId == io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats
        HorizontalFloatingToolbarItem(
            icon = HomeNavigationBarItem.Chats.icon(isChatsSelected),
            tooltipLabel = stringResource(HomeNavigationBarItem.Chats.labelRes),
            isSelected = isChatsSelected,
            counter = totalUnreadCount.takeIf { it > 0 },
            onClick = {
                onSelectVirtualSpace(io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.AllChats)
                onItemClick(HomeNavigationBarItem.Chats)
            },
        )

        if (showSpacesTab) {
            HorizontalFloatingToolbarSeparator()
            val isSpacesSelected = currentHomeNavigationBarItem == HomeNavigationBarItem.Spaces
            HorizontalFloatingToolbarItem(
                icon = HomeNavigationBarItem.Spaces.icon(isSpacesSelected),
                tooltipLabel = stringResource(HomeNavigationBarItem.Spaces.labelRes),
                isSelected = isSpacesSelected,
                onClick = { onItemClick(HomeNavigationBarItem.Spaces) },
            )
        }

        beeperLabels.forEach { label ->
            key(label.id) {
                HorizontalFloatingToolbarSeparator()
                val isLabelSelected = currentHomeNavigationBarItem == HomeNavigationBarItem.Chats &&
                    selectedVirtualSpaceId == io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.LabelSpace(label.id)
                BeeperLabelBottomBarItem(
                    label = label,
                    isLabelSelected = isLabelSelected,
                    onSelectVirtualSpace = onSelectVirtualSpace,
                    onItemClick = onItemClick,
                    onLabelLongClick = onLabelLongClick,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BeeperLabelBottomBarItem(
    label: BeeperLabel,
    isLabelSelected: Boolean,
    onSelectVirtualSpace: (io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId) -> Unit,
    onItemClick: (HomeNavigationBarItem) -> Unit,
    onLabelLongClick: (BeeperLabel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val emoji = label.emoji
    val hapticFeedback = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .widthIn(min = 56.dp)
            .height(40.dp)
            .clip(CircleShape)
            .background(if (isLabelSelected) ElementTheme.colors.bgCanvasDefault else Color.Transparent)
            .combinedClickable(
                onClick = {
                    onSelectVirtualSpace(io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId.LabelSpace(label.id))
                    onItemClick(HomeNavigationBarItem.Chats)
                },
                onLongClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLabelLongClick(label)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (emoji != null) {
            Text(
                text = emoji,
                fontSize = 18.sp,
            )
        } else {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = CompoundIcons.Favourite(),
                contentDescription = label.title,
                tint = if (isLabelSelected) ElementTheme.colors.iconPrimary else ElementTheme.colors.iconSecondary,
            )
        }
    }
}

internal fun RoomListRoomSummary.contentType() = displayType.ordinal

@PreviewsDayNight
@Composable
internal fun HomeViewPreview(@PreviewParameter(HomeStatePreviewParam::class) state: HomeState) = ElementPreview {
    HomeView(
        homeState = state,
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {}
    )
}

@Preview
@Composable
internal fun HomeViewA11yPreview() = ElementPreview {
    HomeView(
        homeState = aHomeState(),
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {}
    )
}

@PreviewsDayNight
@Composable
internal fun HomeViewMinimalistHeaderHiddenPreview() = ElementPreview {
    val base = aHomeState()
    HomeView(
        homeState = base.copy(
            roomListState = base.roomListState.copy(isMinimalistChatHeaderEnabled = true),
        ),
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {}
    )
}

@PreviewsDayNight
@Composable
internal fun HomeViewMinimalistHeaderRevealedPreview() = ElementPreview {
    val base = aHomeState()
    HomeScaffold(
        state = base.copy(
            roomListState = base.roomListState.copy(isMinimalistChatHeaderEnabled = true),
        ),
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onRoomClick = {},
        onOpenSettings = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onMenuActionClick = {},
        onSwitchToAccount = {},
        initialMinimalHeaderRevealed = true,
    )
}
