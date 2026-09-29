/*
 * Copyright (c) 2025 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.api.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperAppLauncher
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.ui.strings.CommonStrings

enum class BeeperMessageActionType {
    WHATSAPP,
    INSTAGRAM,
}

@Composable
fun BeeperMessageActionButton(
    type: BeeperMessageActionType,
    modifier: Modifier = Modifier,
    senderMxid: String? = null,
    roomName: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val (labelRes, network, brandColor) = when (type) {
        BeeperMessageActionType.WHATSAPP -> Triple(
            CommonStrings.action_open_in_whatsapp,
            BeeperNetwork.WHATSAPP,
            Color(0xFF25D366)
        )
        BeeperMessageActionType.INSTAGRAM -> Triple(
            CommonStrings.action_open_in_instagram,
            BeeperNetwork.INSTAGRAM,
            Color(0xFFE1306C)
        )
    }

    Row(
        modifier = modifier
            .padding(top = 8.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(brandColor.copy(alpha = 0.15f))
            .clickable {
                if (onClick != null) {
                    onClick()
                } else {
                    when (type) {
                        BeeperMessageActionType.WHATSAPP -> {
                            BeeperAppLauncher.launchWhatsApp(
                                context = context,
                                senderMxid = senderMxid,
                                roomName = roomName,
                            )
                        }
                        BeeperMessageActionType.INSTAGRAM -> {
                            BeeperAppLauncher.launchInstagram(
                                context = context,
                                senderMxid = senderMxid,
                                roomName = roomName,
                            )
                        }
                    }
                }
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BeeperNetworkBadge(
            network = network,
            size = 12.dp,
            borderWidth = 0.dp
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(id = labelRes),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = CompoundIcons.PopOut(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}
