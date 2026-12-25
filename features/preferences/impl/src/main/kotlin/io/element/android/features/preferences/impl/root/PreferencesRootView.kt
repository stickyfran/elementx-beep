/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.features.preferences.impl.account.PreferencesAccountView
import io.element.android.features.preferences.impl.user.UserPreferences
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.features.preferences.impl.userstatus.UserStatusView
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.coverage.ExcludeFromCoverage
import io.element.android.features.beeperbridge.api.components.McpAiControlCenterDialog
import io.element.android.features.beeperbridge.api.components.aiSparkleIcon
import io.element.android.libraries.designsystem.components.async.AsyncActionIndicator
import io.element.android.libraries.designsystem.components.async.AsyncIndicator
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferenceDropdown
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.components.preferences.PreferenceSwitch
import io.element.android.libraries.designsystem.preview.ElementPreviewDark
import io.element.android.libraries.designsystem.preview.ElementPreviewLight
import io.element.android.libraries.designsystem.preview.PreviewWithLargeHeight
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.emoji.api.picker.EmojiPickerRenderer
import io.element.android.libraries.emoji.api.picker.NoOpEmojiPickerRenderer
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.components.switchaccount.AccountSwitchSection
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList

@Composable
fun PreferencesRootView(
    state: PreferencesRootState,
    emojiPickerRenderer: EmojiPickerRenderer,
    onBackClick: () -> Unit,
    onAddAccountClick: () -> Unit,
    onSwitchToSession: (SessionId) -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenMessageTextSize: () -> Unit,
    onOpenLockScreenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenMediaSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenLabs: () -> Unit,
    onEditProfileClick: (MatrixUser) -> Unit,
    onSecureBackupClick: () -> Unit,
    onManageAccountClick: (url: String) -> Unit,
    onLinkNewDeviceClick: () -> Unit,
    onOpenRageShake: () -> Unit,
    onModerationAndSafetyClick: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBeeperNetworks: () -> Unit,
    onOpenAppearanceSettings: () -> Unit = {},
    onSignOutClick: () -> Unit,
    onDeactivateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    var showMcpControlCenter by remember { mutableStateOf(false) }
    var allowAgentWriteActions by remember { mutableStateOf(true) }

    val mcpService = state.beeperMcpControlService
    if (showMcpControlCenter && mcpService != null) {
        McpAiControlCenterDialog(
            service = mcpService,
            allowWriteActions = allowAgentWriteActions,
            onAllowWriteActionsChange = { allowAgentWriteActions = it },
            onDismiss = { showMcpControlCenter = false },
        )
    }

    Box(modifier = modifier) {
        // Include pref from other modules
        PreferencePage(
            onBackClick = onBackClick,
            title = stringResource(id = CommonStrings.common_settings),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) {
            UserPreferences(
                modifier = Modifier
                    .testTag(TestTags.settingsUserProfile)
                    .clickable {
                        onEditProfileClick(state.myUser)
                    },
                matrixUser = state.myUser,
            )
            if (state.userStatusState != null) {
                UserStatusSection(
                    userStatusState = state.userStatusState,
                    emojiPickerRenderer = emojiPickerRenderer,
                )
            }
            if (state.isMultiAccountEnabled) {
                MultiAccountSection(
                    state = state,
                    onAddAccountClick = onAddAccountClick,
                    onSwitchToSession = onSwitchToSession,
                )
            }
            HorizontalDivider(
                thickness = 8.dp,
                color = ElementTheme.colors.bgSubtleSecondary,
            )
            // Account settings section
            PreferencesAccountView(
                state = state.preferencesAccountState,
                onSecureBackupClick = onSecureBackupClick,
                onManageAccountClick = onManageAccountClick,
                onLinkNewDeviceClick = onLinkNewDeviceClick,
                onOpenRageShake = onOpenRageShake,
                onModerationAndSafetyClick = onModerationAndSafetyClick,
                onOpenNotificationSettings = onOpenNotificationSettings,
                onSignOutClick = onSignOutClick,
                onDeactivateClick = onDeactivateClick,
            )
            // 'App settings' section
            AppSettingsSection(
                state = state,
                onOpenAppearanceSettings = onOpenAppearanceSettings,
                onOpenMessageTextSize = onOpenMessageTextSize,
                onOpenLockScreenSettings = onOpenLockScreenSettings,
                onOpenMediaSettings = onOpenMediaSettings,
                onOpenLocationSettings = onOpenLocationSettings,
            )
            BeeperSection(
                onOpenBeeperNetworks = onOpenBeeperNetworks,
                onOpenMcpControlCenter = if (mcpService != null) {
                    { showMcpControlCenter = true }
                } else {
                    null
                },
            )
            // General section
            GeneralSection(
                state = state,
                onOpenAbout = onOpenAbout,
                onOpenAnalytics = onOpenAnalytics,
                onOpenDeveloperSettings = onOpenDeveloperSettings,
                onOpenLabs = onOpenLabs,
            )
            // Version
            Footer(
                version = state.version,
                onClick = if (!state.showDeveloperSettings) {
                    { state.eventSink(PreferencesRootEvent.OnVersionInfoClick) }
                } else {
                    null
                }
            )
        }
        state.userStatusState?.let {
            UserStatusUpdateIndicator(it.updateStatusAction)
        }
    }
}

@Composable
private fun BoxScope.UserStatusUpdateIndicator(updateStatusAction: AsyncAction<Unit>) {
    AsyncActionIndicator(
        asyncAction = updateStatusAction,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding(),
        loading = { AsyncIndicator.Loading(text = stringResource(CommonStrings.common_saving)) },
        failure = { _ -> AsyncIndicator.Failure(text = stringResource(CommonStrings.common_failed)) },
    )
}

@Composable
private fun ColumnScope.UserStatusSection(
    userStatusState: UserStatusState,
    emojiPickerRenderer: EmojiPickerRenderer,
) {
    HorizontalDivider(
        thickness = 1.dp,
        color = ElementTheme.colors.bgSubtleSecondary,
    )
    UserStatusView(
        state = userStatusState,
        emojiPickerRenderer = emojiPickerRenderer,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.MultiAccountSection(
    state: PreferencesRootState,
    onAddAccountClick: () -> Unit,
    onSwitchToSession: (SessionId) -> Unit,
) {
    HorizontalDivider(
        thickness = 8.dp,
        color = ElementTheme.colors.bgSubtleSecondary,
    )
    AccountSwitchSection(
        otherAccounts = state.otherSessions,
        isExpanded = state.isOtherAccountsSectionExpanded,
        canAddAccount = true,
        onToggleExpand = { state.eventSink(PreferencesRootEvent.ToggleOtherAccountsExpanded) },
        onSelectAccount = onSwitchToSession,
        onAddAccountClick = onAddAccountClick,
    )
}

@Composable
private fun ColumnScope.BeeperSection(
    onOpenBeeperNetworks: () -> Unit,
    onOpenMcpControlCenter: (() -> Unit)? = null,
) {
    PreferenceCategory(
        title = "Beeper",
    ) {
        ListItem(
            content = { Text("Beeper Networks") },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Chat())),
            onClick = onOpenBeeperNetworks,
        )
        if (onOpenMcpControlCenter != null) {
            ListItem(
                content = { Text("Centro de Control IA & MCP") },
                supportingContent = { Text("Tokens OpenCode, login Google y agente MCP") },
                leadingContent = ListItemContent.Icon(IconSource.Vector(aiSparkleIcon())),
                onClick = onOpenMcpControlCenter,
            )
        }
    }
}

@Composable
private fun AppSettingsSection(
    state: PreferencesRootState,
    onOpenAppearanceSettings: () -> Unit,
    onOpenMessageTextSize: () -> Unit,
    onOpenLockScreenSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenMediaSettings: () -> Unit,
) {
    PreferenceCategory(
        title = stringResource(CommonStrings.common_app_settings),
    ) {
        PreferenceDropdown(
            icon = CompoundIcons.DarkMode(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = stringResource(id = CommonStrings.common_appearance),
            selectedOption = state.theme,
            options = state.availableThemeOptions,
            onSelectOption = { themeOption ->
                state.eventSink(PreferencesRootEvent.SetTheme(themeOption))
            }
        )
        ListItem(
            content = { Text(stringResource(id = CommonStrings.screen_appearance_entry_title)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Edit())),
            trailingContent = ListItemContent.Text(
                state.customAppearanceName ?: stringResource(id = CommonStrings.screen_appearance_entry_classic)
            ),
            onClick = onOpenAppearanceSettings,
        )
        PreferenceDropdown(
            icon = CompoundIcons.Chat(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = "Densidad de lista de chats",
            selectedOption = state.chatListDensity,
            options = ChatListDensityOption.entries.toImmutableList(),
            onSelectOption = { densityOption ->
                state.eventSink(PreferencesRootEvent.SetChatListDensity(densityOption))
            }
        )
        PreferenceDropdown(
            icon = CompoundIcons.UserProfile(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = "Borde de color de red en avatares",
            selectedOption = state.networkAvatarBorderStyle,
            options = AvatarBorderStyleOption.entries.toImmutableList(),
            onSelectOption = { styleOption ->
                state.eventSink(PreferencesRootEvent.SetNetworkAvatarBorderStyle(styleOption))
            }
        )
        if (state.networkAvatarBorderStyle != AvatarBorderStyleOption.Off) {
            PreferenceSwitch(
                icon = CompoundIcons.UserProfile(),
                title = "Línea bajo el avatar",
                subtitle = "Muestra una línea de color debajo del avatar en lugar de todo el perímetro",
                isChecked = state.networkAvatarBorderUnderline,
                onCheckedChange = { underline ->
                    state.eventSink(PreferencesRootEvent.SetNetworkAvatarBorderUnderline(underline))
                }
            )
        }
        PreferenceDropdown(
            icon = CompoundIcons.UserProfile(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = "Avatares de contactos unificados",
            selectedOption = state.unifiedAvatarsLayout,
            options = UnifiedAvatarsLayoutOption.entries.toImmutableList(),
            onSelectOption = { layoutOption ->
                state.eventSink(PreferencesRootEvent.SetUnifiedAvatarsLayout(layoutOption))
            }
        )
        PreferenceSwitch(
            icon = CompoundIcons.Notifications(),
            title = "Puntito de color de red",
            subtitle = "Muestra el indicador circular de red en la esquina del avatar",
            isChecked = state.showNetworkBadgeDot,
            onCheckedChange = { enabled ->
                state.eventSink(PreferencesRootEvent.SetNetworkBadgeDot(enabled))
            }
        )
        ListItem(
            content = { Text(stringResource(id = R.string.screen_settings_message_text_size_title)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.TextFormatting())),
            trailingContent = ListItemContent.Text(state.messageTextSize.toString()),
            onClick = onOpenMessageTextSize,
        )
        ListItem(
            content = { Text(stringResource(id = CommonStrings.common_media_upload_quality)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Image())),
            onClick = onOpenMediaSettings,
        )
        ListItem(
            content = { Text(stringResource(id = CommonStrings.common_screen_lock)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Lock())),
            onClick = onOpenLockScreenSettings,
        )
        if (state.showLocationSettings) {
            ListItem(
                content = { Text(stringResource(id = CommonStrings.common_location_sharing)) },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.LocationPin())),
                onClick = onOpenLocationSettings,
            )
        }
    }
}

@Composable
private fun ColumnScope.GeneralSection(
    state: PreferencesRootState,
    onOpenAbout: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenLabs: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
) {
    HorizontalDivider(
        thickness = 1.dp,
        color = ElementTheme.colors.bgSubtleSecondary,
    )
    if (state.showAnalyticsSettings) {
        ListItem(
            content = { Text(stringResource(id = CommonStrings.common_analytics)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Chart())),
            onClick = onOpenAnalytics,
        )
    }
    if (state.showLabsItem) {
        ListItem(
            content = { Text(stringResource(id = R.string.screen_labs_title)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Labs())),
            onClick = onOpenLabs,
        )
    }
    ListItem(
        content = { Text(stringResource(id = CommonStrings.common_about)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Info())),
        onClick = onOpenAbout,
    )
    // Put developer settings at the end, so nothing bad happens if the user clicks 8 times to enable the entry
    AnimatedVisibility(
        visible = state.showDeveloperSettings,
    ) {
        DeveloperPreferencesView(onOpenDeveloperSettings)
    }
}

@Composable
private fun ColumnScope.Footer(
    version: String,
    onClick: (() -> Unit)?,
) {
    Text(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .clickable(enabled = onClick != null, onClick = onClick ?: {})
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        textAlign = TextAlign.Center,
        text = version,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@Composable
private fun DeveloperPreferencesView(onOpenDeveloperSettings: () -> Unit) {
    ListItem(
        content = { Text(stringResource(id = CommonStrings.common_developer_options)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Code())),
        onClick = onOpenDeveloperSettings
    )
}

@PreviewWithLargeHeight
@Composable
internal fun PreferencesRootViewLightPreview(@PreviewParameter(PreferencesRootStatePreviewParam::class) state: PreferencesRootState) =
    ElementPreviewLight(
        drawableFallbackForImages = CommonDrawables.sample_avatar,
    ) { ContentToPreview(state) }

@PreviewWithLargeHeight
@Composable
internal fun PreferencesRootViewDarkPreview(@PreviewParameter(PreferencesRootStatePreviewParam::class) state: PreferencesRootState) =
    ElementPreviewDark(
        drawableFallbackForImages = CommonDrawables.sample_avatar,
    ) { ContentToPreview(state) }

@ExcludeFromCoverage
@Composable
private fun ContentToPreview(state: PreferencesRootState) {
    PreferencesRootView(
        state = state,
        emojiPickerRenderer = NoOpEmojiPickerRenderer,
        onBackClick = {},
        onAddAccountClick = {},
        onSwitchToSession = {},
        onOpenAnalytics = {},
        onOpenDeveloperSettings = {},
        onOpenLocationSettings = {},
        onOpenMediaSettings = {},
        onOpenLabs = {},
        onOpenAbout = {},
        onOpenMessageTextSize = {},
        onOpenLockScreenSettings = {},
        onEditProfileClick = {},
        onSecureBackupClick = {},
        onManageAccountClick = {},
        onLinkNewDeviceClick = {},
        onOpenRageShake = {},
        onModerationAndSafetyClick = {},
        onOpenNotificationSettings = {},
        onOpenBeeperNetworks = {},
        onSignOutClick = {},
        onDeactivateClick = {},
    )
}
