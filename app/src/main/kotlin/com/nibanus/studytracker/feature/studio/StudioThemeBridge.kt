package com.nibanus.studytracker.feature.studio

import androidx.compose.ui.graphics.Color
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerCornerStyle
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerDensity
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerPalette
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTypographyPairing
import com.nibanus.studytracker.core.designsystem.theme.SubjectColorSlot
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeDensity
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing

/**
 * Curated high-craft accent swatch option for the Studio Colors tab.
 */
data class CuratedColorSwatch(
    val name: String,
    val hex: String,
)

val CURATED_DARK_ACCENT_SWATCHES: List<CuratedColorSwatch> = listOf(
    CuratedColorSwatch("Cobalt", "#7B9CFF"),
    CuratedColorSwatch("Arctic Sky", "#38BDF8"),
    CuratedColorSwatch("Emerald", "#4FD1A5"),
    CuratedColorSwatch("Brass Amber", "#D99B43"),
    CuratedColorSwatch("Signal Orange", "#F27427"),
    CuratedColorSwatch("Coral", "#F28482"),
    CuratedColorSwatch("Iris Violet", "#A992FA"),
    CuratedColorSwatch("Rose", "#E88BB5"),
    CuratedColorSwatch("Sage", "#92C97D"),
    CuratedColorSwatch("Glacier Teal", "#2DD4BF"),
)

val CURATED_LIGHT_ACCENT_SWATCHES: List<CuratedColorSwatch> = listOf(
    CuratedColorSwatch("Ultramarine", "#2B5CE6"),
    CuratedColorSwatch("Matcha Pine", "#2E6146"),
    CuratedColorSwatch("Braun Orange", "#AD3E00"),
    CuratedColorSwatch("Nordic Blue", "#0369A1"),
    CuratedColorSwatch("Plum Ink", "#6D28D9"),
    CuratedColorSwatch("Spruce Teal", "#0E7490"),
    CuratedColorSwatch("Ochre", "#B45309"),
    CuratedColorSwatch("Crimson", "#C81E1E"),
    CuratedColorSwatch("Rose Ink", "#BE185D"),
    CuratedColorSwatch("Graphite", "#475569"),
)

val SUBJECT_SLOT_NAMES: List<String> = listOf(
    "Cobalt",
    "Emerald",
    "Amber",
    "Coral",
    "Violet",
    "Teal",
    "Rose",
    "Sage",
    "Terracotta",
    "Indigo",
    "Ochre",
    "Slate",
)

/**
 * Pure JVM-safe hex string parser (`#RRGGBB` or `#AARRGGBB`) into Compose [Color].
 * Never invokes Android-only `android.graphics.Color.parseColor` so unit tests stay pure JVM.
 */
fun parseHexColor(hex: String, fallback: Color = Color(0xFF7B9CFF)): Color {
    val rgb = OklchContrastSolver.parseHexToRgb(hex) ?: return fallback
    return Color(
        red = rgb.r.toFloat().coerceIn(0f, 1f),
        green = rgb.g.toFloat().coerceIn(0f, 1f),
        blue = rgb.b.toFloat().coerceIn(0f, 1f),
        alpha = 1f,
    )
}

/**
 * Compiles a [ThemeSpecV1] into a live [StudyTrackerPalette] for scoped 120fps preview rendering
 * and surface swatch cards.
 */
fun ThemeSpecV1.toStudyTrackerPalette(): StudyTrackerPalette {
    val ground = parseHexColor(effectiveCanvasHex, if (isDark) Color(0xFF090A0D) else Color(0xFFF7F6F3))
    val raised = parseHexColor(surfaceRaisedHex, if (isDark) Color(0xFF111318) else Color(0xFFFFFFFF))
    val elevated = parseHexColor(surfaceElevatedHex, if (isDark) Color(0xFF181B22) else Color(0xFFEFECE6))
    val interactive = parseHexColor(surfaceInteractiveHex, if (isDark) Color(0xFF222630) else Color(0xFFE5E1D8))
    val inkPrimary = parseHexColor(inkPrimaryHex, if (isDark) Color(0xFFF5F7FA) else Color(0xFF0D0F14))
    val inkSecondary = parseHexColor(inkSecondaryHex, if (isDark) Color(0xFF9BA3B4) else Color(0xFF4F5768))
    val inkTertiary = parseHexColor(inkTertiaryHex, if (isDark) Color(0xFF7B8498) else Color(0xFF626B7C))
    val accent = parseHexColor(accentHex, if (isDark) Color(0xFF7B9CFF) else Color(0xFF2B5CE6))
    val onAccent = parseHexColor(onAccentHex, if (isDark) Color(0xFF080D1A) else Color(0xFFFFFFFF))
    val positive = parseHexColor(positiveHex, if (isDark) Color(0xFF34D399) else Color(0xFF059669))
    val warning = parseHexColor(warningHex, if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309))
    val danger = parseHexColor(dangerHex, if (isDark) Color(0xFFF87171) else Color(0xFFDC2626))

    val hairline = if (isDark) {
        Color.White.copy(alpha = if (oledTrueBlack) 0.12f else 0.08f)
    } else {
        inkPrimary.copy(alpha = 0.09f)
    }
    val specularTopEdge = if (isDark) {
        Color.White.copy(alpha = if (oledTrueBlack) 0.18f else 0.14f)
    } else {
        Color.White.copy(alpha = 0.85f)
    }
    val accentContainer = accent.copy(alpha = if (isDark) 0.18f else 0.12f)
    val scrim = if (isDark) {
        Color.Black.copy(alpha = if (oledTrueBlack) 0.72f else 0.62f)
    } else {
        inkPrimary.copy(alpha = 0.38f)
    }

    return StudyTrackerPalette(
        ground = ground,
        raised = raised,
        elevated = elevated,
        interactive = interactive,
        hairline = hairline,
        specularTopEdge = specularTopEdge,
        inkPrimary = inkPrimary,
        inkSecondary = inkSecondary,
        inkTertiary = inkTertiary,
        accent = accent,
        onAccent = onAccent,
        accentContainer = accentContainer,
        positive = positive,
        warning = warning,
        danger = danger,
        pureOledBlack = Color(0xFF000000),
        scrim = scrim,
        isDark = isDark,
    )
}

/**
 * Resolves all 12 [ThemeSpecV1.subjectSlotsHex] entries into WCAG-aware [SubjectColorSlot] tokens.
 */
fun ThemeSpecV1.toSubjectColorSlots(): List<SubjectColorSlot> {
    val canvas = effectiveCanvasHex
    val raised = surfaceRaisedHex
    return subjectSlotsHex.mapIndexed { index, hex ->
        val resolved = OklchContrastSolver.resolveSubjectColors(
            slotHex = hex,
            surfaceCanvasHex = canvas,
            surfaceRaisedHex = raised,
            isDark = isDark,
        )
        val fillColor = parseHexColor(resolved.fillHex)
        val labelColor = parseHexColor(resolved.labelHex)
        SubjectColorSlot(
            index = index,
            name = SUBJECT_SLOT_NAMES.getOrElse(index) { "Slot ${index + 1}" },
            accent = fillColor,
            container = fillColor.copy(alpha = if (isDark) 0.16f else 0.11f),
            onContainer = labelColor,
            glow = fillColor.copy(alpha = if (isDark) 0.28f else 0.20f),
        )
    }
}

fun ThemeCornerStyle.toDesignSystem(): StudyTrackerCornerStyle = when (this) {
    ThemeCornerStyle.SOFT_SQUIRCLE -> StudyTrackerCornerStyle.SOFT_SQUIRCLE
    ThemeCornerStyle.BALANCED_SQUIRCLE -> StudyTrackerCornerStyle.BALANCED_SQUIRCLE
    ThemeCornerStyle.CRISP -> StudyTrackerCornerStyle.CRISP
}

fun ThemeDensity.toDesignSystem(): StudyTrackerDensity = when (this) {
    ThemeDensity.COMFORTABLE -> StudyTrackerDensity.COMFORTABLE
    ThemeDensity.COMPACT -> StudyTrackerDensity.COMPACT
}

fun ThemeTypographyPairing.toDesignSystem(): StudyTrackerTypographyPairing = when (this) {
    ThemeTypographyPairing.SWISS_SANS -> StudyTrackerTypographyPairing.SWISS_SANS
    ThemeTypographyPairing.EDITORIAL_SERIF -> StudyTrackerTypographyPairing.EDITORIAL_SERIF
    ThemeTypographyPairing.MONO_CHRONO -> StudyTrackerTypographyPairing.MONO_CHRONO
    ThemeTypographyPairing.ROUNDED_CLEAN -> StudyTrackerTypographyPairing.ROUNDED_CLEAN
}
