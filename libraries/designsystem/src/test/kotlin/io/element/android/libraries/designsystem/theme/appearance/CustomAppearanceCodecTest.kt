/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.appearance

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class CustomAppearanceCodecTest {

    @Test
    fun `encode and decode - full config round-trips losslessly`() {
        val original = CustomAppearanceConfig(
            presetId = "gradient_sunset",
            name = "Atardecer \"Especial\"",
            isDarkNative = false,
            timelineFill = GradientSpec(
                colors = listOf(0xFFFFE3D3L, 0xFFFFD1E1L, 0xFFF3D9FAL),
                direction = GradientDirection.DiagonalTopRight,
            ),
            accentColor = 0xFFE04868L,
            appCanvasFill = GradientSpec(
                colors = listOf(0xFFFFF5EFL, 0xFFFFF0F6L),
                direction = GradientDirection.Radial,
            ),
            useAppCanvasGradient = true,
            outgoingBubbleFill = GradientSpec(
                colors = listOf(0xFFFF7A59L, 0xFFE94B8BL),
                direction = GradientDirection.Horizontal,
            ),
            incomingBubbleColor = 0xFFFFFFFFL,
            textContrastMode = TextContrastMode.CustomTinted,
            customPrimaryTextColor = 0xFF1A1A2EL,
            customSecondaryTextColor = 0xFF4A4A68L,
        )

        val encoded = CustomAppearanceCodec.encode(original)
        val decoded = CustomAppearanceCodec.decode(encoded)

        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `decode - malformed or empty input returns null safely`() {
        assertThat(CustomAppearanceCodec.decode(null)).isNull()
        assertThat(CustomAppearanceCodec.decode("")).isNull()
        assertThat(CustomAppearanceCodec.decode("   ")).isNull()
        assertThat(CustomAppearanceCodec.decode("not json")).isNull()
        assertThat(CustomAppearanceCodec.decode("{}")).isNull()
        assertThat(CustomAppearanceCodec.decode("{\"timelineFill\":{}}")).isNull()
    }

    @Test
    fun `generateRandomMix - produces valid 2 and 3 stop configs that serialize cleanly`() {
        val twoColor = AppearancePresets.generateRandomMix(useThreeColors = false, random = Random(42))
        assertThat(twoColor.timelineFill.colors).hasSize(2)
        assertThat(CustomAppearanceCodec.decode(CustomAppearanceCodec.encode(twoColor))).isEqualTo(twoColor)

        val threeColor = AppearancePresets.generateRandomMix(useThreeColors = true, random = Random(99))
        assertThat(threeColor.timelineFill.colors).hasSize(3)
        assertThat(CustomAppearanceCodec.decode(CustomAppearanceCodec.encode(threeColor))).isEqualTo(threeColor)
    }
}
