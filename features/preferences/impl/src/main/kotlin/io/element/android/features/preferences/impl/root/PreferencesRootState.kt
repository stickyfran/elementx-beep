/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import io.element.android.features.beeperbridge.api.BeeperMcpControlService
import io.element.android.features.preferences.impl.R
import io.element.android.features.preferences.impl.account.PreferencesAccountState
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.components.switchaccount.OtherAccount
import kotlinx.collections.immutable.ImmutableList

data class PreferencesRootState(
    val myUser: MatrixUser,
    val theme: ThemeOption,
    val messageTextSize: Int,
    val preferencesAccountState: PreferencesAccountState,
    val availableThemeOptions: ImmutableList<ThemeOption>,
    val userStatusState: UserStatusState?,
    val version: String,
    val isMultiAccountEnabled: Boolean,
    val isOtherAccountsSectionExpanded: Boolean,
    val otherSessions: ImmutableList<OtherAccount>,
    val showAnalyticsSettings: Boolean,
    val showDeveloperSettings: Boolean,
    val showLabsItem: Boolean,
    val showLocationSettings: Boolean,
    val snackbarMessage: SnackbarMessage?,
    val chatListDensity: ChatListDensityOption = ChatListDensityOption.Compact,
    val networkAvatarBorderStyle: AvatarBorderStyleOption = AvatarBorderStyleOption.Off,
    val networkAvatarBorderUnderline: Boolean = false,
    val unifiedAvatarsLayout: UnifiedAvatarsLayoutOption = UnifiedAvatarsLayoutOption.SideBySide,
    val showNetworkBadgeDot: Boolean = true,
    val customAppearanceName: String? = null,
    val beeperMcpControlService: BeeperMcpControlService? = null,
    val eventSink: (PreferencesRootEvent) -> Unit,
)

enum class AvatarBorderStyleOption(val key: String) : DropdownOption {
    Off("off") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Desactivado"
    },

    Thin("thin") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Fino"
    },

    Medium("medium") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Medio"
    },

    Thick("thick") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Grueso"
    };

    companion object {
        fun fromKey(key: String?): AvatarBorderStyleOption =
            entries.find { it.key == key } ?: Off
    }
}

enum class UnifiedAvatarsLayoutOption(val key: String) : DropdownOption {
    SideBySide("side_by_side") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Uno al lado del otro"
    },

    Stacked("stacked") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Solapados"
    };

    companion object {
        fun fromKey(key: String?): UnifiedAvatarsLayoutOption =
            entries.find { it.key == key } ?: SideBySide
    }
}

enum class ChatListDensityOption(val key: String) : DropdownOption {
    Compact("compact") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Compacta (recomendada)"
    },

    UltraCompact("ultra_compact") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Ultra compacta"
    },

    Normal("normal") {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = "Normal"
    };

    companion object {
        fun fromKey(key: String?): ChatListDensityOption =
            entries.find { it.key == key } ?: Compact
    }
}

enum class ThemeOption : DropdownOption {
    System {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_system)
    },

    Light {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_light)
    },

    Dark {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_dark)
    },

    Black {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_black)
    }
}
