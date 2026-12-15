/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.avatar.getAvatarShape
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
fun MergedContactSwitcher(
    channels: ImmutableList<MergedChannelItem>,
    currentRoomId: String,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
    onReorderChannels: ((List<String>) -> Unit)? = null,
) {
    if (channels.size <= 1) return

    var localChannels by remember(channels) { mutableStateOf(channels.toList()) }
    var draggedRoomId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val itemWidthsPx = remember { mutableStateMapOf<String, Int>() }
    val hapticFeedback = LocalHapticFeedback.current
    val currentOnReorder by rememberUpdatedState(onReorderChannels)
    val currentChannels by rememberUpdatedState(channels)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ElementTheme.colors.bgSubtleSecondary,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState(), enabled = draggedRoomId == null)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            localChannels.forEach { channel ->
                key(channel.roomId) {
                    val isSelected = channel.roomId == currentRoomId
                    val isDragging = draggedRoomId == channel.roomId
                    val network = channel.network
                    val colorHex = remember(network.colorHex) { android.graphics.Color.parseColor(network.colorHex) }

                    val squircleShape = RoundedCornerShape(6.dp)

                    val pillBackground by animateColorAsState(
                        targetValue = if (isSelected || isDragging) {
                            ElementTheme.colors.bgCanvasDefault
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 200),
                        label = "pillBackground",
                    )

                    val pillBorder by animateColorAsState(
                        targetValue = when {
                            isDragging -> ElementTheme.colors.borderInteractivePrimary
                            isSelected -> ElementTheme.colors.borderInteractivePrimary
                            else -> ElementTheme.colors.borderInteractiveSecondary
                        },
                        animationSpec = tween(durationMillis = 200),
                        label = "pillBorder",
                    )

                    Row(
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationX = dragOffsetX
                                    scaleX = 1.05f
                                    scaleY = 1.05f
                                }
                            }
                            .onGloballyPositioned { coords ->
                                itemWidthsPx[channel.roomId] = coords.size.width
                            }
                            .clip(squircleShape)
                            .border(
                                width = if (isSelected || isDragging) 1.5.dp else 1.dp,
                                color = pillBorder,
                                shape = squircleShape,
                            )
                            .background(pillBackground)
                            .clickable { onSelectChannel(channel.roomId) }
                            .pointerInput(channel.roomId, onReorderChannels != null) {
                                if (onReorderChannels == null) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedRoomId = channel.roomId
                                        dragOffsetX = 0f
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        val mutable = localChannels.toMutableList()
                                        val idx = mutable.indexOfFirst { it.roomId == channel.roomId }
                                        if (idx >= 0) {
                                            val itemWidth = (itemWidthsPx[channel.roomId] ?: 160).toFloat()
                                            val threshold = itemWidth * 0.55f
                                            if (dragOffsetX > threshold && idx < mutable.lastIndex) {
                                                val neighborWidth = (itemWidthsPx[mutable[idx + 1].roomId] ?: itemWidth.toInt()).toFloat()
                                                val moved = mutable.removeAt(idx)
                                                mutable.add(idx + 1, moved)
                                                localChannels = mutable
                                                dragOffsetX -= neighborWidth
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (dragOffsetX < -threshold && idx > 0) {
                                                val neighborWidth = (itemWidthsPx[mutable[idx - 1].roomId] ?: itemWidth.toInt()).toFloat()
                                                val moved = mutable.removeAt(idx)
                                                mutable.add(idx - 1, moved)
                                                localChannels = mutable
                                                dragOffsetX += neighborWidth
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        val newOrder = localChannels.map { it.roomId }
                                        val originalOrder = currentChannels.map { it.roomId }
                                        draggedRoomId = null
                                        dragOffsetX = 0f
                                        if (newOrder != originalOrder) {
                                            currentOnReorder?.invoke(newOrder)
                                        }
                                    },
                                    onDragCancel = {
                                        draggedRoomId = null
                                        dragOffsetX = 0f
                                        localChannels = currentChannels.toList()
                                    },
                                )
                            }
                            .padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(24.dp)) {
                            if (channel.avatarData != null) {
                                Avatar(
                                    avatarData = channel.avatarData,
                                    avatarType = AvatarType.Room(),
                                    forcedAvatarSize = 22.dp,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(getAvatarShape(AvatarSize.TimelineRoom))
                                        .background(Color(colorHex).copy(alpha = 0.85f))
                                        .align(Alignment.Center),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(network.iconResId),
                                        contentDescription = network.displayName,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }

                            // Network badge overlay on bottom right of the avatar
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .align(Alignment.BottomEnd)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) ElementTheme.colors.bgCanvasDefault else ElementTheme.colors.bgSubtleSecondary,
                                        shape = CircleShape,
                                    )
                                    .clip(CircleShape)
                                    .background(Color(colorHex)),
                            )

                            // Unread count badge on top right
                            if (channel.unreadCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(ElementTheme.colors.bgCriticalPrimary)
                                        .border(
                                            width = 1.dp,
                                            color = if (isSelected) ElementTheme.colors.bgCanvasDefault else ElementTheme.colors.bgSubtleSecondary,
                                            shape = CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (channel.unreadCount > 99) "99+" else channel.unreadCount.toString(),
                                        style = ElementTheme.typography.fontBodyXsMedium.copy(fontSize = 7.sp),
                                        color = ElementTheme.colors.textOnSolidPrimary,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(5.dp))

                        val rawName = channel.displayName?.takeIf { !DisplayNameSanitizer.isNetworkIndicator(it) }
                            ?: network.displayName
                        val sanitizedName = DisplayNameSanitizer.sanitize(rawName).ifEmpty { rawName }
                        Text(
                            text = sanitizedName,
                            style = if (isSelected) ElementTheme.typography.fontBodySmMedium else ElementTheme.typography.fontBodySmRegular,
                            color = if (isSelected) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
                        )
                    }
                } // end key(channel.roomId)
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun MergedContactSwitcherPreview() {
    ElementPreview {
        MergedContactSwitcher(
            channels = persistentListOf(
                MergedChannelItem(
                    roomId = "!wa:matrix.org",
                    network = BeeperNetwork.WHATSAPP,
                    displayName = "WhatsApp (Móvil)",
                    unreadCount = 2,
                ),
                MergedChannelItem(
                    roomId = "!ig:matrix.org",
                    network = BeeperNetwork.INSTAGRAM,
                    displayName = "Instagram",
                    unreadCount = 0,
                ),
            ),
            currentRoomId = "!wa:matrix.org",
            onSelectChannel = {},
        )
    }
}
