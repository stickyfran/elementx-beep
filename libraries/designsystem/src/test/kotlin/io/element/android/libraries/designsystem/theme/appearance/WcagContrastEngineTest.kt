/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.appearance

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.compound.tokens.generated.compoundColorsDark
import io.element.android.compound.tokens.generated.compoundColorsLight
import org.junit.Test

class WcagContrastEngineTest {

    @Test
    fun `relativeLuminance - black is 0 and white is 1`() {
        assertThat(WcagContrastEngine.relativeLuminance(0xFF000000.toInt())).isWithin(1e-6).of(0.0)
        assertThat(WcagContrastEngine.relativeLuminance(0xFFFFFFFF.toInt())).isWithin(1e-6).of(1.0)
    }

    @Test
    fun `contrastRatio - black vs white is 21 and identical color is 1`() {
        val bw = WcagContrastEngine.contrastRatio(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        val same = WcagContrastEngine.contrastRatio(0xFF6D4AFF.toInt(), 0xFF6D4AFF.toInt())
        assertThat(bw).isWithin(1e-4).of(21.0)
        assertThat(same).isWithin(1e-4).of(1.0)
    }

    @Test
    fun `bestReadableTextColor - picks dark ink on pastels and light ink on dark surfaces`() {
        val pastelLavender = listOf(0xFFF3EEFF.toInt())
        val nightBlue = listOf(0xFF0F1B2D.toInt())
        val vibrantIndigo = listOf(0xFF4F46E5.toInt())

        assertThat(WcagContrastEngine.bestReadableTextColor(pastelLavender))
            .isEqualTo(WcagContrastEngine.DEFAULT_DARK_INK_ARGB)
        assertThat(WcagContrastEngine.bestReadableTextColor(nightBlue))
            .isEqualTo(WcagContrastEngine.DEFAULT_LIGHT_INK_ARGB)
        assertThat(WcagContrastEngine.bestReadableTextColor(vibrantIndigo))
            .isEqualTo(WcagContrastEngine.DEFAULT_LIGHT_INK_ARGB)
    }

    @Test
    fun `ensureContrast - fixes illegible foreground on both light and dark backgrounds`() {
        val whiteBg = listOf(0xFFFFFFFF.toInt())
        val lightYellowFg = 0xFFFFF59D.toInt()
        val fixedOnLight = WcagContrastEngine.ensureContrast(lightYellowFg, whiteBg)
        assertThat(WcagContrastEngine.contrastRatio(fixedOnLight, 0xFFFFFFFF.toInt()))
            .isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)

        val darkBg = listOf(0xFF101318.toInt())
        val darkGrayFg = 0xFF22262E.toInt()
        val fixedOnDark = WcagContrastEngine.ensureContrast(darkGrayFg, darkBg)
        assertThat(WcagContrastEngine.contrastRatio(fixedOnDark, 0xFF101318.toInt()))
            .isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
    }

    @Test
    fun `adaptColorForDarkMode - converts bright pastel canvas into comfortable dark tone`() {
        val pastelPeach = 0xFFFFF1E8.toInt()
        val darkCanvas = WcagContrastEngine.adaptColorForDarkMode(pastelPeach, DarkAdaptationRole.CANVAS)
        assertThat(WcagContrastEngine.relativeLuminance(darkCanvas)).isLessThan(0.08)
    }

    @Test
    fun `rgbToHsl and hslToRgb - roundtrip preserves color closely`() {
        val original = 0xFF6D4AFF.toInt()
        val hsl = WcagContrastEngine.rgbToHsl(original)
        val reconstructed = WcagContrastEngine.hslToRgb(hsl[0], hsl[1], hsl[2])
        assertThat(WcagContrastEngine.contrastRatio(original, reconstructed)).isLessThan(1.05)
    }

    @Test
    fun `all presets meet WCAG AA contrast in both Light and Dark modes`() {
        val presetsWithConfig = AppearancePresets.all.mapNotNull { it.config }
        assertThat(presetsWithConfig.size).isAtLeast(25)

        for (config in presetsWithConfig) {
            val lightResolved = AppearanceThemeResolver.resolve(
                config = config,
                isDarkTheme = false,
                isBlackTheme = false,
                baseLight = compoundColorsLight,
                baseDark = compoundColorsDark,
            )
            assertWithMessage("${config.name} light canvas").that(lightResolved.canvasContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} light outgoing").that(lightResolved.outgoingBubbleContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} light incoming").that(lightResolved.incomingBubbleContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} light outgoing quote").that(lightResolved.outgoingQuoteContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} light incoming quote").that(lightResolved.incomingQuoteContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} light top bar").that(lightResolved.topBarContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} light composer").that(lightResolved.composerContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)

            val darkResolved = AppearanceThemeResolver.resolve(
                config = config,
                isDarkTheme = true,
                isBlackTheme = false,
                baseLight = compoundColorsLight,
                baseDark = compoundColorsDark,
            )
            assertWithMessage("${config.name} dark canvas").that(darkResolved.canvasContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} dark outgoing").that(darkResolved.outgoingBubbleContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} dark incoming").that(darkResolved.incomingBubbleContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} dark outgoing quote").that(darkResolved.outgoingQuoteContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} dark incoming quote").that(darkResolved.incomingQuoteContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} dark top bar").that(darkResolved.topBarContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
            assertWithMessage("${config.name} dark composer").that(darkResolved.composerContrastRatio).isAtLeast(WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
        }
    }
}
