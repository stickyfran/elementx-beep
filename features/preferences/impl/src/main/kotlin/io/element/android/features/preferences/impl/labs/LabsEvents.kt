/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.labs

import io.element.android.libraries.featureflag.ui.model.FeatureUiModel

sealed interface LabsEvents {
    data class ToggleFeature(val feature: FeatureUiModel) : LabsEvents
    data class SetManualReadReceiptsEnabled(val isEnabled: Boolean) : LabsEvents
    data class SetShowManualReadBanner(val isEnabled: Boolean) : LabsEvents
    data class SetShowManualReadBottom(val isEnabled: Boolean) : LabsEvents
    data class SetShowManualReadInputBar(val isEnabled: Boolean) : LabsEvents
    data class SetHideNotEncryptedBadgeEnabled(val isEnabled: Boolean) : LabsEvents
    data class SetFloatingAiButtonEnabled(val isEnabled: Boolean) : LabsEvents
}
