/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import androidx.compose.runtime.staticCompositionLocalOf

data class InstagramReelMedia(
    val shortcode: String,
    val originalUrl: String,
    val videoUrl: String,
    val thumbnailUrl: String?,
    val author: String?,
    val width: Int?,
    val height: Int?,
)

interface BeeperInstagramReelResolver {
    suspend fun resolveReel(url: String): Result<InstagramReelMedia>
}

val LocalBeeperInstagramReelResolver = staticCompositionLocalOf<BeeperInstagramReelResolver?> { null }
