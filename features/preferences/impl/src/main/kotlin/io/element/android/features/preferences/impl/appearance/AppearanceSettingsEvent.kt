/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.appearance

import io.element.android.features.preferences.impl.root.ThemeOption
import io.element.android.libraries.designsystem.theme.appearance.AppearanceCategory
import io.element.android.libraries.designsystem.theme.appearance.AppearancePreset
import io.element.android.libraries.designsystem.theme.appearance.GradientDirection
import io.element.android.libraries.designsystem.theme.appearance.TextContrastMode

sealed interface AppearanceSettingsEvent {
    data class SetBaseTheme(val theme: ThemeOption) : AppearanceSettingsEvent
    data class SelectCategory(val category: AppearanceCategory) : AppearanceSettingsEvent
    data class SelectPreset(val preset: AppearancePreset) : AppearanceSettingsEvent
    data class TogglePreviewDarkMode(val isDark: Boolean) : AppearanceSettingsEvent

    // Gradient mixer events
    data class SetGradientStopCount(val count: Int) : AppearanceSettingsEvent
    data class SelectMixerStop(val index: Int) : AppearanceSettingsEvent
    data class PreviewMixerStopColor(val index: Int, val argb: Long) : AppearanceSettingsEvent
    data class SetMixerStopColor(val index: Int, val argb: Long) : AppearanceSettingsEvent
    data class SetGradientDirection(val direction: GradientDirection) : AppearanceSettingsEvent
    data object ReverseGradientColors : AppearanceSettingsEvent
    data object RandomizeMix : AppearanceSettingsEvent

    // Per-layer & text contrast tuning events
    data object ToggleLayerTuning : AppearanceSettingsEvent
    data class SelectEditorLayer(val layer: AppearanceEditorLayer) : AppearanceSettingsEvent
    data class ToggleAppCanvasGradient(val enabled: Boolean) : AppearanceSettingsEvent
    data class PreviewLayerColor(val layer: AppearanceEditorLayer, val argb: Long) : AppearanceSettingsEvent
    data class SetLayerColor(val layer: AppearanceEditorLayer, val argb: Long) : AppearanceSettingsEvent
    data class ResetLayerToAuto(val layer: AppearanceEditorLayer) : AppearanceSettingsEvent
    data class SetTextContrastMode(val mode: TextContrastMode) : AppearanceSettingsEvent
    data class PreviewCustomPrimaryTextColor(val argb: Long) : AppearanceSettingsEvent
    data class SetCustomPrimaryTextColor(val argb: Long) : AppearanceSettingsEvent
    data class SetCustomSecondaryTextColor(val argb: Long) : AppearanceSettingsEvent
    data object CommitDraftAppearance : AppearanceSettingsEvent

    data class SetMinimalistChatHeaderEnabled(val enabled: Boolean) : AppearanceSettingsEvent
    data object ResetToClassic : AppearanceSettingsEvent
}
