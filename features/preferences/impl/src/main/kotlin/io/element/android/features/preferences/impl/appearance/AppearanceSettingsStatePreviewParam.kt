/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.appearance

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.preferences.impl.root.ThemeOption
import io.element.android.libraries.designsystem.theme.appearance.AppearanceCategory
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import kotlinx.collections.immutable.persistentListOf

open class AppearanceSettingsStatePreviewParam : PreviewParameterProvider<AppearanceSettingsState> {
    override val values: Sequence<AppearanceSettingsState>
        get() = sequenceOf(
            aAppearanceSettingsState(),
            aAppearanceSettingsState(
                baseTheme = ThemeOption.Light,
                activeConfig = AppearancePresets.findById("pastel_lavender")?.config,
                selectedPresetId = "pastel_lavender",
                selectedCategory = AppearanceCategory.Pastel,
                previewDarkMode = false,
            ),
            aAppearanceSettingsState(
                baseTheme = ThemeOption.Light,
                activeConfig = AppearancePresets.findById("gradient_sunset")?.config,
                selectedPresetId = "gradient_sunset",
                selectedCategory = AppearanceCategory.Gradient,
                previewDarkMode = false,
                showLayerTuning = true,
            ),
            aAppearanceSettingsState(
                baseTheme = ThemeOption.Dark,
                activeConfig = AppearancePresets.findById("gradient_midnight_neon")?.config,
                selectedPresetId = "gradient_midnight_neon",
                selectedCategory = AppearanceCategory.Gradient,
                previewDarkMode = true,
            ),
        )
}

fun aAppearanceSettingsState(
    baseTheme: ThemeOption = ThemeOption.System,
    activeConfig: io.element.android.libraries.designsystem.theme.appearance.CustomAppearanceConfig? = null,
    selectedPresetId: String = AppearancePresets.CLASSIC_ID,
    selectedCategory: AppearanceCategory = AppearanceCategory.Pastel,
    previewDarkMode: Boolean = false,
    showLayerTuning: Boolean = false,
) = AppearanceSettingsState(
    baseTheme = baseTheme,
    availableBaseThemes = persistentListOf(ThemeOption.System, ThemeOption.Light, ThemeOption.Dark),
    activeConfig = activeConfig,
    selectedPresetId = selectedPresetId,
    selectedCategory = selectedCategory,
    previewDarkMode = previewDarkMode,
    showLayerTuning = showLayerTuning,
    eventSink = {},
)
