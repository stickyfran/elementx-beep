/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.avatar

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

object AvatarShapeConfig {
    var isSquircle: Boolean by mutableStateOf(false)
}

const val SQUIRCLE_CORNER_PERCENTAGE = 30

fun getAvatarShape(avatarSize: Dp? = null, isSquircle: Boolean = AvatarShapeConfig.isSquircle): Shape {
    return if (isSquircle) {
        if (avatarSize != null) {
            RoundedCornerShape(avatarSize * 0.30f)
        } else {
            RoundedCornerShape(percent = SQUIRCLE_CORNER_PERCENTAGE)
        }
    } else {
        CircleShape
    }
}

fun getAvatarShape(avatarSize: AvatarSize, isSquircle: Boolean = AvatarShapeConfig.isSquircle): Shape {
    return getAvatarShape(avatarSize.dp, isSquircle)
}
