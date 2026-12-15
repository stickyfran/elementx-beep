/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl

import io.element.android.libraries.matrix.api.core.SessionId

sealed interface HomeEvent {
    data class SelectHomeNavigationBarItem(val item: HomeNavigationBarItem) : HomeEvent
    data class SelectVirtualSpace(val spaceId: io.element.android.features.beeperbridge.api.spaces.VirtualSpaceId) : HomeEvent
    data class SetShowSpacesTab(val show: Boolean) : HomeEvent
    data class SwitchToAccount(val sessionId: SessionId) : HomeEvent
    data object TriggerSmartSync : HomeEvent
    data object PrepareManageLabelContacts : HomeEvent
    data object CloseManageLabelContacts : HomeEvent
    data class UpdateLabelContacts(val labelId: String, val roomIds: List<String>) : HomeEvent
    data class DeleteLabel(val labelId: String) : HomeEvent
    data object DismissMultiAccountAnnouncement : HomeEvent
    data object DismissSwipeAvatarAnnouncement : HomeEvent
}
