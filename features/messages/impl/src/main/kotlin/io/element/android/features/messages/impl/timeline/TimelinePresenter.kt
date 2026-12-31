/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.features.beeperbridge.api.BeeperAiSummaryService
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperInstagramReelResolver
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.features.beeperbridge.api.components.MergedChannelItem
import io.element.android.features.location.api.live.ActiveLiveLocationShareManager
import io.element.android.features.messages.impl.MessagesNavigator
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.UserEventPermissions
import io.element.android.features.messages.impl.crypto.sendfailure.resolve.ResolveVerifiedUserSendFailureEvent
import io.element.android.features.messages.impl.crypto.sendfailure.resolve.ResolveVerifiedUserSendFailureState
import io.element.android.features.messages.impl.timeline.components.MessageShieldData
import io.element.android.features.messages.impl.timeline.factories.TimelineItemsFactory
import io.element.android.features.messages.impl.timeline.factories.TimelineItemsFactoryConfig
import io.element.android.features.messages.impl.timeline.model.NewEventState
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemTypingNotificationModel
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionEvent
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionState
import io.element.android.features.messages.impl.timeline.sendfailure.SendFailureDialogState
import io.element.android.features.messages.impl.typing.TypingNotificationState
import io.element.android.features.messages.impl.userEventPermissions
import io.element.android.features.messages.impl.voicemessages.timeline.RedactedVoiceMessageManager
import io.element.android.features.poll.api.actions.EndPollAction
import io.element.android.features.poll.api.actions.SendPollResponseAction
import io.element.android.features.roomcall.api.RoomCallState
import io.element.android.features.voicetranscription.api.VoiceTranscriptionService
import io.element.android.libraries.androidutils.clipboard.ClipboardHelper
import io.element.android.libraries.androidutils.toast.ToastHelper
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.asEventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import io.element.android.libraries.matrix.api.timeline.item.event.TimelineItemEventOrigin
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.MessageTextSize
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.analytics.api.AnalyticsLongRunningTransaction.DisplayFirstTimelineItems
import io.element.android.services.analytics.api.AnalyticsLongRunningTransaction.NotificationToMessage
import io.element.android.services.analytics.api.AnalyticsLongRunningTransaction.OpenRoom
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analytics.api.finishLongRunningTransaction
import io.element.android.services.analyticsproviders.api.AnalyticsUserData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

const val FOCUS_ON_PINNED_EVENT_DEBOUNCE_DURATION_IN_MILLIS = 200L

@AssistedInject
class TimelinePresenter(
    timelineItemsFactoryCreator: TimelineItemsFactory.Creator,
    private val room: JoinedRoom,
    private val dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
    @Assisted private val navigator: MessagesNavigator,
    private val redactedVoiceMessageManager: RedactedVoiceMessageManager,
    private val sendPollResponseAction: SendPollResponseAction,
    private val endPollAction: EndPollAction,
    private val sessionPreferencesStore: SessionPreferencesStore,
    @Assisted private val timelineController: TimelineController,
    private val timelineItemIndexer: TimelineItemIndexer = TimelineItemIndexer(),
    private val resolveVerifiedUserSendFailurePresenter: Presenter<ResolveVerifiedUserSendFailureState>,
    private val typingNotificationPresenter: Presenter<TypingNotificationState>,
    private val roomCallStatePresenter: Presenter<RoomCallState>,
    private val featureFlagService: FeatureFlagService,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val analyticsService: AnalyticsService,
    private val liveLocationShareManager: ActiveLiveLocationShareManager,
    private val markAsFullyRead: MarkAsFullyRead,
    private val timelineProtectionPresenter: Presenter<TimelineProtectionState>,
    private val beeperMergeRepository: BeeperMergeRepository,
    private val beeperBridgeService: BeeperBridgeService,
    private val beeperAiSummaryService: BeeperAiSummaryService,
    private val beeperInstagramReelResolver: BeeperInstagramReelResolver,
    private val beeperOptimisticReadStore: io.element.android.features.beeperbridge.api.BeeperOptimisticReadStore,
    private val voiceMessagePrefetcher: io.element.android.libraries.voiceplayer.api.VoiceMessagePrefetcher,
    private val voiceTranscriptionService: VoiceTranscriptionService,
    private val clipboardHelper: ClipboardHelper,
    private val toastHelper: ToastHelper,
    private val appPreferencesStore: AppPreferencesStore,
) : Presenter<TimelineState> {
    private val tag = "TimelinePresenter"

    @AssistedFactory
    interface Factory {
        fun create(
            timelineController: TimelineController,
            navigator: MessagesNavigator
        ): TimelinePresenter
    }
    private val timelineItemsFactory: TimelineItemsFactory = timelineItemsFactoryCreator.create(
        config = TimelineItemsFactoryConfig(
            computeReadReceipts = true,
            computeReactions = true,
        )
    )
    private var timelineItems by mutableStateOf<ImmutableList<TimelineItem>>(persistentListOf())

    private var timelineItemsStructureVersion by mutableIntStateOf(0)

    private val focusRequestState: MutableState<FocusRequestState> = mutableStateOf(FocusRequestState.None)

    /**
     * Selection is held by the presenter instance, and not by the composition, so that it survives
     * this timeline being stashed while another screen (i.e. the forward screen) is on top of it.
     */
    private val selectionState: MutableState<SelectionState> = mutableStateOf(SelectionState.Disabled)

    /**
     * Exit the selection mode. Can be called from outside the composition, see [TimelineSelectionOwner].
     */
    fun exitSelectionMode() {
        selectionState.value = SelectionState.Disabled
    }

    @Composable
    override fun present(): TimelineState {
        LaunchedEffect(Unit) {
            val parent = analyticsService.getLongRunningTransaction(OpenRoom)
            analyticsService.startLongRunningTransaction(DisplayFirstTimelineItems, parent)
        }

        val localScope = rememberCoroutineScope()

        val timelineMode = remember { timelineController.mainTimelineMode() }

        val lastReadReceiptId = rememberSaveable { mutableStateOf<EventId?>(null) }

        val roomInfo by room.roomInfoFlow.collectAsState()
        // The fully-read marker is room-wide, so read it from the live timeline whatever the main timeline mode is.
        val roomFullyReadEventId by remember { room.liveTimeline.fullyReadEventIdFlow }.collectAsState(initial = null)

        val aiSummaryState by beeperAiSummaryService.getSummaryStateFlow(room.roomId.value).collectAsState()

        val mergedContacts by beeperMergeRepository.mergedContactsFlow.collectAsState()

        // Identify this contact once whenever mergedContacts or room changes.
        // This is pure in-memory map lookup — no I/O.
        val thisContact by remember(mergedContacts, room.roomId) {
            derivedStateOf {
                mergedContacts.values.find { it.roomIds.contains(room.roomId.value) }
            }
        }

        // Build a stable set of sibling room IDs for this contact so we can filter
        // the global cacheUpdates flow cheaply.
        val siblingRoomIds by remember(thisContact) {
            derivedStateOf {
                thisContact?.roomIds?.toHashSet() ?: hashSetOf<String>()
            }
        }

        // Collect cacheUpdates ONLY when an update concerns one of our siblings.
        // Without this filter, every background cache write for any of the 2500+ rooms
        // on this server triggers a recomposition of the entire chat screen.
        val relevantCacheUpdate = remember(thisContact) { mutableStateOf("") }
        LaunchedEffect(thisContact) {
            beeperBridgeService.cacheUpdates
                .onEach { updatedRoomId ->
                    if (siblingRoomIds.contains(updatedRoomId)) {
                        relevantCacheUpdate.value = updatedRoomId
                    }
                }
                .launchIn(this)
        }

        // Re-build the channel pill list only when our contact or a relevant sibling changes.
        val mergedChannels = remember(thisContact, relevantCacheUpdate.value) {
            val contact = thisContact
            if (contact == null || contact.roomIds.size <= 1) {
                persistentListOf<MergedChannelItem>()
            } else {
                val networkCounts = contact.roomIds.map { sId ->
                    beeperBridgeService.getRoomData(sId)?.network
                        ?: beeperBridgeService.getNetworkForRoom(sId)
                        ?: BeeperNetwork.UNKNOWN
                }.groupingBy { it }.eachCount()

                contact.roomIds.map { siblingId ->
                    val roomData = beeperBridgeService.getRoomData(siblingId)
                    val network = roomData?.network
                        ?: beeperBridgeService.getNetworkForRoom(siblingId)
                        ?: BeeperNetwork.UNKNOWN
                    val isDuplicateNetwork = (networkCounts[network] ?: 0) > 1

                    val rawContactName = contact.displayName.takeIf { it.isNotBlank() && !DisplayNameSanitizer.isNetworkIndicator(it) }
                        ?: roomData?.overrideDisplayName?.takeIf { it.isNotBlank() && !DisplayNameSanitizer.isNetworkIndicator(it) }
                        ?: "Contacto"
                    val contactName = DisplayNameSanitizer.sanitize(rawContactName).ifEmpty { rawContactName }

                    val overrideName = roomData?.overrideDisplayName?.let { DisplayNameSanitizer.sanitize(it) }?.takeIf {
                        it.isNotBlank() && !DisplayNameSanitizer.isNetworkIndicator(it) && !it.equals(contact.displayName, ignoreCase = true)
                    }

                    val pillLabel = if (overrideName != null) {
                        overrideName
                    } else if (contactName.isNotBlank() && !DisplayNameSanitizer.isNetworkIndicator(contactName)) {
                        if (isDuplicateNetwork && network == BeeperNetwork.WHATSAPP) {
                            val phone = BeeperAppLauncher.extractWhatsAppPhone(
                                senderMxid = roomData?.realContactMxid ?: roomData?.botMxid,
                                roomName = roomData?.overrideDisplayName
                            )
                            if (phone != null) {
                                "$contactName (..${phone.takeLast(4)})"
                            } else {
                                contactName
                            }
                        } else {
                            contactName
                        }
                    } else when (network) {
                        BeeperNetwork.WHATSAPP -> {
                            val phone = BeeperAppLauncher.extractWhatsAppPhone(
                                senderMxid = roomData?.realContactMxid ?: roomData?.botMxid,
                                roomName = roomData?.overrideDisplayName
                            )
                            if (isDuplicateNetwork && phone != null) {
                                "WhatsApp (..${phone.takeLast(4)})"
                            } else {
                                "WhatsApp"
                            }
                        }
                        BeeperNetwork.INSTAGRAM -> {
                            val ig = BeeperAppLauncher.extractInstagramUserOrId(
                                senderMxid = roomData?.realContactMxid ?: roomData?.botMxid,
                                roomName = roomData?.overrideDisplayName
                            )
                            if (ig != null) {
                                if (ig.startsWith("@")) ig else "@$ig"
                            } else {
                                "Instagram"
                            }
                        }
                        else -> network.displayName
                    }

                    val avatarUrl = roomData?.overrideAvatarUrl
                        ?: contact.avatarMxc
                    val avatarData = AvatarData(
                        id = siblingId,
                        name = contactName,
                        url = avatarUrl,
                        size = AvatarSize.TimelineRoom,
                    )
                    MergedChannelItem(
                        roomId = siblingId,
                        network = network,
                        displayName = pillLabel,
                        avatarData = avatarData,
                        unreadCount = 0,
                    )
                }.toImmutableList()
            }
        }

        // Refresh sibling room data once per sibling, on the session scope (not the
        // composition coroutine), so heavy SDK calls never block the first render frame.
        val checkedSiblings = remember(room.roomId) { mutableSetOf<String>() }
        LaunchedEffect(thisContact, room.roomId) {
            val contact = thisContact
            if (contact != null) {
                contact.roomIds.forEach { siblingId ->
                    if (!checkedSiblings.contains(siblingId)) {
                        checkedSiblings.add(siblingId)
                        val roomData = beeperBridgeService.getRoomData(siblingId)
                        if (roomData == null || roomData.fromCache || roomData.network == BeeperNetwork.UNKNOWN || roomData.overrideAvatarUrl == null ||
                            roomData.overrideDisplayName == null) {
                            // Launch on the session scope so this work is completely
                            // detached from the composition coroutine — no jank.
                            sessionCoroutineScope.launch {
                                beeperBridgeService.refreshRoomData(siblingId)
                            }
                        }
                    }
                }
            }
        }

        val prevMostRecentItemId = rememberSaveable { mutableStateOf<UniqueId?>(null) }

        val newEventState = remember { mutableStateOf<NewEventState>(NewEventState.None) }
        val messageShieldDialogData: MutableState<MessageShieldData?> = remember { mutableStateOf(null) }
        var sendFailureDialogState by remember { mutableStateOf<SendFailureDialogState>(SendFailureDialogState.Hidden) }

        // Forces [JumpToUnreadState.Hidden] until the SDK pushes a new fully-read marker. Set after a
        // [TimelineEvent.MarkAllAsRead] await completes so the FAB hides without waiting for
        // the SDK to push a refreshed fully-read marker; the after-await ordering means any
        // fully-read marker update racing the mark-as-read call has already landed and can't undo this.
        val suppressJumpToUnread = remember { mutableStateOf(false) }

        val resolveVerifiedUserSendFailureState = resolveVerifiedUserSendFailurePresenter.present()
        val isLive by remember {
            timelineController.isLive()
        }.collectAsState(initial = true)

        val displayThreadSummaries by produceState(false) {
            value = featureFlagService.isFeatureEnabled(FeatureFlags.Threads)
        }
        val displayJumpToUnread by produceState(false) {
            value = featureFlagService.isFeatureEnabled(FeatureFlags.JumpToUnread)
        }
        val useNewTimelineEventRenderer by produceState(false) {
            value = featureFlagService.isFeatureEnabled(FeatureFlags.NewTimelineEventRenderer)
        }
        val timelineFontScale by remember {
            appPreferencesStore.getMessageTextSizeFlow().map { MessageTextSize.scaleOf(it) }
        }.collectAsState(initial = 1f)

        val areTimelineAnimationsEnabled by remember { featureFlagService.isFeatureEnabledFlow(FeatureFlags.TimelineAnimations) }.collectAsState(false)

        val timelineProtectionState = timelineProtectionPresenter.present()

        val isManualReadReceiptsEnabled by remember {
            sessionPreferencesStore.isManualReadReceiptsEnabled()
        }.collectAsState(initial = false)
        val isShowManualReadBannerEnabled by remember {
            sessionPreferencesStore.isShowManualReadBannerEnabled()
        }.collectAsState(initial = true)
        val isShowManualReadBottomEnabled by remember {
            sessionPreferencesStore.isShowManualReadBottomEnabled()
        }.collectAsState(initial = true)
        val isShowManualReadInputBarEnabled by remember {
            sessionPreferencesStore.isShowManualReadInputBarEnabled()
        }.collectAsState(initial = true)
        val isFloatingAiButtonEnabled by remember {
            sessionPreferencesStore.isFloatingAiButtonEnabled()
        }.collectAsState(initial = true)
        val isAutoTranscribeVoiceNotesEnabled by remember {
            sessionPreferencesStore.isAutoTranscribeVoiceNotesEnabled()
        }.collectAsState(initial = false)

        val paginationJob = remember { java.util.concurrent.atomic.AtomicReference<Job?>(null) }

        fun handleEvent(event: TimelineEvent) {
            when (event) {
                is TimelineEvent.LoadMore -> {
                    if (event.direction == Timeline.PaginationDirection.FORWARDS) {
                        if (timelineMode is Timeline.Mode.Thread) {
                            // Do not paginate forwards in thread mode, as it's not supported
                            return
                        }
                        if (focusRequestState.value.isPending()) {
                            return
                        }
                    }
                    if (paginationJob.get()?.isActive == true) {
                        return
                    }
                    val job = localScope.launch {
                        timelineController.paginate(direction = event.direction)
                    }
                    paginationJob.set(job)
                }
                is TimelineEvent.OnScrollFinished -> {
                    if (isLive) {
                        if (event.firstIndex == 0) {
                            newEventState.value = NewEventState.None
                        }
                        Timber.tag(tag).d("## sendReadReceiptIfNeeded firstVisibleIndex: ${event.firstIndex}")
                        sessionCoroutineScope.launch(dispatchers.io) {
                            // Delay slightly so read receipts and room summary updates don't compete with screen transition
                            delay(500.milliseconds)
                            val isManualRead = sessionPreferencesStore.isManualReadReceiptsEnabled().first()
                            if (!isManualRead) {
                                val sendPublicReadReceipts = sessionPreferencesStore.isSendPublicReadReceiptsEnabled().first()
                                sendReadReceiptIfNeeded(
                                    firstVisibleIndex = event.firstIndex,
                                    timelineItems = timelineItems,
                                    lastReadReceiptId = lastReadReceiptId,
                                    readReceiptType = if (sendPublicReadReceipts) ReceiptType.READ else ReceiptType.READ_PRIVATE,
                                )
                            }
                        }
                    } else {
                        newEventState.value = NewEventState.None
                    }
                }
                is TimelineEvent.SendPollResponse -> sessionCoroutineScope.launch {
                    timelineController.invokeOnCurrentTimeline {
                        sendPollResponseAction.execute(
                            timeline = this,
                            pollStartId = event.pollStartId,
                            answerIds = event.answerIds,
                        ).onFailure { error ->
                            Timber.tag(tag).e(error, "Failed to send poll response")
                        }
                    }
                }
                is TimelineEvent.EndPoll -> sessionCoroutineScope.launch {
                    timelineController.invokeOnCurrentTimeline {
                        endPollAction.execute(
                            timeline = this,
                            pollStartId = event.pollStartId,
                        )
                    }
                }
                is TimelineEvent.EditPoll -> {
                    navigator.navigateToEditPoll(event.pollStartId)
                }
                is TimelineEvent.StopLiveLocationShare -> sessionCoroutineScope.launch {
                    liveLocationShareManager.stopShare(room.roomId)
                }
                is TimelineEvent.FocusOnEvent -> room.roomCoroutineScope.launch {
                    focusRequestState.value = FocusRequestState.Requested(event.eventId, event.debounce)
                    delay(event.debounce)
                    Timber.tag(tag).d("Started focus on ${event.eventId}")
                    focusOnEvent(event.eventId, focusRequestState)
                }.start()
                is TimelineEvent.OnFocusEventRender -> {
                    // If there was a pending 'notification tap opens timeline' transaction, finish it now we're focused in the required event
                    analyticsService.finishLongRunningTransaction(NotificationToMessage)

                    focusRequestState.value = focusRequestState.value.onFocusEventRender()
                }
                is TimelineEvent.ClearFocusRequestState -> {
                    focusRequestState.value = FocusRequestState.None
                }
                is TimelineEvent.JumpToLive -> {
                    timelineController.focusOnLive()
                }
                is TimelineEvent.EnterSelectionMode -> {
                    selectionState.value = SelectionState.Active(event.action, persistentSetOf(event.eventId))
                }
                is TimelineEvent.ToggleSelection -> {
                    val current = selectionState.value as? SelectionState.Active ?: return
                    val selected = current.selectedEventIds
                    selectionState.value = when {
                        // Deselecting the last event does not exit selection mode: it is only left explicitly, as on iOS.
                        event.eventId in selected -> current.deselect(setOf(event.eventId))
                        selected.size >= MAX_SELECTION_COUNT -> {
                            snackbarDispatcher.post(SnackbarMessage(R.string.screen_room_maximum_messages_selected))
                            current
                        }
                        else -> current.copy(selectedEventIds = (selected + event.eventId).toImmutableSet())
                    }
                }
                is TimelineEvent.ExitSelectionMode -> {
                    exitSelectionMode()
                }
                TimelineEvent.HideShieldDialog -> messageShieldDialogData.value = null
                TimelineEvent.MarkAllAsRead -> {
                    suppressJumpToUnread.value = true
                    val latestTimestamp = (timelineItems.firstOrNull { it is TimelineItem.Event } as? TimelineItem.Event)
                        ?.sentTimeMillis
                    beeperOptimisticReadStore.markAsRead(
                        roomId = room.roomId.value,
                        latestEventTimestampMs = latestTimestamp,
                    )
                    sessionCoroutineScope.launch {
                        kotlinx.coroutines.coroutineScope {
                            kotlinx.coroutines.launch {
                                val latestEventId = room.liveTimeline.getLatestEventId().getOrElse {
                                    Timber.tag(tag).w(it, "Failed to get latest event id to mark as fully read")
                                    null
                                }
                                if (latestEventId != null) {
                                    markAsFullyRead(room.roomId, latestEventId)
                                }
                            }
                            kotlinx.coroutines.launch {
                                val sendPublicReadReceipts = sessionPreferencesStore.isSendPublicReadReceiptsEnabled().first()
                                val readReceiptType = if (sendPublicReadReceipts) ReceiptType.READ else ReceiptType.READ_PRIVATE
                                room.markAsRead(readReceiptType)
                            }
                            kotlinx.coroutines.launch {
                                room.setUnreadFlag(isUnread = false)
                            }
                        }
                    }
                }
                is TimelineEvent.ShowShieldDialog -> messageShieldDialogData.value = event.messageShieldData
                is TimelineEvent.ShowSendFailureDialog -> {
                    val (_, sendStateFailure) = event.event.pendingSend() ?: return
                    if (sendStateFailure !is LocalEventSendState.Failed) return

                    when (sendStateFailure) {
                        is LocalEventSendState.Failed.VerifiedUser -> {
                            // defer to the resolveVerifiedUserSendFailureState to handle this case,
                            // as it will show a dialog with the right information
                            resolveVerifiedUserSendFailureState.eventSink(ResolveVerifiedUserSendFailureEvent.ComputeForMessage(event.event))
                        }
                        is LocalEventSendState.Failed.InvalidMimeType -> {
                            sendFailureDialogState = SendFailureDialogState.Show(
                                event = event.event,
                                sendFailureType = SendFailureDialogState.SendFailureType.InvalidMimeType(sendStateFailure.mimeType),
                            )
                        }
                        is LocalEventSendState.Failed.MissingMediaContent -> {
                            sendFailureDialogState = SendFailureDialogState.Show(
                                event = event.event,
                                sendFailureType = SendFailureDialogState.SendFailureType.MissingMediaContent,
                            )
                        }
                        is LocalEventSendState.Failed.SendingFromUnverifiedDevice -> {
                            sendFailureDialogState = SendFailureDialogState.Show(
                                event = event.event,
                                sendFailureType = SendFailureDialogState.SendFailureType.SendingFromUnverifiedDevice,
                            )
                        }
                        is LocalEventSendState.Failed.Unknown -> {
                            sendFailureDialogState = SendFailureDialogState.Show(
                                event = event.event,
                                sendFailureType = if (sendStateFailure.error.isNotBlank()) {
                                    SendFailureDialogState.SendFailureType.Error(sendStateFailure.error)
                                } else {
                                    SendFailureDialogState.SendFailureType.Unknown
                                }
                            )
                        }
                    }
                }
                is TimelineEvent.HideSendFailureDialog -> {
                    sendFailureDialogState = SendFailureDialogState.Hidden
                }
                is TimelineEvent.ComputeVerifiedUserSendFailure -> {
                    resolveVerifiedUserSendFailureState.eventSink(ResolveVerifiedUserSendFailureEvent.ComputeForMessage(event.event))
                }
                is TimelineEvent.NavigateToPredecessorOrSuccessorRoom -> {
                    // Navigate to the predecessor or successor room
                    val serverNames = calculateServerNamesForRoom(room)
                    navigator.navigateToRoom(event.roomId, null, serverNames)
                }
                is TimelineEvent.SwitchMergedRoom -> {
                    val serverNames = calculateServerNamesForRoom(room)
                    navigator.switchMergedRoom(event.roomId, serverNames)
                }
                is TimelineEvent.ReorderMergedRooms -> {
                    localScope.launch {
                        val contact = thisContact ?: return@launch
                        beeperMergeRepository.reorderRoomsInMerge(contact.id, event.orderedRoomIds)
                    }
                }
                is TimelineEvent.OpenThread -> {
                    navigator.navigateToThread(
                        threadRootId = event.threadRootEventId,
                        focusedEventId = event.focusedEvent,
                    )
                }
                is TimelineEvent.ValidateMedia -> {
                    timelineProtectionState.eventSink(TimelineProtectionEvent.ValidateContent(event.mediaSources, event.validationState))
                }
                is TimelineEvent.RequestAiSummary -> {
                    localScope.launch {
                        beeperAiSummaryService.generateSummary(
                            roomId = room.roomId.value,
                            roomName = roomInfo.name ?: "este chat",
                            scope = event.scope,
                        )
                    }
                }
                is TimelineEvent.AskAiFollowUp -> {
                    localScope.launch {
                        beeperAiSummaryService.askFollowUp(
                            roomId = room.roomId.value,
                            roomName = roomInfo.name ?: "este chat",
                            query = event.query,
                        )
                    }
                }
                TimelineEvent.DismissAiSummary -> {
                    localScope.launch {
                        beeperAiSummaryService.dismissSummary(room.roomId.value)
                    }
                }
                TimelineEvent.ClearAiHistory -> {
                    localScope.launch {
                        beeperAiSummaryService.clearHistory(room.roomId.value)
                    }
                }
                is TimelineEvent.CopyToClipboard -> {
                    clipboardHelper.copyPlainText(event.text) {
                        toastHelper.show(CommonStrings.common_copied_to_clipboard)
                    }
                }
            }
        }

        LaunchedEffect(Unit) {
            timelineItemsFactory.timelineItems
                .map { newTimelineItems ->
                    newTimelineItems.toImmutableList() to timelineItemIndexer.process(newTimelineItems)
                }
                .flowOn(dispatchers.computation)
                .onEach { (newTimelineItems, newStructureVersion) ->
                    timelineItems = newTimelineItems
                    timelineItemsStructureVersion = newStructureVersion
                    analyticsService.run {
                        finishLongRunningTransaction(DisplayFirstTimelineItems)
                        finishLongRunningTransaction(OpenRoom)
                    }
                }
                .launchIn(this)

            // Drop the selected events which the action cannot be applied to anymore, for instance because the message has been deleted.
            timelineItemsFactory.timelineItems
                .map { items -> selectionState.value.eventIdsToDeselect(items) }
                .filter { eventIdsToDeselect -> eventIdsToDeselect.isNotEmpty() }
                .flowOn(dispatchers.computation)
                .onEach { eventIdsToDeselect -> selectionState.value = selectionState.value.deselect(eventIdsToDeselect) }
                .launchIn(this)

            timelineController.timelineItems()
                .onEach { items ->
                    val parent = analyticsService.getLongRunningTransaction(DisplayFirstTimelineItems)
                    val transaction = parent?.startChild("timelineItemsFactory.replaceWith", "Processing timeline items")
                    transaction?.putExtraData(AnalyticsUserData.TIMELINE_ITEM_COUNT, items.count().toString())
                    timelineItemsFactory.replaceWith(timelineItems = items)
                    transaction?.finish()
                }
                .onEach(redactedVoiceMessageManager::onEachMatrixTimelineItem)
                .flowOn(dispatchers.computation)
                .launchIn(this)
        }

        LaunchedEffect(timelineItems.size) {
            computeNewItemState(timelineItems, prevMostRecentItemId, newEventState)
        }

        // Keyed on [timelineItemsStructureVersion] (not just .size) so we re-scan when the read marker
        // advances in place — the SDK swaps the marker virtual item to a new position without
        // changing the list length, e.g. when [markRoomAsFullyRead] is sent while at the bottom
        // of the room.
        //
        // The state has three shapes:
        //  - InWindow: the SDK has materialised a virtual ReadMarker item in the loaded window;
        //    tapping the FAB smoothly scrolls to its index.
        //  - OutOfWindow: the marker event is older than the loaded window, so the SDK gives us
        //    only the event id via Timeline.fullyReadEventIdFlow; tapping triggers a focused-event
        //    load via the existing TimelineEvent.FocusOnEvent path.
        //  - Hidden: feature flag off, no marker, caught-up (marker loaded but no virtual item),
        //    or initial load (no items yet).
        val optimisticReadOverrides by beeperOptimisticReadStore.overrides.collectAsState()
        val isOptimisticallyMarkedRead = optimisticReadOverrides[room.roomId.value]?.state ==
            io.element.android.features.beeperbridge.api.OptimisticReadState.MARKED_READ

        val prefetchedVoiceUrls = remember(room.roomId) { mutableSetOf<String>() }
        LaunchedEffect(timelineItemsStructureVersion) {
            val voiceItems = timelineItems
                .asSequence()
                .filterIsInstance<TimelineItem.Event>()
                .mapNotNull { it.content as? io.element.android.features.messages.impl.timeline.model.event.TimelineItemVoiceContent }
                .filter { it.mediaSource.safeUrl.isNotBlank() && prefetchedVoiceUrls.add(it.mediaSource.safeUrl) }
                .take(MAX_VOICE_PREFETCH_COUNT)
                .toList()
            voiceItems.forEach { voice ->
                voiceMessagePrefetcher.prefetch(
                    mediaSource = voice.mediaSource,
                    mimeType = voice.mimeType,
                    filename = voice.filename,
                )
            }
        }

        val jumpToUnread = remember { mutableStateOf<JumpToUnreadState>(JumpToUnreadState.Hidden) }
        // The SDK is authoritative again once it pushes a new fully-read marker, so drop the
        // post-mark-as-read suppression and let the recompute below pick up the new value.
        LaunchedEffect(newEventState.value) {
            if (newEventState.value is NewEventState.FromOther) {
                suppressJumpToUnread.value = false
            }
        }
        LaunchedEffect(roomFullyReadEventId) {
            suppressJumpToUnread.value = false
        }

        LaunchedEffect(
            timelineItemsStructureVersion,
            displayJumpToUnread,
            roomFullyReadEventId,
            roomInfo.numUnreadMessages,
            suppressJumpToUnread.value,
            isOptimisticallyMarkedRead,
        ) {
            if (!displayJumpToUnread || suppressJumpToUnread.value || isOptimisticallyMarkedRead) {
                jumpToUnread.value = JumpToUnreadState.Hidden
                return@LaunchedEffect
            }
            val items = timelineItems
            val fullyReadEventId = roomFullyReadEventId
            val hasUnreadMessages = roomInfo.numUnreadMessages > 0
            val markerIndex = withContext(dispatchers.computation) {
                items.indexOfFirst {
                    (it as? TimelineItem.Virtual)?.model is TimelineItemReadMarkerModel
                }
            }
            jumpToUnread.value = when {
                markerIndex >= 0 -> JumpToUnreadState.InWindow(markerIndex)
                // Out-of-window only when there is genuinely unread *displayable* content
                // (numUnreadMessages counts "interesting" messages, never state/hidden events) AND
                // the marker event isn't merely an in-window item we don't render. isKnown is the
                // cheap display-index check; isEventLoaded falls back to the SDK to tell
                // "in window but not displayed" apart from "genuinely out of window".
                fullyReadEventId != null &&
                    hasUnreadMessages &&
                    items.isNotEmpty() &&
                    !timelineItemIndexer.isKnown(fullyReadEventId) &&
                    !timelineController.activeTimelineFlow().value.isEventLoaded(fullyReadEventId) ->
                    JumpToUnreadState.OutOfWindow(fullyReadEventId)
                else -> JumpToUnreadState.Hidden
            }
        }

        // Keyed on [timelineItemsStructureVersion] (not just .size) so we re-resolve the index when a focused
        // timeline loads with the same item count as the window it replaced — e.g. jumping to an
        // out-of-window read marker in a busy room, where both windows fill to the same page size.
        // With .size as the key the effect wouldn't re-run, the focused event's index would stay
        // unresolved, and the scroll would never fire until a second tap.
        LaunchedEffect(timelineItemsStructureVersion, focusRequestState.value) {
            val currentFocusRequestState = focusRequestState.value
            if (currentFocusRequestState is FocusRequestState.Success && !currentFocusRequestState.rendered) {
                val eventId = currentFocusRequestState.eventId
                if (timelineItemIndexer.isKnown(eventId)) {
                    val index = timelineItemIndexer.indexOf(eventId)
                    focusRequestState.value = FocusRequestState.Success(eventId = eventId, index = index)
                } else {
                    Timber.w("Unknown timeline item for focused item, can't render focus")
                }
            }
        }

        val typingNotificationState = typingNotificationPresenter.present()
        val roomCallState = roomCallStatePresenter.present()
        val userEventPermissions by room.permissionsAsState(UserEventPermissions.DEFAULT) { perms ->
            perms.userEventPermissions()
        }
        val isBeeperFakeDm = remember(room.roomId) { beeperBridgeService.isFakeDm(room.roomId.value) }
        val isDm = roomInfo.isDm || isBeeperFakeDm
        val renderReadReceipts by sessionPreferencesStore.isRenderReadReceiptsEnabled().collectAsState(initial = true)
        val timelineRoomInfo by remember(typingNotificationState, roomCallState, roomInfo, isDm, renderReadReceipts, isManualReadReceiptsEnabled, isShowManualReadBannerEnabled) {
            derivedStateOf {
                TimelineRoomInfo(
                    roomId = room.roomId,
                    currentUserId = room.sessionId,
                    name = roomInfo.name,
                    isDm = isDm,
                    renderReadReceipts = renderReadReceipts,
                    userHasPermissionToSendMessage = userEventPermissions.canSendMessage,
                    userHasPermissionToSendReaction = userEventPermissions.canSendReaction,
                    roomCallState = roomCallState,
                    pinnedEventIds = roomInfo.pinnedEventIds,
                    typingNotificationState = typingNotificationState,
                    predecessorRoom = room.predecessorRoom(),
                    isManualReadReceiptsEnabled = isManualReadReceiptsEnabled,
                    isShowManualReadBannerEnabled = isShowManualReadBannerEnabled,
                )
            }
        }

        val hasUnreadMarker = remember(timelineItemsStructureVersion) {
            timelineItems.any { (it as? TimelineItem.Virtual)?.model is TimelineItemReadMarkerModel }
        }
        val lastRealMessage = remember(timelineItemsStructureVersion) {
            timelineItems.firstOrNull { it is TimelineItem.Event } as? TimelineItem.Event
        }
        val isLastMessageMine = lastRealMessage?.isMine == true
        val isRoomUnread = (roomInfo.numUnreadMessages > 0 ||
            roomInfo.numUnreadNotifications > 0 ||
            roomInfo.notificationCount > 0 ||
            roomInfo.numUnreadMentions > 0 ||
            roomInfo.isMarkedUnread ||
            hasUnreadMarker ||
            newEventState.value is NewEventState.FromOther) &&
            !(isLastMessageMine && !roomInfo.isMarkedUnread && roomInfo.numUnreadMessages == 0L && roomInfo.numUnreadNotifications == 0L &&
                roomInfo.notificationCount == 0L &&
                !hasUnreadMarker)

        val hasUnreadMessages = isRoomUnread && !suppressJumpToUnread.value && !isOptimisticallyMarkedRead

        LaunchedEffect(focusRequestState.value) {
            Timber.tag(tag).d("Timeline: $timelineMode | focus state: ${focusRequestState.value}")
        }

        return TimelineState(
            timelineItems = timelineItems,
            timelineMode = timelineMode,
            timelineRoomInfo = timelineRoomInfo,
            newEventState = newEventState.value,
            isLive = isLive,
            focusRequestState = focusRequestState.value,
            messageShieldDialogData = messageShieldDialogData.value,
            resolveVerifiedUserSendFailureState = resolveVerifiedUserSendFailureState,
            sendFailureDialogState = sendFailureDialogState,
            displayThreadSummaries = displayThreadSummaries,
            displayJumpToUnread = displayJumpToUnread,
            jumpToUnread = jumpToUnread.value,
            selectionState = selectionState.value,
            useNewTimelineEventRenderer = useNewTimelineEventRenderer,
            hasUnreadMessages = hasUnreadMessages,
            isManualReadReceiptsEnabled = isManualReadReceiptsEnabled,
            isShowManualReadBannerEnabled = isShowManualReadBannerEnabled,
            isShowManualReadBottomEnabled = isShowManualReadBottomEnabled,
            isShowManualReadInputBarEnabled = isShowManualReadInputBarEnabled,
            mergedChannels = mergedChannels,
            aiSummaryState = aiSummaryState,
            isFloatingAiButtonEnabled = isFloatingAiButtonEnabled,
            isAutoTranscribeVoiceNotesEnabled = isAutoTranscribeVoiceNotesEnabled,
            voiceTranscriptionService = voiceTranscriptionService,
            beeperInstagramReelResolver = beeperInstagramReelResolver,
            timelineFontScale = timelineFontScale,
            areTimelineAnimationsEnabled = areTimelineAnimationsEnabled,
            eventSink = ::handleEvent,
        )
    }

    private suspend fun focusOnEvent(
        eventId: EventId,
        focusRequestState: MutableState<FocusRequestState>,
    ) {
        if (timelineItemIndexer.isKnown(eventId)) {
            val index = timelineItemIndexer.indexOf(eventId)
            focusRequestState.value = FocusRequestState.Success(eventId = eventId, index = index)
            return
        }

        Timber.tag(tag).d("Event $eventId not found in the loaded timeline, loading a focused timeline")
        focusRequestState.value = FocusRequestState.Loading(eventId = eventId)

        val threadId = room.threadRootIdForEvent(eventId).getOrElse {
            focusRequestState.value = FocusRequestState.Failure(it)
            return
        }

        if (timelineController.mainTimelineMode() is Timeline.Mode.Thread && threadId == null) {
            // We are in a thread timeline, and the event isn't part of a thread, we need to navigate back to the room
            focusRequestState.value = FocusRequestState.None
            navigator.navigateToRoom(room.roomId, eventId, calculateServerNamesForRoom(room))
        } else {
            Timber.tag(tag).d("Focusing on event $eventId - thread $threadId")
            timelineController.focusOnEvent(eventId, threadId)
                .onSuccess { result ->
                    when (result) {
                        is EventFocusResult.FocusedOnLive -> {
                            focusRequestState.value = FocusRequestState.Success(eventId = eventId)
                        }
                        is EventFocusResult.IsInThread -> {
                            val currentThreadId = (timelineController.mainTimelineMode() as? Timeline.Mode.Thread)?.threadRootId
                            if (currentThreadId == result.threadId) {
                                // It's the same thread, we just focus on the event
                                focusRequestState.value = FocusRequestState.Success(eventId = eventId)
                            } else {
                                focusRequestState.value = FocusRequestState.Success(eventId = result.threadId.asEventId())
                                // It's part of a thread we're not in, let's open it in another timeline
                                navigator.navigateToThread(result.threadId, eventId)
                            }
                        }
                    }
                }
                .onFailure {
                    focusRequestState.value = FocusRequestState.Failure(it)
                }
        }
    }

    /**
     * This method compute the hasNewItem state passed as a [MutableState] each time the timeline items size changes.
     * Basically, if we got new timeline event from sync or local, either from us or another user, we update the state so we tell we have new items.
     * The state never goes back to None from this method, but need to be reset from somewhere else.
     */
    private suspend fun computeNewItemState(
        timelineItems: ImmutableList<TimelineItem>,
        prevMostRecentItemId: MutableState<UniqueId?>,
        newEventState: MutableState<NewEventState>,
    ) = withContext(dispatchers.computation) {
        // FromMe is prioritized over FromOther, so skip if we already have a FromMe
        if (newEventState.value == NewEventState.FromMe) {
            return@withContext
        }
        val newMostRecentItem = timelineItems.firstOrNull {
            // Ignore typing item
            (it as? TimelineItem.Virtual)?.model !is TimelineItemTypingNotificationModel
        }
        val prevMostRecentItemIdValue = prevMostRecentItemId.value
        val newMostRecentItemId = newMostRecentItem?.identifier()
        val hasNewEvent = prevMostRecentItemIdValue != null &&
            newMostRecentItem is TimelineItem.Event &&
            newMostRecentItem.origin != TimelineItemEventOrigin.PAGINATION &&
            newMostRecentItemId != prevMostRecentItemIdValue

        if (hasNewEvent) {
            // Scroll to bottom if the new event is from me, even if sent from another device
            newEventState.value = if (newMostRecentItem.isMine) NewEventState.FromMe else NewEventState.FromOther
        }
        prevMostRecentItemId.value = newMostRecentItemId
    }

    private fun CoroutineScope.sendReadReceiptIfNeeded(
        firstVisibleIndex: Int,
        timelineItems: ImmutableList<TimelineItem>,
        lastReadReceiptId: MutableState<EventId?>,
        readReceiptType: ReceiptType,
    ) = launch(dispatchers.computation) {
        // If we are at the bottom of timeline, we mark the room as read.
        if (firstVisibleIndex == 0) {
            timelineController.invokeOnCurrentTimeline {
                markAsRead(receiptType = readReceiptType)
            }
        } else {
            // Get last valid EventId seen by the user, as the first index might refer to a Virtual item
            val eventId = getLastEventIdBeforeOrAt(firstVisibleIndex, timelineItems)
            if (eventId != null && eventId != lastReadReceiptId.value) {
                lastReadReceiptId.value = eventId
                timelineController.invokeOnCurrentTimeline {
                    sendReadReceipt(eventId = eventId, receiptType = readReceiptType)
                }
            }
        }
    }

    private fun getLastEventIdBeforeOrAt(index: Int, items: ImmutableList<TimelineItem>): EventId? {
        for (i in index until items.count()) {
            val item = items[i]
            if (item is TimelineItem.Event) {
                return item.eventId
            }
        }
        return null
    }
}

private fun FocusRequestState.onFocusEventRender(): FocusRequestState {
    return when (this) {
        is FocusRequestState.Success -> copy(rendered = true)
        FocusRequestState.None,
        is FocusRequestState.Requested,
        is FocusRequestState.Loading,
        is FocusRequestState.Failure -> this
    }
}

private fun FocusRequestState.isPending(): Boolean {
    return when (this) {
        is FocusRequestState.Requested,
        is FocusRequestState.Loading -> true
        is FocusRequestState.Success -> !rendered
        FocusRequestState.None,
        is FocusRequestState.Failure -> false
    }
}

// Workaround for not having the server names available, get possible server names from the user ids of the room members
private fun calculateServerNamesForRoom(room: JoinedRoom): List<String> {
    // If we have no room members, return right ahead
    val serverNames = room.membersStateFlow.value.roomMembers() ?: return emptyList()

    // Otherwise get the three most common server names from the user ids of the room members
    return serverNames
        .mapNotNull { it.userId.domainName }
        .groupingBy { it }
        .eachCount()
        .let { map ->
            map.keys.sortedByDescending { map[it] }
        }
        .take(3)
}

private const val MAX_VOICE_PREFETCH_COUNT = 5
