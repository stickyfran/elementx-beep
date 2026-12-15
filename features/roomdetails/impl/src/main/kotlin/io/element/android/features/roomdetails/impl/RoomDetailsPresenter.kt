/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.features.beeperbridge.api.AiSummaryScope
import io.element.android.features.beeperbridge.api.BeeperAiSummaryService
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import io.element.android.features.beeperbridge.api.BeeperBridgeService
import io.element.android.features.beeperbridge.api.BeeperContactResolver
import io.element.android.features.beeperbridge.api.BeeperDossierRepository
import io.element.android.features.beeperbridge.api.BeeperMergeRepository
import io.element.android.features.beeperbridge.api.BeeperMergeSuggestionRepository
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.MergeSuggestion
import io.element.android.features.beeperbridge.api.MergedContact
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.features.knockrequests.api.KnockRequestPermissions
import io.element.android.features.knockrequests.api.knockRequestPermissions
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.features.roomcall.api.RoomCallState
import io.element.android.features.roomdetails.impl.members.details.RoomMemberDetailsPresenter
import io.element.android.features.roomdetailsedit.api.RoomDetailsEditPermissions
import io.element.android.features.roomdetailsedit.api.roomDetailsEditPermissions
import io.element.android.features.securityandprivacy.api.SecurityAndPrivacyPermissions
import io.element.android.features.securityandprivacy.api.securityAndPrivacyPermissions
import io.element.android.libraries.androidutils.clipboard.ClipboardHelper
import io.element.android.libraries.androidutils.toast.ToastHelper
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.designsystem.utils.snackbar.LocalSnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.encryption.identity.IdentityState
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomMember
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.api.room.powerlevels.canEditRolesAndPermissions
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.room.roomNotificationSettings
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.ui.room.getDirectRoomMember
import io.element.android.libraries.matrix.ui.room.roomMemberIdentityStateChange
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analyticsproviders.api.trackers.captureInteraction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AssistedInject
class RoomDetailsPresenter(
    @Assisted private val navigator: RoomDetailsNavigator,
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val notificationSettingsService: NotificationSettingsService,
    private val roomMembersDetailsPresenterFactory: RoomMemberDetailsPresenter.Factory,
    private val leaveRoomPresenter: Presenter<LeaveRoomState>,
    private val roomCallStatePresenter: Presenter<RoomCallState>,
    private val dispatchers: CoroutineDispatchers,
    private val analyticsService: AnalyticsService,
    private val clipboardHelper: ClipboardHelper,
    private val toastHelper: ToastHelper,
    private val appPreferencesStore: AppPreferencesStore,
    private val sessionPreferencesStore: SessionPreferencesStore,
    private val notificationCleaner: NotificationCleaner,
    private val beeperAiSummaryService: BeeperAiSummaryService,
    private val beeperDossierRepository: BeeperDossierRepository,
    private val beeperAppLauncher: BeeperAppLauncher,
    private val beeperContactResolver: BeeperContactResolver,
    private val beeperMergeRepository: BeeperMergeRepository,
    private val beeperBridgeService: BeeperBridgeService,
    private val beeperMergeSuggestionRepository: BeeperMergeSuggestionRepository,
) : Presenter<RoomDetailsState> {
    @AssistedFactory
    interface Factory {
        fun create(
            navigator: RoomDetailsNavigator,
        ): RoomDetailsPresenter
    }

    @Composable
    override fun present(): RoomDetailsState {
        val scope = rememberCoroutineScope()
        val leaveRoomState = leaveRoomPresenter.present()
        val roomInfo by room.roomInfoFlow.collectAsState()
        val roomAvatar by remember { derivedStateOf { roomInfo.avatarUrl } }

        val roomName by remember { derivedStateOf { roomInfo.name?.trim().orEmpty() } }
        val roomTopic by remember { derivedStateOf { roomInfo.topic } }
        val isFavorite by remember { derivedStateOf { roomInfo.isFavorite } }
        val joinRule by remember { derivedStateOf { roomInfo.joinRule } }
        val hasNewContent by remember {
            derivedStateOf {
                roomInfo.numUnreadMessages > 0 ||
                    roomInfo.numUnreadMentions > 0 ||
                    roomInfo.numUnreadNotifications > 0 ||
                    roomInfo.isMarkedUnread
            }
        }

        val pinnedMessagesCount by remember { derivedStateOf { roomInfo.pinnedEventIds.size } }

        LaunchedEffect(Unit) {
            room.updateRoomNotificationSettings()
            observeNotificationSettings()
        }

        val isDm = roomInfo.isDm
        val membersState by room.membersStateFlow.collectAsState()
        val permissions by getPermissions()
        val canonicalAlias by remember { derivedStateOf { roomInfo.canonicalAlias } }
        val isEncrypted by remember { derivedStateOf { roomInfo.isEncrypted == true } }
        val dmMember by room.getDirectRoomMember(membersState)
        val roomMemberDetailsPresenter = roomMemberDetailsPresenter(dmMember?.userId)
        val roomType = getRoomType(dmMember)
        val roomCallState = roomCallStatePresenter.present()
        val joinedMemberCount by remember { derivedStateOf { roomInfo.joinedMembersCount } }

        val topicState = remember(permissions.editDetailsPermissions.canEditTopic, roomTopic, roomType) {
            val topic = roomTopic
            when {
                !topic.isNullOrBlank() -> RoomTopicState.ExistingTopic(topic)
                permissions.editDetailsPermissions.canEditTopic && roomType is RoomDetailsType.Room -> RoomTopicState.CanAddTopic
                else -> RoomTopicState.Hidden
            }
        }

        val knockRequestsCount by produceState<Int?>(null) {
            room.knockRequestsFlow.collect { value = it.size }
        }
        val canShowKnockRequests by remember {
            derivedStateOf { permissions.knockRequestsPermissions.hasAny && joinRule == JoinRule.Knock }
        }
        val canShowSecurityAndPrivacy by remember {
            derivedStateOf { !isDm && permissions.securityAndPrivacyPermissions.hasAny(isSpace = false, joinRule = joinRule) }
        }
        val isDeveloperModeEnabled by remember {
            appPreferencesStore.isDeveloperModeEnabledFlow()
        }.collectAsState(initial = false)

        val roomNotificationSettingsState by room.roomNotificationSettingsStateFlow.collectAsState()

        var isEditingDossier by remember { mutableStateOf(false) }
        var isRefreshingDossier by remember { mutableStateOf(false) }

        val dossiersMap by beeperDossierRepository.dossiersFlow.collectAsState()
        val mergedContactsMap by beeperMergeRepository.mergedContactsFlow.collectAsState()

        var currentMergeSuggestion by remember { mutableStateOf<MergeSuggestion?>(null) }
        LaunchedEffect(room.roomId) {
            currentMergeSuggestion = beeperMergeSuggestionRepository.getSuggestionForRoom(room.roomId.value)
        }

        val currentMerge = remember(mergedContactsMap, room.roomId.value) {
            mergedContactsMap.values.find { it.roomIds.contains(room.roomId.value) }
        }

        val mergedSiblingRooms = remember(currentMerge, room.roomId.value) {
            val list = currentMerge?.roomIds?.filter { it != room.roomId.value }?.map { sId ->
                val sBridge = beeperBridgeService.getRoomData(sId)
                val sName = sBridge?.overrideDisplayName?.takeIf { it.isNotBlank() }
                    ?: sBridge?.network?.displayName
                    ?: sId
                sId to sName
            }.orEmpty()
            list.toImmutableList()
        }

        val contactDossier = remember(dossiersMap, currentMerge, room.roomId.value) {
            dossiersMap[room.roomId.value]
                ?: currentMerge?.let { dossiersMap[it.id] }
                ?: currentMerge?.roomIds?.firstNotNullOfOrNull { dossiersMap[it] }
        }

        val contactsVersion by beeperContactResolver.contactsVersion.collectAsState()
        val fastActions by produceState<DossierFastActions?>(initialValue = null, room.roomId.value, currentMerge, membersState, contactsVersion) {
            val bridgeData = beeperBridgeService.getRoomData(room.roomId.value)
            val members = membersState.roomMembers().orEmpty().filter { it.userId != client.sessionId }
            val contactMember = members.find { !it.userId.value.contains("bot", ignoreCase = true) } ?: members.firstOrNull()
            val candidateMxid = bridgeData?.realContactMxid
                ?: bridgeData?.botMxid
                ?: dmMember?.userId?.value
                ?: contactMember?.userId?.value
            val candidateName = contactMember?.displayName ?: roomName

            val whatsappPhones = mutableListOf<String>()
            val instagramHandles = mutableListOf<String>()

            currentMerge?.customWhatsAppPhone?.let { whatsappPhones.add(it) }
            currentMerge?.customInstagramHandle?.let { instagramHandles.add(it) }
            beeperBridgeService.getWhatsAppPhoneForRoom(room.roomId.value)?.let {
                if (!whatsappPhones.contains(it)) whatsappPhones.add(it)
            }
            beeperBridgeService.getInstagramHandleForRoom(room.roomId.value)?.let {
                if (!instagramHandles.contains(it)) instagramHandles.add(it)
            }

            val isCurrentRoomWhatsApp = bridgeData?.network == BeeperNetwork.WHATSAPP ||
                candidateMxid?.contains("whatsapp", ignoreCase = true) == true ||
                candidateMxid?.contains("w4b", ignoreCase = true) == true
            val isCurrentRoomInstagram = bridgeData?.network == BeeperNetwork.INSTAGRAM ||
                candidateMxid?.contains("instagram", ignoreCase = true) == true

            if (isCurrentRoomWhatsApp) {
                BeeperAppLauncher.extractWhatsAppPhone(senderMxid = candidateMxid, roomName = candidateName)?.let {
                    if (!whatsappPhones.contains(it)) whatsappPhones.add(it)
                }
            }
            if (isCurrentRoomInstagram) {
                BeeperAppLauncher.extractInstagramUserOrId(senderMxid = candidateMxid, roomName = candidateName)?.let {
                    if (!instagramHandles.contains(it)) instagramHandles.add(it)
                }
            }

            for (m in members) {
                val memberMxid = m.userId.value
                if (memberMxid.contains("whatsapp", ignoreCase = true) || memberMxid.contains("w4b", ignoreCase = true)) {
                    BeeperAppLauncher.extractWhatsAppPhone(senderMxid = memberMxid, roomName = m.displayName)?.let {
                        if (!whatsappPhones.contains(it)) whatsappPhones.add(it)
                    }
                }
                if (memberMxid.contains("instagram", ignoreCase = true)) {
                    BeeperAppLauncher.extractInstagramUserOrId(senderMxid = memberMxid, roomName = m.displayName)?.let {
                        if (!instagramHandles.contains(it)) instagramHandles.add(it)
                    }
                }
            }

            // Also inspect sister rooms in currentMerge (e.g. multiple WhatsApp or Instagram rooms)
            if (currentMerge != null) {
                for (sId in currentMerge.roomIds) {
                    if (sId == room.roomId.value) continue
                    val sBridge = beeperBridgeService.getRoomData(sId)
                    val isSisterWhatsApp = sBridge?.network == BeeperNetwork.WHATSAPP ||
                        sBridge?.realContactMxid?.contains("whatsapp", ignoreCase = true) == true ||
                        sBridge?.realContactMxid?.contains("w4b", ignoreCase = true) == true
                    val isSisterInstagram = sBridge?.network == BeeperNetwork.INSTAGRAM ||
                        sBridge?.realContactMxid?.contains("instagram", ignoreCase = true) == true

                    if (isSisterWhatsApp) {
                        BeeperAppLauncher.extractWhatsAppPhone(
                            senderMxid = sBridge?.realContactMxid ?: sBridge?.botMxid,
                            roomName = sBridge?.overrideDisplayName
                        )?.let {
                            if (!whatsappPhones.contains(it)) whatsappPhones.add(it)
                        }
                    }
                    if (isSisterInstagram) {
                        BeeperAppLauncher.extractInstagramUserOrId(
                            senderMxid = sBridge?.realContactMxid ?: sBridge?.botMxid,
                            roomName = sBridge?.overrideDisplayName
                        )?.let {
                            if (!instagramHandles.contains(it)) instagramHandles.add(it)
                        }
                    }
                }
            }

            val resolvedContact = withContext(dispatchers.io) {
                beeperContactResolver.resolveContact(name = candidateName, phone = whatsappPhones.firstOrNull())
            }

            // If contact was resolved from Android/WebDAV address book, include all its phone numbers
            resolvedContact?.phoneNumbers?.forEach { phone ->
                val digits = phone.filter { it.isDigit() }
                if (digits.length >= 7 && !whatsappPhones.any { PhoneNormalizer.areSamePhone(it, phone) }) {
                    whatsappPhones.add(phone)
                }
            }

            if (whatsappPhones.isEmpty() && bridgeData?.network == BeeperNetwork.WHATSAPP) {
                resolvedContact?.phoneNumber?.let { whatsappPhones.add(it) }
            }

            val dialablePhones = (whatsappPhones + (resolvedContact?.phoneNumbers.orEmpty())).distinct()
            val formattedWhatsAppList = whatsappPhones.map { PhoneNormalizer.formatForDisplay(it) ?: it }.distinct()
            val systemContactId = currentMerge?.phoneContactId?.toLongOrNull() ?: resolvedContact?.contactId

            value = DossierFastActions(
                whatsAppPhone = formattedWhatsAppList.firstOrNull(),
                whatsAppPhones = formattedWhatsAppList,
                instagramHandle = instagramHandles.firstOrNull(),
                instagramHandles = instagramHandles.distinct(),
                dialablePhone = dialablePhones.firstOrNull(),
                dialablePhones = dialablePhones,
                systemContactId = systemContactId,
                postalAddress = resolvedContact?.postalAddress,
                email = resolvedContact?.email,
                birthday = resolvedContact?.birthday,
            )
        }

        val snackbarDispatcher = LocalSnackbarDispatcher.current
        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()

        fun handleEvent(event: RoomDetailsEvent) {
            when (event) {
                is RoomDetailsEvent.LeaveRoom -> {
                    leaveRoomState.eventSink(LeaveRoomEvent.LeaveRoom(room.roomId, needsConfirmation = event.needsConfirmation))
                }
                RoomDetailsEvent.MuteNotification -> {
                    scope.launch(dispatchers.io) {
                        notificationSettingsService.muteRoom(room.roomId)
                    }
                }
                RoomDetailsEvent.UnmuteNotification -> {
                    scope.launch(dispatchers.io) {
                        notificationSettingsService.unmuteRoom(room.roomId, isEncrypted, room.isDm())
                    }
                }
                is RoomDetailsEvent.SetFavorite -> scope.setFavorite(event.isFavorite)
                is RoomDetailsEvent.CopyToClipboard -> {
                    clipboardHelper.copyPlainText(event.text) {
                        snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_copied_to_clipboard))
                    }
                }
                is RoomDetailsEvent.CopyRoomId -> {
                    clipboardHelper.copyPlainText(room.roomId.value) {
                        toastHelper.show(CommonStrings.common_copied_to_clipboard)
                    }
                }
                is RoomDetailsEvent.MarkAsRead -> scope.markAsRead()
                is RoomDetailsEvent.MarkAsUnread -> scope.markAsUnread()
                RoomDetailsEvent.RequestAiSummary -> {
                    scope.launch {
                        beeperAiSummaryService.generateSummary(
                            roomId = room.roomId.value,
                            roomName = roomName,
                            scope = AiSummaryScope.ALL,
                        )
                    }
                    navigator.onDone()
                }
                is RoomDetailsEvent.SaveDossier -> {
                    scope.launch(dispatchers.io) {
                        beeperDossierRepository.saveDossier(event.dossier)
                        snackbarDispatcher.post(SnackbarMessage(CommonStrings.screen_room_details_dossier_updated_snackbar))
                    }
                    isEditingDossier = false
                }
                is RoomDetailsEvent.SaveContactDetails -> {
                    isEditingDossier = false
                    scope.launch(dispatchers.io) {
                        val newName = event.newDisplayName.trim()
                        val newPhone = event.newPhone?.trim()?.takeIf { it.isNotBlank() }
                        val newIg = event.newInstagramHandle?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }

                        // 1. Update Matrix room name if changed
                        if (newName.isNotBlank() && newName != roomName) {
                            runCatching { room.setName(newName) }
                        }

                        // 2. Update Android system contact if linked
                        val systemId = currentMerge?.phoneContactId?.toLongOrNull() ?: fastActions?.systemContactId
                        if (systemId != null) {
                            beeperContactResolver.updateContact(systemId, newName = newName.takeIf { it.isNotBlank() }, newPhone = newPhone)
                        }

                        // 3. Update or create Beeper MergedContact
                        if (currentMerge != null) {
                            val updatedMerge = currentMerge.copy(
                                displayName = if (newName.isNotBlank()) newName else currentMerge.displayName,
                                customWhatsAppPhone = newPhone,
                                customInstagramHandle = newIg,
                            )
                            beeperMergeRepository.saveMergedContact(updatedMerge)
                            for (removedId in event.removedSiblingRoomIds) {
                                beeperMergeRepository.removeRoomFromMerge(currentMerge.id, removedId)
                            }
                        } else if (newName.isNotBlank() || newPhone != null || newIg != null) {
                            val newMerge = MergedContact(
                                id = java.util.UUID.randomUUID().toString(),
                                displayName = if (newName.isNotBlank()) newName else roomName,
                                roomIds = listOf(room.roomId.value),
                                phoneContactId = systemId?.toString(),
                                customWhatsAppPhone = newPhone,
                                customInstagramHandle = newIg,
                            )
                            beeperMergeRepository.saveMergedContact(newMerge)
                        }

                        // 4. Dossier facts
                        event.dossier?.let {
                            beeperDossierRepository.saveDossier(it)
                        }
                        snackbarDispatcher.post(SnackbarMessage(CommonStrings.screen_room_details_dossier_updated_snackbar))
                    }
                }
                RoomDetailsEvent.RefreshDossierWithAi -> {
                    isRefreshingDossier = true
                    scope.launch(dispatchers.io) {
                        beeperAiSummaryService.refreshDossier(room.roomId.value, roomName)
                        isRefreshingDossier = false
                        snackbarDispatcher.post(SnackbarMessage(CommonStrings.screen_room_details_dossier_updated_snackbar))
                    }
                }
                is RoomDetailsEvent.SetEditingDossier -> {
                    isEditingDossier = event.isEditing
                }
                is RoomDetailsEvent.OpenWhatsApp -> {
                    beeperAppLauncher.openWhatsApp(phone = event.phone, roomId = room.roomId.value, roomName = roomName)
                }
                is RoomDetailsEvent.OpenInstagram -> {
                    beeperAppLauncher.openInstagram(userOrId = event.handle, roomId = room.roomId.value, roomName = roomName)
                }
                is RoomDetailsEvent.DialPhoneNumber -> {
                    beeperAppLauncher.dialPhoneNumber(event.phone)
                }
                is RoomDetailsEvent.OpenSystemContact -> {
                    beeperAppLauncher.openSystemContact(event.contactId)
                }
                is RoomDetailsEvent.OpenMap -> {
                    beeperAppLauncher.openMap(event.address)
                }
                RoomDetailsEvent.AcceptMergeSuggestion -> {
                    val suggestion = currentMergeSuggestion
                    if (suggestion != null) {
                        scope.launch {
                            val existing = beeperMergeRepository.getMergeForRoom(suggestion.primaryRoomId)
                                ?: beeperMergeRepository.getMergeForRoom(suggestion.candidateRoomId)
                            if (existing != null) {
                                beeperMergeRepository.addRoomToMerge(existing.id, suggestion.candidateRoomId)
                                if (!existing.roomIds.contains(suggestion.primaryRoomId)) {
                                    beeperMergeRepository.addRoomToMerge(existing.id, suggestion.primaryRoomId)
                                }
                            } else {
                                val newContact = MergedContact(
                                    id = java.util.UUID.randomUUID().toString(),
                                    displayName = suggestion.matchedContactName ?: suggestion.candidateDisplayName,
                                    roomIds = listOf(suggestion.primaryRoomId, suggestion.candidateRoomId),
                                    createdAt = System.currentTimeMillis()
                                )
                                beeperMergeRepository.saveMergedContact(newContact)
                            }
                            currentMergeSuggestion = null
                        }
                    }
                }
                RoomDetailsEvent.DismissMergeSuggestion -> {
                    val suggestion = currentMergeSuggestion
                    if (suggestion != null) {
                        scope.launch {
                            beeperMergeSuggestionRepository.dismissSuggestion(suggestion.primaryRoomId, suggestion.candidateRoomId)
                            currentMergeSuggestion = null
                        }
                    }
                }
            }
        }

        val dmOtherMemberDetailsState = roomMemberDetailsPresenter?.present()

        val hasMemberVerificationViolations by produceState(false) {
            room.roomMemberIdentityStateChange(waitForEncryption = true)
                .onEach { identities -> value = identities.any { it.identityState == IdentityState.VerificationViolation } }
                .launchIn(this)
        }

        val canReportRoom by produceState(false) { value = client.canReportRoom() }

        return RoomDetailsState(
            roomId = room.roomId,
            roomName = roomName,
            roomAlias = canonicalAlias,
            roomAvatarUrl = roomAvatar,
            roomTopic = topicState,
            memberCount = joinedMemberCount,
            isEncrypted = isEncrypted,
            canInvite = permissions.canInvite,
            canEdit = roomType == RoomDetailsType.Room && permissions.editDetailsPermissions.hasAny,
            roomCallState = roomCallState,
            roomType = roomType,
            dmOtherMemberDetailsState = dmOtherMemberDetailsState,
            leaveRoomState = leaveRoomState,
            roomNotificationSettings = roomNotificationSettingsState.roomNotificationSettings(),
            isFavorite = isFavorite,
            displayRolesAndPermissionsSettings = !isDm && permissions.canEditRolesAndPermissions,
            isPublic = joinRule == JoinRule.Public,
            heroes = roomInfo.heroes,
            pinnedMessagesCount = pinnedMessagesCount,
            snackbarMessage = snackbarMessage,
            canShowKnockRequests = canShowKnockRequests,
            knockRequestsCount = knockRequestsCount,
            canShowSecurityAndPrivacy = canShowSecurityAndPrivacy,
            hasMemberVerificationViolations = hasMemberVerificationViolations,
            canReportRoom = !isDm && canReportRoom,
            isTombstoned = roomInfo.successorRoom != null,
            showDebugInfo = isDeveloperModeEnabled,
            roomVersion = roomInfo.roomVersion,
            roomHistoryVisibility = roomInfo.historyVisibility,
            hasNewContent = hasNewContent,
            contactDossier = contactDossier,
            dossierFastActions = fastActions,
            isRefreshingDossier = isRefreshingDossier,
            isEditingDossier = isEditingDossier,
            mergedSiblingRooms = mergedSiblingRooms,
            mergeSuggestion = currentMergeSuggestion,
            eventSink = ::handleEvent,
        )
    }

    @Composable
    private fun roomMemberDetailsPresenter(userId: UserId?) = remember(userId) {
        userId?.let { nonNullUserId ->
            roomMembersDetailsPresenterFactory.create(nonNullUserId)
        }
    }

    @Composable
    private fun getRoomType(dmMember: RoomMember?): RoomDetailsType = remember(dmMember) {
        if (dmMember != null) {
            RoomDetailsType.Dm(otherMember = dmMember)
        } else {
            RoomDetailsType.Room
        }
    }

    private data class Permissions(
        val canInvite: Boolean = false,
        val editDetailsPermissions: RoomDetailsEditPermissions = RoomDetailsEditPermissions.DEFAULT,
        val knockRequestsPermissions: KnockRequestPermissions = KnockRequestPermissions.DEFAULT,
        val securityAndPrivacyPermissions: SecurityAndPrivacyPermissions = SecurityAndPrivacyPermissions.DEFAULT,
        val canEditRolesAndPermissions: Boolean = false,
    )

    @Composable
    private fun getPermissions(): State<Permissions> {
        return room.permissionsAsState(Permissions()) { perms ->
            Permissions(
                canInvite = perms.canOwnUserInvite(),
                editDetailsPermissions = perms.roomDetailsEditPermissions(),
                knockRequestsPermissions = perms.knockRequestPermissions(),
                canEditRolesAndPermissions = perms.canEditRolesAndPermissions(),
                securityAndPrivacyPermissions = perms.securityAndPrivacyPermissions(),
            )
        }
    }

    private fun CoroutineScope.observeNotificationSettings() {
        notificationSettingsService.notificationSettingsChangeFlow.onEach {
            room.updateRoomNotificationSettings()
        }.launchIn(this)
    }

    private fun CoroutineScope.setFavorite(isFavorite: Boolean) = launch {
        room.setIsFavorite(isFavorite)
            .onSuccess {
                analyticsService.captureInteraction(Interaction.Name.MobileRoomFavouriteToggle)
            }
    }

    private fun CoroutineScope.markAsRead() = launch {
        notificationCleaner.clearMessagesForRoom(client.sessionId, room.roomId)
        room.setUnreadFlag(isUnread = false)
        val receiptType = if (sessionPreferencesStore.isSendPublicReadReceiptsEnabled().first()) {
            ReceiptType.READ
        } else {
            ReceiptType.READ_PRIVATE
        }
        room.markAsRead(receiptType)
            .onSuccess {
                analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
            }
    }

    private fun CoroutineScope.markAsUnread() = launch {
        room.setUnreadFlag(isUnread = true)
            .onSuccess {
                analyticsService.captureInteraction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle)
                navigator.onDone()
            }
    }
}
