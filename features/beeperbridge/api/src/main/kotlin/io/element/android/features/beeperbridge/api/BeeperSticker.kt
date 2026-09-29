/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.api

data class BeeperSticker(
    val id: String,
    val url: String,
    val body: String,
    val width: Int? = null,
    val height: Int? = null,
    val mimeType: String? = null,
)
