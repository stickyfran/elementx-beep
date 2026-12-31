/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import im.vector.app.features.analytics.plan.PinUnpinAction
import io.element.android.appconfig.MessageComposerConfig
import io.element.android.features.location.api.live.ActiveLiveLocationShareManager
import io.element.android.features.location.api.live.isCurrentlySharing
import io.element.android.features.messages.api.timeline.HtmlConverterProvider
import io.element.android.features.messages.impl.MessagesState.Threads
import io.element.android.features.messages.impl.actionlist.ActionListState
import io.element.android.features.messages.impl.actionlist.model.TimelineItemAction
import io.element.android.features.messages.impl.crypto.identity.IdentityChangeState
import io.element.android.features.messages.impl.link.LinkState
import io.element.android.features.messages.impl.messagecomposer.MessageComposerEvent
import io.element.android.features.messages.impl.messagecomposer.MessageComposerState
import io.element.android.features.messages.impl.pinned.banner.PinnedMessagesBannerState
import io.element.android.features.messages.impl.timeline.MarkAsFullyRead
import io.element.android.features.messages.impl.timeline.SelectionAction
import io.element.android.features.messages.impl.timeline.SelectionState
import io.element.android.features.messages.impl.timeline.TimelineController
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.TimelineState
import io.element.android.features.messages.impl.timeline.components.customreaction.CustomReactionState
import io.element.android.features.messages.impl.timeline.components.reactionsummary.ReactionSummaryState
import io.element.android.features.messages.impl.timeline.components.receipt.bottomsheet.ReadReceiptBottomSheetState
import io.element.android.features.messages.impl.timeline.isSelectionModeActive
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemThreadInfo
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEncryptedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContentWithAttachment
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLegacyCallInviteContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLocationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemPollContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemUnknownContent
import io.element.android.features.messages.impl.timeline.model.event.captionOrNull
import io.element.android.features.messages.impl.timeline.model.event.htmlCaptionOrNull
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionState
import io.element.android.features.messages.impl.timeline.selectedEventIdsInTimelineOrder
import io.element.android.features.messages.impl.voicemessages.composer.DefaultVoiceMessageComposerPresenter
import io.element.android.features.roomcall.api.RoomCallState
import io.element.android.features.roommembermoderation.api.RoomMemberModerationEvent
import io.element.android.features.roommembermoderation.api.RoomMemberModerationState
import io.element.android.libraries.androidutils.clipboard.ClipboardHelper
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.core.toThreadId
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.encryption.identity.IdentityState
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.room.history.RoomHistoryVisibility
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.SendTarget
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.ui.messages.reply.map
import io.element.android.libraries.matrix.ui.model.dmUserStatus
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.room.getDirectRoomMember
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

@AssistedInject
class MessagesPresenter(
    @Assisted private val navigator: MessagesNavigator,
    private val room: JoinedRoom,
    @Assisted private val composerPresenter: Presenter<MessageComposerState>,
    voiceMessageComposerPresenterFactory: DefaultVoiceMessageComposerPresenter.Factory,
    @Assisted private val timelinePresenter: Presenter<TimelineState>,
    private val timelineProtectionPresenter: Presenter<TimelineProtectionState>,
    private val identityChangeStatePresenter: Presenter<IdentityChangeState>,
    private val linkPresenter: Presenter<LinkState>,
    @Assisted private val actionListPresenter: Presenter<ActionListState>,
    private val customReactionPresenter: Presenter<CustomReactionState>,
    private val reactionSummaryPresenter: Presenter<ReactionSummaryState>,
    private val readReceiptBottomSheetPresenter: Presenter<ReadReceiptBottomSheetState>,
    private val pinnedMessagesBannerPresenter: Presenter<PinnedMessagesBannerState>,
    private val roomCallStatePresenter: Presenter<RoomCallState>,
    private val roomMemberModerationPresenter: Presenter<RoomMemberModerationState>,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val dispatchers: CoroutineDispatchers,
    private val clipboardHelper: ClipboardHelper,
    private val htmlConverterProvider: HtmlConverterProvider,
    private val buildMeta: BuildMeta,
    @Assisted private val timelineController: TimelineController,
    private val permalinkParser: PermalinkParser,
    private val analyticsService: AnalyticsService,
    private val encryptionService: EncryptionService,
    private val featureFlagService: FeatureFlagService,
    private val addRecentEmoji: AddRecentEmoji,
    private val markAsFullyRead: MarkAsFullyRead,
    private val liveLocationShareManager: ActiveLiveLocationShareManager,
    private val sessionPreferencesStore: SessionPreferencesStore,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val beeperStickersRepository: io.element.android.features.beeperbridge.api.BeeperStickersRepository =
        io.element.android.features.beeperbridge.api.FakeBeeperStickersRepository(),
    private val beeperBridgeService: io.element.android.features.beeperbridge.api.BeeperBridgeService,
    private val beeperMergeRepository: io.element.android.features.beeperbridge.api.BeeperMergeRepository,
    private val beeperContactResolver: io.element.android.features.beeperbridge.api.BeeperContactResolver,
    private val beeperAppLauncher: io.element.android.features.beeperbridge.api.BeeperAppLauncher,
    private val beeperOptimisticReadStore: io.element.android.features.beeperbridge.api.BeeperOptimisticReadStore,
) : Presenter<MessagesState> {
    @AssistedFactory
    interface Factory {
        fun create(
            navigator: MessagesNavigator,
            composerPresenter: Presenter<MessageComposerState>,
            timelinePresenter: Presenter<TimelineState>,
            actionListPresenter: Presenter<ActionListState>,
            timelineController: TimelineController,
        ): MessagesPresenter
    }

    private val voiceMessageComposerPresenter = voiceMessageComposerPresenterFactory.create(
        timelineMode = timelineController.mainTimelineMode()
    )

    private val markingAsReadAndExiting = AtomicBoolean(false)

    @Composable
    override fun present(): MessagesState {
        htmlConverterProvider.Update()

        val coroutineScope = rememberCoroutineScope()
        val roomInfo by room.roomInfoFlow.collectAsState()
        val localCoroutineScope = rememberCoroutineScope()
        val composerState = composerPresenter.present()
        val voiceMessageComposerState = voiceMessageComposerPresenter.present()
        val timelineState = timelinePresenter.present()
        val timelineProtectionState = timelineProtectionPresenter.present()
        val identityChangeState = identityChangeStatePresenter.present()
        val actionListState = actionListPresenter.present()
        val linkState = linkPresenter.present()
        val customReactionState = customReactionPresenter.present()
        val reactionSummaryState = reactionSummaryPresenter.present()
        val readReceiptBottomSheetState = readReceiptBottomSheetPresenter.present()
        val pinnedMessagesBannerState = pinnedMessagesBannerPresenter.present()
        val roomCallState = roomCallStatePresenter.present()
        val roomMemberModerationState = roomMemberModerationPresenter.present()
        val threadsList by produceState(persistentListOf()) {
            room.threadsListService.subscribeToItemUpdates()
                .onStart { room.threadsListService.paginate() }
                .collectLatest { value = it.toImmutableList() }
        }

        val canOpenThreadList by featureFlagService.isFeatureEnabledFlow(FeatureFlags.Threads).collectAsState(initial = false)
        val isCurrentlySharingLiveLocationInRoom by remember { liveLocationShareManager.isCurrentlySharing(room.roomId) }.collectAsState()

        val userEventPermissions by room.permissionsAsState(UserEventPermissions.DEFAULT) { perms ->
            perms.userEventPermissions()
        }

        val roomAvatar by remember {
            derivedStateOf { roomInfo.avatarData() }
        }
        val heroes by remember {
            derivedStateOf { roomInfo.heroes().toImmutableList() }
        }

        var hasDismissedInviteDialog by rememberSaveable {
            mutableStateOf(false)
        }

        LaunchedEffect(Unit) {
            // Remove the unread flag on entering but don't send read receipts
            // as those will be handled by the timeline.
            // Delay slightly so we don't trigger room summary updates in the home screen while the transition is animating.
            delay(500.milliseconds)
            withContext(dispatchers.io) {
                val isManualRead = sessionPreferencesStore.isManualReadReceiptsEnabled().first()
                if (!isManualRead) {
                    room.setUnreadFlag(isUnread = false)
                }

                // If for some reason the encryption state is unknown, fetch it
                if (roomInfo.isEncrypted == null) {
                    room.getUpdatedIsEncrypted()
                }
            }
        }

        val inviteProgress = remember { mutableStateOf<AsyncData<Unit>>(AsyncData.Uninitialized) }
        var showReinvitePrompt by remember { mutableStateOf(false) }
        val composerHasFocus by remember { derivedStateOf { composerState.textEditorState.hasFocus() } }
        LaunchedEffect(hasDismissedInviteDialog, composerHasFocus, roomInfo) {
            withContext(dispatchers.io) {
                showReinvitePrompt = !hasDismissedInviteDialog && composerHasFocus && roomInfo.isDm && roomInfo.activeMembersCount == 1L
            }
        }

        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()

        var dmUserVerificationState by remember { mutableStateOf<IdentityState?>(null) }

        val membersState by room.membersStateFlow.collectAsState()
        val dmRoomMember by room.getDirectRoomMember(membersState)
        val roomMemberIdentityStateChanges = identityChangeState.roomMemberIdentityStateChanges

        // The top bar should show a "history" icon if:
        //   * The room is encrypted, and:
        //   * The room's history_visibility allows future users to see content.
        val topBarSharedHistoryIcon = roomInfo.sharedHistoryIcon()

        LifecycleResumeEffect(dmRoomMember, roomInfo.isEncrypted) {
            if (roomInfo.isEncrypted == true) {
                val dmRoomMemberId = dmRoomMember?.userId
                localCoroutineScope.launch(dispatchers.io) {
                    dmRoomMemberId?.let { userId ->
                        val state = roomMemberIdentityStateChanges.find { it.identityRoomMember.userId == userId }?.identityState
                            ?: encryptionService.getUserIdentity(userId).getOrNull()
                        withContext(dispatchers.main) {
                            dmUserVerificationState = state
                        }
                    }
                }
            }
            onPauseOrDispose {}
        }

        val redactEventAction = remember { mutableStateOf<AsyncAction<Unit>>(AsyncAction.Uninitialized) }

        val areAnimationsEnabled by featureFlagService.isFeatureEnabledFlow(FeatureFlags.StickerAndCameraAnimations)
            .collectAsState(initial = true)
        val exitChatOnKeyboardBack by featureFlagService.isFeatureEnabledFlow(FeatureFlags.ExitChatOnKeyboardBack)
            .collectAsState(initial = false)

        fun handleEvent(event: MessagesEvent) {
            when (event) {
                is MessagesEvent.HandleAction -> {
                    localCoroutineScope.handleTimelineAction(
                        action = event.action,
                        targetEvent = event.event,
                        composerState = composerState,
                        enableTextFormatting = composerState.showTextFormatting,
                        timelineState = timelineState,
                        timelineProtectionState = timelineProtectionState,
                        redactEventAction = redactEventAction,
                    )
                }
                is MessagesEvent.ConfirmSelectionAction -> {
                    val selection = timelineState.selectionState as? SelectionState.Active
                    if (selection != null) {
                        when (selection.action) {
                            SelectionAction.Forward -> {
                                navigator.forwardEvents(timelineState.selectedEventIdsInTimelineOrder())
                            }
                        }
                    }
                }
                is MessagesEvent.ConfirmRedact -> {
                    val confirming = redactEventAction.value as? MessagesState.ConfirmingRedaction
                    redactEventAction.value = AsyncAction.Uninitialized
                    if (confirming != null) {
                        localCoroutineScope.launch {
                            redact(confirming.eventId.toEventOrTransactionId(), event.reason?.takeIf { it.isNotBlank() })
                        }
                    }
                }
                MessagesEvent.CancelRedact -> {
                    redactEventAction.value = AsyncAction.Uninitialized
                }
                is MessagesEvent.ToggleReaction -> {
                    localCoroutineScope.toggleReaction(event.emoji, event.eventOrTransactionId)
                }
                is MessagesEvent.InviteDialogDismissed -> {
                    hasDismissedInviteDialog = true

                    if (event.action == InviteDialogAction.Invite) {
                        localCoroutineScope.reinviteOtherUser(inviteProgress)
                    }
                }
                is MessagesEvent.OnUserClicked -> {
                    roomMemberModerationState.eventSink(RoomMemberModerationEvent.ShowActionsForUser(event.user))
                }
                MessagesEvent.StopLiveLocationShare -> {
                    localCoroutineScope.launch {
                        liveLocationShareManager.stopShare(room.roomId)
                            .onFailure {
                                Timber.e(it, "Failed to stop live location share for roomId=${room.roomId}")
                                snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
                            }
                    }
                }
                MessagesEvent.ShowLiveLocationShare -> {
                    navigator.navigateToCurrentLiveLocation()
                }
                is MessagesEvent.MarkAsFullyReadAndExit -> if (!markingAsReadAndExiting.getAndSet(true)) {
                    coroutineScope.launch {
                        val isManualRead = sessionPreferencesStore.isManualReadReceiptsEnabled().first()
                        if (!isManualRead) {
                            beeperOptimisticReadStore.markAsRead(room.roomId.value)
                            val latestEventId = room.liveTimeline.getLatestEventId().getOrElse {
                                Timber.w(it, "Failed to get latest event id to mark as fully read")
                                null
                            }
                            latestEventId?.let { eventId ->
                                sessionCoroutineScope.launch {
                                    markAsFullyRead(room.roomId, eventId)
                                }
                            }
                        }
                        navigator.close()
                    }.invokeOnCompletion {
                        markingAsReadAndExiting.set(false)
                    }
                }
                is MessagesEvent.DialPhone -> {
                    beeperAppLauncher.dialPhoneNumber(event.phone)
                }
                is MessagesEvent.CallWhatsAppVoice -> {
                    beeperAppLauncher.callWhatsAppVoice(event.phone)
                }
                is MessagesEvent.CallWhatsAppVideo -> {
                    beeperAppLauncher.callWhatsAppVideo(event.phone)
                }
                is MessagesEvent.OpenInstagram -> {
                    beeperAppLauncher.openInstagram(
                        userOrId = event.target.ifBlank { null },
                        roomId = room.roomId.value,
                        roomName = roomInfo.name,
                    )
                }
            }
        }

        val mergedContactsMap by beeperMergeRepository.mergedContactsFlow.collectAsState()
        val currentMerge = remember(mergedContactsMap, room.roomId.value) {
            mergedContactsMap.values.find { it.roomIds.contains(room.roomId.value) }
        }
        var bridgeCacheTick by remember(room.roomId.value) { mutableStateOf(0) }
        LaunchedEffect(room.roomId.value, currentMerge) {
            beeperBridgeService.refreshRoomData(room.roomId.value)
            currentMerge?.roomIds?.forEach { siblingId ->
                if (siblingId != room.roomId.value) {
                    val existing = beeperBridgeService.getRoomData(siblingId)
                    if (existing == null || existing.fromCache || existing.realContactMxid == null) {
                        beeperBridgeService.refreshRoomData(siblingId)
                    }
                }
            }
            bridgeCacheTick++
            beeperBridgeService.cacheUpdates.collect { updatedRoomId ->
                if (updatedRoomId == room.roomId.value || currentMerge?.roomIds?.contains(updatedRoomId) == true) {
                    bridgeCacheTick++
                }
            }
        }
        val currentRoomData = remember(room.roomId.value, timelineState.mergedChannels, bridgeCacheTick) {
            beeperBridgeService.getRoomData(room.roomId.value)
        }
        val currentNetwork = remember(currentRoomData, room.roomId.value, bridgeCacheTick) {
            currentRoomData?.network ?: beeperBridgeService.getNetworkForRoom(room.roomId.value)
        }
        val heroWhatsApp = remember(heroes, dmRoomMember, membersState) {
            val dmMxid = dmRoomMember?.userId?.value.orEmpty()
            dmMxid.contains("whatsapp", ignoreCase = true) ||
                dmMxid.contains("w4b", ignoreCase = true) ||
                membersState.roomMembers().orEmpty().any { member ->
                    val mxid = member.userId.value
                    mxid.contains("whatsapp", ignoreCase = true) || mxid.contains("w4b", ignoreCase = true)
                } ||
                heroes.any {
                    it.id.contains("whatsapp", ignoreCase = true) ||
                        it.id.contains("w4b", ignoreCase = true)
                }
        }
        val isBridgedRoom = currentNetwork != null || currentRoomData != null || heroWhatsApp ||
            timelineState.mergedChannels.any { it.network != io.element.android.features.beeperbridge.api.BeeperNetwork.UNKNOWN }
        val sanitizedCandidateName = remember(currentMerge, roomInfo.name) {
            io.element.android.features.beeperbridge.api.DisplayNameSanitizer.sanitize(
                currentMerge?.displayName ?: roomInfo.name
            ).takeIf { it.isNotBlank() }
        }
        val directOrCachedPhone = remember(currentMerge, currentRoomData, roomInfo.name, heroes, dmRoomMember, membersState, sanitizedCandidateName, timelineState.mergedChannels, bridgeCacheTick) {
            currentMerge?.customWhatsAppPhone?.takeIf { it.isNotBlank() }
                ?: beeperBridgeService.getWhatsAppPhoneForRoom(room.roomId.value)
                ?: currentMerge?.roomIds?.firstNotNullOfOrNull { siblingId ->
                    beeperBridgeService.getWhatsAppPhoneForRoom(siblingId)
                }
                ?: io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractWhatsAppPhone(
                    senderMxid = currentRoomData?.realContactMxid ?: currentRoomData?.botMxid,
                    roomName = currentRoomData?.overrideDisplayName ?: roomInfo.name,
                )
                ?: dmRoomMember?.let { member ->
                    io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractWhatsAppPhone(
                        senderMxid = member.userId.value,
                        roomName = member.displayName,
                    )
                }
                ?: membersState.roomMembers().orEmpty().firstNotNullOfOrNull { member ->
                    io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractWhatsAppPhone(
                        senderMxid = member.userId.value,
                        roomName = member.displayName,
                    )
                }
                ?: heroes.firstNotNullOfOrNull { hero ->
                    io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractWhatsAppPhone(
                        senderMxid = hero.id,
                        roomName = hero.name,
                    )
                }
                ?: currentMerge?.roomIds?.firstNotNullOfOrNull { siblingId ->
                    val sData = beeperBridgeService.getRoomData(siblingId)
                    io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractWhatsAppPhone(
                        senderMxid = sData?.realContactMxid ?: sData?.botMxid,
                        roomName = sData?.overrideDisplayName,
                    )
                }
                ?: sanitizedCandidateName?.let { beeperContactResolver.resolveContactCached(name = it)?.phoneNumber }
        }
        var asyncResolvedPhone by remember(room.roomId.value) { mutableStateOf<String?>(null) }
        LaunchedEffect(sanitizedCandidateName, directOrCachedPhone) {
            asyncResolvedPhone = beeperContactResolver.resolveContact(
                name = sanitizedCandidateName,
                phone = directOrCachedPhone,
            )?.phoneNumber
        }
        val bridgedCallPhone = directOrCachedPhone ?: asyncResolvedPhone
        val hasWhatsAppCallOption = currentNetwork == io.element.android.features.beeperbridge.api.BeeperNetwork.WHATSAPP ||
            heroWhatsApp ||
            timelineState.mergedChannels.any { it.network == io.element.android.features.beeperbridge.api.BeeperNetwork.WHATSAPP } ||
            !bridgedCallPhone.isNullOrBlank()
        val instagramAccounts = remember(
            currentMerge,
            currentRoomData,
            currentNetwork,
            roomInfo.name,
            roomInfo.topic,
            heroes,
            dmRoomMember,
            membersState,
            timelineState.mergedChannels,
            bridgeCacheTick,
        ) {
            val resolved = LinkedHashMap<String, InstagramAccountOption>()

            fun isInstagramMxid(mxid: String?): Boolean {
                if (mxid.isNullOrBlank()) return false
                val lower = mxid.lowercase()
                val isBot = lower.contains("instagrambot") || lower.contains("meta_bot") || lower.contains("metabot")
                return !isBot && (lower.contains("instagram") || lower.contains("meta_"))
            }

            fun registerInstagramSource(
                sourceKey: String,
                userOrId: String?,
                usernameOnly: String?,
                label: String?,
            ) {
                val cleanTarget = userOrId?.trim()?.removePrefix("@")?.takeIf {
                    it.isNotBlank() && !it.equals("bot", ignoreCase = true)
                }.orEmpty()
                val cleanUsername = usernameOnly?.trim()?.removePrefix("@")?.takeIf {
                    it.isNotBlank() && !it.equals("bot", ignoreCase = true) && !it.all { ch -> ch.isDigit() }
                }
                val cleanLabel = label?.let {
                    io.element.android.features.beeperbridge.api.DisplayNameSanitizer.sanitize(it)
                }?.takeIf {
                    it.isNotBlank() && (cleanUsername == null || !it.removePrefix("@").equals(cleanUsername, ignoreCase = true))
                }.orEmpty()
                val dedupKey = cleanUsername?.lowercase()
                    ?: cleanTarget.takeIf { it.isNotBlank() }?.lowercase()
                    ?: sourceKey
                val finalTarget = cleanUsername ?: cleanTarget
                val existing = resolved[dedupKey]
                if (existing == null) {
                    resolved[dedupKey] = InstagramAccountOption(
                        target = finalTarget,
                        username = cleanUsername,
                        displayLabel = cleanLabel,
                    )
                } else {
                    resolved[dedupKey] = InstagramAccountOption(
                        target = existing.username ?: cleanUsername ?: existing.target.ifBlank { finalTarget },
                        username = existing.username ?: cleanUsername,
                        displayLabel = existing.displayLabel.ifBlank { cleanLabel },
                    )
                }
            }

            currentMerge?.customInstagramHandle?.takeIf { it.isNotBlank() }?.let { customIg ->
                val cleanCustom = customIg.trim().removePrefix("@")
                registerInstagramSource(
                    sourceKey = "custom:$cleanCustom",
                    userOrId = cleanCustom,
                    usernameOnly = cleanCustom,
                    label = currentMerge.displayName,
                )
            }

            val roomSyncedIg = beeperBridgeService.getInstagramHandleForRoom(room.roomId.value)
            val isCurrentIg = currentNetwork == io.element.android.features.beeperbridge.api.BeeperNetwork.INSTAGRAM ||
                roomSyncedIg != null ||
                isInstagramMxid(currentRoomData?.realContactMxid) ||
                isInstagramMxid(dmRoomMember?.userId?.value) ||
                membersState.roomMembers().orEmpty().any { isInstagramMxid(it.userId.value) } ||
                heroes.any { isInstagramMxid(it.id) }
            if (isCurrentIg) {
                val bestMxid = currentRoomData?.realContactMxid
                    ?: dmRoomMember?.userId?.value?.takeIf { isInstagramMxid(it) }
                    ?: membersState.roomMembers().orEmpty().firstOrNull { isInstagramMxid(it.userId.value) }?.userId?.value
                    ?: heroes.firstOrNull { isInstagramMxid(it.id) }?.id
                    ?: currentRoomData?.botMxid
                val rawLabel = currentRoomData?.overrideDisplayName ?: dmRoomMember?.displayName ?: roomInfo.name
                val userOrId = roomSyncedIg ?: io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUserOrId(
                    senderMxid = bestMxid,
                    roomName = rawLabel,
                )
                val username = roomSyncedIg ?: io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUsernameOnly(
                    senderMxid = bestMxid,
                    roomName = rawLabel,
                    topic = roomInfo.topic,
                )
                registerInstagramSource(
                    sourceKey = "room:${room.roomId.value}",
                    userOrId = userOrId,
                    usernameOnly = username,
                    label = rawLabel,
                )
            }

            if (roomSyncedIg == null) {
                dmRoomMember?.let { member ->
                    if (isInstagramMxid(member.userId.value)) {
                        val userOrId = io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUserOrId(
                            senderMxid = member.userId.value,
                            roomName = member.displayName ?: roomInfo.name,
                        )
                        val username = io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUsernameOnly(
                            senderMxid = member.userId.value,
                            roomName = member.displayName ?: roomInfo.name,
                            topic = roomInfo.topic,
                        )
                        registerInstagramSource(
                            sourceKey = "room:${room.roomId.value}",
                            userOrId = userOrId,
                            usernameOnly = username,
                            label = member.displayName ?: roomInfo.name,
                        )
                    }
                }

                membersState.roomMembers().orEmpty().forEach { member ->
                    val mxid = member.userId.value
                    if (isInstagramMxid(mxid)) {
                        val userOrId = io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUserOrId(
                            senderMxid = mxid,
                            roomName = member.displayName,
                        )
                        val username = io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUsernameOnly(
                            senderMxid = mxid,
                            roomName = member.displayName,
                            topic = roomInfo.topic,
                        )
                        registerInstagramSource(
                            sourceKey = "member:$mxid",
                            userOrId = userOrId,
                            usernameOnly = username,
                            label = member.displayName,
                        )
                    }
                }
            }

            currentMerge?.roomIds?.forEach { siblingId ->
                val sData = beeperBridgeService.getRoomData(siblingId)
                val channel = timelineState.mergedChannels.find { it.roomId == siblingId }
                val siblingSyncedIg = beeperBridgeService.getInstagramHandleForRoom(siblingId)
                val isSiblingIg = sData?.network == io.element.android.features.beeperbridge.api.BeeperNetwork.INSTAGRAM ||
                    channel?.network == io.element.android.features.beeperbridge.api.BeeperNetwork.INSTAGRAM ||
                    siblingSyncedIg != null ||
                    isInstagramMxid(sData?.realContactMxid)
                if (isSiblingIg) {
                    val label = sData?.overrideDisplayName ?: channel?.displayName
                    val userOrId = siblingSyncedIg ?: io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUserOrId(
                        senderMxid = sData?.realContactMxid ?: sData?.botMxid,
                        roomName = label,
                    )
                    val username = siblingSyncedIg ?: io.element.android.features.beeperbridge.api.BeeperAppLauncher.extractInstagramUsernameOnly(
                        senderMxid = sData?.realContactMxid ?: sData?.botMxid,
                        roomName = label,
                    )
                    registerInstagramSource(
                        sourceKey = "sibling:$siblingId",
                        userOrId = userOrId,
                        usernameOnly = username,
                        label = label,
                    )
                }
            }

            // If we have at least one option with a concrete @username and another entry for the same chat with only empty/numeric target, keep the @username option clean
            val values = resolved.values.toList()
            val hasNamedAccount = values.any { !it.username.isNullOrBlank() }
            if (hasNamedAccount) {
                values.filter { !it.username.isNullOrBlank() || it.target.isNotBlank() }.toImmutableList()
            } else {
                values.toImmutableList()
            }
        }
        val displayRoomName = remember(currentMerge, roomInfo.name) {
            val mergeName = currentMerge?.displayName?.takeIf { it.isNotBlank() }
            if (mergeName != null) {
                io.element.android.features.beeperbridge.api.DisplayNameSanitizer.formatWithNetworkAlias(mergeName, roomInfo.name)
            } else {
                roomInfo.name
            }
        }

        return MessagesState(
            roomId = room.roomId,
            roomName = displayRoomName,
            roomAvatar = roomAvatar,
            heroes = heroes,
            userEventPermissions = userEventPermissions,
            composerState = composerState,
            voiceMessageComposerState = voiceMessageComposerState,
            timelineState = timelineState,
            timelineProtectionState = timelineProtectionState,
            identityChangeState = identityChangeState,
            linkState = linkState,
            actionListState = actionListState,
            customReactionState = customReactionState,
            reactionSummaryState = reactionSummaryState,
            readReceiptBottomSheetState = readReceiptBottomSheetState,
            snackbarMessage = snackbarMessage,
            inviteProgress = inviteProgress.value,
            showReinvitePrompt = showReinvitePrompt,
            enableTextFormatting = MessageComposerConfig.ENABLE_RICH_TEXT_EDITING,
            roomCallState = roomCallState,
            appName = buildMeta.applicationName,
            pinnedMessagesBannerState = pinnedMessagesBannerState,
            dmUserVerificationState = dmUserVerificationState,
            dmUserStatus = roomInfo.dmUserStatus(),
            roomMemberModerationState = roomMemberModerationState,
            topBarSharedHistoryIcon = topBarSharedHistoryIcon,
            successorRoom = roomInfo.successorRoom,
            threads = Threads(
                hasThreads = canOpenThreadList && threadsList.isNotEmpty(),
                // TODO calculate this properly based on the thread list and the read state of each thread
                hasUnreadThreads = false,
            ),
            showLiveLocationShareBanner = isCurrentlySharingLiveLocationInRoom &&
                timelineState.timelineMode !is Timeline.Mode.Thread &&
                !timelineState.isSelectionModeActive,
            areAnimationsEnabled = areAnimationsEnabled,
            exitChatOnKeyboardBack = exitChatOnKeyboardBack,
            isBridgedRoom = isBridgedRoom,
            bridgedCallPhone = bridgedCallPhone,
            hasWhatsAppCallOption = hasWhatsAppCallOption,
            instagramAccounts = instagramAccounts,
            redactEventAction = redactEventAction.value,
            eventSink = ::handleEvent,
        )
    }

    private fun RoomInfo.sharedHistoryIcon(): SharedHistoryIcon {
        if (isEncrypted == true) {
            if (historyVisibility == RoomHistoryVisibility.Shared) {
                return SharedHistoryIcon.SHARED
            } else if (historyVisibility == RoomHistoryVisibility.WorldReadable) {
                return SharedHistoryIcon.WORLD_READABLE
            }
        }

        return SharedHistoryIcon.NONE
    }

    private fun RoomInfo.avatarData(): AvatarData {
        return AvatarData(
            id = id.value,
            name = name,
            url = avatarUrl,
            size = AvatarSize.TimelineRoom
        )
    }

    private fun RoomInfo.heroes(): List<AvatarData> {
        return heroes.map { user ->
            user.getAvatarData(size = AvatarSize.TimelineRoom)
        }
    }

    private fun CoroutineScope.handleTimelineAction(
        action: TimelineItemAction,
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        timelineProtectionState: TimelineProtectionState,
        enableTextFormatting: Boolean,
        timelineState: TimelineState,
        redactEventAction: MutableState<AsyncAction<Unit>>,
    ) = launch {
        when (action) {
            TimelineItemAction.CopyText -> handleCopyContents(targetEvent)
            TimelineItemAction.CopyCaption -> handleCopyCaption(targetEvent)
            TimelineItemAction.CopyLink -> handleCopyLink(targetEvent)
            TimelineItemAction.Redact -> handleActionRedact(targetEvent, redactEventAction)
            TimelineItemAction.Edit,
            TimelineItemAction.EditPoll -> handleActionEdit(targetEvent, composerState, enableTextFormatting)
            TimelineItemAction.AddCaption -> handleActionAddCaption(targetEvent, composerState)
            TimelineItemAction.EditCaption -> handleActionEditCaption(targetEvent, composerState, enableTextFormatting)
            TimelineItemAction.RemoveCaption -> handleRemoveCaption(targetEvent)
            TimelineItemAction.Reply -> handleActionReply(targetEvent, composerState, timelineProtectionState)
            TimelineItemAction.ReplyInThread -> {
                val displayThreads = featureFlagService.isFeatureEnabled(FeatureFlags.Threads)
                if (displayThreads) {
                    // Get either the thread id this event is in, or the event id if it's not in a thread so we can start one
                    val threadId = when (targetEvent.threadInfo) {
                        is TimelineItemThreadInfo.ThreadResponse -> targetEvent.threadInfo.threadRootId
                        is TimelineItemThreadInfo.ThreadRoot, null -> targetEvent.eventId?.toThreadId()
                    } ?: return@launch
                    navigator.navigateToThread(threadId, null)
                } else {
                    handleActionReply(targetEvent, composerState, timelineProtectionState)
                }
            }
            TimelineItemAction.ViewSource -> handleShowDebugInfoAction(targetEvent)
            TimelineItemAction.Forward -> {
                val eventId = targetEvent.eventId ?: return@launch
                timelineState.eventSink(TimelineEvent.EnterSelectionMode(SelectionAction.Forward, eventId))
            }
            TimelineItemAction.ReportContent -> handleReportAction(targetEvent)
            TimelineItemAction.EndPoll -> handleEndPollAction(targetEvent, timelineState)
            TimelineItemAction.Pin -> handlePinAction(targetEvent)
            TimelineItemAction.Unpin -> handleUnpinAction(targetEvent)
            TimelineItemAction.AddToStickers -> handleAddToStickers(targetEvent)
            TimelineItemAction.ViewInTimeline -> Unit
            TimelineItemAction.RetrySending -> handleRetrySending(targetEvent)
            TimelineItemAction.AbortSending -> handleActionAbortSend(targetEvent)
        }
    }

    private suspend fun handleAddToStickers(targetEvent: TimelineItem.Event) {
        val content = targetEvent.content
        val (url, body, width, height, mimeType) = when (content) {
            is io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent -> {
                val mediaSource = content.preferredMediaSource ?: content.mediaSource
                val w = content.width
                val h = content.height
                val name = content.filename.ifBlank { "sticker" }
                val mime = content.mimeType.ifBlank { "image/webp" }
                BeeperStickerInfo(mediaSource.safeUrl, name, w, h, mime)
            }
            is io.element.android.features.messages.impl.timeline.model.event.TimelineItemImageContent -> {
                val w = content.width
                val h = content.height
                val name = content.filename.ifBlank { "sticker" }
                val mime = content.mimeType.ifBlank { "image/webp" }
                BeeperStickerInfo(content.mediaSource.safeUrl, name, w, h, mime)
            }
            else -> return
        }

        if (url.isBlank()) return

        val result = beeperStickersRepository.addSticker(
            url = url,
            body = body,
            width = width,
            height = height,
            mimeType = mimeType,
        )

        result.onSuccess { added ->
            val messageRes = if (added) {
                CommonStrings.sticker_added_to_pack
            } else {
                CommonStrings.sticker_already_in_pack
            }
            snackbarDispatcher.post(SnackbarMessage(messageRes))
        }.onFailure {
            snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
        }
    }

    private data class BeeperStickerInfo(
        val url: String,
        val body: String,
        val width: Int?,
        val height: Int?,
        val mimeType: String?,
    )

    private suspend fun handleRetrySending(targetEvent: TimelineItem.Event) {
        val (sendTarget, _) = targetEvent.pendingSend() ?: return
        timelineController.retrySend(targetEvent.eventOrTransactionId, sendTarget)
            .onSuccess {
                Timber.d("Succeed to add the message back to the send queue")
            }
            .onFailure {
                Timber.e(it, "Failed to add the message back to the send queue")
            }
    }
    private suspend fun handleRemoveCaption(targetEvent: TimelineItem.Event) {
        timelineController.invokeOnCurrentTimeline {
            editCaption(
                eventOrTransactionId = targetEvent.eventOrTransactionId,
                caption = null,
                formattedCaption = null,
            )
        }
    }

    private suspend fun handlePinAction(targetEvent: TimelineItem.Event) {
        if (targetEvent.eventId == null) return
        analyticsService.capture(
            PinUnpinAction(
                from = PinUnpinAction.From.Timeline,
                kind = PinUnpinAction.Kind.Pin,
            )
        )
        timelineController.invokeOnCurrentTimeline {
            pinEvent(targetEvent.eventId)
                .onFailure {
                    Timber.e(it, "Failed to pin event ${targetEvent.eventId}")
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
                }
        }
    }

    private suspend fun handleUnpinAction(targetEvent: TimelineItem.Event) {
        if (targetEvent.eventId == null) return
        analyticsService.capture(
            PinUnpinAction(
                from = PinUnpinAction.From.Timeline,
                kind = PinUnpinAction.Kind.Unpin,
            )
        )
        timelineController.invokeOnCurrentTimeline {
            unpinEvent(targetEvent.eventId)
                .onFailure {
                    Timber.e(it, "Failed to unpin event ${targetEvent.eventId}")
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
                }
        }
    }

    private fun CoroutineScope.toggleReaction(
        emoji: String,
        eventOrTransactionId: EventOrTransactionId,
    ) = launch(dispatchers.io) {
        timelineController.invokeOnCurrentTimeline {
            toggleReaction(emoji, eventOrTransactionId)
                .flatMap { added -> if (added) addRecentEmoji(emoji) else Result.success(Unit) }
                .onFailure { Timber.e(it) }
        }
    }

    private fun CoroutineScope.reinviteOtherUser(inviteProgress: MutableState<AsyncData<Unit>>) = launch(dispatchers.io) {
        inviteProgress.value = AsyncData.Loading()
        runCatchingExceptions {
            val memberList = when (val memberState = room.membersStateFlow.value) {
                is RoomMembersState.Ready -> memberState.roomMembers
                is RoomMembersState.Error -> memberState.prevRoomMembers.orEmpty()
                else -> emptyList()
            }

            val member = memberList.first { it.userId != room.sessionId }
            room.inviteUserById(member.userId).onFailure { t ->
                Timber.e(t, "Failed to reinvite DM partner")
            }.getOrThrow()
        }.fold(
            onSuccess = {
                inviteProgress.value = AsyncData.Success(Unit)
            },
            onFailure = {
                inviteProgress.value = AsyncData.Failure(it)
            }
        )
    }

    private suspend fun handleActionRedact(event: TimelineItem.Event, redactEventAction: MutableState<AsyncAction<Unit>>) {
        val eventId = event.eventId
        if (eventId == null) {
            // The message (or its edit/redaction) was never sent, just remove it from the send queue.
            handleActionAbortSend(event)
        } else {
            redactEventAction.value = MessagesState.ConfirmingRedaction(eventId)
        }
    }

    private suspend fun handleActionAbortSend(event: TimelineItem.Event) {
        val sendTarget = event.pendingSend()?.first ?: SendTarget.Event
        timelineController.abortSend(event.eventOrTransactionId, sendTarget).onFailure { Timber.e(it) }
    }

    private suspend fun redact(eventOrTransactionId: EventOrTransactionId, reason: String?) {
        timelineController.invokeOnCurrentTimeline {
            redactEvent(eventOrTransactionId = eventOrTransactionId, reason = reason)
                .onFailure { Timber.e(it) }
        }
    }

    private fun handleActionEdit(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        enableTextFormatting: Boolean,
    ) {
        when (targetEvent.content) {
            is TimelineItemPollContent -> {
                if (targetEvent.eventId == null) return
                navigator.navigateToEditPoll(targetEvent.eventId)
            }
            is TimelineItemTextBasedContent,
            is TimelineItemEventContentWithAttachment,
            is TimelineItemAttachmentsContent,
            is TimelineItemGalleryContent,
            is TimelineItemEncryptedContent,
            is TimelineItemLocationContent,
            is TimelineItemRtcNotificationContent,
            is TimelineItemStateContent,
            TimelineItemLegacyCallInviteContent,
            TimelineItemRedactedContent,
            TimelineItemUnknownContent -> {
                val composerMode = MessageComposerMode.Edit(
                    targetEvent.eventOrTransactionId,
                    (targetEvent.content as? TimelineItemTextBasedContent)?.let {
                        if (enableTextFormatting) {
                            it.htmlBody ?: it.body
                        } else {
                            it.body
                        }
                    }.orEmpty(),
                )
                composerState.eventSink(
                    MessageComposerEvent.SetMode(composerMode)
                )
            }
        }
    }

    private fun handleActionAddCaption(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
    ) {
        val composerMode = MessageComposerMode.EditCaption(
            eventOrTransactionId = targetEvent.eventOrTransactionId,
            content = "",
        )
        composerState.eventSink(
            MessageComposerEvent.SetMode(composerMode)
        )
    }

    private fun handleActionEditCaption(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        enableTextFormatting: Boolean,
    ) {
        val composerMode = MessageComposerMode.EditCaption(
            eventOrTransactionId = targetEvent.eventOrTransactionId,
            content = if (enableTextFormatting) {
                targetEvent.content.htmlCaptionOrNull() ?: targetEvent.content.captionOrNull()
            } else {
                targetEvent.content.captionOrNull()
            }.orEmpty(),
        )
        composerState.eventSink(
            MessageComposerEvent.SetMode(composerMode)
        )
    }

    private suspend fun handleActionReply(
        targetEvent: TimelineItem.Event,
        composerState: MessageComposerState,
        timelineProtectionState: TimelineProtectionState,
    ) {
        if (targetEvent.eventId == null) return
        timelineController.invokeOnCurrentTimeline {
            val replyToDetails = loadReplyDetails(targetEvent.eventId).map(permalinkParser)
            val composerMode = MessageComposerMode.Reply(
                replyToDetails = replyToDetails,
                hideImage = timelineProtectionState.hideMediaContent(targetEvent.eventId, targetEvent.isMine),
            )
            composerState.eventSink(
                MessageComposerEvent.SetMode(composerMode)
            )
        }
    }

    private fun handleShowDebugInfoAction(event: TimelineItem.Event) {
        navigator.navigateToEventDebugInfo(event.eventId, event.debugInfo)
    }

    private fun handleReportAction(event: TimelineItem.Event) {
        if (event.eventId == null) return
        navigator.navigateToReportMessage(event.eventId, event.senderId)
    }

    private fun handleEndPollAction(
        event: TimelineItem.Event,
        timelineState: TimelineState,
    ) {
        event.eventId?.let { timelineState.eventSink(TimelineEvent.EndPoll(it)) }
    }

    private suspend fun handleCopyLink(event: TimelineItem.Event) {
        event.eventId ?: return
        room.getPermalinkFor(event.eventId).fold(
            onSuccess = { permalink ->
                clipboardHelper.copyPlainText(permalink) {
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_link_copied_to_clipboard))
                }
            },
            onFailure = {
                Timber.e(it, "Failed to get permalink for event ${event.eventId}")
                snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_error))
            }
        )
    }

    private fun handleCopyContents(event: TimelineItem.Event) {
        val content = when (event.content) {
            is TimelineItemTextBasedContent -> event.content.body
            is TimelineItemStateContent -> event.content.body
            is TimelineItemEventContentWithAttachment,
            is TimelineItemAttachmentsContent,
            is TimelineItemGalleryContent,
            is TimelineItemEncryptedContent,
            is TimelineItemLocationContent,
            is TimelineItemPollContent,
            is TimelineItemRtcNotificationContent,
            TimelineItemLegacyCallInviteContent,
            TimelineItemRedactedContent,
            TimelineItemUnknownContent -> return
        }
        clipboardHelper.copyPlainText(content) {
            snackbarDispatcher.post(SnackbarMessage(R.string.screen_room_timeline_message_copied))
        }
    }

    private fun handleCopyCaption(event: TimelineItem.Event) {
        val content = event.content.captionOrNull() ?: return
        clipboardHelper.copyPlainText(content) {
            snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_copied_to_clipboard))
        }
    }
}
