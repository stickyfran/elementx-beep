/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.appearance

import io.element.android.features.preferences.impl.root.ThemeOption
import io.element.android.libraries.designsystem.theme.appearance.AppearanceCategory
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import io.element.android.libraries.designsystem.theme.appearance.CustomAppearanceConfig
import kotlinx.collections.immutable.ImmutableList

enum class AppearanceEditorLayer {
    AppBackground,
    Timeline,
    OutgoingBubble,
    IncomingBubble,
    Accent,
    Text,
}

data class AppearanceSettingsState(
    val baseTheme: ThemeOption,
    val availableBaseThemes: ImmutableList<ThemeOption>,
    val activeConfig: CustomAppearanceConfig?,
    val selectedPresetId: String = AppearancePresets.CLASSIC_ID,
    val selectedCategory: AppearanceCategory = AppearanceCategory.Pastel,
    val previewDarkMode: Boolean = false,
    val activeMixerStopIndex: Int = 0,
    val showLayerTuning: Boolean = false,
    val selectedLayer: AppearanceEditorLayer = AppearanceEditorLayer.OutgoingBubble,
    val isMinimalistChatHeaderEnabled: Boolean = false,
    val eventSink: (AppearanceSettingsEvent) -> Unit,
)
