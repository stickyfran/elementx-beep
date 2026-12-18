/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.appearance

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Role used when adapting a light-mode color for dark mode so that pastel themes
 * remain comfortable and glare-free when the user switches to dark mode.
 */
enum class DarkAdaptationRole {
    CANVAS,
    SURFACE,
    TIMELINE,
    BUBBLE_INCOMING,
    BUBBLE_OUTGOING,
    ACCENT,
}

/**
 * Pure WCAG 2.1 contrast, luminance, and HSL color-adaptation engine.
 * Works directly on ARGB [Int] values so it can be unit-tested on the JVM without Android framework dependencies.
 */
object WcagContrastEngine {
    const val WCAG_AA_NORMAL_TEXT = 4.5
    const val WCAG_AA_LARGE_TEXT = 3.0
    const val WCAG_AAA_NORMAL_TEXT = 7.0

    const val DEFAULT_DARK_INK_ARGB: Int = 0xFF14181F.toInt()
    const val DEFAULT_LIGHT_INK_ARGB: Int = 0xFFFAFBFD.toInt()

    /**
     * Computes WCAG 2.1 relative luminance in `[0.0, 1.0]` for an opaque ARGB color.
     */
    fun relativeLuminance(argb: Int): Double {
        val r = linearizeChannel(((argb shr 16) and 0xFF) / 255.0)
        val g = linearizeChannel(((argb shr 8) and 0xFF) / 255.0)
        val b = linearizeChannel((argb and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * Computes the WCAG 2.1 contrast ratio in `[1.0, 21.0]` between two opaque ARGB colors.
     */
    fun contrastRatio(foregroundArgb: Int, backgroundArgb: Int): Double {
        val l1 = relativeLuminance(foregroundArgb)
        val l2 = relativeLuminance(backgroundArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * Evaluates the worst-case (minimum) contrast ratio of [foregroundArgb] across all
     * gradient stops and their pairwise midpoints.
     */
    fun worstContrastAgainstBackgrounds(foregroundArgb: Int, backgroundStops: List<Int>): Double {
        if (backgroundStops.isEmpty()) return 21.0
        var worst = Double.MAX_VALUE
        for (i in backgroundStops.indices) {
            val stop = backgroundStops[i]
            worst = min(worst, contrastRatio(foregroundArgb, stop))
            if (i + 1 < backgroundStops.size) {
                val mid = blendArgb(stop, backgroundStops[i + 1], 0.5f)
                worst = min(worst, contrastRatio(foregroundArgb, mid))
            }
        }
        return worst
    }

    /**
     * Returns true if the average luminance of [backgroundStops] is considered light.
     */
    fun isLightBackground(backgroundStops: List<Int>): Boolean {
        if (backgroundStops.isEmpty()) return true
        val avgLum = backgroundStops.map { relativeLuminance(it) }.average()
        return avgLum >= 0.34
    }

    /**
     * Picks the best readable ink color (dark vs light) for a solid or gradient background
     * by maximizing the worst-case WCAG contrast ratio across all stops.
     */
    fun bestReadableTextColor(
        backgroundStops: List<Int>,
        darkInkArgb: Int = DEFAULT_DARK_INK_ARGB,
        lightInkArgb: Int = DEFAULT_LIGHT_INK_ARGB,
    ): Int {
        if (backgroundStops.isEmpty()) return darkInkArgb
        val darkWorst = worstContrastAgainstBackgrounds(darkInkArgb, backgroundStops)
        val lightWorst = worstContrastAgainstBackgrounds(lightInkArgb, backgroundStops)
        val bestSoft = if (darkWorst >= lightWorst) darkInkArgb else lightInkArgb
        val bestSoftRatio = max(darkWorst, lightWorst)
        if (bestSoftRatio >= WCAG_AA_NORMAL_TEXT) {
            return bestSoft
        }
        // Escalate to pure black / pure white on saturated mid-tone gradients to maximize readability.
        val pureBlack = 0xFF000000.toInt()
        val pureWhite = 0xFFFFFFFF.toInt()
        val blackWorst = worstContrastAgainstBackgrounds(pureBlack, backgroundStops)
        val whiteWorst = worstContrastAgainstBackgrounds(pureWhite, backgroundStops)
        return if (blackWorst >= whiteWorst) pureBlack else pureWhite
    }

    /**
     * Ensures [preferredForegroundArgb] meets at least [minRatio] contrast against [backgroundStops].
     * If it does not, shifts lightness in HSL toward black or white (whichever yields better contrast),
     * falling back to pure black/white ink if needed.
     */
    fun ensureContrast(
        preferredForegroundArgb: Int,
        backgroundStops: List<Int>,
        minRatio: Double = WCAG_AA_NORMAL_TEXT,
    ): Int {
        if (backgroundStops.isEmpty()) return preferredForegroundArgb
        if (worstContrastAgainstBackgrounds(preferredForegroundArgb, backgroundStops) >= minRatio) {
            return preferredForegroundArgb
        }
        val hsl = rgbToHsl(preferredForegroundArgb)
        val darkInk = 0xFF0B0E14.toInt()
        val lightInk = 0xFFFFFFFF.toInt()
        val moveDark = worstContrastAgainstBackgrounds(darkInk, backgroundStops) >=
            worstContrastAgainstBackgrounds(lightInk, backgroundStops)

        // Binary-search lightness toward 0.04 (dark) or 0.98 (light) while keeping hue/saturation subtle.
        var low = if (moveDark) 0.03f else hsl[2]
        var high = if (moveDark) hsl[2] else 0.98f
        var best = if (moveDark) darkInk else lightInk
        val clampedSat = min(hsl[1], 0.45f)

        repeat(12) {
            val mid = (low + high) / 2f
            val candidate = hslToRgb(hsl[0], clampedSat, mid)
            val ratio = worstContrastAgainstBackgrounds(candidate, backgroundStops)
            if (ratio >= minRatio) {
                best = candidate
                // Try staying closer to original lightness if possible
                if (moveDark) {
                    low = mid
                } else {
                    high = mid
                }
            } else {
                if (moveDark) {
                    high = mid
                } else {
                    low = mid
                }
            }
        }

        // Final guarantee
        return if (worstContrastAgainstBackgrounds(best, backgroundStops) >= minRatio) {
            best
        } else {
            bestReadableTextColor(backgroundStops, darkInkArgb = darkInk, lightInkArgb = lightInk)
        }
    }

    /**
     * Derives a harmonious secondary text color from [primaryTextArgb] that is softer
     * yet still guaranteed to pass [minRatio] contrast against [backgroundStops].
     */
    fun deriveSecondaryText(
        primaryTextArgb: Int,
        backgroundStops: List<Int>,
        minRatio: Double = WCAG_AA_NORMAL_TEXT,
    ): Int {
        val avgBg = averageArgb(backgroundStops)
        // Try blending 32% toward the background, then step back if contrast drops below minRatio.
        val steps = floatArrayOf(0.34f, 0.26f, 0.18f, 0.10f, 0.0f)
        for (blend in steps) {
            val candidate = blendArgb(primaryTextArgb, avgBg, blend)
            if (worstContrastAgainstBackgrounds(candidate, backgroundStops) >= minRatio) {
                return candidate
            }
        }
        return ensureContrast(primaryTextArgb, backgroundStops, minRatio)
    }

    /**
     * Adapts a light-mode color for dark mode while preserving its hue personality and avoiding glare.
     */
    fun adaptColorForDarkMode(argb: Int, role: DarkAdaptationRole): Int {
        val hsl = rgbToHsl(argb)
        val hue = hsl[0]
        val sat = hsl[1]
        val light = hsl[2]

        return when (role) {
            DarkAdaptationRole.CANVAS -> {
                val targetL = if (light < 0.25f) light.coerceIn(0.06f, 0.15f) else (0.09f + (1f - light) * 0.05f).coerceIn(0.08f, 0.14f)
                val targetS = (sat * 0.45f).coerceIn(0f, 0.28f)
                hslToRgb(hue, targetS, targetL)
            }
            DarkAdaptationRole.SURFACE -> {
                val targetL = if (light < 0.28f) (light + 0.04f).coerceIn(0.11f, 0.20f) else 0.15f
                val targetS = (sat * 0.45f).coerceIn(0f, 0.30f)
                hslToRgb(hue, targetS, targetL)
            }
            DarkAdaptationRole.TIMELINE -> {
                val targetL = if (light < 0.25f) light.coerceIn(0.07f, 0.16f) else (0.10f + (1f - light) * 0.06f).coerceIn(0.09f, 0.16f)
                val targetS = (sat * 0.55f).coerceIn(0f, 0.36f)
                hslToRgb(hue, targetS, targetL)
            }
            DarkAdaptationRole.BUBBLE_INCOMING -> {
                val targetL = if (light < 0.30f) light.coerceIn(0.16f, 0.24f) else 0.19f
                val targetS = (sat * 0.45f).coerceIn(0f, 0.28f)
                hslToRgb(hue, targetS, targetL)
            }
            DarkAdaptationRole.BUBBLE_OUTGOING -> {
                val targetL = if (light < 0.38f) light.coerceIn(0.22f, 0.36f) else 0.27f
                val targetS = (sat * 0.72f).coerceIn(0.15f, 0.58f)
                hslToRgb(hue, targetS, targetL)
            }
            DarkAdaptationRole.ACCENT -> {
                val targetL = light.coerceIn(0.58f, 0.74f)
                val targetS = sat.coerceIn(0.45f, 0.85f)
                hslToRgb(hue, targetS, targetL)
            }
        }
    }

    /**
     * Adapts a dark-native preset color when viewed in light mode so it stays airy and readable.
     */
    fun adaptColorForLightMode(argb: Int, role: DarkAdaptationRole): Int {
        val hsl = rgbToHsl(argb)
        val hue = hsl[0]
        val sat = hsl[1]
        val light = hsl[2]

        return when (role) {
            DarkAdaptationRole.CANVAS -> hslToRgb(hue, (sat * 0.45f).coerceIn(0f, 0.32f), max(light, 0.94f).coerceAtMost(0.98f))
            DarkAdaptationRole.SURFACE -> hslToRgb(hue, (sat * 0.42f).coerceIn(0f, 0.30f), max(light, 0.90f).coerceAtMost(0.96f))
            DarkAdaptationRole.TIMELINE -> hslToRgb(hue, (sat * 0.55f).coerceIn(0f, 0.45f), max(light, 0.91f).coerceAtMost(0.97f))
            DarkAdaptationRole.BUBBLE_INCOMING -> hslToRgb(hue, (sat * 0.30f).coerceIn(0f, 0.22f), 0.97f)
            DarkAdaptationRole.BUBBLE_OUTGOING -> hslToRgb(hue, (sat * 0.70f).coerceIn(0.20f, 0.65f), 0.84f)
            DarkAdaptationRole.ACCENT -> hslToRgb(hue, sat.coerceIn(0.45f, 0.82f), light.coerceIn(0.36f, 0.52f))
        }
    }

    /**
     * Blends [argbA] toward [argbB] by [ratio] in `[0f, 1f]`.
     */
    fun blendArgb(argbA: Int, argbB: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val a = (((argbA ushr 24) and 0xFF) * inv + ((argbB ushr 24) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val r = (((argbA shr 16) and 0xFF) * inv + ((argbB shr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val g = (((argbA shr 8) and 0xFF) * inv + ((argbB shr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val b = ((argbA and 0xFF) * inv + (argbB and 0xFF) * t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun averageArgb(colors: List<Int>): Int {
        if (colors.isEmpty()) return 0xFFFFFFFF.toInt()
        var r = 0L
        var g = 0L
        var b = 0L
        for (c in colors) {
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        val n = colors.size
        return (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }

    fun rgbToHsl(argb: Int): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) {
            0f
        } else {
            delta / (1f - abs(2f * l - 1f))
        }
        val h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val normalizedH = if (h < 0f) h + 360f else h
        return floatArrayOf(normalizedH, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun hslToRgb(hue: Float, saturation: Float, lightness: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun formatHex(argb: Int): String {
        val rgb = argb and 0xFFFFFF
        return "#%06X".format(rgb)
    }

    fun Color.toOpaqueArgb(): Int = (this.toArgb() or (0xFF shl 24))

    private fun linearizeChannel(channel: Double): Double {
        return if (channel <= 0.04045) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }
    }
}
