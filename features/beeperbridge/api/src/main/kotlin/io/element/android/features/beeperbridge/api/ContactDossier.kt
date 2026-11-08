/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.beeperbridge.api

import androidx.compose.runtime.Immutable

@Immutable
data class ContactDossier(
    val id: String,
    val education: String? = null,
    val occupation: String? = null,
    val location: String? = null,
    val birthday: String? = null,
    val keyEvents: List<String> = emptyList(),
    val lastUpdated: Long = System.currentTimeMillis() / 1000L,
) {
    val isEmpty: Boolean
        get() = education.isNullOrBlank() &&
            occupation.isNullOrBlank() &&
            location.isNullOrBlank() &&
            birthday.isNullOrBlank() &&
            keyEvents.isEmpty()
}
