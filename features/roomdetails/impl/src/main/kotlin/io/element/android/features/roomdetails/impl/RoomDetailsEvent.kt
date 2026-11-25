/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import io.element.android.features.beeperbridge.api.ContactDossier

sealed interface RoomDetailsEvent {
    data class LeaveRoom(val needsConfirmation: Boolean) : RoomDetailsEvent
    data object MuteNotification : RoomDetailsEvent
    data object UnmuteNotification : RoomDetailsEvent
    data class CopyToClipboard(val text: String) : RoomDetailsEvent
    data object CopyRoomId : RoomDetailsEvent
    data class SetFavorite(val isFavorite: Boolean) : RoomDetailsEvent
    data object MarkAsRead : RoomDetailsEvent
    data object MarkAsUnread : RoomDetailsEvent
    data object RequestAiSummary : RoomDetailsEvent
    data class SaveDossier(val dossier: ContactDossier) : RoomDetailsEvent
    data class SaveContactDetails(
        val newDisplayName: String,
        val newPhone: String?,
        val newInstagramHandle: String?,
        val removedSiblingRoomIds: List<String> = emptyList(),
        val dossier: ContactDossier? = null,
    ) : RoomDetailsEvent
    data object RefreshDossierWithAi : RoomDetailsEvent
    data class SetEditingDossier(val isEditing: Boolean) : RoomDetailsEvent
    data class OpenWhatsApp(val phone: String?) : RoomDetailsEvent
    data class OpenInstagram(val handle: String?) : RoomDetailsEvent
    data class DialPhoneNumber(val phone: String) : RoomDetailsEvent
    data class OpenSystemContact(val contactId: Long) : RoomDetailsEvent
    data class OpenMap(val address: String) : RoomDetailsEvent
    data object AcceptMergeSuggestion : RoomDetailsEvent
    data object DismissMergeSuggestion : RoomDetailsEvent
}
