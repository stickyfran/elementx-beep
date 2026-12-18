/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.appearance

import kotlin.random.Random

/**
 * Categories for organizing Gboard-inspired appearance presets.
 */
enum class AppearanceCategory {
    Classic,
    Pastel,
    Vibrant,
    Gradient,
}

/**
 * A ready-to-use appearance preset shown in the theme gallery.
 * When [config] is `null`, selecting this preset restores Element X's stock appearance.
 */
data class AppearancePreset(
    val id: String,
    val name: String,
    val category: AppearanceCategory,
    val config: CustomAppearanceConfig?,
    val previewColors: List<Long>,
    val accentPreview: Long,
    val isDarkNative: Boolean = false,
)

/**
 * Curated catalog of Gboard-inspired solid, pastel, vibrant, gradient, and classic Element presets.
 * Light Mode is the primary showcase (soft luminous pastels & delicate gradients), while every preset
 * automatically adapts gracefully when switching to Dark Mode.
 */
object AppearancePresets {
    const val CLASSIC_ID = "classic"

    val all: List<AppearancePreset> = listOf(
        // --- Classic / Neutrals ---
        AppearancePreset(
            id = CLASSIC_ID,
            name = "Element Clásico",
            category = AppearanceCategory.Classic,
            config = null,
            previewColors = listOf(0xFFFFFFFFL, 0xFFF0F2F5L),
            accentPreview = 0xFF0DBD8BL,
        ),
        AppearancePreset(
            id = "classic_paper",
            name = "Papel Cálido",
            category = AppearanceCategory.Classic,
            config = CustomAppearanceConfig(
                presetId = "classic_paper",
                name = "Papel Cálido",
                timelineFill = GradientSpec(listOf(0xFFFAF8F5L)),
                appCanvasFill = GradientSpec(listOf(0xFFFCFBF8L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFE8E2D8L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF4A5568L,
            ),
            previewColors = listOf(0xFFFAF8F5L),
            accentPreview = 0xFF4A5568L,
        ),
        AppearancePreset(
            id = "classic_graphite",
            name = "Grafito Suave",
            category = AppearanceCategory.Classic,
            config = CustomAppearanceConfig(
                presetId = "classic_graphite",
                name = "Grafito Suave",
                isDarkNative = true,
                timelineFill = GradientSpec(listOf(0xFF1A1D24L)),
                appCanvasFill = GradientSpec(listOf(0xFF15181EL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF2D3545L)),
                incomingBubbleColor = 0xFF232833L,
                accentColor = 0xFF60A5FAL,
            ),
            previewColors = listOf(0xFF1A1D24L),
            accentPreview = 0xFF60A5FAL,
            isDarkNative = true,
        ),
        AppearancePreset(
            id = "classic_amoled",
            name = "Negro AMOLED",
            category = AppearanceCategory.Classic,
            config = CustomAppearanceConfig(
                presetId = "classic_amoled",
                name = "Negro AMOLED",
                isDarkNative = true,
                timelineFill = GradientSpec(listOf(0xFF000000L)),
                appCanvasFill = GradientSpec(listOf(0xFF000000L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF1C2733L)),
                incomingBubbleColor = 0xFF121417L,
                accentColor = 0xFF10B981L,
            ),
            previewColors = listOf(0xFF000000L),
            accentPreview = 0xFF10B981L,
            isDarkNative = true,
        ),

        // --- Pastels & Soft Tones (Light Mode showcase) ---
        AppearancePreset(
            id = "pastel_lavender",
            name = "Lavanda",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_lavender",
                name = "Lavanda",
                timelineFill = GradientSpec(listOf(0xFFF3EEFFL)),
                appCanvasFill = GradientSpec(listOf(0xFFF8F5FFL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFDFD2FFL)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF6D4AFFL,
            ),
            previewColors = listOf(0xFFF3EEFFL),
            accentPreview = 0xFF6D4AFFL,
        ),
        AppearancePreset(
            id = "pastel_mint",
            name = "Menta",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_mint",
                name = "Menta",
                timelineFill = GradientSpec(listOf(0xFFEAFAF3L)),
                appCanvasFill = GradientSpec(listOf(0xFFF3FCF8L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFC5F0DDL)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF0E9F6EL,
            ),
            previewColors = listOf(0xFFEAFAF3L),
            accentPreview = 0xFF0E9F6EL,
        ),
        AppearancePreset(
            id = "pastel_peach",
            name = "Durazno",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_peach",
                name = "Durazno",
                timelineFill = GradientSpec(listOf(0xFFFFF1E8L)),
                appCanvasFill = GradientSpec(listOf(0xFFFFF7F2L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFFFD8C2L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFE05A2BL,
            ),
            previewColors = listOf(0xFFFFF1E8L),
            accentPreview = 0xFFE05A2BL,
        ),
        AppearancePreset(
            id = "pastel_sky",
            name = "Cielo",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_sky",
                name = "Cielo",
                timelineFill = GradientSpec(listOf(0xFFECF6FFL)),
                appCanvasFill = GradientSpec(listOf(0xFFF4FAFFL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFC7E4FFL)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF1D74F5L,
            ),
            previewColors = listOf(0xFFECF6FFL),
            accentPreview = 0xFF1D74F5L,
        ),
        AppearancePreset(
            id = "pastel_soft_pink",
            name = "Rosa Suave",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_soft_pink",
                name = "Rosa Suave",
                timelineFill = GradientSpec(listOf(0xFFFFEEF4L)),
                appCanvasFill = GradientSpec(listOf(0xFFFFF6F9L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFFFD1E2L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFD6336CL,
            ),
            previewColors = listOf(0xFFFFEEF4L),
            accentPreview = 0xFFD6336CL,
        ),
        AppearancePreset(
            id = "pastel_sand_cream",
            name = "Arena Crema",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_sand_cream",
                name = "Arena Crema",
                timelineFill = GradientSpec(listOf(0xFFFBF5E9L)),
                appCanvasFill = GradientSpec(listOf(0xFFFDF9F2L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFF0DFC2L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFB4690EL,
            ),
            previewColors = listOf(0xFFFBF5E9L),
            accentPreview = 0xFFB4690EL,
        ),
        AppearancePreset(
            id = "pastel_sage",
            name = "Salvia",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_sage",
                name = "Salvia",
                timelineFill = GradientSpec(listOf(0xFFEDF4EDL)),
                appCanvasFill = GradientSpec(listOf(0xFFF5F9F5L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFD0E3D0L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF3B7A57L,
            ),
            previewColors = listOf(0xFFEDF4EDL),
            accentPreview = 0xFF3B7A57L,
        ),
        AppearancePreset(
            id = "pastel_slate_blue",
            name = "Gris Azulado",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_slate_blue",
                name = "Gris Azulado",
                timelineFill = GradientSpec(listOf(0xFFEEF2F7L)),
                appCanvasFill = GradientSpec(listOf(0xFFF5F7FAL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFD2DCE8L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF3B5B84L,
            ),
            previewColors = listOf(0xFFEEF2F7L),
            accentPreview = 0xFF3B5B84L,
        ),
        AppearancePreset(
            id = "pastel_night_blue",
            name = "Azul Noche",
            category = AppearanceCategory.Pastel,
            config = CustomAppearanceConfig(
                presetId = "pastel_night_blue",
                name = "Azul Noche",
                isDarkNative = true,
                timelineFill = GradientSpec(listOf(0xFF0F1B2DL)),
                appCanvasFill = GradientSpec(listOf(0xFF0B1422L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF1F3B63L)),
                incomingBubbleColor = 0xFF162438L,
                accentColor = 0xFF5EA1FFL,
            ),
            previewColors = listOf(0xFF0F1B2DL),
            accentPreview = 0xFF5EA1FFL,
            isDarkNative = true,
        ),

        // --- Vibrant & Accent Tones ---
        AppearancePreset(
            id = "vibrant_coral",
            name = "Coral",
            category = AppearanceCategory.Vibrant,
            config = CustomAppearanceConfig(
                presetId = "vibrant_coral",
                name = "Coral",
                timelineFill = GradientSpec(listOf(0xFFFFEFECL)),
                appCanvasFill = GradientSpec(listOf(0xFFFFF6F4L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFC83220L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFE54835L,
            ),
            previewColors = listOf(0xFFFF6B57L),
            accentPreview = 0xFFE54835L,
        ),
        AppearancePreset(
            id = "vibrant_indigo",
            name = "Índigo",
            category = AppearanceCategory.Vibrant,
            config = CustomAppearanceConfig(
                presetId = "vibrant_indigo",
                name = "Índigo",
                timelineFill = GradientSpec(listOf(0xFFEEF0FFL)),
                appCanvasFill = GradientSpec(listOf(0xFFF6F7FFL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF4F46E5L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF4338CAL,
            ),
            previewColors = listOf(0xFF4F46E5L),
            accentPreview = 0xFF4338CAL,
        ),
        AppearancePreset(
            id = "vibrant_emerald",
            name = "Esmeralda",
            category = AppearanceCategory.Vibrant,
            config = CustomAppearanceConfig(
                presetId = "vibrant_emerald",
                name = "Esmeralda",
                timelineFill = GradientSpec(listOf(0xFFECFDF5L)),
                appCanvasFill = GradientSpec(listOf(0xFFF4FEF9L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF047857L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF047857L,
            ),
            previewColors = listOf(0xFF059669L),
            accentPreview = 0xFF047857L,
        ),
        AppearancePreset(
            id = "vibrant_violet",
            name = "Violeta",
            category = AppearanceCategory.Vibrant,
            config = CustomAppearanceConfig(
                presetId = "vibrant_violet",
                name = "Violeta",
                timelineFill = GradientSpec(listOf(0xFFF5EEFFL)),
                appCanvasFill = GradientSpec(listOf(0xFFFAF6FFL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF7C3AEDL)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF6D28D9L,
            ),
            previewColors = listOf(0xFF7C3AEDL),
            accentPreview = 0xFF6D28D9L,
        ),
        AppearancePreset(
            id = "vibrant_turquoise",
            name = "Turquesa",
            category = AppearanceCategory.Vibrant,
            config = CustomAppearanceConfig(
                presetId = "vibrant_turquoise",
                name = "Turquesa",
                timelineFill = GradientSpec(listOf(0xFFEAFBFBL)),
                appCanvasFill = GradientSpec(listOf(0xFFF3FDFDL)),
                outgoingBubbleFill = GradientSpec(listOf(0xFF0F766EL)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF0F766EL,
            ),
            previewColors = listOf(0xFF0D9488L),
            accentPreview = 0xFF0F766EL,
        ),
        AppearancePreset(
            id = "vibrant_amber",
            name = "Ámbar",
            category = AppearanceCategory.Vibrant,
            config = CustomAppearanceConfig(
                presetId = "vibrant_amber",
                name = "Ámbar",
                timelineFill = GradientSpec(listOf(0xFFFFF8E8L)),
                appCanvasFill = GradientSpec(listOf(0xFFFFFBF2L)),
                outgoingBubbleFill = GradientSpec(listOf(0xFFB45309L)),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFB45309L,
            ),
            previewColors = listOf(0xFFD97706L),
            accentPreview = 0xFFB45309L,
        ),

        // --- Gboard-Style Gradients ---
        AppearancePreset(
            id = "gradient_sunset",
            name = "Atardecer",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_sunset",
                name = "Atardecer",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFFFE3D3L, 0xFFFFD1E1L, 0xFFF3D9FAL),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFFFF5EFL, 0xFFFFF0F6L),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFFC43B20L, 0xFFB8215FL),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFE04868L,
            ),
            previewColors = listOf(0xFFFF9A76L, 0xFFFF6B9DL, 0xFFC084FCL),
            accentPreview = 0xFFE04868L,
        ),
        AppearancePreset(
            id = "gradient_ocean",
            name = "Océano",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_ocean",
                name = "Océano",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFDFF4FFL, 0xFFD4F5F0L),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFF0FAFFL, 0xFFECFBF9L),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFF0369A1L, 0xFF0F766EL),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF0369A1L,
            ),
            previewColors = listOf(0xFF38BDF8L, 0xFF2DD4BFL),
            accentPreview = 0xFF0369A1L,
        ),
        AppearancePreset(
            id = "gradient_aurora",
            name = "Aurora",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_aurora",
                name = "Aurora",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFD9F9EBL, 0xFFE0EEFFL, 0xFFECE2FFL),
                    direction = GradientDirection.DiagonalTopRight,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFF0FDF7L, 0xFFF4F1FFL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFF047857L, 0xFF4338CAL),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF4F46E5L,
            ),
            previewColors = listOf(0xFF34D399L, 0xFF60A5FAL, 0xFFA78BFAL),
            accentPreview = 0xFF4F46E5L,
        ),
        AppearancePreset(
            id = "gradient_cotton_candy",
            name = "Cotton Candy",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_cotton_candy",
                name = "Cotton Candy",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFFFE5F1L, 0xFFE3F2FFL),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFFFF4F9L, 0xFFF2F9FFL),
                    direction = GradientDirection.Horizontal,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFFC21E6EL, 0xFF1D4ED8L),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFDB2777L,
            ),
            previewColors = listOf(0xFFF9A8D4L, 0xFF93C5FDL),
            accentPreview = 0xFFDB2777L,
        ),
        AppearancePreset(
            id = "gradient_mystic_forest",
            name = "Bosque Místico",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_mystic_forest",
                name = "Bosque Místico",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFE3F5E8L, 0xFFDCF2EFL),
                    direction = GradientDirection.Vertical,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFF1FAF3L, 0xFFEDF8F6L),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFF15803DL, 0xFF0F766EL),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF166534L,
            ),
            previewColors = listOf(0xFF4ADE80L, 0xFF14B8A6L),
            accentPreview = 0xFF166534L,
        ),
        AppearancePreset(
            id = "gradient_golden_peach",
            name = "Melocotón Dorado",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_golden_peach",
                name = "Melocotón Dorado",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFFFF3D6L, 0xFFFFE0D3L),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFFFFAF0L, 0xFFFFF2ECL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFFA85500L, 0xFFAE3504L),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFD97706L,
            ),
            previewColors = listOf(0xFFFCD34DL, 0xFFFB923CL),
            accentPreview = 0xFFD97706L,
        ),
        AppearancePreset(
            id = "gradient_lavender_sky",
            name = "Lavanda Cielo",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_lavender_sky",
                name = "Lavanda Cielo",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFEDE4FFL, 0xFFE0F2FFL),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFF6F2FFL, 0xFFF0F8FFL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFF6D28D9L, 0xFF1D4ED8L),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF6D28D9L,
            ),
            previewColors = listOf(0xFFC4B5FDL, 0xFF93C5FDL),
            accentPreview = 0xFF6D28D9L,
        ),
        AppearancePreset(
            id = "gradient_midnight_neon",
            name = "Medianoche Neón",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_midnight_neon",
                name = "Medianoche Neón",
                isDarkNative = true,
                timelineFill = GradientSpec(
                    colors = listOf(0xFF0F172AL, 0xFF1E1B4BL, 0xFF311042L),
                    direction = GradientDirection.DiagonalTopLeft,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFF0B1120L, 0xFF17153BL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFF4F46E5L, 0xFFBE185DL),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFF1E293BL,
                accentColor = 0xFF38BDF8L,
            ),
            previewColors = listOf(0xFF0F172AL, 0xFF4F46E5L, 0xFFEC4899L),
            accentPreview = 0xFF38BDF8L,
            isDarkNative = true,
        ),
        AppearancePreset(
            id = "gradient_pastel_breeze",
            name = "Brisa Pastel",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_pastel_breeze",
                name = "Brisa Pastel",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFEAFBF4L, 0xFFEDF4FFL, 0xFFFFF0F5L),
                    direction = GradientDirection.Radial,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFF4FDF9L, 0xFFF5F8FFL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFFBEEBDCL, 0xFFC7DCFFL),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFF2563EBL,
            ),
            previewColors = listOf(0xFFA7F3D0L, 0xFFBFDBFEL, 0xFFFBCFE8L),
            accentPreview = 0xFF2563EBL,
        ),
        AppearancePreset(
            id = "gradient_rose_gold",
            name = "Rosa Dorado",
            category = AppearanceCategory.Gradient,
            config = CustomAppearanceConfig(
                presetId = "gradient_rose_gold",
                name = "Rosa Dorado",
                timelineFill = GradientSpec(
                    colors = listOf(0xFFFFEAECL, 0xFFFBE7D8L),
                    direction = GradientDirection.DiagonalTopRight,
                ),
                appCanvasFill = GradientSpec(
                    colors = listOf(0xFFFFF5F6L, 0xFFFDF4ECL),
                    direction = GradientDirection.Vertical,
                ),
                useAppCanvasGradient = true,
                outgoingBubbleFill = GradientSpec(
                    colors = listOf(0xFFB84558L, 0xFF9E5A2BL),
                    direction = GradientDirection.Horizontal,
                ),
                incomingBubbleColor = 0xFFFFFFFFL,
                accentColor = 0xFFBE4B62L,
            ),
            previewColors = listOf(0xFFF4A8B4L, 0xFFE6BA95L),
            accentPreview = 0xFFBE4B62L,
        ),
    )

    /** Curated swatches for the interactive gradient/color mixer. */
    val mixerSwatches: List<Long> = listOf(
        // Soft luminous pastels (Light mode favorites)
        0xFFF3EEFFL, 0xFFEAFAF3L, 0xFFFFF1E8L, 0xFFECF6FFL, 0xFFFFEEF4L, 0xFFFBF5E9L,
        0xFFDFD2FFL, 0xFFC5F0DDL, 0xFFFFD8C2L, 0xFFC7E4FFL, 0xFFFFD1E2L, 0xFFF0DFC2L,
        // Rich accents & gradient stops
        0xFF6D4AFFL, 0xFF0E9F6EL, 0xFFFF6B57L, 0xFF1D74F5L, 0xFFD6336CL, 0xFFF59E0BL,
        0xFF4F46E5L, 0xFF0D9488L, 0xFFEC4899L, 0xFF38BDF8L, 0xFF7C3AEDL, 0xFF15803DL,
        // Neutrals & dark stops
        0xFFFFFFFFL, 0xFFF1F5F9L, 0xFF334155L, 0xFF1E293BL, 0xFF0F172AL, 0xFF000000L,
    )

    fun byCategory(category: AppearanceCategory): List<AppearancePreset> =
        all.filter { it.category == category }

    fun findById(id: String?): AppearancePreset? =
        if (id == null) null else all.find { it.id == id }

    /**
     * Mixes 2 or 3 random curated presets into a fresh custom gradient configuration.
     */
    fun generateRandomMix(
        useThreeColors: Boolean = false,
        preferLightPastel: Boolean = true,
        random: Random = Random.Default,
    ): CustomAppearanceConfig {
        val pool = if (preferLightPastel) {
            all.filter { it.config != null && !it.isDarkNative }
        } else {
            all.filter { it.config != null }
        }
        val picked = pool.shuffled(random).take(if (useThreeColors) 3 else 2)
        val timelineColors = picked.map { preset ->
            val cfg = preset.config!!
            cfg.timelineFill.colors[random.nextInt(cfg.timelineFill.colors.size)]
        }
        val accentSource = picked.first().config!!
        val directions = GradientDirection.entries
        val direction = directions[random.nextInt(directions.size)]

        return CustomAppearanceConfig(
            presetId = null,
            name = "Mezcla ${picked.joinToString(" × ") { it.name }}",
            isDarkNative = false,
            timelineFill = GradientSpec(colors = timelineColors, direction = direction),
            appCanvasFill = GradientSpec(
                colors = timelineColors.map { c ->
                    WcagContrastEngine.blendArgb(c.toInt(), 0xFFFFFFFF.toInt(), 0.45f).toLong() and 0xFFFFFFFFL
                },
                direction = GradientDirection.Vertical,
            ),
            useAppCanvasGradient = true,
            outgoingBubbleFill = null,
            incomingBubbleColor = null,
            accentColor = accentSource.accentColor,
            textContrastMode = TextContrastMode.Auto,
        )
    }
}
