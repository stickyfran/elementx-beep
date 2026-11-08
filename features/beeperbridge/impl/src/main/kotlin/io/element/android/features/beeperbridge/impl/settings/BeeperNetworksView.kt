/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
package io.element.android.features.beeperbridge.impl.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.beeperbridge.api.BeeperNetwork
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.components.preferences.PreferenceSwitch
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text

@Composable
fun BeeperNetworksView(
    state: BeeperNetworksState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        modifier = modifier,
        onBackClick = onBackClick,
        title = "Beeper Networks",
    ) {
        PreferenceSwitch(
            title = "Mostrar pestaña de Espacios",
            subtitle = "Muestra el botón de Espacios en la barra flotante inferior",
            isChecked = state.showSpacesTab,
            onCheckedChange = { state.eventSink(BeeperNetworksEvent.ToggleShowSpacesTab(it)) },
        )
        state.networks.forEach { network ->
            key(network.name) {
                BeeperNetworkListItem(network = network)
            }
        }
    }
}

@Composable
private fun BeeperNetworkListItem(
    network: BeeperNetwork,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = modifier,
        content = { Text(network.displayName) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Chat())), // Placeholder icon
        trailingContent = ListItemContent.Text("Connect"), // We'll update this later based on actual status
        onClick = {
            // Click handler to trigger login flow
        }
    )
}

@io.element.android.libraries.designsystem.preview.PreviewWithLargeHeight
@Composable
internal fun BeeperNetworksViewLightPreview(
    @androidx.compose.ui.tooling.preview.PreviewParameter(BeeperNetworksStateProvider::class) state: BeeperNetworksState
) = io.element.android.libraries.designsystem.preview.ElementPreviewLight {
    BeeperNetworksView(
        state = state,
        onBackClick = {},
    )
}

@io.element.android.libraries.designsystem.preview.PreviewWithLargeHeight
@Composable
internal fun BeeperNetworksViewDarkPreview(
    @androidx.compose.ui.tooling.preview.PreviewParameter(BeeperNetworksStateProvider::class) state: BeeperNetworksState
) = io.element.android.libraries.designsystem.preview.ElementPreviewDark {
    BeeperNetworksView(
        state = state,
        onBackClick = {},
    )
}
