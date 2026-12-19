/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.appearance

import com.google.common.truth.Truth.assertThat
import io.element.android.features.preferences.impl.root.ThemeOption
import io.element.android.libraries.designsystem.theme.appearance.AppearancePresets
import io.element.android.libraries.designsystem.theme.appearance.CustomAppearanceCodec
import io.element.android.libraries.designsystem.theme.appearance.GradientDirection
import io.element.android.libraries.designsystem.theme.appearance.TextContrastMode
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class AppearanceSettingsPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `present - initial state defaults to Classic Element`() = runTest {
        val store = InMemoryAppPreferencesStore()
        val presenter = AppearanceSettingsPresenter(
            appPreferencesStore = store,
            featureFlagService = FakeFeatureFlagService(),
            sessionCoroutineScope = backgroundScope,
        )
        presenter.test {
            val state = awaitItem()
            assertThat(state.activeConfig).isNull()
            assertThat(state.selectedPresetId).isEqualTo(AppearancePresets.CLASSIC_ID)
            assertThat(state.baseTheme).isEqualTo(ThemeOption.System)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - selecting preset persists config and resetting clears it`() = runTest {
        val store = InMemoryAppPreferencesStore()
        val presenter = AppearanceSettingsPresenter(
            appPreferencesStore = store,
            featureFlagService = FakeFeatureFlagService(),
            sessionCoroutineScope = backgroundScope,
        )
        val lavender = requireNotNull(AppearancePresets.findById("pastel_lavender"))
        presenter.test {
            val initial = awaitItem()
            initial.eventSink(AppearanceSettingsEvent.SelectPreset(lavender))
            val updated = consumeItemsUntilPredicate { it.selectedPresetId == "pastel_lavender" }.last()
            assertThat(updated.activeConfig?.name).isEqualTo("Lavanda")
            assertThat(CustomAppearanceCodec.decode(store.getCustomAppearanceJsonFlow().first())?.presetId)
                .isEqualTo("pastel_lavender")

            updated.eventSink(AppearanceSettingsEvent.ResetToClassic)
            val reset = consumeItemsUntilPredicate { it.activeConfig == null }.last()
            assertThat(reset.selectedPresetId).isEqualTo(AppearancePresets.CLASSIC_ID)
            assertThat(store.getCustomAppearanceJsonFlow().first()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - gradient mixer stops, reverse, direction, and text contrast mode update config`() = runTest {
        val store = InMemoryAppPreferencesStore()
        val presenter = AppearanceSettingsPresenter(
            appPreferencesStore = store,
            featureFlagService = FakeFeatureFlagService(),
            sessionCoroutineScope = backgroundScope,
        )
        presenter.test {
            val initial = awaitItem()
            initial.eventSink(AppearanceSettingsEvent.SetGradientStopCount(3))
            val threeStops = consumeItemsUntilPredicate { (it.activeConfig?.timelineFill?.colors?.size ?: 0) == 3 }.last()
            val originalOrder = threeStops.activeConfig!!.timelineFill.colors

            threeStops.eventSink(AppearanceSettingsEvent.ReverseGradientColors)
            val reversed = consumeItemsUntilPredicate {
                it.activeConfig?.timelineFill?.colors == originalOrder.reversed()
            }.last()

            reversed.eventSink(AppearanceSettingsEvent.SetGradientDirection(GradientDirection.Radial))
            val radial = consumeItemsUntilPredicate {
                it.activeConfig?.timelineFill?.direction == GradientDirection.Radial
            }.last()

            radial.eventSink(AppearanceSettingsEvent.SetTextContrastMode(TextContrastMode.ForceDark))
            val forceDark = consumeItemsUntilPredicate {
                it.activeConfig?.textContrastMode == TextContrastMode.ForceDark
            }.last()
            assertThat(forceDark.activeConfig?.textContrastMode).isEqualTo(TextContrastMode.ForceDark)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - live HSL preview updates state without writing to store until committed`() = runTest {
        val store = InMemoryAppPreferencesStore()
        val presenter = AppearanceSettingsPresenter(
            appPreferencesStore = store,
            featureFlagService = FakeFeatureFlagService(),
            sessionCoroutineScope = backgroundScope,
        )
        presenter.test {
            val initial = awaitItem()
            val previewColor = 0xFFFF88AAL
            initial.eventSink(AppearanceSettingsEvent.PreviewMixerStopColor(0, previewColor))
            val previewed = consumeItemsUntilPredicate {
                it.activeConfig?.timelineFill?.colors?.firstOrNull() == previewColor
            }.last()
            // Still not written to store during slider drag
            assertThat(store.getCustomAppearanceJsonFlow().first()).isNull()

            // Persisted once slider drag finishes
            previewed.eventSink(AppearanceSettingsEvent.CommitDraftAppearance)
            val persistedJson = store.getCustomAppearanceJsonFlow().first { it != null }
            assertThat(CustomAppearanceCodec.decode(persistedJson)?.timelineFill?.colors?.firstOrNull())
                .isEqualTo(previewColor)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - minimalist chat header toggle persists to store`() = runTest {
        val store = InMemoryAppPreferencesStore()
        val presenter = AppearanceSettingsPresenter(
            appPreferencesStore = store,
            featureFlagService = FakeFeatureFlagService(),
            sessionCoroutineScope = backgroundScope,
        )
        presenter.test {
            val initial = awaitItem()
            assertThat(initial.isMinimalistChatHeaderEnabled).isFalse()

            initial.eventSink(AppearanceSettingsEvent.SetMinimalistChatHeaderEnabled(true))
            val enabled = consumeItemsUntilPredicate { it.isMinimalistChatHeaderEnabled }.last()
            assertThat(enabled.isMinimalistChatHeaderEnabled).isTrue()
            assertThat(store.isMinimalistChatHeaderEnabledFlow().first()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
