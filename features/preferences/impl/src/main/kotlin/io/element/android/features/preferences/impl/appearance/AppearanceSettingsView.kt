/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.compound.tokens.generated.compoundColorsDark
import io.element.android.compound.tokens.generated.compoundColorsLight
import io.element.android.features.preferences.impl.root.ThemeOption
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.appearance.AppearanceCategory
import io.element.android.libraries.designsystem.theme.appearance.AppearancePreset
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import io.element.android.libraries.designsystem.theme.appearance.AppearanceThemeResolver
import io.element.android.libraries.designsystem.theme.appearance.CustomAppearanceConfig
import io.element.android.libraries.designsystem.theme.appearance.GradientDirection
import io.element.android.libraries.designsystem.theme.appearance.ResolvedAppearanceTheme
import io.element.android.libraries.designsystem.theme.appearance.TextContrastMode
import io.element.android.libraries.designsystem.theme.appearance.WcagContrastEngine
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.messageFromMeBackground
import io.element.android.libraries.designsystem.theme.messageFromOtherBackground
import io.element.android.libraries.ui.strings.CommonStrings
import java.util.Locale

@Composable
fun AppearanceSettingsView(
    state: AppearanceSettingsState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewResolved = remember(state.activeConfig, state.previewDarkMode, state.baseTheme) {
        state.activeConfig?.let { cfg ->
            AppearanceThemeResolver.resolve(
                config = cfg,
                isDarkTheme = state.previewDarkMode,
                isBlackTheme = state.baseTheme == ThemeOption.Black && state.previewDarkMode,
                baseLight = compoundColorsLight,
                baseDark = compoundColorsDark,
            )
        }
    }

    PreferencePage(
        modifier = modifier,
        onBackClick = onBackClick,
        title = stringResource(id = CommonStrings.screen_appearance_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Live Mini-Chat Preview Card
            LiveChatPreviewSection(
                resolved = previewResolved,
                previewDarkMode = state.previewDarkMode,
                onTogglePreviewDark = { state.eventSink(AppearanceSettingsEvent.TogglePreviewDarkMode(it)) },
            )

            // 2. Base Display Mode (System / Light / Dark / AMOLED)
            BaseModeSelectorSection(
                selected = state.baseTheme,
                available = state.availableBaseThemes,
                onSelect = { state.eventSink(AppearanceSettingsEvent.SetBaseTheme(it)) },
            )

            // 2b. Minimalist Chat Header toggle (hide top bar & filters, pull down to reveal)
            MinimalistHeaderToggleCard(
                enabled = state.isMinimalistChatHeaderEnabled,
                onToggle = { state.eventSink(AppearanceSettingsEvent.SetMinimalistChatHeaderEnabled(it)) },
            )

            // 3. Gboard-style Preset Gallery
            PresetGallerySection(
                selectedCategory = state.selectedCategory,
                selectedPresetId = state.selectedPresetId,
                onSelectCategory = { state.eventSink(AppearanceSettingsEvent.SelectCategory(it)) },
                onSelectPreset = { state.eventSink(AppearanceSettingsEvent.SelectPreset(it)) },
            )

            // 4. Custom Gradient Mixer / Builder
            GradientMixerSection(
                activeConfig = state.activeConfig,
                activeStopIndex = state.activeMixerStopIndex,
                onSetStopCount = { state.eventSink(AppearanceSettingsEvent.SetGradientStopCount(it)) },
                onSelectStop = { state.eventSink(AppearanceSettingsEvent.SelectMixerStop(it)) },
                onPreviewStopColor = { idx, color -> state.eventSink(AppearanceSettingsEvent.PreviewMixerStopColor(idx, color)) },
                onSetStopColor = { idx, color -> state.eventSink(AppearanceSettingsEvent.SetMixerStopColor(idx, color)) },
                onCommitDraft = { state.eventSink(AppearanceSettingsEvent.CommitDraftAppearance) },
                onSetDirection = { state.eventSink(AppearanceSettingsEvent.SetGradientDirection(it)) },
                onReverse = { state.eventSink(AppearanceSettingsEvent.ReverseGradientColors) },
                onRandomMix = { state.eventSink(AppearanceSettingsEvent.RandomizeMix) },
            )

            // 5. Per-Layer & WCAG Contrast Tuning
            LayerTuningSection(
                state = state,
                resolved = previewResolved,
            )

            // 6. Reset to Classic
            if (state.activeConfig != null) {
                OutlinedButton(
                    text = stringResource(id = CommonStrings.screen_appearance_reset_classic),
                    onClick = { state.eventSink(AppearanceSettingsEvent.ResetToClassic) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun LiveChatPreviewSection(
    resolved: ResolvedAppearanceTheme?,
    previewDarkMode: Boolean,
    onTogglePreviewDark: (Boolean) -> Unit,
) {
    val baseColors = if (previewDarkMode) compoundColorsDark else compoundColorsLight
    val topBarBg = resolved?.appCanvasPrimaryColor ?: baseColors.bgCanvasDefault
    val topBarText = resolved?.semanticColors?.textPrimary ?: baseColors.textPrimary
    val topBarSecondary = resolved?.semanticColors?.textSecondary ?: baseColors.textSecondary
    val timelineBrush = resolved?.timelineBrush ?: SolidColor(baseColors.bgCanvasDefault)
    val outgoingBrush = resolved?.outgoingBubbleBrush ?: SolidColor(baseColors.messageFromMeBackground)
    val outgoingText = resolved?.outgoingBubbleColors?.textPrimary ?: baseColors.textPrimary
    val outgoingMeta = resolved?.outgoingBubbleColors?.textSecondary ?: baseColors.textSecondary
    val incomingBg = resolved?.incomingBubbleColor ?: baseColors.messageFromOtherBackground
    val incomingText = resolved?.incomingBubbleColors?.textPrimary ?: baseColors.textPrimary
    val incomingMeta = resolved?.incomingBubbleColors?.textSecondary ?: baseColors.textSecondary
    val accentColor = resolved?.accentColor ?: baseColors.bgAccentRest
    val onAccentColor = resolved?.onAccentColor ?: baseColors.iconOnSolidPrimary
    val composerBg = resolved?.semanticColors?.bgSubtleSecondary ?: baseColors.bgSubtleSecondary
    val minContrast = if (resolved != null) {
        minOf(
            resolved.canvasContrastRatio,
            resolved.outgoingBubbleContrastRatio,
            resolved.incomingBubbleContrastRatio,
        )
    } else {
        12.0
    }
    val wcagLabel = when {
        minContrast >= WcagContrastEngine.WCAG_AAA_NORMAL_TEXT -> "WCAG AAA ${String.format(Locale.US, "%.1f", minContrast)}:1"
        minContrast >= WcagContrastEngine.WCAG_AA_NORMAL_TEXT -> "WCAG AA ${String.format(Locale.US, "%.1f", minContrast)}:1"
        else -> "WCAG ${String.format(Locale.US, "%.1f", minContrast)}:1"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(id = CommonStrings.screen_appearance_preview_title),
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = ElementTheme.colors.textPrimary,
                )
                // Contrast badge
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ElementTheme.colors.bgSubtleSecondary,
                    border = BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
                ) {
                    Text(
                        text = wcagLabel,
                        style = ElementTheme.typography.fontBodyXsMedium,
                        color = ElementTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            // Light / Dark live preview toggle pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(ElementTheme.colors.bgSubtleSecondary)
                    .padding(2.dp),
            ) {
                PreviewModeChip(
                    label = stringResource(id = CommonStrings.screen_appearance_preview_toggle_light),
                    selected = !previewDarkMode,
                    onClick = { onTogglePreviewDark(false) },
                )
                PreviewModeChip(
                    label = stringResource(id = CommonStrings.screen_appearance_preview_toggle_dark),
                    selected = previewDarkMode,
                    onClick = { onTogglePreviewDark(true) },
                )
            }
        }

        // Mini chat phone frame
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
            shadowElevation = 2.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Mini Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(topBarBg)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = CompoundIcons.ArrowLeft(),
                        contentDescription = null,
                        tint = topBarText,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "A",
                            style = ElementTheme.typography.fontBodySmMedium,
                            color = onAccentColor,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = CommonStrings.screen_appearance_preview_contact),
                            style = ElementTheme.typography.fontBodySmMedium,
                            color = topBarText,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(id = CommonStrings.screen_appearance_preview_online),
                            style = ElementTheme.typography.fontBodyXsRegular,
                            color = topBarSecondary,
                            maxLines = 1,
                        )
                    }
                    Icon(
                        imageVector = CompoundIcons.VoiceCall(),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(
                        imageVector = CompoundIcons.VideoCall(),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                // Mini Timeline Area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(timelineBrush)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Incoming bubble 1
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .clip(RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp))
                                .background(incomingBg)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(id = CommonStrings.screen_appearance_preview_msg_in_1),
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = incomingText,
                            )
                            Text(
                                text = "18:40",
                                style = ElementTheme.typography.fontBodyXsRegular,
                                color = incomingMeta,
                                modifier = Modifier.align(Alignment.End),
                            )
                        }
                    }

                    // Outgoing bubble with quoted reply preview
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        val quoteBg = resolved?.outgoingBubbleColors?.bgCanvasDefault ?: baseColors.bgCanvasDefault
                        Column(
                            modifier = Modifier
                                .widthIn(max = 250.dp)
                                .clip(RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp))
                                .background(outgoingBrush)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            // Mini quoted reply block inside outgoing bubble
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(quoteBg)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = stringResource(id = CommonStrings.screen_appearance_preview_contact),
                                    style = ElementTheme.typography.fontBodyXsMedium,
                                    color = outgoingText,
                                    maxLines = 1,
                                )
                                Text(
                                    text = stringResource(id = CommonStrings.screen_appearance_preview_msg_in_1),
                                    style = ElementTheme.typography.fontBodyXsRegular,
                                    color = outgoingMeta,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = stringResource(id = CommonStrings.screen_appearance_preview_msg_out_1),
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = outgoingText,
                            )
                            Text(
                                text = "18:41 ✓✓",
                                style = ElementTheme.typography.fontBodyXsRegular,
                                color = outgoingMeta,
                                modifier = Modifier.align(Alignment.End),
                            )
                        }
                    }

                    // Incoming bubble 2
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 220.dp)
                                .clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp))
                                .background(incomingBg)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = stringResource(id = CommonStrings.screen_appearance_preview_msg_in_2),
                                style = ElementTheme.typography.fontBodySmRegular,
                                color = incomingText,
                            )
                        }
                    }
                }

                // Mini Composer Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(topBarBg)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(composerBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = CompoundIcons.Reaction(),
                            contentDescription = null,
                            tint = topBarSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(id = CommonStrings.screen_appearance_preview_composer_hint),
                            style = ElementTheme.typography.fontBodySmRegular,
                            color = topBarSecondary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CompoundIcons.SendSolid(),
                            contentDescription = null,
                            tint = onAccentColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) ElementTheme.colors.bgAccentRest else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = ElementTheme.typography.fontBodyXsMedium,
            color = if (selected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun BaseModeSelectorSection(
    selected: ThemeOption,
    available: List<ThemeOption>,
    onSelect: (ThemeOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(id = CommonStrings.screen_appearance_mode_section),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            available.forEach { option ->
                val isSelected = option == selected
                val label = when (option) {
                    ThemeOption.System -> stringResource(id = CommonStrings.screen_appearance_mode_system)
                    ThemeOption.Light -> stringResource(id = CommonStrings.screen_appearance_mode_light)
                    ThemeOption.Dark -> stringResource(id = CommonStrings.screen_appearance_mode_dark)
                    ThemeOption.Black -> stringResource(id = CommonStrings.screen_appearance_mode_black)
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(option) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.bgSubtleSecondary,
                    border = if (isSelected) null else BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = ElementTheme.typography.fontBodySmMedium,
                            color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetGallerySection(
    selectedCategory: AppearanceCategory,
    selectedPresetId: String,
    onSelectCategory: (AppearanceCategory) -> Unit,
    onSelectPreset: (AppearancePreset) -> Unit,
) {
    val orderedCategories = remember {
        listOf(
            AppearanceCategory.Pastel,
            AppearanceCategory.Gradient,
            AppearanceCategory.Vibrant,
            AppearanceCategory.Classic,
        )
    }
    val presets = remember(selectedCategory) {
        AppearancePresets.byCategory(selectedCategory)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Category chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            orderedCategories.forEach { cat ->
                val isSelected = cat == selectedCategory
                val title = when (cat) {
                    AppearanceCategory.Classic -> stringResource(id = CommonStrings.screen_appearance_category_classic)
                    AppearanceCategory.Pastel -> stringResource(id = CommonStrings.screen_appearance_category_pastel)
                    AppearanceCategory.Vibrant -> stringResource(id = CommonStrings.screen_appearance_category_vibrant)
                    AppearanceCategory.Gradient -> stringResource(id = CommonStrings.screen_appearance_category_gradient)
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelectCategory(cat) },
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.bgSubtleSecondary,
                ) {
                    Text(
                        text = title,
                        style = ElementTheme.typography.fontBodySmMedium,
                        color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // 3-column Gboard-style tile grid
        val rows = remember(presets) { presets.chunked(3) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowPresets.forEach { preset ->
                        GboardPresetTile(
                            preset = preset,
                            isSelected = preset.id == selectedPresetId,
                            onClick = { onSelectPreset(preset) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(3 - rowPresets.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun GboardPresetTile(
    preset: AppearancePreset,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swatchBrush = remember(preset.previewColors) {
        val colors = preset.previewColors.map { Color(it) }
        if (colors.size > 1) {
            Brush.linearGradient(colors)
        } else {
            SolidColor(colors.firstOrNull() ?: Color.White)
        }
    }
    val accent = Color(preset.accentPreview)
    val checkTint = Color(WcagContrastEngine.bestReadableTextColor(listOf(preset.accentPreview.toInt())))

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(swatchBrush)
                .border(
                    width = if (isSelected) 2.5.dp else 1.dp,
                    color = if (isSelected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.borderInteractiveSecondary,
                    shape = RoundedCornerShape(16.dp),
                )
                .padding(8.dp),
        ) {
            // Mini simulated bubbles inside the tile (Gboard keyboard-keys aesthetic adapted to chat!)
            Column(
                modifier = Modifier.align(Alignment.BottomStart),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.White.copy(alpha = if (preset.isDarkNative) 0.22f else 0.85f)),
                )
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(accent.copy(alpha = 0.88f)),
                )
            }

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CompoundIcons.Check(),
                        contentDescription = null,
                        tint = checkTint,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Text(
            text = preset.name,
            style = ElementTheme.typography.fontBodyXsMedium.copy(
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (isSelected) ElementTheme.colors.textActionAccent else ElementTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MinimalistHeaderToggleCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ElementTheme.colors.bgSubtleSecondary,
        border = BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(!enabled) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(id = CommonStrings.screen_appearance_minimalist_header_title),
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = ElementTheme.colors.textPrimary,
                )
                Text(
                    text = stringResource(id = CommonStrings.screen_appearance_minimalist_header_subtitle),
                    style = ElementTheme.typography.fontBodyXsRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
            )
        }
    }
}

@Composable
private fun GradientMixerSection(
    activeConfig: CustomAppearanceConfig?,
    activeStopIndex: Int,
    onSetStopCount: (Int) -> Unit,
    onSelectStop: (Int) -> Unit,
    onPreviewStopColor: (Int, Long) -> Unit,
    onSetStopColor: (Int, Long) -> Unit,
    onCommitDraft: () -> Unit,
    onSetDirection: (GradientDirection) -> Unit,
    onReverse: () -> Unit,
    onRandomMix: () -> Unit,
) {
    val currentColors = activeConfig?.timelineFill?.colors?.takeIf { it.size >= 2 }
        ?: listOf(
            activeConfig?.timelineFill?.colors?.firstOrNull() ?: 0xFFEDE4FFL,
            0xFFE0F2FFL,
        )
    val safeStopIndex = activeStopIndex.coerceIn(0, currentColors.lastIndex)
    val selectedStopColor = currentColors[safeStopIndex]
    val currentDirection = activeConfig?.timelineFill?.direction ?: GradientDirection.DiagonalTopLeft

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ElementTheme.colors.bgSubtleSecondary,
        border = BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header row + 2/3 colors toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(id = CommonStrings.screen_appearance_mixer_title),
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = ElementTheme.colors.textPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallPillChip(
                        text = stringResource(id = CommonStrings.screen_appearance_mixer_stops_2),
                        selected = currentColors.size <= 2,
                        onClick = { onSetStopCount(2) },
                    )
                    SmallPillChip(
                        text = stringResource(id = CommonStrings.screen_appearance_mixer_stops_3),
                        selected = currentColors.size >= 3,
                        onClick = { onSetStopCount(3) },
                    )
                }
            }

            // Color stop pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                currentColors.forEachIndexed { index, argb ->
                    val isSelected = index == safeStopIndex
                    val ink = Color(WcagContrastEngine.bestReadableTextColor(listOf(argb.toInt())))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(argb))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.borderInteractiveSecondary,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable { onSelectStop(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${index + 1} · ${WcagContrastEngine.formatHex(argb.toInt())}",
                            style = ElementTheme.typography.fontBodyXsMedium,
                            color = ink,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Reverse & Random Mix action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    text = stringResource(id = CommonStrings.screen_appearance_mixer_reverse),
                    onClick = onReverse,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    text = stringResource(id = CommonStrings.screen_appearance_mixer_shuffle),
                    onClick = onRandomMix,
                    modifier = Modifier.weight(1f),
                )
            }

            // Direction / Angle selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(id = CommonStrings.screen_appearance_mixer_direction),
                    style = ElementTheme.typography.fontBodyXsMedium,
                    color = ElementTheme.colors.textSecondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GradientDirection.entries.forEach { dir ->
                        val label = when (dir) {
                            GradientDirection.Vertical -> stringResource(id = CommonStrings.screen_appearance_dir_vertical)
                            GradientDirection.Horizontal -> stringResource(id = CommonStrings.screen_appearance_dir_horizontal)
                            GradientDirection.DiagonalTopLeft -> stringResource(id = CommonStrings.screen_appearance_dir_diag_tl)
                            GradientDirection.DiagonalTopRight -> stringResource(id = CommonStrings.screen_appearance_dir_diag_tr)
                            GradientDirection.Radial -> stringResource(id = CommonStrings.screen_appearance_dir_radial)
                        }
                        SmallPillChip(
                            text = label,
                            selected = dir == currentDirection,
                            onClick = { onSetDirection(dir) },
                        )
                    }
                }
            }

            // Quick Swatch Palette + real-time HSL Fine-tuner for selected stop
            ColorSwatchAndHslPicker(
                selectedArgb = selectedStopColor,
                onColorPreview = { onPreviewStopColor(safeStopIndex, it) },
                onColorCommit = onCommitDraft,
                onSwatchSelect = { onSetStopColor(safeStopIndex, it) },
            )
        }
    }
}

@Composable
private fun LayerTuningSection(
    state: AppearanceSettingsState,
    resolved: ResolvedAppearanceTheme?,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ElementTheme.colors.bgSubtleSecondary,
        border = BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Collapsible header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { state.eventSink(AppearanceSettingsEvent.ToggleLayerTuning) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = CompoundIcons.Edit(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconAccentPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(id = CommonStrings.screen_appearance_layers_title),
                        style = ElementTheme.typography.fontBodyMdMedium,
                        color = ElementTheme.colors.textPrimary,
                    )
                }
                Icon(
                    imageVector = if (state.showLayerTuning) CompoundIcons.ChevronUp() else CompoundIcons.ChevronDown(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = state.showLayerTuning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(color = ElementTheme.colors.separatorSecondary)

                    // Optional soft gradient on app & chat list toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(id = CommonStrings.screen_appearance_app_gradient_toggle),
                            style = ElementTheme.typography.fontBodySmRegular,
                            color = ElementTheme.colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = state.activeConfig?.useAppCanvasGradient ?: false,
                            onCheckedChange = { state.eventSink(AppearanceSettingsEvent.ToggleAppCanvasGradient(it)) },
                        )
                    }

                    // Layer selector chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AppearanceEditorLayer.entries.forEach { layer ->
                            val label = when (layer) {
                                AppearanceEditorLayer.AppBackground -> stringResource(id = CommonStrings.screen_appearance_layer_app_bg)
                                AppearanceEditorLayer.Timeline -> stringResource(id = CommonStrings.screen_appearance_layer_timeline)
                                AppearanceEditorLayer.OutgoingBubble -> stringResource(id = CommonStrings.screen_appearance_layer_outgoing)
                                AppearanceEditorLayer.IncomingBubble -> stringResource(id = CommonStrings.screen_appearance_layer_incoming)
                                AppearanceEditorLayer.Accent -> stringResource(id = CommonStrings.screen_appearance_layer_accent)
                                AppearanceEditorLayer.Text -> stringResource(id = CommonStrings.screen_appearance_layer_text)
                            }
                            SmallPillChip(
                                text = label,
                                selected = state.selectedLayer == layer,
                                onClick = { state.eventSink(AppearanceSettingsEvent.SelectEditorLayer(layer)) },
                            )
                        }
                    }

                    if (state.selectedLayer == AppearanceEditorLayer.Text) {
                        val currentMode = state.activeConfig?.textContrastMode ?: TextContrastMode.Auto
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TextContrastMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    TextContrastMode.Auto -> stringResource(id = CommonStrings.screen_appearance_text_mode_auto)
                                    TextContrastMode.ForceDark -> stringResource(id = CommonStrings.screen_appearance_text_mode_dark)
                                    TextContrastMode.ForceLight -> stringResource(id = CommonStrings.screen_appearance_text_mode_light)
                                    TextContrastMode.CustomTinted -> stringResource(id = CommonStrings.screen_appearance_text_mode_custom)
                                }
                                SmallPillChip(
                                    text = label,
                                    selected = currentMode == mode,
                                    onClick = { state.eventSink(AppearanceSettingsEvent.SetTextContrastMode(mode)) },
                                )
                            }
                        }

                        if (currentMode == TextContrastMode.CustomTinted) {
                            val currentTextArgb = state.activeConfig?.customPrimaryTextColor
                                ?: (resolved?.semanticColors?.textPrimary?.value?.shr(32)?.toLong() ?: 0xFF14181FL)
                            ColorSwatchAndHslPicker(
                                selectedArgb = currentTextArgb,
                                onColorPreview = { state.eventSink(AppearanceSettingsEvent.PreviewCustomPrimaryTextColor(it)) },
                                onColorCommit = { state.eventSink(AppearanceSettingsEvent.CommitDraftAppearance) },
                                onSwatchSelect = { state.eventSink(AppearanceSettingsEvent.SetCustomPrimaryTextColor(it)) },
                            )
                        }
                    } else {
                        val currentLayerArgb = when (state.selectedLayer) {
                            AppearanceEditorLayer.AppBackground ->
                                state.activeConfig?.appCanvasFill?.colors?.firstOrNull() ?: 0xFFF8F5FFL
                            AppearanceEditorLayer.Timeline ->
                                state.activeConfig?.timelineFill?.colors?.firstOrNull() ?: 0xFFF3EEFFL
                            AppearanceEditorLayer.OutgoingBubble ->
                                state.activeConfig?.outgoingBubbleFill?.colors?.firstOrNull() ?: 0xFFDFD2FFL
                            AppearanceEditorLayer.IncomingBubble ->
                                state.activeConfig?.incomingBubbleColor ?: 0xFFFFFFFFL
                            AppearanceEditorLayer.Accent ->
                                state.activeConfig?.accentColor ?: 0xFF6D4AFFL
                            AppearanceEditorLayer.Text -> 0xFF14181FL
                        }

                        if (state.selectedLayer != AppearanceEditorLayer.Timeline && state.selectedLayer != AppearanceEditorLayer.Accent) {
                            SmallPillChip(
                                text = stringResource(id = CommonStrings.screen_appearance_use_auto),
                                selected = false,
                                onClick = { state.eventSink(AppearanceSettingsEvent.ResetLayerToAuto(state.selectedLayer)) },
                            )
                        }

                        ColorSwatchAndHslPicker(
                            selectedArgb = currentLayerArgb,
                            onColorPreview = { state.eventSink(AppearanceSettingsEvent.PreviewLayerColor(state.selectedLayer, it)) },
                            onColorCommit = { state.eventSink(AppearanceSettingsEvent.CommitDraftAppearance) },
                            onSwatchSelect = { state.eventSink(AppearanceSettingsEvent.SetLayerColor(state.selectedLayer, it)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchAndHslPicker(
    selectedArgb: Long,
    onColorPreview: (Long) -> Unit,
    onColorCommit: () -> Unit,
    onSwatchSelect: (Long) -> Unit,
) {
    val hsl = remember(selectedArgb) { WcagContrastEngine.rgbToHsl(selectedArgb.toInt()) }
    val swatchRows = remember { AppearancePresets.mixerSwatches.chunked(6) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Curated swatches grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            swatchRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    row.forEach { swatch ->
                        val isSelected = (swatch and 0xFFFFFFL) == (selectedArgb and 0xFFFFFFL)
                        val checkColor = Color(WcagContrastEngine.bestReadableTextColor(listOf(swatch.toInt())))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(swatch))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.borderInteractiveSecondary,
                                    shape = CircleShape,
                                )
                                .clickable { onSwatchSelect(swatch) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = CompoundIcons.Check(),
                                    contentDescription = null,
                                    tint = checkColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Real-time HSL fine sliders (updates live on every frame; persists on release)
        HslSliderRow(
            label = stringResource(id = CommonStrings.screen_appearance_hsl_hue),
            value = hsl[0],
            valueRange = 0f..360f,
            displayValue = "${hsl[0].toInt()}°",
            onValueChange = { newH ->
                val rgb = WcagContrastEngine.hslToRgb(newH, hsl[1], hsl[2])
                onColorPreview(rgb.toLong() and 0xFFFFFFFFL)
            },
            onValueChangeFinished = onColorCommit,
        )
        HslSliderRow(
            label = stringResource(id = CommonStrings.screen_appearance_hsl_sat),
            value = hsl[1],
            valueRange = 0f..1f,
            displayValue = "${(hsl[1] * 100).toInt()}%",
            onValueChange = { newS ->
                val rgb = WcagContrastEngine.hslToRgb(hsl[0], newS, hsl[2])
                onColorPreview(rgb.toLong() and 0xFFFFFFFFL)
            },
            onValueChangeFinished = onColorCommit,
        )
        HslSliderRow(
            label = stringResource(id = CommonStrings.screen_appearance_hsl_light),
            value = hsl[2],
            valueRange = 0.05f..0.98f,
            displayValue = "${(hsl[2] * 100).toInt()}%",
            onValueChange = { newL ->
                val rgb = WcagContrastEngine.hslToRgb(hsl[0], hsl[1], newL)
                onColorPreview(rgb.toLong() and 0xFFFFFFFFL)
            },
            onValueChangeFinished = onColorCommit,
        )
    }
}

@Composable
private fun HslSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = ElementTheme.typography.fontBodyXsMedium,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.width(68.dp),
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = ElementTheme.colors.bgAccentRest,
                activeTrackColor = ElementTheme.colors.bgAccentRest,
            ),
        )
        Text(
            text = displayValue,
            style = ElementTheme.typography.fontBodyXsRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.width(38.dp),
        )
    }
}

@Composable
private fun SmallPillChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.bgCanvasDefault,
        border = if (selected) null else BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary),
    ) {
        Text(
            text = text,
            style = ElementTheme.typography.fontBodyXsMedium,
            color = if (selected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@PreviewsDayNight
@Composable
internal fun AppearanceSettingsViewPreview(
    @PreviewParameter(AppearanceSettingsStatePreviewParam::class) state: AppearanceSettingsState,
) = ElementPreview {
    AppearanceSettingsView(
        state = state,
        onBackClick = {},
    )
}
