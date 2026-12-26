package com.nibanus.studytracker.core.model.theme

import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.TimerFaceId
import kotlinx.serialization.Serializable

/**
 * Corner geometry personality for surfaces, cards, and modals.
 */
@Serializable
enum class ThemeCornerStyle {
    SOFT_SQUIRCLE,
    BALANCED_SQUIRCLE,
    CRISP,
}

/**
 * Spatial padding and row density profile (always preserves >= 48dp touch targets).
 */
@Serializable
enum class ThemeDensity {
    COMFORTABLE,
    COMPACT,
}

/**
 * Curated typography pairing for headings, UI copy, and tabular timer numerals.
 */
@Serializable
enum class ThemeTypographyPairing {
    SWISS_SANS,
    EDITORIAL_SERIF,
    MONO_CHRONO,
    ROUNDED_CLEAN,
}

/**
 * Tokenized, JSON-serializable custom theme specification (`schemaVersion = 1`) aligned with
 * `docs/plan/04-analytics-themes.md` §2.1–§2.5.
 *
 * Pure declarative data: zero executable scripts, zero remote font/image URLs.
 */
@Serializable
data class ThemeSpecV1(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val id: String,
    val name: String,
    val author: String = "Custom",
    val isDark: Boolean = true,
    val oledTrueBlack: Boolean = false,
    val surfaceCanvasHex: String,
    val surfaceRaisedHex: String,
    val surfaceElevatedHex: String,
    val surfaceInteractiveHex: String,
    val inkPrimaryHex: String,
    val inkSecondaryHex: String,
    val inkTertiaryHex: String,
    val accentHex: String,
    val onAccentHex: String,
    val blurRadiusDp: Float = 18f,
    val cornerStyle: ThemeCornerStyle = ThemeCornerStyle.BALANCED_SQUIRCLE,
    val density: ThemeDensity = ThemeDensity.COMFORTABLE,
    val typographyPairing: ThemeTypographyPairing = ThemeTypographyPairing.SWISS_SANS,
    val dynamicColorMode: DynamicColorMode = DynamicColorMode.OFF,
    val defaultTimerFace: TimerFaceId = TimerFaceId.SWISS_MINIMALIST,
    val subjectSlotsHex: List<String>,
    val positiveHex: String = "#34D399",
    val warningHex: String = "#FBBF24",
    val dangerHex: String = "#F87171",
    val isBuiltIn: Boolean = false,
) {
    /** Effective scrolling/focus canvas color honoring [oledTrueBlack] in dark mode. */
    val effectiveCanvasHex: String
        get() = if (isDark && oledTrueBlack) "#000000" else surfaceCanvasHex

    /** Hard-capped floating chrome blur radius in `[0f, 20f]` dp. */
    val effectiveBlurRadiusDp: Float
        get() = blurRadiusDp.coerceIn(MIN_BLUR_RADIUS_DP, MAX_BLUR_RADIUS_DP)

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
        const val MIN_BLUR_RADIUS_DP: Float = 0f
        const val MAX_BLUR_RADIUS_DP: Float = 20f
        const val REQUIRED_SUBJECT_SLOT_COUNT: Int = 12
    }
}
