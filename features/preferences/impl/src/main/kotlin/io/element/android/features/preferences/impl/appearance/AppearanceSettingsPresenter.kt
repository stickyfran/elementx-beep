/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.appearance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.compound.theme.Theme
import io.element.android.compound.theme.mapToTheme
import io.element.android.features.preferences.impl.root.ThemeOption
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.theme.appearance.AppearanceCategory
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import io.element.android.libraries.designsystem.theme.appearance.CustomAppearanceCodec
import io.element.android.libraries.designsystem.theme.appearance.CustomAppearanceConfig
import io.element.android.libraries.designsystem.theme.appearance.GradientDirection
import io.element.android.libraries.designsystem.theme.appearance.GradientSpec
import io.element.android.libraries.designsystem.theme.appearance.WcagContrastEngine
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

@Inject
class AppearanceSettingsPresenter(
    private val appPreferencesStore: AppPreferencesStore,
    private val featureFlagService: FeatureFlagService,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
) : Presenter<AppearanceSettingsState> {

    @Composable
    override fun present(): AppearanceSettingsState {
        val isBlackThemeAllowed by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.AllowBlackTheme)
        }.collectAsState(initial = false)

        val currentTheme by remember(isBlackThemeAllowed) {
            appPreferencesStore.getThemeFlow().mapToTheme(isBlackThemeAllowed)
        }.collectAsState(initial = Theme.System)

        val storedJson by remember {
            appPreferencesStore.getCustomAppearanceJsonFlow()
        }.collectAsState(initial = null)

        val isMinimalistChatHeaderEnabled by remember {
            appPreferencesStore.isMinimalistChatHeaderEnabledFlow()
        }.collectAsState(initial = false)

        val persistedConfig = remember(storedJson) {
            CustomAppearanceCodec.decode(storedJson)
        }
        var draftConfig by remember { mutableStateOf<CustomAppearanceConfig?>(null) }
        LaunchedEffect(storedJson) {
            draftConfig = null
        }
        val activeConfig = draftConfig ?: persistedConfig

        val isForcedDark = currentTheme == Theme.Dark || currentTheme == Theme.Black
        var previewDarkMode by remember { mutableStateOf(isForcedDark) }
        LaunchedEffect(currentTheme) {
            if (currentTheme == Theme.Dark || currentTheme == Theme.Black) {
                previewDarkMode = true
            } else if (currentTheme == Theme.Light) {
                previewDarkMode = false
            }
        }

        var selectedCategory by remember {
            mutableStateOf(
                AppearancePresets.findById(activeConfig?.presetId)?.category ?: AppearanceCategory.Pastel
            )
        }
        var activeMixerStopIndex by remember { mutableIntStateOf(0) }
        var showLayerTuning by remember { mutableStateOf(false) }
        var selectedLayer by remember { mutableStateOf(AppearanceEditorLayer.OutgoingBubble) }

        val themeOption = when (currentTheme) {
            Theme.System -> ThemeOption.System
            Theme.Dark -> ThemeOption.Dark
            Theme.Black -> ThemeOption.Black
            Theme.Light -> ThemeOption.Light
        }

        val availableThemes = remember(isBlackThemeAllowed) {
            if (isBlackThemeAllowed) {
                ThemeOption.entries
            } else {
                ThemeOption.entries.filterNot { it == ThemeOption.Black }
            }.toImmutableList()
        }

        fun persistConfig(newConfig: CustomAppearanceConfig?) {
            draftConfig = null
            sessionCoroutineScope.launch {
                val json = newConfig?.let { CustomAppearanceCodec.encode(it) }
                appPreferencesStore.setCustomAppearanceJson(json)
                Timber.d("Updated custom appearance: presetId=%s, name=%s", newConfig?.presetId, newConfig?.name)
            }
        }

        fun currentOrEditableConfig(): CustomAppearanceConfig {
            return activeConfig ?: CustomAppearanceConfig(
                presetId = null,
                name = "Custom",
                isDarkNative = false,
                timelineFill = GradientSpec(
                    colors = listOf(0xFFEDE4FFL, 0xFFE0F2FFL),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFF6F2FFL, 0xFFF0F8FFL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                accentColor = 0xFF6D4AFFL,
            )
        }

        fun buildMixerStopUpdate(index: Int, argb: Long): CustomAppearanceConfig {
            val base = currentOrEditableConfig()
            val colors = base.timelineFill.colors.toMutableList()
            while (colors.size <= index) {
                colors.add(0xFFE0F2FFL)
            }
            colors[index] = argb or 0xFF000000L
            val softCanvas = colors.map { c ->
                WcagContrastEngine.blendArgb(c.toInt(), 0xFFFFFFFF.toInt(), 0.45f).toLong() and 0xFFFFFFFFL
            }
            return base.copy(
                presetId = null,
                name = "Custom",
                isDarkNative = false,
                timelineFill = base.timelineFill.copy(colors = colors),
                appCanvasFill = if (base.appCanvasFill == null || base.presetId != null) {
                    GradientSpec(softCanvas, GradientDirection.Vertical)
                } else {
                    base.appCanvasFill
                },
            )
        }

        fun buildLayerColorUpdate(layer: AppearanceEditorLayer, argb: Long): CustomAppearanceConfig {
            val base = currentOrEditableConfig()
            val opaque = argb or 0xFF000000L
            return when (layer) {
                AppearanceEditorLayer.AppBackground -> base.copy(
                    presetId = null,
                    appCanvasFill = GradientSpec(listOf(opaque)),
                    useAppCanvasGradient = false,
                )
                AppearanceEditorLayer.Timeline -> base.copy(
                    presetId = null,
                    timelineFill = GradientSpec(listOf(opaque), base.timelineFill.direction),
                )
                AppearanceEditorLayer.OutgoingBubble -> base.copy(
                    presetId = null,
                    outgoingBubbleFill = GradientSpec(listOf(opaque)),
                )
                AppearanceEditorLayer.IncomingBubble -> base.copy(
                    presetId = null,
                    incomingBubbleColor = opaque,
                )
                AppearanceEditorLayer.Accent -> base.copy(
                    presetId = null,
                    accentColor = opaque,
                )
                AppearanceEditorLayer.Text -> base.copy(
                    presetId = null,
                    customPrimaryTextColor = opaque,
                )
            }
        }

        fun handleEvent(event: AppearanceSettingsEvent) {
            when (event) {
                is AppearanceSettingsEvent.SetBaseTheme -> {
                    sessionCoroutineScope.launch {
                        val themeName = when (event.theme) {
                            ThemeOption.System -> Theme.System.name
                            ThemeOption.Light -> Theme.Light.name
                            ThemeOption.Dark -> Theme.Dark.name
                            ThemeOption.Black -> Theme.Black.name
                        }
                        appPreferencesStore.setTheme(themeName)
                    }
                }
                is AppearanceSettingsEvent.SelectCategory -> {
                    selectedCategory = event.category
                }
                is AppearanceSettingsEvent.SelectPreset -> {
                    selectedCategory = event.preset.category
                    activeMixerStopIndex = 0
                    persistConfig(event.preset.config)
                }
                is AppearanceSettingsEvent.TogglePreviewDarkMode -> {
                    previewDarkMode = event.isDark
                }
                is AppearanceSettingsEvent.SetGradientStopCount -> {
                    val targetCount = event.count.coerceIn(2, 3)
                    val base = currentOrEditableConfig()
                    val currentColors = base.timelineFill.colors.toMutableList()
                    while (currentColors.size < targetCount) {
                        val nextColor = when (currentColors.size) {
                            1 -> 0xFFE0F2FFL
                            else -> 0xFFFFE5F1L
                        }
                        currentColors.add(nextColor)
                    }
                    val trimmed = currentColors.take(targetCount)
                    activeMixerStopIndex = activeMixerStopIndex.coerceIn(0, trimmed.lastIndex)
                    persistConfig(
                        base.copy(
                            presetId = null,
                            name = "Custom",
                            timelineFill = base.timelineFill.copy(colors = trimmed),
                        )
                    )
                }
                is AppearanceSettingsEvent.SelectMixerStop -> {
                    activeMixerStopIndex = event.index.coerceIn(0, 2)
                }
                is AppearanceSettingsEvent.PreviewMixerStopColor -> {
                    draftConfig = buildMixerStopUpdate(event.index, event.argb)
                }
                is AppearanceSettingsEvent.SetMixerStopColor -> {
                    persistConfig(buildMixerStopUpdate(event.index, event.argb))
                }
                is AppearanceSettingsEvent.SetGradientDirection -> {
                    val base = currentOrEditableConfig()
                    persistConfig(
                        base.copy(
                            presetId = null,
                            name = "Custom",
                            timelineFill = base.timelineFill.copy(direction = event.direction),
                        )
                    )
                }
                AppearanceSettingsEvent.ReverseGradientColors -> {
                    val base = currentOrEditableConfig()
                    persistConfig(
                        base.copy(
                            presetId = null,
                            name = "Custom",
                            timelineFill = base.timelineFill.reversed(),
                            appCanvasFill = base.appCanvasFill?.reversed(),
                        )
                    )
                }
                AppearanceSettingsEvent.RandomizeMix -> {
                    val useThree = (activeConfig?.timelineFill?.colors?.size ?: 2) >= 3
                    val mixed = AppearancePresets.generateRandomMix(
                        useThreeColors = useThree,
                        preferLightPastel = !previewDarkMode,
                    )
                    activeMixerStopIndex = 0
                    persistConfig(mixed)
                }
                AppearanceSettingsEvent.ToggleLayerTuning -> {
                    showLayerTuning = !showLayerTuning
                }
                is AppearanceSettingsEvent.SelectEditorLayer -> {
                    selectedLayer = event.layer
                }
                is AppearanceSettingsEvent.ToggleAppCanvasGradient -> {
                    val base = currentOrEditableConfig()
                    persistConfig(
                        base.copy(
                            presetId = null,
                            useAppCanvasGradient = event.enabled,
                        )
                    )
                }
                is AppearanceSettingsEvent.PreviewLayerColor -> {
                    draftConfig = buildLayerColorUpdate(event.layer, event.argb)
                }
                is AppearanceSettingsEvent.SetLayerColor -> {
                    persistConfig(buildLayerColorUpdate(event.layer, event.argb))
                }
                is AppearanceSettingsEvent.ResetLayerToAuto -> {
                    val base = currentOrEditableConfig()
                    val updated = when (event.layer) {
                        AppearanceEditorLayer.AppBackground -> base.copy(presetId = null, appCanvasFill = null)
                        AppearanceEditorLayer.OutgoingBubble -> base.copy(presetId = null, outgoingBubbleFill = null)
                        AppearanceEditorLayer.IncomingBubble -> base.copy(presetId = null, incomingBubbleColor = null)
                        AppearanceEditorLayer.Text -> base.copy(
                            presetId = null,
                            customPrimaryTextColor = null,
                            customSecondaryTextColor = null,
                        )
                        AppearanceEditorLayer.Timeline, AppearanceEditorLayer.Accent -> base
                    }
                    persistConfig(updated)
                }
                is AppearanceSettingsEvent.SetTextContrastMode -> {
                    val base = currentOrEditableConfig()
                    persistConfig(
                        base.copy(
                            presetId = null,
                            textContrastMode = event.mode,
                        )
                    )
                }
                is AppearanceSettingsEvent.PreviewCustomPrimaryTextColor -> {
                    val base = currentOrEditableConfig()
                    draftConfig = base.copy(
                        presetId = null,
                        customPrimaryTextColor = event.argb or 0xFF000000L,
                    )
                }
                is AppearanceSettingsEvent.SetCustomPrimaryTextColor -> {
                    val base = currentOrEditableConfig()
                    persistConfig(
                        base.copy(
                            presetId = null,
                            customPrimaryTextColor = event.argb or 0xFF000000L,
                        )
                    )
                }
                is AppearanceSettingsEvent.SetCustomSecondaryTextColor -> {
                    val base = currentOrEditableConfig()
                    persistConfig(
                        base.copy(
                            presetId = null,
                            customSecondaryTextColor = event.argb or 0xFF000000L,
                        )
                    )
                }
                AppearanceSettingsEvent.CommitDraftAppearance -> {
                    draftConfig?.let { pending ->
                        persistConfig(pending)
                    }
                }
                is AppearanceSettingsEvent.SetMinimalistChatHeaderEnabled -> {
                    sessionCoroutineScope.launch {
                        appPreferencesStore.setMinimalistChatHeaderEnabled(event.enabled)
                    }
                }
                AppearanceSettingsEvent.ResetToClassic -> {
                    activeMixerStopIndex = 0
                    persistConfig(null)
                }
            }
        }

        val selectedPresetId = when {
            activeConfig == null -> AppearancePresets.CLASSIC_ID
            activeConfig.presetId != null -> activeConfig.presetId!!
            else -> ""
        }

        return AppearanceSettingsState(
            baseTheme = themeOption,
            availableBaseThemes = availableThemes,
            activeConfig = activeConfig,
            selectedPresetId = selectedPresetId,
            selectedCategory = selectedCategory,
            previewDarkMode = previewDarkMode,
            activeMixerStopIndex = activeMixerStopIndex,
            showLayerTuning = showLayerTuning,
            selectedLayer = selectedLayer,
            isMinimalistChatHeaderEnabled = isMinimalistChatHeaderEnabled,
            eventSink = ::handleEvent,
        )
    }
}
