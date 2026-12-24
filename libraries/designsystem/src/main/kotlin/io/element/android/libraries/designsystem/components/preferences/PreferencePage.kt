/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.preferences

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.Theme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.compound.tokens.generated.compoundColorsDark
import io.element.android.compound.tokens.generated.compoundColorsLight
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.aliasScreenTitle
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import io.element.android.libraries.designsystem.theme.appearance.AppearanceThemeResolver
import io.element.android.libraries.designsystem.theme.appearance.LocalCustomAppearance
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets

@Composable
fun PreferencePage(
    title: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = scaffoldScrollableContentInsets,
        topBar = {
            PreferenceTopAppBar(
                title = title,
                onBackClick = onBackClick,
            )
        },
        snackbarHost = snackbarHost,
        content = { contentPadding ->
            Column(
                modifier = Modifier
                    .verticalScroll(state = rememberScrollState())
                    .padding(contentPadding + lazyColumnContentPadding)
                    .consumeWindowInsets(contentPadding + lazyColumnContentPadding)
            ) {
                content()
            }
        }
    )
}

@Composable
private fun PreferenceTopAppBar(
    title: String,
    onBackClick: () -> Unit,
) {
    TopAppBar(
        navigationIcon = {
            BackButton(onClick = onBackClick)
        },
        title = {
            Text(
                modifier = Modifier.semantics {
                    heading()
                },
                text = title,
                style = ElementTheme.typography.aliasScreenTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@PreviewsDayNight
@Composable
internal fun PreferencePagePreview() = ElementPreview {
    PreferencePage(
        title = "Preference screen",
        onBackClick = {},
    ) {
        PreferenceCategory(
            title = "Category title",
        ) {
            PreferenceDivider()
            PreferenceSwitch(
                title = "Switch",
                icon = CompoundIcons.Threads(),
                isChecked = true,
                onCheckedChange = {},
            )
            PreferenceDivider()
            PreferenceCheckbox(
                title = "Checkbox",
                icon = CompoundIcons.Notifications(),
                isChecked = true,
                onCheckedChange = {},
            )
            PreferenceDivider()
            PreferenceSlide(
                title = "Slide",
                summary = "Summary",
                value = 0.75F,
                showIconAreaIfNoIcon = true,
                onValueChange = {},
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun PreferencePageCustomThemePreview() {
    val isDark = isSystemInDarkTheme()
    val presetConfig = AppearancePresets.findById("gradient_sunset")?.config
    val resolved = presetConfig?.let {
        AppearanceThemeResolver.resolve(
            config = it,
            isDarkTheme = isDark,
            isBlackTheme = false,
            baseLight = compoundColorsLight,
            baseDark = compoundColorsDark,
        )
    }
    CompositionLocalProvider(LocalCustomAppearance provides resolved) {
        ElementTheme(
            theme = if (isDark) Theme.Dark else Theme.Light,
            compoundLight = if (resolved != null && !isDark) resolved.semanticColors else compoundColorsLight,
            compoundDark = if (resolved != null && isDark) resolved.semanticColors else compoundColorsDark,
        ) {
            PreferencePage(
                title = "Configuración",
                onBackClick = {},
            ) {
                PreferenceCategory(title = "Apariencia") {
                    PreferenceSwitch(
                        title = "Tema personalizado",
                        icon = CompoundIcons.Threads(),
                        isChecked = true,
                        onCheckedChange = {},
                    )
                }
            }
        }
    }
}
