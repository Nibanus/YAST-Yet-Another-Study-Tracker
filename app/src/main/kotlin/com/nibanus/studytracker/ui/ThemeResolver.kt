package com.nibanus.studytracker.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.nibanus.studytracker.core.designsystem.components.clampFrostedBlurDp
import com.nibanus.studytracker.core.designsystem.theme.AlabasterPaperPalette
import com.nibanus.studytracker.core.designsystem.theme.Braun1968DarkPalette
import com.nibanus.studytracker.core.designsystem.theme.DarkSubjectPalette
import com.nibanus.studytracker.core.designsystem.theme.LightSubjectPalette
import com.nibanus.studytracker.core.designsystem.theme.NordicFrostLightPalette
import com.nibanus.studytracker.core.designsystem.theme.ObsidianPureOledPalette
import com.nibanus.studytracker.core.designsystem.theme.ObsidianStudioPalette
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerCornerStyle
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerDensity
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerPalette
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTypographyPairing
import com.nibanus.studytracker.core.designsystem.theme.SubjectColorSlot
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeDensity
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing

/**
 * Canonical built-in starter theme IDs persisted in [UserPreferences.activeThemeId].
 */
object StarterThemeIds {
    const val OBSIDIAN_STUDIO: String = "obsidian_studio"
    const val ALABASTER_PAPER: String = "alabaster_paper"
    const val KYOTO_WASHI: String = "kyoto_washi"
    const val BRAUN_1968: String = "braun_1968"
    const val MIDNIGHT_LIBRARY: String = "midnight_library"
    const val NORDIC_FROST: String = "nordic_frost"
}

@Immutable
data class ResolvedAppTheme(
    val palette: StudyTrackerPalette,
    val darkTheme: Boolean,
    val oledTrueBlack: Boolean,
    val dynamicColor: Boolean,
    val dynamicColorMode: DynamicColorMode,
    val reduceTransparency: Boolean,
    val cornerStyle: StudyTrackerCornerStyle,
    val density: StudyTrackerDensity,
    val typographyPairing: StudyTrackerTypographyPairing,
    val blurRadiusDp: Float,
    val customSubjectPalette: List<SubjectColorSlot>,
)

/**
 * Resolves [UserPreferences], current Android system night mode, and persisted custom
 * [ThemeSpecV1] themes into a complete [ResolvedAppTheme] for `StudyTrackerTheme`.
 */
fun resolveAppTheme(
    preferences: UserPreferences,
    isSystemDark: Boolean,
    customThemes: List<ThemeSpecV1> = emptyList(),
): ResolvedAppTheme {
    val targetDark = when (preferences.appearanceMode) {
        ThemeAppearanceMode.SYSTEM -> isSystemDark
        ThemeAppearanceMode.DARK -> true
        ThemeAppearanceMode.LIGHT -> false
    }

    val normalizedActiveId = preferences.activeThemeId.trim()
    val customMatch = customThemes.firstOrNull { it.id == normalizedActiveId }
    val starterMatch = if (customMatch == null) StarterThemes.findById(normalizedActiveId) else null

    // Dual-mode adaptive starter mapping: Obsidian Studio <-> Alabaster Paper follows appearanceMode,
    // while Braun 1968 & Nordic Frost also adapt cleanly when the user forces dark/light polarity.
    val resolvedSpec: ThemeSpecV1 = when {
        customMatch != null -> customMatch
        starterMatch == null -> if (targetDark) StarterThemes.ObsidianStudio else StarterThemes.AlabasterPaper
        starterMatch.id == StarterThemeIds.OBSIDIAN_STUDIO && !targetDark -> StarterThemes.AlabasterPaper
        starterMatch.id == StarterThemeIds.ALABASTER_PAPER && targetDark -> StarterThemes.ObsidianStudio
        else -> starterMatch
    }

    val isDualModeStarterDarkFlip = customMatch == null &&
        resolvedSpec.id == StarterThemeIds.BRAUN_1968 &&
        targetDark &&
        !resolvedSpec.isDark
    val isDualModeStarterLightFlip = customMatch == null &&
        resolvedSpec.id == StarterThemeIds.NORDIC_FROST &&
        !targetDark &&
        resolvedSpec.isDark

    val effectiveOledTrueBlack = (preferences.oledTrueBlack || resolvedSpec.oledTrueBlack) &&
        when {
            isDualModeStarterDarkFlip -> true
            isDualModeStarterLightFlip -> false
            else -> resolvedSpec.isDark
        }

    val palette: StudyTrackerPalette = when {
        isDualModeStarterDarkFlip -> {
            if (effectiveOledTrueBlack) {
                Braun1968DarkPalette.copy(
                    ground = Braun1968DarkPalette.pureOledBlack,
                    hairline = Color(0x1FFFFFFF),
                    specularTopEdge = Color(0x2EFFFFFF),
                )
            } else {
                Braun1968DarkPalette
            }
        }
        isDualModeStarterLightFlip -> NordicFrostLightPalette
        else -> resolvedSpec.toStudyTrackerPalette(oledTrueBlackOverride = effectiveOledTrueBlack)
    }

    val customSubjectPalette = when {
        isDualModeStarterDarkFlip -> DarkSubjectPalette
        isDualModeStarterLightFlip -> LightSubjectPalette
        else -> resolvedSpec.toSubjectColorSlots(
            palette = palette,
            oledTrueBlackOverride = effectiveOledTrueBlack,
        )
    }

    val effectiveDynamicMode = when {
        preferences.dynamicColorMode != DynamicColorMode.OFF -> preferences.dynamicColorMode
        customMatch != null -> customMatch.dynamicColorMode
        else -> DynamicColorMode.OFF
    }

    return ResolvedAppTheme(
        palette = palette,
        darkTheme = palette.isDark,
        oledTrueBlack = effectiveOledTrueBlack && palette.isDark,
        dynamicColor = effectiveDynamicMode != DynamicColorMode.OFF,
        dynamicColorMode = effectiveDynamicMode,
        reduceTransparency = preferences.reduceTransparency,
        cornerStyle = resolvedSpec.cornerStyle.toDesignSystemCornerStyle(),
        density = resolvedSpec.density.toDesignSystemDensity(),
        typographyPairing = resolvedSpec.typographyPairing.toDesignSystemTypographyPairing(),
        blurRadiusDp = clampFrostedBlurDp(resolvedSpec.effectiveBlurRadiusDp),
        customSubjectPalette = customSubjectPalette,
    )
}

/**
 * Compiles any [ThemeSpecV1] into a live [StudyTrackerPalette], honoring [oledTrueBlackOverride].
 */
fun ThemeSpecV1.toStudyTrackerPalette(
    oledTrueBlackOverride: Boolean = this.oledTrueBlack,
): StudyTrackerPalette {
    val fallback = if (isDark) {
        if (oledTrueBlackOverride) ObsidianPureOledPalette else ObsidianStudioPalette
    } else {
        AlabasterPaperPalette
    }

    val effectiveOled = isDark && (oledTrueBlack || oledTrueBlackOverride)
    val groundColor = if (effectiveOled) {
        Color(0xFF000000)
    } else {
        parseThemeHexColor(surfaceCanvasHex, fallback.ground)
    }
    val raisedColor = parseThemeHexColor(surfaceRaisedHex, fallback.raised)
    val elevatedColor = parseThemeHexColor(surfaceElevatedHex, fallback.elevated)
    val interactiveColor = parseThemeHexColor(surfaceInteractiveHex, fallback.interactive)
    val inkPrimaryColor = parseThemeHexColor(inkPrimaryHex, fallback.inkPrimary)
    val inkSecondaryColor = parseThemeHexColor(inkSecondaryHex, fallback.inkSecondary)
    val inkTertiaryColor = parseThemeHexColor(inkTertiaryHex, fallback.inkTertiary)
    val accentColor = parseThemeHexColor(accentHex, fallback.accent)
    val onAccentColor = parseThemeHexColor(onAccentHex, fallback.onAccent)
    val positiveColor = parseThemeHexColor(positiveHex, fallback.positive)
    val warningColor = parseThemeHexColor(warningHex, fallback.warning)
    val dangerColor = parseThemeHexColor(dangerHex, fallback.danger)

    val hairlineColor = if (isDark) {
        inkPrimaryColor.copy(alpha = if (effectiveOled) 0.13f else 0.08f)
    } else {
        inkPrimaryColor.copy(alpha = 0.08f)
    }
    val specularTopEdgeColor = if (isDark) {
        inkPrimaryColor.copy(alpha = if (effectiveOled) 0.20f else 0.14f)
    } else {
        Color.White.copy(alpha = 0.85f)
    }
    val accentContainerColor = accentColor.copy(
        alpha = if (isDark) {
            if (effectiveOled) 0.20f else 0.16f
        } else {
            0.10f
        },
    )
    val scrimColor = if (isDark) {
        Color.Black.copy(alpha = if (effectiveOled) 0.72f else 0.62f)
    } else {
        inkPrimaryColor.copy(alpha = 0.38f)
    }

    return StudyTrackerPalette(
        ground = groundColor,
        raised = raisedColor,
        elevated = elevatedColor,
        interactive = interactiveColor,
        hairline = hairlineColor,
        specularTopEdge = specularTopEdgeColor,
        inkPrimary = inkPrimaryColor,
        inkSecondary = inkSecondaryColor,
        inkTertiary = inkTertiaryColor,
        accent = accentColor,
        onAccent = onAccentColor,
        accentContainer = accentContainerColor,
        positive = positiveColor,
        warning = warningColor,
        danger = dangerColor,
        pureOledBlack = Color(0xFF000000),
        scrim = scrimColor,
        isDark = isDark,
    )
}

/**
 * Compiles the 12-slot [ThemeSpecV1.subjectSlotsHex] into surface-aware WCAG-balanced
 * [SubjectColorSlot] entries so custom and curated palettes color every subject row,
 * timeline block, heatmap, and activity ring automatically.
 */
fun ThemeSpecV1.toSubjectColorSlots(
    palette: StudyTrackerPalette,
    oledTrueBlackOverride: Boolean = this.oledTrueBlack,
): List<SubjectColorSlot> {
    val defaultPalette = if (palette.isDark) DarkSubjectPalette else LightSubjectPalette
    if (subjectSlotsHex.isEmpty()) return defaultPalette

    val effectiveCanvasHex = if (palette.isDark && (oledTrueBlack || oledTrueBlackOverride)) {
        "#000000"
    } else {
        surfaceCanvasHex
    }

    return List(SUBJECT_COLOR_SLOT_COUNT) { index ->
        val fallbackSlot = defaultPalette[index]
        val rawHex = subjectSlotsHex.getOrNull(index)
        if (rawHex.isNullOrBlank() || !OklchContrastSolver.isValidHex(rawHex)) {
            fallbackSlot
        } else {
            val resolvedHex = OklchContrastSolver.resolveSubjectColors(
                slotHex = rawHex,
                surfaceCanvasHex = effectiveCanvasHex,
                surfaceRaisedHex = surfaceRaisedHex,
                isDark = palette.isDark,
            )
            val accentColor = parseThemeHexColor(resolvedHex.fillHex, fallbackSlot.accent)
            val labelColor = parseThemeHexColor(resolvedHex.labelHex, fallbackSlot.onContainer)
            SubjectColorSlot(
                index = index,
                name = fallbackSlot.name,
                accent = accentColor,
                container = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.10f),
                onContainer = labelColor,
                glow = accentColor.copy(alpha = if (palette.isDark) 0.28f else 0.20f),
            )
        }
    }
}

fun ThemeCornerStyle.toDesignSystemCornerStyle(): StudyTrackerCornerStyle = when (this) {
    ThemeCornerStyle.SOFT_SQUIRCLE -> StudyTrackerCornerStyle.SOFT_SQUIRCLE
    ThemeCornerStyle.BALANCED_SQUIRCLE -> StudyTrackerCornerStyle.BALANCED_SQUIRCLE
    ThemeCornerStyle.CRISP -> StudyTrackerCornerStyle.CRISP
}

fun ThemeDensity.toDesignSystemDensity(): StudyTrackerDensity = when (this) {
    ThemeDensity.COMFORTABLE -> StudyTrackerDensity.COMFORTABLE
    ThemeDensity.COMPACT -> StudyTrackerDensity.COMPACT
}

fun ThemeTypographyPairing.toDesignSystemTypographyPairing(): StudyTrackerTypographyPairing = when (this) {
    ThemeTypographyPairing.SWISS_SANS -> StudyTrackerTypographyPairing.SWISS_SANS
    ThemeTypographyPairing.EDITORIAL_SERIF -> StudyTrackerTypographyPairing.EDITORIAL_SERIF
    ThemeTypographyPairing.MONO_CHRONO -> StudyTrackerTypographyPairing.MONO_CHRONO
    ThemeTypographyPairing.ROUNDED_CLEAN -> StudyTrackerTypographyPairing.ROUNDED_CLEAN
}

internal fun parseThemeHexColor(hex: String, fallback: Color): Color {
    val trimmed = hex.trim()
    if (!trimmed.startsWith("#")) return fallback
    val digits = trimmed.substring(1)
    return runCatching {
        when (digits.length) {
            6 -> Color((0xFF000000L or digits.toLong(16)).toInt())
            8 -> Color(digits.toLong(16).toInt())
            else -> fallback
        }
    }.getOrDefault(fallback)
}
