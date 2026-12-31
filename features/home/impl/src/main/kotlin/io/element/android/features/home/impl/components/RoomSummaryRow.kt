/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.Absolute.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.components.BeeperNetworkBadge
import io.element.android.features.beeperbridge.api.components.BeeperStackedNetworkBadges
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.MergedChannelPreview
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomListRoomSummaryPreviewParam
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.model.UnifiedAccountAvatar
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.atomic.molecules.InviteButtonsRowMolecule
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.avatar.avatarShape
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.roomListRoomMessage
import io.element.android.libraries.designsystem.theme.roomListRoomMessageDate
import io.element.android.libraries.designsystem.theme.roomListRoomName
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.user.DisplayedStatus
import io.element.android.libraries.matrix.ui.components.DisplayNameWithStatus
import io.element.android.libraries.matrix.ui.components.InviteSenderView
import io.element.android.libraries.matrix.ui.model.InviteSender
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

internal val minHeight = 58.dp

@Composable
internal fun RoomSummaryRow(
    room: RoomListRoomSummary,
    hideInviteAvatars: Boolean,
    isInviteSeen: Boolean,
    onClick: (RoomListRoomSummary) -> Unit,
    modifier: Modifier = Modifier,
    showUnreadCount: Boolean = false,
    showAllActivity: Boolean = false,
    chatListDensity: String = "compact",
    networkAvatarBorderStyle: String = "off",
    networkAvatarBorderUnderline: Boolean = false,
    unifiedAvatarsLayout: String = "side_by_side",
    showNetworkBadgeDot: Boolean = true,
    onAccountAvatarClick: ((RoomId) -> Unit)? = null,
    eventSink: (RoomListEvent) -> Unit,
) {
    Box(modifier = modifier) {
        when (room.displayType) {
            RoomSummaryDisplayType.PLACEHOLDER -> {
                RoomSummaryPlaceholderRow()
            }
            RoomSummaryDisplayType.INVITE -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    hideAvatarImage = hideInviteAvatars,
                    chatListDensity = chatListDensity,
                    networkAvatarBorderStyle = networkAvatarBorderStyle,
                    networkAvatarBorderUnderline = networkAvatarBorderUnderline,
                    unifiedAvatarsLayout = unifiedAvatarsLayout,
                    showNetworkBadgeDot = showNetworkBadgeDot,
                    onClick = onClick,
                    onLongClick = {
                        Timber.d("Long click on invite room")
                    },
                ) {
                    InviteNameAndIndicatorRow(name = room.name, isInviteSeen = isInviteSeen)
                    InviteSubtitle(isDm = room.isDm, inviteSender = room.inviteSender)
                    if (!room.isDm && room.inviteSender != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        InviteSenderView(
                            modifier = Modifier.fillMaxWidth(),
                            inviteSender = room.inviteSender,
                            hideAvatarImage = hideInviteAvatars
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    InviteButtonsRowMolecule(
                        onAcceptClick = {
                            eventSink(RoomListEvent.AcceptInvite(room))
                        },
                        onDeclineClick = {
                            eventSink(RoomListEvent.ShowDeclineInviteMenu(room))
                        }
                    )
                }
            }
            RoomSummaryDisplayType.ROOM -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    chatListDensity = chatListDensity,
                    networkAvatarBorderStyle = networkAvatarBorderStyle,
                    networkAvatarBorderUnderline = networkAvatarBorderUnderline,
                    unifiedAvatarsLayout = unifiedAvatarsLayout,
                    showNetworkBadgeDot = showNetworkBadgeDot,
                    onAccountAvatarClick = onAccountAvatarClick,
                    onClick = onClick,
                    onLongClick = {
                        eventSink(RoomListEvent.ShowContextMenu(room))
                    },
                ) {
                    NameAndTimestampRow(
                        name = room.name,
                        timestamp = room.timestamp,
                        isHighlighted = room.isHighlighted,
                        dmUserStatus = room.dmUserStatus,
                        chatListDensity = chatListDensity,
                    )
                    MessagePreviewAndIndicatorRow(
                        room = room,
                        showUnreadCount = showUnreadCount,
                        showAllActivity = showAllActivity,
                        chatListDensity = chatListDensity,
                        eventSink = eventSink,
                    )
                }
            }
            RoomSummaryDisplayType.KNOCKED -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    chatListDensity = chatListDensity,
                    networkAvatarBorderStyle = networkAvatarBorderStyle,
                    networkAvatarBorderUnderline = networkAvatarBorderUnderline,
                    unifiedAvatarsLayout = unifiedAvatarsLayout,
                    showNetworkBadgeDot = showNetworkBadgeDot,
                    onClick = onClick,
                    onLongClick = {
                        Timber.d("Long click on knocked room")
                    },
                ) {
                    NameAndTimestampRow(
                        name = room.name,
                        timestamp = null,
                        isHighlighted = room.isHighlighted,
                        dmUserStatus = null,
                        chatListDensity = chatListDensity,
                    )
                    if (room.canonicalAlias != null) {
                        Text(
                            text = room.canonicalAlias.value,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = ElementTheme.typography.fontBodyMdRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = stringResource(id = R.string.screen_roomlist_knock_event_sent_description),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

private fun borderWidthForStyle(style: String): Dp = when (style) {
    "thin" -> 1.5.dp
    "medium" -> 2.dp
    "thick" -> 3.dp
    else -> 0.dp
}

@Composable
private fun RoomSummaryScaffoldRow(
    room: RoomListRoomSummary,
    onClick: (RoomListRoomSummary) -> Unit,
    onLongClick: (RoomListRoomSummary) -> Unit,
    modifier: Modifier = Modifier,
    hideAvatarImage: Boolean = false,
    chatListDensity: String = "compact",
    networkAvatarBorderStyle: String = "off",
    networkAvatarBorderUnderline: Boolean = false,
    unifiedAvatarsLayout: String = "side_by_side",
    showNetworkBadgeDot: Boolean = true,
    onAccountAvatarClick: ((RoomId) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val rowMinHeight = when (chatListDensity) {
        "ultra_compact" -> 52.dp
        "normal" -> 72.dp
        else -> 58.dp
    }
    val verticalPadding = when (chatListDensity) {
        "ultra_compact" -> 4.dp
        "normal" -> 10.dp
        else -> 6.dp
    }
    val avatarSizeDp = when (chatListDensity) {
        "ultra_compact" -> 40.dp
        "normal" -> 52.dp
        else -> 44.dp
    }
    val unifiedAvatarSizeDp = when (chatListDensity) {
        "ultra_compact" -> 36.dp
        "normal" -> 42.dp
        else -> 38.dp
    }
    val horizontalGap = if (chatListDensity == "normal") 16.dp else 12.dp
    val onClickStable: () -> Unit = remember(room.id) { { onClick(room) } }
    val onLongClickStable: () -> Unit = remember(room.id) { { onLongClick(room) } }
    val borderWidth = borderWidthForStyle(networkAvatarBorderStyle)
    val mainNetwork = room.activeNetwork ?: room.beeperData?.network
    val mainNetworkColor = remember(mainNetwork?.colorHex) {
        mainNetwork?.takeIf { it != BeeperNetwork.UNKNOWN }?.let {
            Color(android.graphics.Color.parseColor(it.colorHex))
        }
    }
    val avatarType = if (room.isSpace) {
        AvatarType.Space(isTombstoned = room.isTombstoned)
    } else {
        AvatarType.Room(
            heroes = room.heroes,
            isTombstoned = room.isTombstoned,
        )
    }
    val avatarShape = avatarType.avatarShape(avatarSizeDp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = rowMinHeight)
            .combinedClickable(
                onClick = onClickStable,
                onLongClick = onLongClickStable,
                onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
                indication = ripple(),
                interactionSource = remember { MutableInteractionSource() }
            )
            .onKeyboardContextMenuAction { onLongClickStable() }
            .padding(horizontal = 16.dp, vertical = verticalPadding)
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (room.unifiedAccountAvatars.size > 1 && !hideAvatarImage) {
            UnifiedPlatformAvatarsSlot(
                accounts = room.unifiedAccountAvatars,
                avatarSize = unifiedAvatarSizeDp,
                isSpace = room.isSpace,
                isTombstoned = room.isTombstoned,
                borderWidth = borderWidth,
                borderUnderline = networkAvatarBorderUnderline,
                stacked = unifiedAvatarsLayout == "stacked",
                showNetworkBadgeDot = showNetworkBadgeDot,
                onAccountClick = { targetRoomId ->
                    onAccountAvatarClick?.invoke(targetRoomId)
                        ?: onClick(room.copy(id = targetRoomId.value, roomId = targetRoomId))
                },
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Box(
                        modifier = if (borderWidth > 0.dp && !networkAvatarBorderUnderline && mainNetworkColor != null) {
                            Modifier
                                .border(width = borderWidth, color = mainNetworkColor, shape = avatarShape)
                                .clip(avatarShape)
                        } else {
                            Modifier
                        }
                    ) {
                        Avatar(
                            avatarData = room.avatarData,
                            avatarType = avatarType,
                            forcedAvatarSize = avatarSizeDp,
                            hideImage = hideAvatarImage,
                        )
                    }
                    if (showNetworkBadgeDot) {
                        if (room.mergedNetworks.isNotEmpty()) {
                            BeeperStackedNetworkBadges(
                                networks = room.mergedNetworks,
                                activeNetwork = room.activeNetwork ?: room.beeperData?.network,
                                unreadNetworks = room.unreadNetworks,
                                modifier = Modifier.align(Alignment.BottomEnd)
                            )
                        } else {
                            val network = room.beeperData?.network
                            if (network != null) {
                                BeeperNetworkBadge(
                                    network = network,
                                    modifier = Modifier.align(Alignment.BottomEnd)
                                )
                            }
                        }
                    }
                }
                if (borderWidth > 0.dp && networkAvatarBorderUnderline && mainNetworkColor != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .width(avatarSizeDp * 0.65f)
                            .height(borderWidth)
                            .clip(CircleShape)
                            .background(mainNetworkColor)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(horizontalGap))
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
private fun UnifiedPlatformAvatarsSlot(
    accounts: ImmutableList<UnifiedAccountAvatar>,
    avatarSize: Dp,
    isSpace: Boolean,
    isTombstoned: Boolean,
    borderWidth: Dp,
    borderUnderline: Boolean,
    stacked: Boolean,
    showNetworkBadgeDot: Boolean,
    onAccountClick: (RoomId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val avatarType = if (isSpace) {
        AvatarType.Space(isTombstoned = isTombstoned)
    } else {
        AvatarType.Room(isTombstoned = isTombstoned)
    }
    val avatarShape = avatarType.avatarShape(avatarSize)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (stacked) (-12).dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        accounts.forEach { account ->
            val network = account.network?.takeIf { it != BeeperNetwork.UNKNOWN }
            val netColor = remember(network?.colorHex) {
                network?.let { Color(android.graphics.Color.parseColor(it.colorHex)) }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    val borderModifier = when {
                        borderWidth > 0.dp && !borderUnderline && netColor != null ->
                            Modifier.border(width = borderWidth, color = netColor, shape = avatarShape)
                        stacked ->
                            Modifier.border(width = 1.5.dp, color = ElementTheme.colors.bgCanvasDefault, shape = avatarShape)
                        else -> Modifier
                    }
                    Box(
                        modifier = borderModifier
                            .clip(avatarShape)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                onAccountClick(account.roomId)
                            },
                    ) {
                        Avatar(
                            avatarData = account.avatarData,
                            avatarType = avatarType,
                            forcedAvatarSize = avatarSize,
                        )
                    }
                    if (showNetworkBadgeDot && netColor != null) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .align(Alignment.BottomEnd)
                                .border(width = 1.5.dp, color = ElementTheme.colors.bgCanvasDefault, shape = CircleShape)
                                .clip(CircleShape)
                                .background(netColor)
                        )
                    }
                }
                if (borderWidth > 0.dp && borderUnderline && netColor != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .width(avatarSize * 0.65f)
                            .height(borderWidth)
                            .clip(CircleShape)
                            .background(netColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun NameAndTimestampRow(
    name: String?,
    timestamp: String?,
    isHighlighted: Boolean,
    dmUserStatus: DisplayedStatus?,
    modifier: Modifier = Modifier,
    chatListDensity: String = "compact",
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val displayName = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name)
        DisplayNameWithStatus(
            name = displayName,
            status = dmUserStatus,
            modifier = Modifier.weight(1f),
            style = if (chatListDensity == "ultra_compact") {
                ElementTheme.typography.fontBodyMdMedium
            } else {
                ElementTheme.typography.fontBodyLgMedium
            },
            nameColor = ElementTheme.colors.roomListRoomName,
            nameFontStyle = FontStyle.Italic.takeIf { name == null },
        )
        // Timestamp
        val timestampColor by animateColorAsState(
            targetValue = if (isHighlighted) {
                ElementTheme.colors.textActionAccent
            } else {
                ElementTheme.colors.roomListRoomMessageDate
            },
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "RoomTimestampColor",
        )
        Text(
            text = timestamp.orEmpty(),
            style = ElementTheme.typography.fontBodySmMedium,
            color = timestampColor,
        )
    }
}

@Composable
private fun UnifiedAccountAvatarsRow(
    accounts: ImmutableList<UnifiedAccountAvatar>,
    showNetworkAvatarBorder: Boolean,
    showNetworkBadgeDot: Boolean,
    onAccountClick: (RoomId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        accounts.forEach { account ->
            val network = account.network?.takeIf { it != BeeperNetwork.UNKNOWN }
            val netColor = remember(network?.colorHex) {
                network?.let { Color(android.graphics.Color.parseColor(it.colorHex)) }
            }
            val borderColor = if (showNetworkAvatarBorder && netColor != null) {
                netColor
            } else {
                ElementTheme.colors.borderInteractiveSecondary
            }
            val borderWidth = if (showNetworkAvatarBorder && netColor != null) 2.dp else 1.dp
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .border(width = borderWidth, color = borderColor, shape = CircleShape)
                        .clip(CircleShape)
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onAccountClick(account.roomId)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Avatar(
                        avatarData = account.avatarData,
                        avatarType = AvatarType.Room(),
                        forcedAvatarSize = 20.dp,
                    )
                }
                if (showNetworkBadgeDot && netColor != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .align(Alignment.BottomEnd)
                            .border(width = 1.dp, color = ElementTheme.colors.bgCanvasDefault, shape = CircleShape)
                            .clip(CircleShape)
                            .background(netColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun UnifiedMiniAvatarsRow(
    avatars: ImmutableList<AvatarData>,
    showNetworkAvatarBorder: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatars.forEach { avatar ->
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .border(
                        width = if (showNetworkAvatarBorder) 1.5.dp else 1.dp,
                        color = ElementTheme.colors.borderInteractiveSecondary,
                        shape = CircleShape,
                    )
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Avatar(
                    avatarData = avatar,
                    avatarType = AvatarType.Room(),
                    forcedAvatarSize = 18.dp,
                )
            }
        }
    }
}

@Composable
private fun InviteSubtitle(
    isDm: Boolean,
    inviteSender: InviteSender?,
    modifier: Modifier = Modifier
) {
    val subtitle = if (isDm) {
        inviteSender?.userId?.value
    } else {
        null
    }
    if (subtitle != null) {
        Text(
            modifier = modifier.clipToBounds(),
            text = subtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.roomListRoomMessage,
        )
    }
}

@Composable
private fun MessagePreviewAndIndicatorRow(
    room: RoomListRoomSummary,
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    modifier: Modifier = Modifier,
    chatListDensity: String = "compact",
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val unreadMultiChannelPreviews = remember(room.mergedChannelPreviews) {
            room.mergedChannelPreviews.filter { !it.lastMessage.isNullOrBlank() && it.hasUnread }
        }
        if (room.isTombstoned) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.screen_roomlist_tombstoned_room_description),
                color = ElementTheme.colors.roomListRoomMessage,
                style = ElementTheme.typography.fontBodyMdRegular,
                maxLines = if (chatListDensity == "ultra_compact") 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (unreadMultiChannelPreviews.size >= 2) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                unreadMultiChannelPreviews.take(2).forEach { preview ->
                    MergedChannelPreviewLine(preview = preview)
                }
            }
        } else {
            if (room.latestEvent is LatestEvent.Error) {
                Icon(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp),
                    imageVector = CompoundIcons.ErrorSolid(),
                    // The last message contains the error.
                    contentDescription = null,
                    tint = ElementTheme.colors.iconCriticalPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(CommonStrings.common_message_failed_to_send),
                    color = ElementTheme.colors.textCriticalPrimary,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    maxLines = if (chatListDensity == "ultra_compact") 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                if (room.latestEvent is LatestEvent.Sending) {
                    Icon(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp),
                        imageVector = CompoundIcons.Time(),
                        contentDescription = stringResource(CommonStrings.common_sending),
                        tint = ElementTheme.colors.iconTertiary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val messagePreview = room.latestEvent.content()
                val annotatedMessagePreview = messagePreview as? AnnotatedString ?: AnnotatedString(text = messagePreview?.toString().orEmpty())
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                    text = annotatedMessagePreview,
                    color = ElementTheme.colors.roomListRoomMessage,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    minLines = if (chatListDensity == "normal") 2 else 1,
                    maxLines = if (chatListDensity == "ultra_compact") 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        // Call and unread
        Row(
            modifier = Modifier
                // Used to force this line to be read aloud earlier than the latest event when using Talkback
                .zIndex(-1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint by animateColorAsState(
                targetValue = if (room.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
                animationSpec = tween(200),
                label = "UnreadBadgeTint",
            )
            if (room.hasRoomCall) {
                OnGoingCallIcon(
                    color = tint,
                    isAudio = room.activeCallIntent == CallIntent.AUDIO
                )
            }
            val isMuted = room.userDefinedNotificationMode == RoomNotificationMode.MUTE
            if (isMuted) {
                NotificationOffIndicatorAtom()
            }
            AnimatedVisibility(
                visible = !isMuted && room.numberOfUnreadMentions > 0,
                enter = scaleIn(
                    initialScale = 0.65f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                ) + fadeIn(tween(180)) + expandHorizontally(
                    expandFrom = Alignment.End,
                    animationSpec = tween(180, easing = FastOutSlowInEasing),
                ),
                exit = scaleOut(
                    targetScale = 0.45f,
                    animationSpec = tween(170, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(150)) + shrinkHorizontally(
                    shrinkTowards = Alignment.End,
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                ),
                label = "MentionIndicatorAnimation",
            ) {
                MentionIndicatorAtom()
            }
            AnimatedVisibility(
                visible = room.hasNewContent,
                enter = scaleIn(
                    initialScale = 0.65f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                ) + fadeIn(tween(180)) + expandHorizontally(
                    expandFrom = Alignment.End,
                    animationSpec = tween(180, easing = FastOutSlowInEasing),
                ),
                exit = scaleOut(
                    targetScale = 0.45f,
                    animationSpec = tween(170, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(150)) + shrinkHorizontally(
                    shrinkTowards = Alignment.End,
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                ),
                label = "UnreadBadgeVisibilityAnimation",
            ) {
                val contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages)
                val count = room.unreadIndicatorCount(showUnreadCount = showUnreadCount, showAllActivity = showAllActivity)
                val view = LocalView.current
                val badgeScope = rememberCoroutineScope()
                var isMarkingRead by remember(room.roomId, room.hasNewContent) { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = !isMarkingRead) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            isMarkingRead = true
                            badgeScope.launch {
                                delay(120)
                                eventSink(RoomListEvent.MarkAsReadFromBadge(room.roomId))
                            }
                        }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = isMarkingRead,
                        transitionSpec = {
                            (scaleIn(initialScale = 0.75f, animationSpec = tween(150)) + fadeIn(animationSpec = tween(150))) togetherWith
                                (scaleOut(targetScale = 0.75f, animationSpec = tween(140)) + fadeOut(animationSpec = tween(140)))
                        },
                        label = "BadgeMarkAsReadAnimation",
                    ) { marking ->
                        if (marking) {
                            Icon(
                                modifier = Modifier.size(14.dp),
                                imageVector = CompoundIcons.CheckCircle(),
                                contentDescription = null,
                                tint = tint,
                            )
                        } else {
                            UnreadIndicatorAtom(
                                color = tint,
                                count = count,
                                contentDescription = contentDescription,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Computes the value to pass to [UnreadIndicatorAtom] as `count`.
 * - `null`: nothing is displayed.
 * - `0`: dot indicator without a count.
 * - `> 0`: the number to display.
 */
internal fun RoomListRoomSummary.unreadIndicatorCount(
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
): Long? {
    val isMuted = userDefinedNotificationMode == RoomNotificationMode.MUTE
    return when {
        // Show only unread notifications when the room is not muted and there are unread notifications
        !isMuted && numberOfUnreadNotifications > 0 -> if (showUnreadCount) numberOfUnreadNotifications else 0
        // If the room is manually marked as unread, show a dot regardless of the number of unread messages
        isMarkedUnread -> 0
        // Otherwise, show a dot for unread messages when showAllActivity is true and there are unread messages
        showAllActivity -> if (numberOfUnreadMessages > 0) 0 else null
        // Or don't display anything
        else -> null
    }
}

@Composable
private fun InviteNameAndIndicatorRow(
    name: String?,
    isInviteSeen: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            style = ElementTheme.typography.fontBodyLgMedium,
            text = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name),
            fontStyle = FontStyle.Italic.takeIf { name == null },
            color = ElementTheme.colors.roomListRoomName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!isInviteSeen) {
            UnreadIndicatorAtom(count = 0)
        }
    }
}

@Composable
private fun OnGoingCallIcon(
    color: Color,
    isAudio: Boolean
) {
    Icon(
        modifier = Modifier.size(16.dp),
        imageVector = if (isAudio) CompoundIcons.VoiceCallSolid() else CompoundIcons.VideoCallSolid(),
        contentDescription = stringResource(CommonStrings.a11y_notifications_ongoing_call),
        tint = color,
    )
}

@Composable
private fun NotificationOffIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(CommonStrings.a11y_notifications_muted),
        imageVector = CompoundIcons.NotificationsOffSolid(),
        tint = ElementTheme.colors.iconQuaternary,
    )
}

@Composable
private fun MentionIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(CommonStrings.a11y_notifications_new_mentions),
        imageVector = CompoundIcons.Mention(),
        tint = ElementTheme.colors.iconAccentPrimary,
    )
}

@Composable
private fun MergedChannelPreviewLine(
    preview: MergedChannelPreview,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(6.dp),
    ) {
        val network = preview.network
        if (network != null && network != BeeperNetwork.UNKNOWN) {
            val tagColor = remember(network.colorHex) {
                Color(android.graphics.Color.parseColor(network.colorHex))
            }
            val shortTag = when (network) {
                BeeperNetwork.WHATSAPP -> "WA"
                BeeperNetwork.INSTAGRAM -> "IG"
                BeeperNetwork.TELEGRAM -> "TG"
                BeeperNetwork.SIGNAL -> "SG"
                BeeperNetwork.DISCORD -> "DC"
                BeeperNetwork.FACEBOOK -> "FB"
                BeeperNetwork.SLACK -> "SL"
                BeeperNetwork.GOOGLECHAT -> "GC"
                BeeperNetwork.UNKNOWN -> ""
            }
            Text(
                text = shortTag,
                style = ElementTheme.typography.fontBodyXsMedium.copy(fontSize = 10.sp),
                color = tagColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(tagColor.copy(alpha = 0.14f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        val textContent = preview.lastMessage as? AnnotatedString
            ?: AnnotatedString(text = preview.lastMessage?.toString().orEmpty())
        Text(
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            text = textContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = ElementTheme.typography.fontBodySmRegular,
            color = if (preview.hasUnread) {
                ElementTheme.colors.textPrimary
            } else {
                ElementTheme.colors.roomListRoomMessage
            },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun RoomSummaryRowPreview(@PreviewParameter(RoomListRoomSummaryPreviewParam::class) data: RoomListRoomSummary) = ElementPreview {
    RoomSummaryRow(
        room = data,
        hideInviteAvatars = false,
        // Set isInviteSeen to true for the preview when the room has name "Bob"
        isInviteSeen = data.name == "Bob",
        onClick = {},
        eventSink = {},
        showUnreadCount = data.numberOfUnreadNotifications > 0,
        showAllActivity = true,
    )
}
