package com.nibanus.studytracker.core.model.theme

import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.TimerFaceId

/**
 * The 6 canonical curated starter themes for **Yet Another Study Tracker (YAST)**
 * (`docs/plan/04-analytics-themes.md` §2.5), aligned with `core/designsystem` palettes.
 *
 * Every starter theme is pre-verified WCAG 2.1 AA (`>= 4.5:1` text & `onAccent`, `>= 3.0:1` accent &
 * all 12 OKLCH subject slots against both canvas and raised surfaces).
 */
object StarterThemes {

    private const val BUILTIN_AUTHOR = "Yet Another Study Tracker"

    /** 12 OKLCH-balanced subject slots calibrated for dark grounds (`#090A0D`..`#121B24`). */
    val DEFAULT_DARK_SUBJECT_SLOTS: List<String> = listOf(
        "#6BA3FF", // 0 Cobalt
        "#4FD1A5", // 1 Emerald
        "#F4B860", // 2 Amber
        "#F28482", // 3 Coral
        "#A992FA", // 4 Violet
        "#56C2D6", // 5 Teal
        "#E88BB5", // 6 Rose
        "#92C97D", // 7 Sage
        "#E69B75", // 8 Terracotta
        "#8393F5", // 9 Indigo
        "#D9C066", // 10 Ochre
        "#94A3B8", // 11 Slate
    )

    /** 12 OKLCH-balanced mineral pigment slots calibrated for daylight paper (`#FFFFFF` / `#F7F6F3`). */
    val DEFAULT_LIGHT_SUBJECT_SLOTS: List<String> = listOf(
        "#2563EB", // 0 Cobalt
        "#047857", // 1 Emerald
        "#B45309", // 2 Amber
        "#C81E1E", // 3 Coral
        "#6D28D9", // 4 Violet
        "#0E7490", // 5 Teal
        "#BE185D", // 6 Rose
        "#3F6212", // 7 Sage
        "#B83B0A", // 8 Terracotta
        "#4338CA", // 9 Indigo
        "#854D0E", // 10 Ochre
        "#475569", // 11 Slate
    )

    /** 1. **Obsidian Studio** — Default smear-free dark studio (`#090A0D`, `oledTrueBlack = false`, `18dp` blur). */
    val ObsidianStudio: ThemeSpecV1 = ThemeSpecV1(
        id = "obsidian_studio",
        name = "Obsidian Studio",
        author = BUILTIN_AUTHOR,
        isDark = true,
        oledTrueBlack = false,
        surfaceCanvasHex = "#090A0D",
        surfaceRaisedHex = "#111318",
        surfaceElevatedHex = "#181B22",
        surfaceInteractiveHex = "#222630",
        inkPrimaryHex = "#F5F7FA",
        inkSecondaryHex = "#9BA3B4",
        inkTertiaryHex = "#7B8498",
        accentHex = "#7B9CFF",
        onAccentHex = "#080D1A",
        blurRadiusDp = 18f,
        cornerStyle = ThemeCornerStyle.BALANCED_SQUIRCLE,
        density = ThemeDensity.COMFORTABLE,
        typographyPairing = ThemeTypographyPairing.SWISS_SANS,
        dynamicColorMode = DynamicColorMode.OFF,
        defaultTimerFace = TimerFaceId.SWISS_MINIMALIST,
        subjectSlotsHex = DEFAULT_DARK_SUBJECT_SLOTS,
        positiveHex = "#34D399",
        warningHex = "#FBBF24",
        dangerHex = "#F87171",
        isBuiltIn = true,
    )

    /** 2. **Alabaster Paper** — Default editorial daylight paper (`#F7F6F3`, `18dp` blur). */
    val AlabasterPaper: ThemeSpecV1 = ThemeSpecV1(
        id = "alabaster_paper",
        name = "Alabaster Paper",
        author = BUILTIN_AUTHOR,
        isDark = false,
        oledTrueBlack = false,
        surfaceCanvasHex = "#F7F6F3",
        surfaceRaisedHex = "#FFFFFF",
        surfaceElevatedHex = "#EFECE6",
        surfaceInteractiveHex = "#E5E1D8",
        inkPrimaryHex = "#0D0F14",
        inkSecondaryHex = "#4F5768",
        inkTertiaryHex = "#626B7C",
        accentHex = "#2B5CE6",
        onAccentHex = "#FFFFFF",
        blurRadiusDp = 18f,
        cornerStyle = ThemeCornerStyle.BALANCED_SQUIRCLE,
        density = ThemeDensity.COMFORTABLE,
        typographyPairing = ThemeTypographyPairing.SWISS_SANS,
        dynamicColorMode = DynamicColorMode.OFF,
        defaultTimerFace = TimerFaceId.SWISS_MINIMALIST,
        subjectSlotsHex = DEFAULT_LIGHT_SUBJECT_SLOTS,
        positiveHex = "#059669",
        warningHex = "#B45309",
        dangerHex = "#DC2626",
        isBuiltIn = true,
    )

    /** 3. **Kyoto Washi** — Warm Japanese linen paper & botanical tea house calm. */
    val KyotoWashi: ThemeSpecV1 = ThemeSpecV1(
        id = "kyoto_washi",
        name = "Kyoto Washi",
        author = BUILTIN_AUTHOR,
        isDark = false,
        oledTrueBlack = false,
        surfaceCanvasHex = "#F3EFE6",
        surfaceRaisedHex = "#FAF7F0",
        surfaceElevatedHex = "#EFE9DC",
        surfaceInteractiveHex = "#E4DCCA",
        inkPrimaryHex = "#23201C",
        inkSecondaryHex = "#5D544A",
        inkTertiaryHex = "#6A6156",
        accentHex = "#2E6146",
        onAccentHex = "#FFFFFF",
        blurRadiusDp = 14f,
        cornerStyle = ThemeCornerStyle.SOFT_SQUIRCLE,
        density = ThemeDensity.COMFORTABLE,
        typographyPairing = ThemeTypographyPairing.EDITORIAL_SERIF,
        dynamicColorMode = DynamicColorMode.OFF,
        defaultTimerFace = TimerFaceId.SWISS_MINIMALIST,
        subjectSlotsHex = listOf(
            "#2E6146", // Matcha
            "#355070", // Indigo Dye
            "#B84A24", // Persimmon
            "#7D4E32", // Cedar
            "#4E6B24", // Moss
            "#8F4E52", // Clay
            "#1E6B7B", // River Slate
            "#6B468B", // Wisteria
            "#9A6B16", // Ginger
            "#3E5C76", // Iron Blue
            "#7A3B2E", // Lacquer
            "#54504A", // Charcoal Ink
        ),
        positiveHex = "#2E6146",
        warningHex = "#A1520B",
        dangerHex = "#B91C1C",
        isBuiltIn = true,
    )

    /** 4. **Braun 1968** — Dieter Rams industrial horology, crisp geometry & compact density. */
    val Braun1968: ThemeSpecV1 = ThemeSpecV1(
        id = "braun_1968",
        name = "Braun 1968",
        author = BUILTIN_AUTHOR,
        isDark = false,
        oledTrueBlack = false,
        surfaceCanvasHex = "#E9E9E4",
        surfaceRaisedHex = "#F4F4F0",
        surfaceElevatedHex = "#DFDFD8",
        surfaceInteractiveHex = "#D4D4CB",
        inkPrimaryHex = "#1A1A19",
        inkSecondaryHex = "#50504C",
        inkTertiaryHex = "#5E5E58",
        accentHex = "#AD3E00",
        onAccentHex = "#FFFFFF",
        blurRadiusDp = 6f,
        cornerStyle = ThemeCornerStyle.CRISP,
        density = ThemeDensity.COMPACT,
        typographyPairing = ThemeTypographyPairing.SWISS_SANS,
        dynamicColorMode = DynamicColorMode.OFF,
        defaultTimerFace = TimerFaceId.CHRONOMETER_RING,
        subjectSlotsHex = listOf(
            "#AD3E00", // Signal Orange
            "#255D9B", // Blueprint
            "#236E48", // Drafting Green
            "#8A5F00", // Cadmium Yellow
            "#52525B", // Graphite
            "#B42323", // Crimson
            "#0E6B78", // Technical Teal
            "#6137A3", // Instrument Violet
            "#8F4212", // Copper
            "#3B4998", // Cobalt Ink
            "#4A671F", // Olive Dial
            "#8F2458", // Magenta Marker
        ),
        positiveHex = "#236E48",
        warningHex = "#8A5F00",
        dangerHex = "#B91C1C",
        isBuiltIn = true,
    )

    /** 5. **Midnight Library** — Warm nocturnal walnut & brass lamp for late-night study. */
    val MidnightLibrary: ThemeSpecV1 = ThemeSpecV1(
        id = "midnight_library",
        name = "Midnight Library",
        author = BUILTIN_AUTHOR,
        isDark = true,
        oledTrueBlack = false,
        surfaceCanvasHex = "#0F0D0B",
        surfaceRaisedHex = "#181411",
        surfaceElevatedHex = "#221C17",
        surfaceInteractiveHex = "#2C241E",
        inkPrimaryHex = "#EFE6D8",
        inkSecondaryHex = "#A69886",
        inkTertiaryHex = "#918372",
        accentHex = "#D99B43",
        onAccentHex = "#1A1105",
        blurRadiusDp = 18f,
        cornerStyle = ThemeCornerStyle.BALANCED_SQUIRCLE,
        density = ThemeDensity.COMFORTABLE,
        typographyPairing = ThemeTypographyPairing.MONO_CHRONO,
        dynamicColorMode = DynamicColorMode.OFF,
        defaultTimerFace = TimerFaceId.CALM_OLED_DIM,
        subjectSlotsHex = listOf(
            "#D99B43", // Brass
            "#D97559", // Burnt Sienna
            "#8AB071", // Olive Sage
            "#62A3A7", // Dusk Teal
            "#CE8292", // Dusty Rose
            "#C8AF7E", // Parchment Sand
            "#849DE0", // Midnight Indigo
            "#B393D8", // Lavender Ink
            "#DF9D6B", // Walnut Ochre
            "#6EB691", // Pine Verdigris
            "#E0897A", // Terracotta Lamp
            "#A79B8E", // Warm Pewter
        ),
        positiveHex = "#8AB071",
        warningHex = "#E5A93C",
        dangerHex = "#E37462",
        isBuiltIn = true,
    )

    /** 6. **Nordic Frost** — Glacier clarity with showcase `20dp` frosted glass depth. */
    val NordicFrost: ThemeSpecV1 = ThemeSpecV1(
        id = "nordic_frost",
        name = "Nordic Frost",
        author = BUILTIN_AUTHOR,
        isDark = true,
        oledTrueBlack = false,
        surfaceCanvasHex = "#0B1117",
        surfaceRaisedHex = "#121B24",
        surfaceElevatedHex = "#1A2634",
        surfaceInteractiveHex = "#233345",
        inkPrimaryHex = "#F0F6FC",
        inkSecondaryHex = "#9CB0C4",
        inkTertiaryHex = "#7E94AA",
        accentHex = "#38BDF8",
        onAccentHex = "#04141F",
        blurRadiusDp = 20f,
        cornerStyle = ThemeCornerStyle.SOFT_SQUIRCLE,
        density = ThemeDensity.COMFORTABLE,
        typographyPairing = ThemeTypographyPairing.ROUNDED_CLEAN,
        dynamicColorMode = DynamicColorMode.OFF,
        defaultTimerFace = TimerFaceId.SWISS_MINIMALIST,
        subjectSlotsHex = listOf(
            "#38BDF8", // Arctic Sky
            "#60A5FA", // Fjord Blue
            "#2DD4BF", // Glacier Pine
            "#86EFAC", // Lichen
            "#C084FC", // Heather
            "#FDA4AF", // Dawn Coral
            "#FCD34D", // Winter Sun
            "#7DD3FC", // Ice Crystal
            "#A5B4FC", // Aurora Indigo
            "#6EE7B7", // Boreal Mint
            "#F9A8D4", // Frost Rose
            "#94A3B8", // Granite Slate
        ),
        positiveHex = "#2DD4BF",
        warningHex = "#FBBF24",
        dangerHex = "#FB7185",
        isBuiltIn = true,
    )

    /** All 6 curated starter themes in canonical display order. */
    val all: List<ThemeSpecV1> = listOf(
        ObsidianStudio,
        AlabasterPaper,
        KyotoWashi,
        Braun1968,
        MidnightLibrary,
        NordicFrost,
    )

    private val byId: Map<String, ThemeSpecV1> = buildMap {
        for (theme in all) {
            put(theme.id, theme)
            put("builtin_${theme.id}", theme)
        }
    }

    /** Looks up a built-in starter theme by canonical ID (e.g., `"obsidian_studio"`). */
    fun findById(id: String): ThemeSpecV1? = byId[id.trim().lowercase()]
}
