/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.Theme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.compound.tokens.generated.compoundColorsDark
import io.element.android.compound.tokens.generated.compoundColorsLight
import io.element.android.features.roomcall.api.hasPermissionToJoin
import io.element.android.features.userprofile.api.UserProfileState
import io.element.android.features.userprofile.api.UserProfileVerificationState
import io.element.android.features.userprofile.shared.blockuser.BlockUserDialogs
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.features.userprofile.shared.blockuser.BlockUserSection
import io.element.android.libraries.architecture.coverage.ExcludeFromCoverage
import io.element.android.libraries.designsystem.atomic.atoms.MatrixBadgeAtom
import io.element.android.libraries.designsystem.atomic.molecules.MatrixBadgeRowMolecule
import io.element.android.libraries.designsystem.components.ClickableLinkText
import io.element.android.libraries.designsystem.components.SimpleModalBottomSheet
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.button.MainActionButton
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferenceSwitch
import io.element.android.libraries.designsystem.modifiers.niceClickable
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.ElementPreviewDark
import io.element.android.libraries.designsystem.preview.ElementPreviewLight
import io.element.android.libraries.designsystem.preview.PreviewWithExtraLargeHeight
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import io.element.android.libraries.designsystem.theme.appearance.AppearanceThemeResolver
import io.element.android.libraries.designsystem.theme.appearance.LocalCustomAppearance
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.DropdownMenu
import io.element.android.libraries.designsystem.theme.components.DropdownMenuItem
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.room.getBestName
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.model.toText
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.analytics.compose.LocalAnalyticsService
import io.element.android.services.analyticsproviders.api.trackers.captureInteraction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Ref: https://www.figma.com/design/pDlJZGBsri47FNTXMnEdXB/Compound-Android-Templates?node-id=21-120385
 */
@Composable
fun RoomDetailsView(
    state: RoomDetailsState,
    goBack: () -> Unit,
    onActionClick: (RoomDetailsAction) -> Unit,
    onShareRoom: () -> Unit,
    openRoomMemberList: () -> Unit,
    openRoomNotificationSettings: () -> Unit,
    invitePeople: () -> Unit,
    openAvatarPreview: (name: String, url: String) -> Unit,
    openPollHistory: () -> Unit,
    openMediaGallery: () -> Unit,
    openAdminSettings: () -> Unit,
    onJoinCallClick: (CallIntent) -> Unit,
    onPinnedMessagesClick: () -> Unit,
    onKnockRequestsClick: () -> Unit,
    onSecurityAndPrivacyClick: () -> Unit,
    onProfileClick: (UserId) -> Unit,
    onReportRoomClick: () -> Unit,
    modifier: Modifier = Modifier,
    leaveRoomView: @Composable () -> Unit,
) {
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    var callChooserPhone by remember { mutableStateOf<String?>(null) }
    var showCallChooser by remember { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = {
            RoomDetailsTopBar(
                goBack = goBack,
                showEdit = state.canEdit,
                onActionClick = onActionClick
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = scaffoldScrollableContentInsets,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .consumeWindowInsets(padding)
                .padding(lazyColumnContentPadding)
        ) {
            leaveRoomView()

            when (state.roomType) {
                RoomDetailsType.Room -> {
                    RoomHeaderSection(
                        avatarUrl = state.roomAvatarUrl,
                        roomId = state.roomId,
                        roomName = state.roomName,
                        roomAlias = state.roomAlias,
                        heroes = state.heroes,
                        isTombstoned = state.isTombstoned,
                        fastActions = state.dossierFastActions,
                        openAvatarPreview = { avatarUrl ->
                            openAvatarPreview(state.roomName, avatarUrl)
                        },
                        onSubtitleClick = { subtitle ->
                            state.eventSink(RoomDetailsEvent.CopyToClipboard(subtitle))
                        }
                    )
                }
                is RoomDetailsType.Dm -> {
                    DmHeaderSection(
                        otherMember = state.roomType.otherMember,
                        roomName = state.roomName,
                        isTombstoned = state.isTombstoned,
                        fastActions = state.dossierFastActions,
                        openAvatarPreview = { name, avatarUrl ->
                            openAvatarPreview(name, avatarUrl)
                        },
                        onSubtitleClick = { subtitle ->
                            state.eventSink(RoomDetailsEvent.CopyToClipboard(subtitle))
                        }
                    )
                }
            }
            BadgeList(
                roomBadge = state.roomBadges,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(12.dp))
            MainActionsSection(
                state = state,
                onShareRoom = onShareRoom,
                onInvitePeople = invitePeople,
                onCall = { callIntent ->
                    if (state.dossierFastActions?.hasWhatsApp == true || state.dossierFastActions?.hasDialablePhone == true) {
                        callChooserPhone = state.dossierFastActions?.whatsAppPhones?.firstOrNull()
                            ?: state.dossierFastActions?.dialablePhones?.firstOrNull()
                        showCallChooser = true
                    } else {
                        onJoinCallClick(callIntent)
                    }
                },
            )
            Spacer(Modifier.height(8.dp))

            if (state.mergeSuggestion != null) {
                MergeSuggestionCard(
                    suggestion = state.mergeSuggestion,
                    onAccept = { state.eventSink(RoomDetailsEvent.AcceptMergeSuggestion) },
                    onDismiss = { state.eventSink(RoomDetailsEvent.DismissMergeSuggestion) },
                )
                Spacer(Modifier.height(8.dp))
            }

            val isDirectOrBridged = state.roomType is RoomDetailsType.Dm ||
                state.memberCount <= 4 ||
                state.dossierFastActions?.hasAnyAction == true
            if (isDirectOrBridged || state.contactDossier != null) {
                QuickContactEditCard(
                    roomId = state.roomId.value,
                    currentDisplayName = state.roomName,
                    currentPhone = state.dossierFastActions?.whatsAppPhones?.firstOrNull()
                        ?: state.dossierFastActions?.dialablePhones?.firstOrNull(),
                    currentInstagram = state.dossierFastActions?.instagramHandles?.firstOrNull()
                        ?: state.dossierFastActions?.instagramHandle,
                    onSave = { newName, newPhone, newIg ->
                        state.eventSink(
                            RoomDetailsEvent.SaveContactDetails(
                                newDisplayName = newName,
                                newPhone = newPhone,
                                newInstagramHandle = newIg,
                                removedSiblingRoomIds = emptyList(),
                                dossier = state.contactDossier,
                            )
                        )
                    },
                    onOpenFullEditor = {
                        state.eventSink(RoomDetailsEvent.SetEditingDossier(true))
                    },
                )
                Spacer(Modifier.height(4.dp))
                ContactDossierCard(
                    dossier = state.contactDossier,
                    fastActions = state.dossierFastActions,
                    isRefreshing = state.isRefreshingDossier,
                    onEditClick = { state.eventSink(RoomDetailsEvent.SetEditingDossier(true)) },
                    onAiRefreshClick = { state.eventSink(RoomDetailsEvent.RefreshDossierWithAi) },
                    onWhatsAppClick = { phone -> state.eventSink(RoomDetailsEvent.OpenWhatsApp(phone)) },
                    onInstagramClick = { handle -> state.eventSink(RoomDetailsEvent.OpenInstagram(handle)) },
                    onCallClick = { phone ->
                        if (state.dossierFastActions?.hasWhatsApp == true) {
                            callChooserPhone = phone
                            showCallChooser = true
                        } else {
                            state.eventSink(RoomDetailsEvent.DialPhoneNumber(phone))
                        }
                    },
                    onSystemContactClick = { id -> state.eventSink(RoomDetailsEvent.OpenSystemContact(id)) },
                    onPostalAddressClick = { address -> state.eventSink(RoomDetailsEvent.OpenMap(address)) },
                )
                Spacer(Modifier.height(8.dp))
            }

            if (state.roomTopic !is RoomTopicState.Hidden) {
                TopicSection(
                    roomTopic = state.roomTopic,
                    onActionClick = onActionClick,
                )
            }

            PreferenceCategory {
                if (state.hasNewContent) {
                    ListItem(
                        content = {
                            Text(
                                text = stringResource(id = R.string.screen_roomlist_mark_as_read),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        onClick = {
                            state.eventSink(RoomDetailsEvent.MarkAsRead)
                        },
                        leadingContent = ListItemContent.Icon(
                            iconSource = IconSource.Vector(CompoundIcons.MarkAsRead())
                        ),
                        trailingContent = ListItemContent.Custom {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ElementTheme.colors.iconAccentPrimary)
                            )
                        },
                    )
                } else {
                    ListItem(
                        content = {
                            Text(
                                text = stringResource(id = R.string.screen_roomlist_mark_as_unread),
                            )
                        },
                        onClick = {
                            state.eventSink(RoomDetailsEvent.MarkAsUnread)
                        },
                        leadingContent = ListItemContent.Icon(
                            iconSource = IconSource.Vector(CompoundIcons.MarkAsUnread())
                        ),
                    )
                }
            }
            PreferenceCategory {
                ListItem(
                    content = {
                        Text(
                            text = stringResource(id = CommonStrings.screen_room_details_ai_summary_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = stringResource(id = CommonStrings.screen_room_details_ai_summary_subtitle),
                        )
                    },
                    onClick = {
                        state.eventSink(RoomDetailsEvent.RequestAiSummary)
                    },
                    leadingContent = ListItemContent.Icon(
                        iconSource = IconSource.Vector(CompoundIcons.Document())
                    ),
                )
            }
            // Room content
            PreferenceCategory {
                MediaGalleryItem(
                    onClick = openMediaGallery
                )
                PinnedMessagesItem(
                    pinnedMessagesCount = state.pinnedMessagesCount,
                    onPinnedMessagesClick = onPinnedMessagesClick
                )
                PollsItem(
                    openPollHistory = openPollHistory
                )
            }
            when (state.roomType) {
                is RoomDetailsType.Room -> {
                    PreferenceCategory {
                        MembersItem(
                            memberCount = state.memberCount,
                            hasVerificationViolations = state.hasMemberVerificationViolations,
                            openRoomMemberList = openRoomMemberList,
                        )
                        if (state.canShowKnockRequests) {
                            KnockRequestsItem(
                                knockRequestsCount = state.knockRequestsCount,
                                onKnockRequestsClick = onKnockRequestsClick
                            )
                        }
                        if (state.displayRolesAndPermissionsSettings) {
                            ListItem(
                                content = { Text(stringResource(R.string.screen_room_details_roles_and_permissions)) },
                                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Admin())),
                                onClick = openAdminSettings,
                            )
                        }
                    }
                }
                is RoomDetailsType.Dm -> {
                    if (state.canInvite) {
                        // Note: for rooms the invite action is a Main action
                        PreferenceCategory {
                            InviteItem(onClick = invitePeople)
                        }
                    }
                    state.dmOtherMemberDetailsState?.let { dmMemberDetails ->
                        PreferenceCategory {
                            ProfileItem(
                                verificationState = dmMemberDetails.verificationState,
                                onClick = { onProfileClick(dmMemberDetails.userId) }
                            )
                        }
                    }
                }
            }
            PreferenceCategory {
                if (state.roomNotificationSettings != null) {
                    NotificationItem(
                        isDefaultMode = state.roomNotificationSettings.isDefault,
                        openRoomNotificationSettings = openRoomNotificationSettings
                    )
                }
                FavoriteItem(
                    isFavorite = state.isFavorite,
                    onFavoriteChanges = {
                        state.eventSink(RoomDetailsEvent.SetFavorite(it))
                    }
                )
                if (state.canShowSecurityAndPrivacy && state.roomType is RoomDetailsType.Room) {
                    SecurityAndPrivacyItem(
                        onClick = onSecurityAndPrivacyClick
                    )
                }
            }
            if (state.isEncrypted) {
                PreferenceCategory(
                    title = stringResource(R.string.screen_room_details_security_title)
                ) {
                    ListItem(
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Lock())),
                        content = {
                            Text(stringResource(id = R.string.screen_room_details_encryption_enabled_title))
                        },
                        supportingContent = {
                            Text(stringResource(id = R.string.screen_room_details_encryption_enabled_subtitle))
                        },
                    )
                }
            }
            OtherActionsSection(
                dmOtherMemberDetailsState = state.dmOtherMemberDetailsState,
                canReportRoom = state.canReportRoom,
                onReportRoomClick = onReportRoomClick,
                onLeaveRoomClick = { state.eventSink(RoomDetailsEvent.LeaveRoom(needsConfirmation = true)) }
            )
            if (state.showDebugInfo) {
                DebugInfoSection(
                    roomId = state.roomId,
                    roomVersion = state.roomVersion,
                    onCopyRoomIdClick = { state.eventSink(RoomDetailsEvent.CopyRoomId) },
                )
            }
        }

        if (state.isEditingDossier) {
            EditContactDossierDialog(
                dossier = state.contactDossier,
                targetId = state.roomId.value,
                currentDisplayName = state.roomName,
                currentPhone = state.dossierFastActions?.whatsAppPhones?.firstOrNull() ?: state.dossierFastActions?.dialablePhones?.firstOrNull(),
                currentInstagram = state.dossierFastActions?.instagramHandles?.firstOrNull() ?: state.dossierFastActions?.instagramHandle,
                mergedSiblingRooms = state.mergedSiblingRooms,
                onDismissRequest = { state.eventSink(RoomDetailsEvent.SetEditingDossier(false)) },
                onSave = { updatedDossier, newName, phone, ig, removedRooms ->
                    state.eventSink(
                        RoomDetailsEvent.SaveContactDetails(
                            newDisplayName = newName,
                            newPhone = phone,
                            newInstagramHandle = ig,
                            removedSiblingRoomIds = removedRooms,
                            dossier = updatedDossier,
                        )
                    )
                },
            )
        }

        if (showCallChooser) {
            val phone = callChooserPhone
                ?: state.dossierFastActions?.whatsAppPhones?.firstOrNull()
                ?: state.dossierFastActions?.dialablePhones?.firstOrNull()
            val displayPhone = phone?.let { PhoneNormalizer.formatForDisplay(it) ?: it } ?: state.roomName
            SimpleModalBottomSheet(
                title = "¿Cómo deseas llamar?",
                onDismiss = { showCallChooser = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!phone.isNullOrBlank()) {
                        ListItem(
                            content = { Text("Llamar por línea telefónica") },
                            supportingContent = { Text(displayPhone) },
                            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.VoiceCall())),
                            onClick = {
                                showCallChooser = false
                                state.eventSink(RoomDetailsEvent.DialPhoneNumber(phone))
                            }
                        )

                        ListItem(
                            content = { Text("Llamar por WhatsApp") },
                            supportingContent = { Text("WhatsApp • $displayPhone") },
                            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.ShareAndroid())),
                            onClick = {
                                showCallChooser = false
                                state.eventSink(RoomDetailsEvent.OpenWhatsApp(phone))
                            }
                        )
                    }

                    if (state.roomCallState.hasPermissionToJoin()) {
                        ListItem(
                            content = { Text("Llamada Element (Matrix)") },
                            supportingContent = { Text("Llamada cifrada de extremo a extremo") },
                            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.VideoCall())),
                            onClick = {
                                showCallChooser = false
                                onJoinCallClick(CallIntent.AUDIO)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KnockRequestsItem(knockRequestsCount: Int?, onKnockRequestsClick: () -> Unit) {
    ListItem(
        content = { Text(stringResource(R.string.screen_room_details_requests_to_join_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.AskToJoin())),
        trailingContent = if (knockRequestsCount == null || knockRequestsCount == 0) {
            null
        } else {
            ListItemContent.Counter(knockRequestsCount)
        },
        onClick = onKnockRequestsClick,
    )
}

@Composable
private fun RoomDetailsTopBar(
    goBack: () -> Unit,
    onActionClick: (RoomDetailsAction) -> Unit,
    showEdit: Boolean,
) {
    var showMenu by remember { mutableStateOf(false) }

    TopAppBar(
        title = { },
        navigationIcon = { BackButton(onClick = goBack) },
        actions = {
            if (showEdit) {
                IconButton(onClick = { showMenu = !showMenu }) {
                    Icon(CompoundIcons.OverflowVertical(), stringResource(id = CommonStrings.a11y_user_menu))
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(id = CommonStrings.action_edit)) },
                        onClick = {
                            // Explicitly close the menu before handling the action, as otherwise it stays open during the
                            // transition and renders really badly.
                            showMenu = false
                            onActionClick(RoomDetailsAction.Edit)
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun MainActionsSection(
    state: RoomDetailsState,
    onShareRoom: () -> Unit,
    onInvitePeople: () -> Unit,
    onCall: (callIntent: CallIntent) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        state.roomNotificationSettings?.let { roomNotificationSettings ->
            if (roomNotificationSettings.mode == RoomNotificationMode.MUTE) {
                MainActionButton(
                    title = stringResource(CommonStrings.common_unmute),
                    imageVector = CompoundIcons.NotificationsOff(),
                    onClick = {
                        state.eventSink(RoomDetailsEvent.UnmuteNotification)
                    },
                )
            } else {
                MainActionButton(
                    title = stringResource(CommonStrings.common_mute),
                    imageVector = CompoundIcons.Notifications(),
                    onClick = {
                        state.eventSink(RoomDetailsEvent.MuteNotification)
                    },
                )
            }
        }
        if (state.roomCallState.hasPermissionToJoin()) {
            // TODO Improve the view depending on all the cases here?
            if (state.roomType is RoomDetailsType.Dm) {
                // As per design, only show voice call in DM
                MainActionButton(
                    title = stringResource(CommonStrings.action_call),
                    imageVector = CompoundIcons.VoiceCall(),
                    onClick = { onCall(CallIntent.AUDIO) },
                )
            }

            MainActionButton(
                title = stringResource(CommonStrings.common_video),
                imageVector = CompoundIcons.VideoCall(),
                onClick = { onCall(CallIntent.VIDEO) },
            )
        }
        if (state.canInvite && state.roomType !is RoomDetailsType.Dm) {
            MainActionButton(
                title = stringResource(CommonStrings.action_invite),
                imageVector = CompoundIcons.UserAdd(),
                onClick = onInvitePeople,
            )
        }
        if (state.roomType is RoomDetailsType.Room) {
            // Share CTA should be hidden for DMs
            MainActionButton(
                title = stringResource(CommonStrings.action_share),
                imageVector = CompoundIcons.ShareAndroid(),
                onClick = onShareRoom
            )
        }
        MainActionButton(
            title = "Editar",
            imageVector = CompoundIcons.Edit(),
            onClick = { state.eventSink(RoomDetailsEvent.SetEditingDossier(true)) },
        )
    }
}

@Composable
private fun RoomHeaderSection(
    avatarUrl: String?,
    roomId: RoomId,
    roomName: String,
    roomAlias: RoomAlias?,
    heroes: ImmutableList<MatrixUser>,
    isTombstoned: Boolean,
    fastActions: DossierFastActions? = null,
    openAvatarPreview: (url: String) -> Unit,
    onSubtitleClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(
            avatarData = AvatarData(roomId.value, roomName, avatarUrl, AvatarSize.RoomDetailsHeader),
            avatarType = AvatarType.Room(
                heroes = heroes.map { user ->
                    user.getAvatarData(size = AvatarSize.RoomDetailsHeader)
                }.toImmutableList(),
                isTombstoned = isTombstoned,
            ),
            contentDescription = stringResource(CommonStrings.a11y_room_avatar),
            modifier = Modifier
                .clip(CircleShape)
                .then(
                    if (avatarUrl != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = ripple(focusRingShape = CircleShape),
                            onClickLabel = stringResource(CommonStrings.action_view),
                        ) {
                            openAvatarPreview(avatarUrl)
                        }
                    } else {
                        Modifier
                    }
                )
                .testTag(TestTags.roomDetailAvatar)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = roomName,
            style = ElementTheme.typography.fontHeadingLgBold,
            textAlign = TextAlign.Center,
        )
        val friendlySubtitle = remember(roomAlias, fastActions) {
            val wa = fastActions?.whatsAppPhone?.let { PhoneNormalizer.formatForDisplay(it) ?: it }
            val ig = fastActions?.instagramHandle?.let { if (it.startsWith("@")) it else "@$it" }
            when {
                wa != null && ig != null -> "$wa  •  $ig"
                wa != null -> wa
                ig != null -> ig
                else -> roomAlias?.value
            }
        }
        if (friendlySubtitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                modifier = Modifier.niceClickable { onSubtitleClick(friendlySubtitle) },
                text = friendlySubtitle,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun DmHeaderSection(
    otherMember: RoomMember,
    roomName: String,
    isTombstoned: Boolean,
    fastActions: DossierFastActions? = null,
    openAvatarPreview: (name: String, url: String) -> Unit,
    onSubtitleClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val avatarUrl = otherMember.avatarUrl
        Avatar(
            avatarData = AvatarData(otherMember.userId.value, roomName, avatarUrl, AvatarSize.RoomDetailsHeader),
            avatarType = AvatarType.Room(
                heroes = persistentListOf(
                    otherMember.getAvatarData(size = AvatarSize.RoomDetailsHeader)
                ),
                isTombstoned = isTombstoned,
            ),
            contentDescription = stringResource(CommonStrings.a11y_room_avatar),
            modifier = Modifier
                .clip(CircleShape)
                .then(
                    if (avatarUrl != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = ripple(focusRingShape = CircleShape),
                            onClickLabel = stringResource(CommonStrings.action_view),
                        ) {
                            openAvatarPreview(otherMember.getBestName(), avatarUrl)
                        }
                    } else {
                        Modifier
                    }
                )
                .testTag(TestTags.roomDetailAvatar)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = roomName,
            style = ElementTheme.typography.fontHeadingLgBold,
            textAlign = TextAlign.Center,
        )
        val userStatus = otherMember.displayedStatus?.toText()
        if (userStatus != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = userStatus,
                style = ElementTheme.typography.fontBodyMdMedium,
                maxLines = 1,
                color = ElementTheme.colors.textSecondary,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        val friendlySubtitle = remember(otherMember.userId.value, roomName, fastActions) {
            val wa = fastActions?.whatsAppPhone?.let { PhoneNormalizer.formatForDisplay(it) ?: it }
            val ig = fastActions?.instagramHandle?.let { if (it.startsWith("@")) it else "@$it" }
            when {
                wa != null && ig != null -> "$wa  •  $ig"
                wa != null -> wa
                ig != null -> ig
                else -> {
                    val uid = otherMember.userId.value
                    when {
                        uid.contains("whatsapp_", ignoreCase = true) && !uid.contains("lid-", ignoreCase = true) -> {
                            BeeperAppLauncher.extractWhatsAppPhone(senderMxid = uid, roomName = roomName)?.let {
                                PhoneNormalizer.formatForDisplay(it)
                            } ?: uid
                        }
                        uid.contains("instagram", ignoreCase = true) -> {
                            BeeperAppLauncher.extractInstagramUserOrId(senderMxid = uid, roomName = otherMember.displayName ?: roomName)?.let {
                                if (it.startsWith("@")) it else "@$it"
                            } ?: uid
                        }
                        else -> uid
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            modifier = Modifier.niceClickable { onSubtitleClick(friendlySubtitle) },
            text = friendlySubtitle,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun BadgeList(
    roomBadge: ImmutableList<RoomBadge>,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        if (roomBadge.isNotEmpty()) {
            MatrixBadgeRowMolecule(
                data = roomBadge.map {
                    it.toMatrixBadgeData()
                }.toImmutableList(),
            )
        }
    }
}

@Composable
private fun RoomBadge.toMatrixBadgeData(): MatrixBadgeAtom.MatrixBadgeData {
    return when (this) {
        RoomBadge.ENCRYPTED -> {
            MatrixBadgeAtom.MatrixBadgeData(
                text = stringResource(R.string.screen_room_details_badge_encrypted),
                icon = CompoundIcons.LockSolid(),
                type = MatrixBadgeAtom.Type.Positive,
            )
        }
        RoomBadge.NOT_ENCRYPTED -> {
            MatrixBadgeAtom.MatrixBadgeData(
                text = stringResource(R.string.screen_room_details_badge_not_encrypted),
                icon = CompoundIcons.LockOff(),
                type = MatrixBadgeAtom.Type.Info,
            )
        }
        RoomBadge.PUBLIC -> {
            MatrixBadgeAtom.MatrixBadgeData(
                text = stringResource(R.string.screen_room_details_badge_public),
                icon = CompoundIcons.Public(),
                type = MatrixBadgeAtom.Type.Info,
            )
        }
        RoomBadge.SHARED_HISTORY_HIDDEN -> {
            MatrixBadgeAtom.MatrixBadgeData(
                text = stringResource(R.string.crypto_history_sharing_room_info_hidden_badge_content),
                icon = CompoundIcons.VisibilityOff(),
                type = MatrixBadgeAtom.Type.Info
            )
        }
        RoomBadge.SHARED_HISTORY_SHARED -> {
            MatrixBadgeAtom.MatrixBadgeData(
                text = stringResource(R.string.crypto_history_sharing_room_info_shared_badge_content),
                icon = CompoundIcons.History(),
                type = MatrixBadgeAtom.Type.Info
            )
        }
        RoomBadge.SHARED_HISTORY_WORLD_READABLE -> {
            MatrixBadgeAtom.MatrixBadgeData(
                text = stringResource(R.string.crypto_history_sharing_room_info_world_readable_badge_content),
                icon = CompoundIcons.UserProfileSolid(),
                type = MatrixBadgeAtom.Type.Info
            )
        }
    }
}

@Composable
private fun TopicSection(
    roomTopic: RoomTopicState,
    onActionClick: (RoomDetailsAction) -> Unit,
) {
    PreferenceCategory(
        title = stringResource(CommonStrings.common_topic),
        showTopDivider = false,
    ) {
        if (roomTopic is RoomTopicState.CanAddTopic) {
            ListItem(
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Plus())),
                content = {
                    Text(stringResource(id = R.string.screen_room_details_add_topic_title))
                },
                onClick = {
                    onActionClick(RoomDetailsAction.AddTopic)
                },
            )
        } else if (roomTopic is RoomTopicState.ExistingTopic) {
            ClickableLinkText(
                text = roomTopic.topic,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                interactionSource = remember { MutableInteractionSource() },
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.tertiary,
                ),
            )
        }
    }
}

@Composable
private fun NotificationItem(
    isDefaultMode: Boolean,
    openRoomNotificationSettings: () -> Unit,
) {
    val subtitle = if (isDefaultMode) {
        stringResource(R.string.screen_room_details_notification_mode_default)
    } else {
        stringResource(R.string.screen_room_details_notification_mode_custom)
    }
    ListItem(
        content = { Text(text = stringResource(R.string.screen_room_details_notification_title)) },
        supportingContent = { Text(text = subtitle) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Notifications())),
        onClick = openRoomNotificationSettings,
    )
}

@Composable
private fun SecurityAndPrivacyItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        content = { Text(stringResource(R.string.screen_room_details_security_and_privacy_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Lock())),
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun FavoriteItem(
    isFavorite: Boolean,
    onFavoriteChanges: (Boolean) -> Unit,
) {
    val (textResId, icon) = if (isFavorite) {
        CommonStrings.common_favourited to CompoundIcons.FavouriteSolid()
    } else {
        CommonStrings.common_favourite to CompoundIcons.Favourite()
    }
    PreferenceSwitch(
        icon = icon,
        title = stringResource(id = textResId),
        isChecked = isFavorite,
        onCheckedChange = onFavoriteChanges
    )
}

@Composable
private fun ProfileItem(
    verificationState: UserProfileVerificationState,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserProfile())),
        content = { Text(stringResource(id = R.string.screen_room_details_profile_row_title)) },
        trailingContent = when (verificationState) {
            UserProfileVerificationState.VERIFIED -> ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.Verified()),
                tintColor = ElementTheme.colors.iconSuccessPrimary,
            )
            UserProfileVerificationState.VERIFICATION_VIOLATION -> ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.ErrorSolid()),
                tintColor = ElementTheme.colors.iconCriticalPrimary,
            )
            UserProfileVerificationState.UNKNOWN,
            UserProfileVerificationState.UNVERIFIED -> null
        },
        onClick = onClick,
    )
}

@Composable
private fun MembersItem(
    memberCount: Long,
    hasVerificationViolations: Boolean,
    openRoomMemberList: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(CommonStrings.common_people)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.User())),
        trailingContent = if (hasVerificationViolations) {
            ListItemContent.Icon(
                iconSource = IconSource.Vector(CompoundIcons.ErrorSolid()),
                tintColor = ElementTheme.colors.textCriticalPrimary,
            )
        } else {
            ListItemContent.Text(memberCount.toString())
        },
        onClick = openRoomMemberList,
    )
}

@Composable
private fun InviteItem(
    onClick: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(R.string.screen_room_details_invite_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserAdd())),
        onClick = onClick,
    )
}

@Composable
private fun PinnedMessagesItem(
    pinnedMessagesCount: Int?,
    onPinnedMessagesClick: () -> Unit,
) {
    val analyticsService = LocalAnalyticsService.current
    ListItem(
        content = { Text(stringResource(R.string.screen_room_details_pinned_events_row_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Pin())),
        trailingContent =
            if (pinnedMessagesCount == null) {
                ListItemContent.Custom {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            } else {
                ListItemContent.Text(pinnedMessagesCount.toString())
            },
        onClick = {
            analyticsService.captureInteraction(Interaction.Name.PinnedMessageRoomInfoButton)
            onPinnedMessagesClick()
        }
    )
}

@Composable
private fun PollsItem(
    openPollHistory: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(R.string.screen_polls_history_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Polls())),
        onClick = openPollHistory,
    )
}

@Composable
private fun MediaGalleryItem(
    onClick: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(R.string.screen_room_details_media_gallery_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Image())),
        onClick = onClick,
    )
}

@Composable
private fun OtherActionsSection(
    canReportRoom: Boolean,
    onReportRoomClick: () -> Unit,
    onLeaveRoomClick: () -> Unit,
    dmOtherMemberDetailsState: UserProfileState?,
) {
    PreferenceCategory {
        if (dmOtherMemberDetailsState != null) {
            BlockUserSection(dmOtherMemberDetailsState)
            BlockUserDialogs(dmOtherMemberDetailsState)
        }
        if (canReportRoom) {
            ListItem(
                content = {
                    Text(stringResource(CommonStrings.action_report_room))
                },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.ChatProblem())),
                style = ListItemStyle.Destructive,
                onClick = onReportRoomClick,
            )
        }
        ListItem(
            content = {
                Text(stringResource(CommonStrings.action_leave_room))
            },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Leave())),
            style = ListItemStyle.Destructive,
            onClick = onLeaveRoomClick,
        )
    }
}

@Composable
private fun DebugInfoSection(
    roomId: RoomId,
    roomVersion: String?,
    onCopyRoomIdClick: () -> Unit,
) {
    PreferenceCategory {
        ListItem(
            content = {
                Text("Internal room ID")
            },
            supportingContent = {
                Text(
                    text = roomId.value,
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Code())),
            trailingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Copy())),
            onClick = onCopyRoomIdClick,
        )
        ListItem(
            content = {
                Text("Room version")
            },
            supportingContent = {
                Text(
                    text = roomVersion ?: "Unknown",
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Info())),
        )
    }
}

@Composable
private fun QuickContactEditCard(
    roomId: String,
    currentDisplayName: String,
    currentPhone: String?,
    currentInstagram: String?,
    onSave: (newName: String, newPhone: String?, newIg: String?) -> Unit,
    onOpenFullEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by remember(roomId, currentDisplayName) { mutableStateOf(currentDisplayName) }
    var phone by remember(roomId, currentPhone) { mutableStateOf(currentPhone.orEmpty()) }
    var instagram by remember(roomId, currentInstagram) { mutableStateOf(currentInstagram.orEmpty()) }

    val isDirty = name.trim() != currentDisplayName.trim() ||
        phone.trim() != currentPhone.orEmpty().trim() ||
        instagram.trim().removePrefix("@") != currentInstagram.orEmpty().trim().removePrefix("@")

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = ElementTheme.colors.bgSubtleSecondary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nombre", style = ElementTheme.typography.fontBodySmRegular) },
                singleLine = true,
                textStyle = ElementTheme.typography.fontBodyMdRegular,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("WhatsApp / Tel", style = ElementTheme.typography.fontBodySmRegular) },
                    singleLine = true,
                    textStyle = ElementTheme.typography.fontBodySmRegular,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = instagram,
                    onValueChange = { instagram = it },
                    label = { Text("Instagram", style = ElementTheme.typography.fontBodySmRegular) },
                    placeholder = { Text("@usuario", style = ElementTheme.typography.fontBodySmRegular) },
                    singleLine = true,
                    textStyle = ElementTheme.typography.fontBodySmRegular,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    text = "Más campos",
                    onClick = onOpenFullEditor,
                )
                Button(
                    text = "Guardar",
                    enabled = isDirty,
                    onClick = {
                        onSave(
                            name.trim(),
                            phone.trim().ifBlank { null },
                            instagram.trim().removePrefix("@").ifBlank { null },
                        )
                    },
                )
            }
        }
    }
}

@PreviewWithExtraLargeHeight
@Composable
internal fun RoomDetailsPreview(@PreviewParameter(RoomDetailsStatePreviewParam::class) state: RoomDetailsState) =
    ElementPreviewLight { ContentToPreview(state) }

@PreviewWithExtraLargeHeight
@Composable
internal fun RoomDetailsDarkPreview(@PreviewParameter(RoomDetailsStatePreviewParam::class) state: RoomDetailsState) =
    ElementPreviewDark { ContentToPreview(state) }

@PreviewWithExtraLargeHeight
@Composable
internal fun RoomDetailsA11yPreview() = ElementPreview {
    ContentToPreview(
        state = aRoomDetailsState(displayAdminSettings = true)
    )
}

@PreviewsDayNight
@Composable
internal fun RoomDetailsCustomThemePreview() {
    val isDark = isSystemInDarkTheme()
    val presetConfig = AppearancePresets.findById("gradient_sunset")?.config
    val resolved = presetConfig?.let {
        AppearanceThemeResolver.resolve(
            config = it,
            isDarkTheme = isDark,
            isBlackTheme = false,
            baseLight = compoundColorsLight,
            baseDark = compoundColorsDark,
        )
    }
    CompositionLocalProvider(LocalCustomAppearance provides resolved) {
        ElementTheme(
            theme = if (isDark) Theme.Dark else Theme.Light,
            compoundLight = if (resolved != null && !isDark) resolved.semanticColors else compoundColorsLight,
            compoundDark = if (resolved != null && isDark) resolved.semanticColors else compoundColorsDark,
        ) {
            ContentToPreview(
                state = aRoomDetailsState(displayAdminSettings = false)
            )
        }
    }
}

@ExcludeFromCoverage
@Composable
private fun ContentToPreview(state: RoomDetailsState) {
    RoomDetailsView(
        state = state,
        goBack = {},
        onActionClick = {},
        onShareRoom = {},
        openRoomMemberList = {},
        openRoomNotificationSettings = {},
        invitePeople = {},
        openAvatarPreview = { _, _ -> },
        openPollHistory = {},
        openMediaGallery = {},
        openAdminSettings = {},
        onJoinCallClick = {},
        onPinnedMessagesClick = {},
        onKnockRequestsClick = {},
        onSecurityAndPrivacyClick = {},
        onProfileClick = {},
        onReportRoomClick = {},
        leaveRoomView = {},
    )
}
