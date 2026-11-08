/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.labs

import io.element.android.libraries.featureflag.ui.model.FeatureUiModel

sealed interface LabsEvent {
    data class ToggleFeature(val feature: FeatureUiModel) : LabsEvent
    data class SetManualReadReceiptsEnabled(val isEnabled: Boolean) : LabsEvent
    data class SetShowManualReadBanner(val isEnabled: Boolean) : LabsEvent
    data class SetShowManualReadBottom(val isEnabled: Boolean) : LabsEvent
    data class SetShowManualReadInputBar(val isEnabled: Boolean) : LabsEvent
    data class SetHideNotEncryptedBadgeEnabled(val isEnabled: Boolean) : LabsEvent
    data class SetFloatingAiButtonEnabled(val isEnabled: Boolean) : LabsEvent
    data class SetAutoTranscribeVoiceNotesEnabled(val isEnabled: Boolean) : LabsEvent
}
