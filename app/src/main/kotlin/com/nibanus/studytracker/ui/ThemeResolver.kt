package com.nibanus.studytracker.ui

import androidx.compose.runtime.Immutable
import com.nibanus.studytracker.core.designsystem.theme.AlabasterPaperPalette
import com.nibanus.studytracker.core.designsystem.theme.ObsidianPureOledPalette
import com.nibanus.studytracker.core.designsystem.theme.ObsidianStudioPalette
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerPalette
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerStarterPreset
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.UserPreferences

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
    val reduceTransparency: Boolean,
)

/**
 * Resolves [UserPreferences] + current Android system night mode into a deterministic
 * [ResolvedAppTheme] for [com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTheme].
 */
fun resolveAppTheme(
    preferences: UserPreferences,
    isSystemDark: Boolean,
): ResolvedAppTheme {
    val targetDark = when (preferences.appearanceMode) {
        ThemeAppearanceMode.SYSTEM -> isSystemDark
        ThemeAppearanceMode.DARK -> true
        ThemeAppearanceMode.LIGHT -> false
    }

    val preset = when (preferences.activeThemeId) {
        StarterThemeIds.OBSIDIAN_STUDIO -> StudyTrackerStarterPreset.OBSIDIAN_STUDIO
        StarterThemeIds.ALABASTER_PAPER -> StudyTrackerStarterPreset.ALABASTER_PAPER
        StarterThemeIds.KYOTO_WASHI -> StudyTrackerStarterPreset.KYOTO_WASHI
        StarterThemeIds.BRAUN_1968 -> StudyTrackerStarterPreset.BRAUN_1968
        StarterThemeIds.MIDNIGHT_LIBRARY -> StudyTrackerStarterPreset.MIDNIGHT_LIBRARY
        StarterThemeIds.NORDIC_FROST -> StudyTrackerStarterPreset.NORDIC_FROST
        else -> null
    }

    val palette = when {
        preset == null -> if (targetDark) {
            if (preferences.oledTrueBlack) ObsidianPureOledPalette else ObsidianStudioPalette
        } else {
            AlabasterPaperPalette
        }
        preset == StudyTrackerStarterPreset.OBSIDIAN_STUDIO && !targetDark -> AlabasterPaperPalette
        preset == StudyTrackerStarterPreset.ALABASTER_PAPER && targetDark ->
            if (preferences.oledTrueBlack) ObsidianPureOledPalette else ObsidianStudioPalette
        else -> preset.resolvePalette(
            isSystemDark = targetDark,
            oledTrueBlack = preferences.oledTrueBlack,
        )
    }

    return ResolvedAppTheme(
        palette = palette,
        darkTheme = palette.isDark,
        oledTrueBlack = preferences.oledTrueBlack && palette.isDark,
        dynamicColor = preferences.dynamicColorMode != DynamicColorMode.OFF,
        reduceTransparency = preferences.reduceTransparency,
    )
}
