package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic color & surface palette aligned with docs/plan/03-design-system-ux.md §2.2
 * and docs/plan/04-analytics-themes.md §2.2 & §2.5.
 *
 * UI components must consume semantic tokens from [StudyTrackerThemeTokens.palette]
 * rather than hardcoding hex literals so Theme Studio presets, Pure OLED mode, and
 * native Android 12+ Material You dynamic accents compose without contrast regressions.
 */
@Immutable
data class StudyTrackerPalette(
    val ground: Color,
    val raised: Color,
    val elevated: Color,
    val interactive: Color,
    val hairline: Color,
    val specularTopEdge: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val positive: Color,
    val warning: Color,
    val danger: Color,
    val pureOledBlack: Color = Color(0xFF000000),
    val scrim: Color,
    val isDark: Boolean,
) {
    /** Alias for [ground] matching 03-design-system-ux.md §2.2 naming. */
    val surfaceGround: Color get() = ground

    /** Alias for [raised] (Level 1 grouped surfaces). */
    val surfaceLevel1: Color get() = raised

    /** Alias for [elevated] (Level 2 floating chrome & sheets). */
    val surfaceLevel2: Color get() = elevated

    /** Alias for [interactive] (Level 3 inspection tooltips & active interactive controls). */
    val surfaceLevel3: Color get() = interactive

    /** Alias for [hairline]. */
    val borderHairline: Color get() = hairline

    /** Alias for [specularTopEdge]. */
    val borderSpecular: Color get() = specularTopEdge

    /** Alias for [accent]. */
    val accentPrimary: Color get() = accent

    /** Alias for [positive]. */
    val stateActive: Color get() = positive

    /** Alias for [warning]. */
    val statePaused: Color get() = warning

    /** Alias for [danger]. */
    val stateDestructive: Color get() = danger

    /** Alias for [scrim]. */
    val scrimModal: Color get() = scrim
}

/** Backward-compatible typealias for [StudyTrackerPalette]. */
typealias StudyTrackerColors = StudyTrackerPalette

/**
 * Default Dark palette: **Obsidian Studio**.
 *
 * Uses `#090A0D` for scrolling viewports so 120Hz OLED sub-pixels remain pre-biased
 * and avoid dark-room black-smear during rapid scrolling, while `#000000` remains
 * available via [ObsidianPureOledPalette] and [StudyTrackerPalette.pureOledBlack].
 */
val ObsidianStudioPalette = StudyTrackerPalette(
    ground = Color(0xFF090A0D),
    raised = Color(0xFF13161D),
    elevated = Color(0xFF1B1F29),
    interactive = Color(0xFF242936),
    hairline = Color.White.copy(alpha = 0.055f),
    specularTopEdge = Color.White.copy(alpha = 0.11f),
    inkPrimary = Color(0xFFF5F7FA),
    inkSecondary = Color(0xFF9BA3B4),
    inkTertiary = Color(0xFF727B8E),
    accent = Color(0xFF7B9CFF),
    onAccent = Color(0xFF080D1A),
    accentContainer = Color(0x297B9CFF), // 16%
    positive = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0x9E000000),           // 62%
    isDark = true,
)

/**
 * Pure OLED True-Black variant of **Obsidian Studio** (`oledTrueBlack = true` / Focus Mode).
 *
 * Shifts depth signaling from surface fill contrast toward crisp structural hairlines
 * over `#000000` pixel-off canvas.
 */
val ObsidianPureOledPalette = ObsidianStudioPalette.copy(
    ground = Color(0xFF000000),
    raised = Color(0xFF0B0C10),
    elevated = Color(0xFF14161D),
    interactive = Color(0xFF1D202A),
    hairline = Color(0x1FFFFFFF),        // #FFFFFF @ 12%
    specularTopEdge = Color(0x2EFFFFFF), // #FFFFFF @ 18%
    accentContainer = Color(0x2E7B9CFF), // 18%
    scrim = Color(0xB8000000),           // 72%
)

/**
 * Default Light palette: **Alabaster Paper**.
 *
 * Warm museum-stock daylight paper (`#F5F4F0`) with crisp elevated white surfaces (`#FFFFFF`),
 * whisper-quiet hairlines (`5.5%`), and deep neutral ink (`#0D0F14`) for effortless legibility.
 */
val AlabasterPaperPalette = StudyTrackerPalette(
    ground = Color(0xFFF5F4F0),
    raised = Color(0xFFFFFFFF),
    elevated = Color(0xFFFFFFFF),
    interactive = Color(0xFFE5E1D8),
    hairline = Color(0xFF0D0F14).copy(alpha = 0.055f),
    specularTopEdge = Color(0xD9FFFFFF), // #FFFFFF @ 85%
    inkPrimary = Color(0xFF0D0F14),
    inkSecondary = Color(0xFF4F5768),
    inkTertiary = Color(0xFF666F80),
    accent = Color(0xFF2B5CE6),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0x1A2B5CE6), // 10%
    positive = Color(0xFF059669),
    warning = Color(0xFFD97706),
    danger = Color(0xFFDC2626),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0x610D0F14),           // 38%
    isDark = false,
)

/** Curated starter theme #3: **Kyoto Washi** (warm botanical daylight sanctuary). */
val KyotoWashiPalette = StudyTrackerPalette(
    ground = Color(0xFFF3EFE6),
    raised = Color(0xFFFAF7F0),
    elevated = Color(0xFFEFE9DC),
    interactive = Color(0xFFE4DCCA),
    hairline = Color(0x1426211B),
    specularTopEdge = Color(0xD9FFFFFF),
    inkPrimary = Color(0xFF23201C),
    inkSecondary = Color(0xFF5D544A),
    inkTertiary = Color(0xFF70675B),
    accent = Color(0xFF2E6146),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0x1A2E6146),
    positive = Color(0xFF2E6146),
    warning = Color(0xFFB45309),
    danger = Color(0xFFB91C1C),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0x6123201C),
    isDark = false,
)

/** Curated starter theme #4 (Light): **Braun 1968** industrial horology. */
val Braun1968LightPalette = StudyTrackerPalette(
    ground = Color(0xFFE9E9E4),
    raised = Color(0xFFF4F4F0),
    elevated = Color(0xFFDFDFD8),
    interactive = Color(0xFFD4D4CB),
    hairline = Color(0x1A1A1A19),
    specularTopEdge = Color(0xCCFFFFFF),
    inkPrimary = Color(0xFF1A1A19),
    inkSecondary = Color(0xFF50504C),
    inkTertiary = Color(0xFF62625C),
    accent = Color(0xFFAD3E00),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0x1AAD3E00),
    positive = Color(0xFF236E48),
    warning = Color(0xFFA16207),
    danger = Color(0xFFB91C1C),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0x611A1A19),
    isDark = false,
)

/** Curated starter theme #4 (Dark): **Braun 1968** graphite dark variant. */
val Braun1968DarkPalette = StudyTrackerPalette(
    ground = Color(0xFF131312),
    raised = Color(0xFF1C1C1A),
    elevated = Color(0xFF242421),
    interactive = Color(0xFF2E2E2A),
    hairline = Color(0x18FFFFFF),
    specularTopEdge = Color(0x22FFFFFF),
    inkPrimary = Color(0xFFEFEFE9),
    inkSecondary = Color(0xFFA3A39B),
    inkTertiary = Color(0xFF85857D),
    accent = Color(0xFFF27427),
    onAccent = Color(0xFF160A02),
    accentContainer = Color(0x29F27427),
    positive = Color(0xFF4ADE80),
    warning = Color(0xFFFACC15),
    danger = Color(0xFFF87171),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0xA6000000),
    isDark = true,
)

/** Curated starter theme #5: **Midnight Library** (warm low-blue nocturnal study). */
val MidnightLibraryPalette = StudyTrackerPalette(
    ground = Color(0xFF0F0D0B),
    raised = Color(0xFF181411),
    elevated = Color(0xFF221C17),
    interactive = Color(0xFF2C241E),
    hairline = Color(0x16F5E6D3),
    specularTopEdge = Color(0x24F5E6D3),
    inkPrimary = Color(0xFFEFE6D8),
    inkSecondary = Color(0xFFA69886),
    inkTertiary = Color(0xFF8F8070),
    accent = Color(0xFFD99B43),
    onAccent = Color(0xFF1A1105),
    accentContainer = Color(0x29D99B43),
    positive = Color(0xFF84A96C),
    warning = Color(0xFFE5A93C),
    danger = Color(0xFFE06C5A),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0xA6000000),
    isDark = true,
)

/** Curated starter theme #6 (Dark): **Nordic Frost** glacier clarity. */
val NordicFrostDarkPalette = StudyTrackerPalette(
    ground = Color(0xFF0B1117),
    raised = Color(0xFF121B24),
    elevated = Color(0xFF1A2634),
    interactive = Color(0xFF233345),
    hairline = Color(0x18E2F1FF),
    specularTopEdge = Color(0x30E2F1FF),
    inkPrimary = Color(0xFFF0F6FC),
    inkSecondary = Color(0xFF9CB0C4),
    inkTertiary = Color(0xFF74899E),
    accent = Color(0xFF38BDF8),
    onAccent = Color(0xFF04141F),
    accentContainer = Color(0x2938BDF8),
    positive = Color(0xFF2DD4BF),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFB7185),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0xA603080E),
    isDark = true,
)

/** Curated starter theme #6 (Light): **Nordic Frost** crisp winter daylight. */
val NordicFrostLightPalette = StudyTrackerPalette(
    ground = Color(0xFFECF2F8),
    raised = Color(0xFFF8FBFE),
    elevated = Color(0xFFE0EAF3),
    interactive = Color(0xFFD2E1EE),
    hairline = Color(0x140F172A),
    specularTopEdge = Color(0xD9FFFFFF),
    inkPrimary = Color(0xFF0F172A),
    inkSecondary = Color(0xFF475569),
    inkTertiary = Color(0xFF56667A),
    accent = Color(0xFF0369A1),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0x1A0369A1),
    positive = Color(0xFF0F766E),
    warning = Color(0xFFB45309),
    danger = Color(0xFFBE123C),
    pureOledBlack = Color(0xFF000000),
    scrim = Color(0x610F172A),
    isDark = false,
)

/**
 * Built-in starter theme identifiers aligned with docs/plan/04-analytics-themes.md §2.5.
 * Kept self-contained inside `:core:designsystem` so `:app` can map persisted theme IDs cleanly.
 */
enum class StudyTrackerStarterPreset(val displayName: String) {
    OBSIDIAN_STUDIO("Obsidian Studio"),
    ALABASTER_PAPER("Alabaster Paper"),
    KYOTO_WASHI("Kyoto Washi"),
    BRAUN_1968("Braun 1968"),
    MIDNIGHT_LIBRARY("Midnight Library"),
    NORDIC_FROST("Nordic Frost"),
    ;

    fun resolvePalette(
        isSystemDark: Boolean,
        oledTrueBlack: Boolean = false,
    ): StudyTrackerPalette {
        val base = when (this) {
            OBSIDIAN_STUDIO -> if (oledTrueBlack) ObsidianPureOledPalette else ObsidianStudioPalette
            ALABASTER_PAPER -> AlabasterPaperPalette
            KYOTO_WASHI -> KyotoWashiPalette
            BRAUN_1968 -> if (isSystemDark) Braun1968DarkPalette else Braun1968LightPalette
            MIDNIGHT_LIBRARY -> MidnightLibraryPalette
            NORDIC_FROST -> if (isSystemDark) NordicFrostDarkPalette else NordicFrostLightPalette
        }
        return if (oledTrueBlack && base.isDark && base.ground != base.pureOledBlack) {
            base.copy(
                ground = base.pureOledBlack,
                hairline = Color(0x1FFFFFFF),
                specularTopEdge = Color(0x2EFFFFFF),
            )
        } else {
            base
        }
    }
}

/** Backward-compatible aliases preserving existing call sites. */
val ObsidianStudioColors: StudyTrackerPalette = ObsidianStudioPalette
val AlabasterPaperColors: StudyTrackerPalette = AlabasterPaperPalette
