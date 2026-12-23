/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementThemedPreview
import io.element.android.libraries.designsystem.preview.PreviewGroup
import io.element.android.libraries.designsystem.theme.aliasScreenTitle
import io.element.android.libraries.designsystem.theme.appearance.LocalCustomAppearance

/**
 * A top app bar that displays a title string, navigation icon, and actions.
 * @param titleStr The title string to display in the top app bar.
 * @param modifier The [Modifier] to be applied to this top app bar.
 * @param navigationIcon The content to display as the navigation icon.
 * @param actions The content to display in the action area of the top app bar.
 * @param windowInsets The window insets to apply to this top app bar.
 * @param colors The colors used for this top app bar.
 * @param scrollBehavior Optional scroll behavior for this top app bar.
 */
@Composable
fun TopAppBar(
    titleStr: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = defaultAppearanceTopAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    TopAppBar(
        title = {
            Text(
                text = titleStr,
                modifier = Modifier.semantics { heading() },
                style = ElementTheme.typography.aliasScreenTitle,
            )
        },
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

/**
 * A top app bar that displays a title, navigation icon, and actions.
 *
 * @param title The content to display as the title of the top app bar. Do not forget to apply `heading()` to
 * the semantics of the title to ensure it is announced correctly by accessibility services.
 * @param modifier The [Modifier] to be applied to this top app bar.
 * @param navigationIcon The content to display as the navigation icon.
 * @param actions The content to display in the action area of the top app bar.
 * @param windowInsets The window insets to apply to this top app bar.
 * @param colors The colors used for this top app bar.
 * @param scrollBehavior Optional scroll behavior for this top app bar.
 */
@Composable
fun TopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = defaultAppearanceTopAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    val customAppearance = LocalCustomAppearance.current
    val useCustomTopBarBrush = customAppearance != null && colors == defaultAppearanceTopAppBarColors()
    val effectiveModifier = if (useCustomTopBarBrush) {
        modifier.background(customAppearance!!.topBarBrush)
    } else {
        modifier
    }
    val actionContentColor = if (customAppearance != null) {
        customAppearance.topBarTextPrimary
    } else {
        ElementTheme.colors.textActionPrimary
    }
    androidx.compose.material3.TopAppBar(
        title = title,
        modifier = effectiveModifier,
        navigationIcon = navigationIcon,
        actions = {
            CompositionLocalProvider(LocalContentColor provides actionContentColor) {
                actions()
            }
        },
        windowInsets = windowInsets,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

@Composable
internal fun defaultAppearanceTopAppBarColors(): TopAppBarColors {
    val customAppearance = LocalCustomAppearance.current ?: return TopAppBarDefaults.topAppBarColors()
    return TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = customAppearance.topBarRepresentativeColor.copy(alpha = 0.96f),
        navigationIconContentColor = customAppearance.topBarTextPrimary,
        titleContentColor = customAppearance.topBarTextPrimary,
        actionIconContentColor = customAppearance.topBarTextPrimary,
    )
}

@Preview(group = PreviewGroup.AppBars)
@Composable
internal fun TopAppBarPreview() = ElementThemedPreview {
    TopAppBar(
        title = { Text(text = "Title") },
        navigationIcon = { BackButton(onClick = {}) },
        actions = {
            TextButton(text = "Action", onClick = {})
            IconButton(onClick = {}) {
                Icon(
                    imageVector = CompoundIcons.ShareAndroid(),
                    contentDescription = null,
                )
            }
        }
    )
}

@Preview(group = PreviewGroup.AppBars)
@Composable
internal fun TopAppBarStrPreview() = ElementThemedPreview {
    TopAppBar(
        titleStr = "Title string",
        navigationIcon = { BackButton(onClick = {}) },
        actions = {
            TextButton(text = "Action", onClick = {})
            IconButton(onClick = {}) {
                Icon(
                    imageVector = CompoundIcons.ShareAndroid(),
                    contentDescription = null,
                )
            }
        }
    )
}
