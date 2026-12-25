/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp 4-point sparkle icon representing Gemini / MCP AI actions.
 */
fun aiSparkleIcon(): ImageVector {
    return ImageVector.Builder(
        name = "AiSparkle",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 2f)
            curveTo(12f, 7.5f, 16.5f, 12f, 22f, 12f)
            curveTo(16.5f, 12f, 12f, 16.5f, 12f, 22f)
            curveTo(12f, 16.5f, 7.5f, 12f, 2f, 12f)
            curveTo(7.5f, 12f, 12f, 7.5f, 12f, 2f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(19f, 2f)
            curveTo(19f, 3.8f, 20.2f, 5f, 22f, 5f)
            curveTo(20.2f, 5f, 19f, 6.2f, 19f, 8f)
            curveTo(19f, 6.2f, 17.8f, 5f, 16f, 5f)
            curveTo(17.8f, 5f, 19f, 3.8f, 19f, 2f)
            close()
        }
    }.build()
}
