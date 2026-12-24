/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.appearance

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.SemanticColors

/**
 * Runtime-resolved appearance theme with guaranteed WCAG contrast colors and ready-to-draw brushes.
 */
data class ResolvedAppearanceTheme(
    val config: CustomAppearanceConfig,
    val isDark: Boolean,
    val semanticColors: SemanticColors,
    val appCanvasBrush: Brush?,
    val appCanvasPrimaryColor: Color,
    val timelineBrush: Brush,
    val timelineRepresentativeColor: Color,
    val outgoingBubbleBrush: Brush,
    val outgoingBubbleColors: SemanticColors,
    val incomingBubbleColor: Color,
    val incomingBubbleColors: SemanticColors,
    val accentColor: Color,
    val onAccentColor: Color,
    val canvasContrastRatio: Double,
    val outgoingBubbleContrastRatio: Double,
    val incomingBubbleContrastRatio: Double,
    val outgoingQuoteContrastRatio: Double = outgoingBubbleContrastRatio,
    val incomingQuoteContrastRatio: Double = incomingBubbleContrastRatio,
    val topBarBrush: Brush = appCanvasBrush ?: SolidColor(appCanvasPrimaryColor),
    val topBarRepresentativeColor: Color = appCanvasPrimaryColor,
    val topBarTextPrimary: Color = semanticColors.textPrimary,
    val topBarTextSecondary: Color = semanticColors.textSecondary,
    val topBarSeparatorColor: Color = semanticColors.separatorPrimary,
    val composerBarBrush: Brush = appCanvasBrush ?: SolidColor(appCanvasPrimaryColor),
    val composerInputColor: Color = semanticColors.bgSubtleSecondary,
    val composerInputBorderColor: Color = semanticColors.borderInteractiveSecondary,
    val composerReplyBgColor: Color = semanticColors.bgCanvasDefault,
    val composerTextPrimary: Color = semanticColors.textPrimary,
    val composerTextSecondary: Color = semanticColors.textSecondary,
    val topBarContrastRatio: Double = canvasContrastRatio,
    val composerContrastRatio: Double = canvasContrastRatio,
    val appCanvasTopColor: Color = appCanvasPrimaryColor,
    val isCanvasLight: Boolean = semanticColors.isLight,
    val isTopBarLight: Boolean = semanticColors.isLight,
)

/**
 * Provides the active [ResolvedAppearanceTheme], or `null` when stock Element X appearance is active.
 */
val LocalCustomAppearance = staticCompositionLocalOf<ResolvedAppearanceTheme?> { null }

/**
 * Resolves a [CustomAppearanceConfig] into concrete [SemanticColors] and [Brush]es for the
 * active light/dark/black mode while strictly enforcing WCAG AA (>= 4.5:1) contrast for text & icons.
 */
object AppearanceThemeResolver {
    fun resolve(
        config: CustomAppearanceConfig,
        isDarkTheme: Boolean,
        isBlackTheme: Boolean,
        baseLight: SemanticColors,
        baseDark: SemanticColors,
    ): ResolvedAppearanceTheme {
        val baseSemantic = if (isDarkTheme) baseDark else baseLight

        // 1. Resolve timeline stops adapted to current Light/Dark mode
        val timelineArgbs = adaptStops(
            stops = config.timelineFill.normalized().colors.map { it.toInt() },
            isDarkTheme = isDarkTheme,
            isBlackTheme = isBlackTheme,
            isDarkNative = config.isDarkNative,
            role = DarkAdaptationRole.TIMELINE,
        )

        // 2. Resolve app canvas stops (either user override or softer derivation from timeline)
        val rawCanvasStops = config.appCanvasFill?.normalized()?.colors?.map { it.toInt() }
            ?: timelineArgbs.map { stop ->
                if (isDarkTheme) {
                    WcagContrastEngine.blendArgb(stop, if (isBlackTheme) 0xFF000000.toInt() else 0xFF101318.toInt(), 0.35f)
                } else {
                    WcagContrastEngine.blendArgb(stop, 0xFFFFFFFF.toInt(), 0.45f)
                }
            }
        val adaptedCanvasArgbs = if (config.appCanvasFill != null) {
            adaptStops(
                stops = rawCanvasStops,
                isDarkTheme = isDarkTheme,
                isBlackTheme = isBlackTheme,
                isDarkNative = config.isDarkNative,
                role = DarkAdaptationRole.CANVAS,
            )
        } else {
            rawCanvasStops
        }
        val timelineRepForCanvas = WcagContrastEngine.averageArgb(timelineArgbs)
        val rawAccentForCanvas = config.accentColor.toInt()
        val adaptedAccentForCanvas = when {
            isDarkTheme && !config.isDarkNative -> WcagContrastEngine.adaptColorForDarkMode(rawAccentForCanvas, DarkAdaptationRole.ACCENT)
            !isDarkTheme && config.isDarkNative -> WcagContrastEngine.adaptColorForLightMode(rawAccentForCanvas, DarkAdaptationRole.ACCENT)
            else -> rawAccentForCanvas
        }
        val isPureBlackCanvas = isBlackTheme || (isDarkTheme && adaptedCanvasArgbs.all { (it and 0xFFFFFF) == 0 })
        val canvasArgbs = when {
            isPureBlackCanvas -> adaptedCanvasArgbs
            adaptedCanvasArgbs.size > 1 -> adaptedCanvasArgbs.map { stop ->
                val withTimeline = WcagContrastEngine.blendArgb(stop, timelineRepForCanvas, if (isDarkTheme) 0.28f else 0.25f)
                WcagContrastEngine.blendArgb(withTimeline, adaptedAccentForCanvas, if (isDarkTheme) 0.06f else 0.04f)
            }
            else -> {
                val baseStop = adaptedCanvasArgbs.first()
                val topStop = WcagContrastEngine.blendArgb(
                    WcagContrastEngine.blendArgb(baseStop, timelineRepForCanvas, if (isDarkTheme) 0.32f else 0.42f),
                    adaptedAccentForCanvas,
                    if (isDarkTheme) 0.09f else 0.06f,
                )
                val bottomStop = WcagContrastEngine.blendArgb(
                    WcagContrastEngine.blendArgb(baseStop, timelineRepForCanvas, if (isDarkTheme) 0.16f else 0.20f),
                    adaptedAccentForCanvas,
                    if (isDarkTheme) 0.04f else 0.025f,
                )
                listOf(topStop, bottomStop)
            }
        }
        val canvasPrimaryArgb = WcagContrastEngine.averageArgb(canvasArgbs)
        val canvasTopArgb = canvasArgbs.firstOrNull() ?: canvasPrimaryArgb

        // 3. Resolve accent color adapted to Light/Dark mode
        val rawAccentArgb = config.accentColor.toInt()
        val accentArgb = when {
            isDarkTheme && !config.isDarkNative -> WcagContrastEngine.adaptColorForDarkMode(rawAccentArgb, DarkAdaptationRole.ACCENT)
            !isDarkTheme && config.isDarkNative -> WcagContrastEngine.adaptColorForLightMode(rawAccentArgb, DarkAdaptationRole.ACCENT)
            else -> rawAccentArgb
        }
        val onAccentArgb = WcagContrastEngine.bestReadableTextColor(listOf(accentArgb))

        // 4. Resolve primary text color with guaranteed WCAG AA contrast on canvas & timeline
        val combinedBgStops = (canvasArgbs + timelineArgbs).distinct()
        val primaryTextArgb = resolvePrimaryTextArgb(
            mode = config.textContrastMode,
            customPrimary = config.customPrimaryTextColor?.toInt(),
            backgroundStops = combinedBgStops,
        )
        val canvasContrastRatio = WcagContrastEngine.worstContrastAgainstBackgrounds(primaryTextArgb, combinedBgStops)

        // 5. Resolve outgoing & incoming bubble fills
        val outgoingArgbs = if (config.outgoingBubbleFill != null) {
            adaptStops(
                stops = config.outgoingBubbleFill.normalized().colors.map { it.toInt() },
                isDarkTheme = isDarkTheme,
                isBlackTheme = isBlackTheme,
                isDarkNative = config.isDarkNative,
                role = DarkAdaptationRole.BUBBLE_OUTGOING,
            )
        } else {
            // Auto-derive a tasteful outgoing bubble from the accent color
            val derived = if (isDarkTheme) {
                WcagContrastEngine.adaptColorForDarkMode(accentArgb, DarkAdaptationRole.BUBBLE_OUTGOING)
            } else {
                WcagContrastEngine.blendArgb(accentArgb, 0xFFFFFFFF.toInt(), 0.72f)
            }
            listOf(derived)
        }
        val outgoingDirection = config.outgoingBubbleFill?.direction ?: GradientDirection.Horizontal

        val incomingArgb = if (config.incomingBubbleColor != null) {
            val rawIn = config.incomingBubbleColor.toInt()
            when {
                isDarkTheme && !config.isDarkNative -> WcagContrastEngine.adaptColorForDarkMode(rawIn, DarkAdaptationRole.BUBBLE_INCOMING)
                !isDarkTheme && config.isDarkNative -> WcagContrastEngine.adaptColorForLightMode(rawIn, DarkAdaptationRole.BUBBLE_INCOMING)
                else -> rawIn
            }
        } else {
            if (isDarkTheme) {
                WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFFFFFFFF.toInt(), 0.11f)
            } else {
                0xFFFFFFFF.toInt()
            }
        }

        // 6. Compute guaranteed-contrast quote containers & text/icon colors inside each bubble
        val outgoingRepArgb = WcagContrastEngine.averageArgb(outgoingArgbs)
        val outgoingIsLight = WcagContrastEngine.isLightBackground(outgoingArgbs)
        val outgoingQuoteBgArgb = if (outgoingIsLight) {
            WcagContrastEngine.blendArgb(outgoingRepArgb, 0xFF000000.toInt(), 0.08f)
        } else {
            WcagContrastEngine.blendArgb(outgoingRepArgb, 0xFF000000.toInt(), 0.24f)
        }
        val outgoingQuoteSurfaceArgb = if (outgoingIsLight) {
            WcagContrastEngine.blendArgb(outgoingRepArgb, 0xFF000000.toInt(), 0.14f)
        } else {
            WcagContrastEngine.blendArgb(outgoingRepArgb, 0xFFFFFFFF.toInt(), 0.14f)
        }
        val outgoingAllSurfaces = outgoingArgbs + outgoingQuoteBgArgb
        val outgoingPrimaryTextArgb = resolvePrimaryTextArgb(
            mode = config.textContrastMode,
            customPrimary = config.customPrimaryTextColor?.toInt(),
            backgroundStops = outgoingAllSurfaces,
        )
        val outgoingSecondaryTextArgb = WcagContrastEngine.deriveSecondaryText(outgoingPrimaryTextArgb, outgoingAllSurfaces)
        val outgoingContrast = WcagContrastEngine.worstContrastAgainstBackgrounds(outgoingPrimaryTextArgb, outgoingArgbs)
        val outgoingQuoteContrast = WcagContrastEngine.contrastRatio(outgoingPrimaryTextArgb, outgoingQuoteBgArgb)

        val incomingIsLight = WcagContrastEngine.isLightBackground(listOf(incomingArgb))
        val incomingQuoteBgArgb = if (incomingIsLight) {
            WcagContrastEngine.blendArgb(incomingArgb, accentArgb, 0.09f)
        } else {
            WcagContrastEngine.blendArgb(incomingArgb, 0xFF000000.toInt(), 0.22f)
        }
        val incomingQuoteSurfaceArgb = if (incomingIsLight) {
            WcagContrastEngine.blendArgb(incomingArgb, accentArgb, 0.16f)
        } else {
            WcagContrastEngine.blendArgb(incomingArgb, 0xFFFFFFFF.toInt(), 0.12f)
        }
        val incomingAllSurfaces = listOf(incomingArgb, incomingQuoteBgArgb)
        val incomingPrimaryTextArgb = resolvePrimaryTextArgb(
            mode = config.textContrastMode,
            customPrimary = config.customPrimaryTextColor?.toInt(),
            backgroundStops = incomingAllSurfaces,
        )
        val incomingSecondaryTextArgb = WcagContrastEngine.deriveSecondaryText(incomingPrimaryTextArgb, incomingAllSurfaces)
        val incomingContrast = WcagContrastEngine.contrastRatio(incomingPrimaryTextArgb, incomingArgb)
        val incomingQuoteContrast = WcagContrastEngine.contrastRatio(incomingPrimaryTextArgb, incomingQuoteBgArgb)

        // 7. Derive harmonious subtle surfaces, interactive borders, badges & action gradients
        val timelineRepArgb = WcagContrastEngine.averageArgb(timelineArgbs)
        val darkTintBase = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, accentArgb, if (isBlackTheme) 0.12f else 0.16f)
        } else {
            canvasPrimaryArgb
        }
        val subtlePrimaryArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(darkTintBase, 0xFFFFFFFF.toInt(), if (isBlackTheme) 0.11f else 0.13f)
        } else {
            val base = WcagContrastEngine.blendArgb(canvasPrimaryArgb, timelineRepArgb, 0.50f)
            WcagContrastEngine.blendArgb(base, accentArgb, 0.17f)
        }
        val subtleSecondaryArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(darkTintBase, 0xFFFFFFFF.toInt(), if (isBlackTheme) 0.06f else 0.07f)
        } else {
            val base = WcagContrastEngine.blendArgb(canvasPrimaryArgb, timelineRepArgb, 0.45f)
            WcagContrastEngine.blendArgb(base, accentArgb, 0.11f)
        }
        val subtleTertiaryArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, darkTintBase, 0.45f)
        } else {
            val base = WcagContrastEngine.blendArgb(canvasPrimaryArgb, timelineRepArgb, 0.30f)
            WcagContrastEngine.blendArgb(base, accentArgb, 0.04f)
        }

        // 7b. Derive chat top bar & composer chrome palettes with guaranteed WCAG AA contrast
        val topBarArgbs = if (timelineArgbs.size > 1) {
            val accentWeight = when {
                isBlackTheme -> 0.12f
                isDarkTheme -> 0.16f
                else -> 0.12f
            }
            timelineArgbs.map { stop -> WcagContrastEngine.blendArgb(stop, accentArgb, accentWeight) }
        } else {
            val startWeight = when {
                isBlackTheme -> 0.12f
                isDarkTheme -> 0.18f
                else -> 0.14f
            }
            val endWeight = when {
                isBlackTheme -> 0.18f
                isDarkTheme -> 0.25f
                else -> 0.22f
            }
            listOf(
                WcagContrastEngine.blendArgb(timelineRepArgb, accentArgb, startWeight),
                WcagContrastEngine.blendArgb(timelineRepArgb, accentArgb, endWeight),
            )
        }
        val topBarRepArgb = WcagContrastEngine.averageArgb(topBarArgbs)
        val topBarPrimaryTextArgb = resolvePrimaryTextArgb(
            mode = config.textContrastMode,
            customPrimary = config.customPrimaryTextColor?.toInt(),
            backgroundStops = topBarArgbs,
        )
        val topBarSecondaryTextArgb = resolveSecondaryTextArgb(
            mode = config.textContrastMode,
            primaryTextArgb = topBarPrimaryTextArgb,
            customSecondary = config.customSecondaryTextColor?.toInt(),
            backgroundStops = topBarArgbs,
        )
        val topBarContrastRatio = WcagContrastEngine.worstContrastAgainstBackgrounds(topBarPrimaryTextArgb, topBarArgbs)
        val topBarSeparatorArgb = WcagContrastEngine.blendArgb(
            topBarRepArgb,
            if (WcagContrastEngine.isLightBackground(topBarArgbs)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(),
            0.12f,
        )

        val composerBarArgbs = if (timelineArgbs.size > 1) {
            val accentWeight = when {
                isBlackTheme -> 0.10f
                isDarkTheme -> 0.14f
                else -> 0.10f
            }
            timelineArgbs.map { stop -> WcagContrastEngine.blendArgb(stop, accentArgb, accentWeight) }
        } else {
            val accentWeight = when {
                isBlackTheme -> 0.10f
                isDarkTheme -> 0.14f
                else -> 0.10f
            }
            listOf(WcagContrastEngine.blendArgb(timelineRepArgb, accentArgb, accentWeight))
        }
        val composerBarRepArgb = WcagContrastEngine.averageArgb(composerBarArgbs)
        val composerInputArgb = if (isDarkTheme) {
            val lifted = WcagContrastEngine.blendArgb(composerBarRepArgb, 0xFFFFFFFF.toInt(), if (isBlackTheme) 0.08f else 0.09f)
            WcagContrastEngine.blendArgb(lifted, accentArgb, 0.10f)
        } else {
            val softBase = WcagContrastEngine.blendArgb(0xFFFFFFFF.toInt(), timelineRepArgb, 0.35f)
            WcagContrastEngine.blendArgb(softBase, accentArgb, 0.09f)
        }
        val composerInputBorderArgb = WcagContrastEngine.blendArgb(
            composerInputArgb,
            accentArgb,
            if (isDarkTheme) 0.36f else 0.30f,
        )
        val composerReplyBgArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(composerInputArgb, 0xFF000000.toInt(), 0.20f)
        } else {
            WcagContrastEngine.blendArgb(composerInputArgb, accentArgb, 0.08f)
        }
        val composerSurfaces = (composerBarArgbs + composerInputArgb + composerReplyBgArgb).distinct()
        val composerPrimaryTextArgb = resolvePrimaryTextArgb(
            mode = config.textContrastMode,
            customPrimary = config.customPrimaryTextColor?.toInt(),
            backgroundStops = composerSurfaces,
        )
        val composerSecondaryTextArgb = resolveSecondaryTextArgb(
            mode = config.textContrastMode,
            primaryTextArgb = composerPrimaryTextArgb,
            customSecondary = config.customSecondaryTextColor?.toInt(),
            backgroundStops = composerSurfaces,
        )
        val composerContrastRatio = WcagContrastEngine.worstContrastAgainstBackgrounds(composerPrimaryTextArgb, composerSurfaces)

        val surfaceSafeBgStops = (combinedBgStops + subtleSecondaryArgb + subtlePrimaryArgb).distinct()
        val surfacePrimaryTextArgb = resolvePrimaryTextArgb(
            mode = config.textContrastMode,
            customPrimary = config.customPrimaryTextColor?.toInt(),
            backgroundStops = surfaceSafeBgStops,
        )
        val surfaceSecondaryTextArgb = resolveSecondaryTextArgb(
            mode = config.textContrastMode,
            primaryTextArgb = surfacePrimaryTextArgb,
            customSecondary = config.customSecondaryTextColor?.toInt(),
            backgroundStops = surfaceSafeBgStops,
        )
        val accentSubtleArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, accentArgb, 0.24f)
        } else {
            WcagContrastEngine.blendArgb(0xFFFFFFFF.toInt(), accentArgb, 0.14f)
        }
        val accentPressedArgb = WcagContrastEngine.blendArgb(accentArgb, if (isDarkTheme) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), 0.14f)
        val accentHoveredArgb = WcagContrastEngine.blendArgb(accentArgb, if (isDarkTheme) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), 0.08f)
        val accentTextArgb = WcagContrastEngine.ensureContrast(accentArgb, combinedBgStops, WcagContrastEngine.WCAG_AA_NORMAL_TEXT)
        val separatorArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFFFFFFFF.toInt(), 0.14f)
        } else {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFF000000.toInt(), 0.10f)
        }
        val borderPrimaryArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFFFFFFFF.toInt(), 0.28f)
        } else {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFF000000.toInt(), 0.22f)
        }
        val borderSecondaryArgb = if (isDarkTheme) {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFFFFFFFF.toInt(), 0.16f)
        } else {
            WcagContrastEngine.blendArgb(canvasPrimaryArgb, 0xFF000000.toInt(), 0.12f)
        }
        val actionStop2Argb = WcagContrastEngine.blendArgb(accentArgb, outgoingRepArgb, 0.35f)
        val actionStop3Argb = WcagContrastEngine.blendArgb(accentArgb, accentHoveredArgb, 0.5f)
        val tertiaryIconArgb = WcagContrastEngine.deriveSecondaryText(surfaceSecondaryTextArgb, surfaceSafeBgStops, WcagContrastEngine.WCAG_AA_LARGE_TEXT)

        val effectiveIsLight = !isDarkTheme && WcagContrastEngine.isLightBackground(canvasArgbs)

        val resolvedSemantic = baseSemantic.copy(
            bgCanvasDefault = Color(canvasPrimaryArgb),
            bgCanvasDefaultLevel1 = Color(subtleTertiaryArgb),
            bgSubtlePrimary = Color(subtlePrimaryArgb),
            bgSubtleSecondary = Color(subtleSecondaryArgb),
            bgSubtleSecondaryLevel0 = Color(subtleSecondaryArgb),
            bgSubtleTertiary = Color(subtleTertiaryArgb),
            bgAccentRest = Color(accentArgb),
            bgAccentHovered = Color(accentHoveredArgb),
            bgAccentPressed = Color(accentPressedArgb),
            bgAccentSelected = Color(accentSubtleArgb),
            bgAccentSubtle = Color(accentSubtleArgb),
            bgActionPrimaryRest = Color(accentArgb),
            bgActionPrimaryHovered = Color(accentHoveredArgb),
            bgActionPrimaryPressed = Color(accentPressedArgb),
            bgActionSecondaryRest = Color(subtleSecondaryArgb),
            bgActionSecondaryHovered = Color(subtlePrimaryArgb),
            bgActionSecondaryPressed = Color(subtlePrimaryArgb),
            bgActionTertiaryRest = Color(subtleTertiaryArgb),
            bgActionTertiaryHovered = Color(subtleSecondaryArgb),
            bgActionTertiarySelected = Color(accentSubtleArgb),
            bgBadgeAccent = Color(accentArgb),
            bgBadgePrimary = Color(accentArgb),
            bgBadgeSecondary = Color(subtlePrimaryArgb),
            bgBadgeDefault = Color(subtleSecondaryArgb),
            borderAccentPrimary = Color(accentArgb),
            borderAccentSubtle = Color(accentSubtleArgb),
            borderDisabled = Color(borderSecondaryArgb),
            borderFocused = Color(accentArgb),
            borderInteractivePrimary = Color(borderPrimaryArgb),
            borderInteractiveHovered = Color(accentArgb),
            borderInteractiveSecondary = Color(borderSecondaryArgb),
            gradientActionStop1 = Color(accentArgb),
            gradientActionStop2 = Color(actionStop2Argb),
            gradientActionStop3 = Color(actionStop3Argb),
            gradientActionStop4 = Color(accentPressedArgb),
            iconAccentPrimary = Color(accentTextArgb),
            iconAccentTertiary = Color(accentTextArgb),
            iconOnSolidPrimary = Color(onAccentArgb),
            iconPrimary = Color(surfacePrimaryTextArgb),
            iconPrimaryAlpha = Color(surfacePrimaryTextArgb).copy(alpha = 0.85f),
            iconSecondary = Color(surfaceSecondaryTextArgb),
            iconSecondaryAlpha = Color(surfaceSecondaryTextArgb).copy(alpha = 0.72f),
            iconTertiary = Color(tertiaryIconArgb),
            iconTertiaryAlpha = Color(tertiaryIconArgb).copy(alpha = 0.60f),
            separatorPrimary = Color(separatorArgb),
            separatorSecondary = Color(separatorArgb),
            textActionAccent = Color(accentTextArgb),
            textActionPrimary = Color(surfacePrimaryTextArgb),
            textBadgeAccent = Color(onAccentArgb),
            textLinkExternal = Color(accentTextArgb),
            textOnSolidPrimary = Color(onAccentArgb),
            textPrimary = Color(surfacePrimaryTextArgb),
            textSecondary = Color(surfaceSecondaryTextArgb),
            isLight = effectiveIsLight,
        )

        val outgoingBubbleColors = resolvedSemantic.copy(
            bgCanvasDefault = Color(outgoingQuoteBgArgb),
            bgCanvasDefaultLevel1 = Color(outgoingQuoteSurfaceArgb),
            bgSubtlePrimary = Color(outgoingQuoteSurfaceArgb),
            bgSubtleSecondary = Color(outgoingQuoteSurfaceArgb),
            separatorPrimary = Color(outgoingSecondaryTextArgb).copy(alpha = 0.35f),
            textPrimary = Color(outgoingPrimaryTextArgb),
            textSecondary = Color(outgoingSecondaryTextArgb),
            iconPrimary = Color(outgoingPrimaryTextArgb),
            iconSecondary = Color(outgoingSecondaryTextArgb),
            textLinkExternal = Color(WcagContrastEngine.ensureContrast(accentArgb, outgoingAllSurfaces)),
            isLight = outgoingIsLight,
        )

        val incomingBubbleColors = resolvedSemantic.copy(
            bgCanvasDefault = Color(incomingQuoteBgArgb),
            bgCanvasDefaultLevel1 = Color(incomingQuoteSurfaceArgb),
            bgSubtlePrimary = Color(incomingQuoteSurfaceArgb),
            bgSubtleSecondary = Color(incomingQuoteSurfaceArgb),
            separatorPrimary = Color(incomingSecondaryTextArgb).copy(alpha = 0.30f),
            textPrimary = Color(incomingPrimaryTextArgb),
            textSecondary = Color(incomingSecondaryTextArgb),
            iconPrimary = Color(incomingPrimaryTextArgb),
            iconSecondary = Color(incomingSecondaryTextArgb),
            textLinkExternal = Color(WcagContrastEngine.ensureContrast(accentArgb, incomingAllSurfaces)),
            isLight = incomingIsLight,
        )

        val appCanvasDirection = config.appCanvasFill?.direction ?: GradientDirection.Vertical
        val appCanvasBrush = if (!isPureBlackCanvas && canvasArgbs.size > 1) {
            createBrush(canvasArgbs.map { Color(it) }, appCanvasDirection)
        } else {
            null
        }
        val isCanvasLight = WcagContrastEngine.isLightBackground(canvasArgbs)
        val isTopBarLight = WcagContrastEngine.isLightBackground(topBarArgbs)

        val timelineBrush = createBrush(
            colors = timelineArgbs.map { Color(it) },
            direction = config.timelineFill.direction,
        )
        val outgoingBrush = createBrush(
            colors = outgoingArgbs.map { Color(it) },
            direction = outgoingDirection,
        )
        val topBarBrush = createBrush(
            colors = topBarArgbs.map { Color(it) },
            direction = GradientDirection.Horizontal,
        )
        val composerBarBrush = createBrush(
            colors = composerBarArgbs.map { Color(it) },
            direction = GradientDirection.Horizontal,
        )

        return ResolvedAppearanceTheme(
            config = config,
            isDark = isDarkTheme,
            semanticColors = resolvedSemantic,
            appCanvasBrush = appCanvasBrush,
            appCanvasPrimaryColor = Color(canvasPrimaryArgb),
            timelineBrush = timelineBrush,
            timelineRepresentativeColor = Color(timelineRepArgb),
            outgoingBubbleBrush = outgoingBrush,
            outgoingBubbleColors = outgoingBubbleColors,
            incomingBubbleColor = Color(incomingArgb),
            incomingBubbleColors = incomingBubbleColors,
            accentColor = Color(accentArgb),
            onAccentColor = Color(onAccentArgb),
            canvasContrastRatio = canvasContrastRatio,
            outgoingBubbleContrastRatio = outgoingContrast,
            incomingBubbleContrastRatio = incomingContrast,
            outgoingQuoteContrastRatio = outgoingQuoteContrast,
            incomingQuoteContrastRatio = incomingQuoteContrast,
            topBarBrush = topBarBrush,
            topBarRepresentativeColor = Color(topBarRepArgb),
            topBarTextPrimary = Color(topBarPrimaryTextArgb),
            topBarTextSecondary = Color(topBarSecondaryTextArgb),
            topBarSeparatorColor = Color(topBarSeparatorArgb),
            composerBarBrush = composerBarBrush,
            composerInputColor = Color(composerInputArgb),
            composerInputBorderColor = Color(composerInputBorderArgb),
            composerReplyBgColor = Color(composerReplyBgArgb),
            composerTextPrimary = Color(composerPrimaryTextArgb),
            composerTextSecondary = Color(composerSecondaryTextArgb),
            topBarContrastRatio = topBarContrastRatio,
            composerContrastRatio = composerContrastRatio,
            appCanvasTopColor = Color(canvasTopArgb),
            isCanvasLight = isCanvasLight,
            isTopBarLight = isTopBarLight,
        )
    }

    fun createBrush(colors: List<Color>, direction: GradientDirection): Brush {
        if (colors.isEmpty()) return SolidColor(Color.Transparent)
        if (colors.size == 1) return SolidColor(colors.first())
        return when (direction) {
            GradientDirection.Vertical -> Brush.verticalGradient(colors)
            GradientDirection.Horizontal -> Brush.horizontalGradient(colors)
            GradientDirection.DiagonalTopLeft -> Brush.linearGradient(
                colors = colors,
                start = Offset.Zero,
                end = Offset.Infinite,
            )
            GradientDirection.DiagonalTopRight -> Brush.linearGradient(
                colors = colors,
                start = Offset(Float.POSITIVE_INFINITY, 0f),
                end = Offset(0f, Float.POSITIVE_INFINITY),
            )
            GradientDirection.Radial -> Brush.radialGradient(colors)
        }
    }

    private fun adaptStops(
        stops: List<Int>,
        isDarkTheme: Boolean,
        isBlackTheme: Boolean,
        isDarkNative: Boolean,
        role: DarkAdaptationRole,
    ): List<Int> {
        if (isBlackTheme && role == DarkAdaptationRole.CANVAS) {
            return stops.map { 0xFF000000.toInt() }
        }
        return stops.map { argb ->
            when {
                isDarkTheme && !isDarkNative -> WcagContrastEngine.adaptColorForDarkMode(argb, role)
                !isDarkTheme && isDarkNative -> WcagContrastEngine.adaptColorForLightMode(argb, role)
                else -> argb
            }
        }
    }

    private fun resolvePrimaryTextArgb(
        mode: TextContrastMode,
        customPrimary: Int?,
        backgroundStops: List<Int>,
    ): Int {
        return when (mode) {
            TextContrastMode.Auto -> WcagContrastEngine.bestReadableTextColor(backgroundStops)
            TextContrastMode.ForceDark -> WcagContrastEngine.ensureContrast(
                WcagContrastEngine.DEFAULT_DARK_INK_ARGB,
                backgroundStops,
            )
            TextContrastMode.ForceLight -> WcagContrastEngine.ensureContrast(
                WcagContrastEngine.DEFAULT_LIGHT_INK_ARGB,
                backgroundStops,
            )
            TextContrastMode.CustomTinted -> {
                val desired = customPrimary ?: WcagContrastEngine.bestReadableTextColor(backgroundStops)
                WcagContrastEngine.ensureContrast(desired, backgroundStops)
            }
        }
    }

    private fun resolveSecondaryTextArgb(
        mode: TextContrastMode,
        primaryTextArgb: Int,
        customSecondary: Int?,
        backgroundStops: List<Int>,
    ): Int {
        return if (mode == TextContrastMode.CustomTinted && customSecondary != null) {
            WcagContrastEngine.ensureContrast(customSecondary, backgroundStops)
        } else {
            WcagContrastEngine.deriveSecondaryText(primaryTextArgb, backgroundStops)
        }
    }
}

/**
 * Applies the active custom timeline background (solid or gradient) if configured, otherwise leaves modifier unchanged.
 */
@Composable
fun Modifier.appearanceTimelineBackground(): Modifier {
    val custom = LocalCustomAppearance.current ?: return this
    return this.background(custom.timelineBrush)
}

/**
 * Applies the active custom app canvas background (subtle gradient) if configured.
 */
@Composable
fun Modifier.appearanceAppCanvasBackground(fallback: Color = ElementTheme.colors.bgCanvasDefault): Modifier {
    val custom = LocalCustomAppearance.current
    val brush = custom?.appCanvasBrush
    return if (brush != null) {
        this.background(brush)
    } else {
        this.background(fallback)
    }
}

/**
 * Applies the active custom top app bar background (gradient or theme-tinted surface) if configured.
 */
@Composable
fun Modifier.appearanceTopBarBackground(): Modifier {
    val custom = LocalCustomAppearance.current ?: return this
    return this.background(custom.topBarBrush)
}

/**
 * Applies the active custom message composer bar background if configured.
 */
@Composable
fun Modifier.appearanceComposerBarBackground(fallback: Color = ElementTheme.colors.bgCanvasDefault): Modifier {
    val custom = LocalCustomAppearance.current
    return if (custom != null) {
        this.background(custom.composerBarBrush)
    } else {
        this.background(fallback)
    }
}
