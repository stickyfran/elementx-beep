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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.features.beeperbridge.api.DisplayNameSanitizer
import io.element.android.libraries.designsystem.components.SimpleModalBottomSheet
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.avatar.getAvatarShape
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MergedContactSwitcher(
    channels: ImmutableList<MergedChannelItem>,
    currentRoomId: String,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
    onReorderChannels: ((List<String>) -> Unit)? = null,
) {
    if (channels.size <= 1) return

    var showReorderSheet by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ElementTheme.colors.bgSubtleSecondary,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            channels.forEach { channel ->
                key(channel.roomId) {
                    val isSelected = channel.roomId == currentRoomId
                    val network = channel.network
                    val colorHex = remember(network.colorHex) { android.graphics.Color.parseColor(network.colorHex) }

                    val squircleShape = RoundedCornerShape(6.dp)

                    val pillBackground by animateColorAsState(
                        targetValue = if (isSelected) {
                            ElementTheme.colors.bgCanvasDefault
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 200),
                        label = "pillBackground",
                    )

                    val pillBorder by animateColorAsState(
                        targetValue = if (isSelected) {
                            ElementTheme.colors.borderInteractivePrimary
                        } else {
                            ElementTheme.colors.borderInteractiveSecondary
                        },
                        animationSpec = tween(durationMillis = 200),
                        label = "pillBorder",
                    )

                    Row(
                        modifier = Modifier
                            .clip(squircleShape)
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = pillBorder,
                                shape = squircleShape,
                            )
                            .background(pillBackground)
                            .combinedClickable(
                                onClick = { onSelectChannel(channel.roomId) },
                                onLongClick = if (onReorderChannels != null) {
                                    { showReorderSheet = true }
                                } else null,
                            )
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

    if (showReorderSheet && onReorderChannels != null) {
        ReorderMergedChannelsBottomSheet(
            channels = channels,
            currentRoomId = currentRoomId,
            onDismiss = { showReorderSheet = false },
            onReorder = { reorderedList ->
                onReorderChannels(reorderedList)
            },
        )
    }
}

@Composable
private fun ReorderMergedChannelsBottomSheet(
    channels: ImmutableList<MergedChannelItem>,
    currentRoomId: String,
    onDismiss: () -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    var items by remember(channels) { mutableStateOf(channels.toList()) }

    SimpleModalBottomSheet(
        title = stringResource(CommonStrings.screen_merged_switcher_reorder_title),
        onDismiss = onDismiss,
    ) {
        Text(
            text = stringResource(CommonStrings.screen_merged_switcher_reorder_hint),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
        )

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEachIndexed { index, item ->
                val isCurrent = item.roomId == currentRoomId
                val network = item.network
                val colorHex = remember(network.colorHex) { android.graphics.Color.parseColor(network.colorHex) }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = if (isCurrent) ElementTheme.colors.bgSubtlePrimary else ElementTheme.colors.bgCanvasDefault,
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = if (isCurrent) ElementTheme.colors.borderInteractivePrimary else ElementTheme.colors.borderInteractiveSecondary,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Network/Channel icon
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(colorHex).copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(network.iconResId),
                                contentDescription = network.displayName,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            val rawName = item.displayName ?: network.displayName
                            val sanitizedName = DisplayNameSanitizer.sanitize(rawName).ifEmpty { rawName }
                            Text(
                                text = sanitizedName,
                                style = ElementTheme.typography.fontBodyMdMedium,
                                color = ElementTheme.colors.textPrimary,
                            )
                            Text(
                                text = network.displayName,
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = ElementTheme.colors.textSecondary,
                            )
                        }

                        // Reorder move up / move down buttons
                        Row {
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val mutable = items.toMutableList()
                                        val prev = mutable.removeAt(index)
                                        mutable.add(index - 1, prev)
                                        items = mutable
                                        onReorder(mutable.map { it.roomId })
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = CompoundIcons.ChevronUp(),
                                    contentDescription = "Subir",
                                    tint = if (index > 0) ElementTheme.colors.iconPrimary else ElementTheme.colors.iconDisabled,
                                )
                            }

                            IconButton(
                                onClick = {
                                    if (index < items.size - 1) {
                                        val mutable = items.toMutableList()
                                        val next = mutable.removeAt(index)
                                        mutable.add(index + 1, next)
                                        items = mutable
                                        onReorder(mutable.map { it.roomId })
                                    }
                                },
                                enabled = index < items.size - 1,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = CompoundIcons.ChevronDown(),
                                    contentDescription = "Bajar",
                                    tint = if (index < items.size - 1) ElementTheme.colors.iconPrimary else ElementTheme.colors.iconDisabled,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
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
