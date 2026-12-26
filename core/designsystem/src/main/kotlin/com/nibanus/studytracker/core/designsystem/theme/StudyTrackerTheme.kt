package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.HapticIntensity
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.haptics.rememberHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.rememberPrefersReducedMotion

/**
 * Spatial rhythm & structural sizing tokens (03-design-system-ux.md §2–§4).
 */
@Immutable
data class StudyTrackerSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val screenHorizontal: Dp = 20.dp,
    val sectionGap: Dp = 24.dp,
    val cardPadding: Dp = 16.dp,
    val rowHeight: Dp = 60.dp,
    val touchTargetMin: Dp = 48.dp,
    val capsuleHeight: Dp = 56.dp,
    val capsuleBottomGap: Dp = 10.dp,
    val navBarHeight: Dp = 64.dp,
    val hairline: Dp = 0.5.dp,
)

val DefaultStudyTrackerSpacing = StudyTrackerSpacing()

val LocalStudyTrackerPalette = staticCompositionLocalOf { ObsidianStudioPalette }

/** Backward-compatible alias for [LocalStudyTrackerPalette]. */
val LocalStudyTrackerColors = LocalStudyTrackerPalette

val LocalStudyTrackerTypography = staticCompositionLocalOf { DefaultStudyTrackerTypography }
val LocalStudyTrackerSpacing = staticCompositionLocalOf { DefaultStudyTrackerSpacing }
val LocalReduceTransparency = staticCompositionLocalOf { false }
val LocalOledTrueBlack = staticCompositionLocalOf { false }

/**
 * Convenience accessor for all design-system tokens inside `@Composable` scopes.
 */
object StudyTrackerThemeTokens {
    val palette: StudyTrackerPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerPalette.current

    /** Backward-compatible alias for [palette]. */
    val colors: StudyTrackerPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerPalette.current

    val typography: StudyTrackerTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerTypography.current

    val spacing: StudyTrackerSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerSpacing.current

    val reduceTransparency: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReduceTransparency.current

    val oledTrueBlack: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalOledTrueBlack.current

    val prefersReducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalPrefersReducedMotion.current
}

private fun StudyTrackerPalette.toMaterial3ColorScheme(
    dynamicSource: ColorScheme? = null,
): ColorScheme =
    if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentContainer,
            onPrimaryContainer = inkPrimary,
            secondary = dynamicSource?.secondary ?: accent,
            onSecondary = dynamicSource?.onSecondary ?: onAccent,
            secondaryContainer = dynamicSource?.secondaryContainer ?: interactive,
            onSecondaryContainer = inkPrimary,
            tertiary = dynamicSource?.tertiary ?: positive,
            background = ground,
            onBackground = inkPrimary,
            surface = raised,
            onSurface = inkPrimary,
            surfaceVariant = elevated,
            onSurfaceVariant = inkSecondary,
            surfaceContainerLowest = ground,
            surfaceContainerLow = raised,
            surfaceContainer = elevated,
            surfaceContainerHigh = interactive,
            surfaceContainerHighest = interactive,
            outline = hairline,
            outlineVariant = specularTopEdge,
            error = danger,
            onError = pureOledBlack,
            scrim = scrim,
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentContainer,
            onPrimaryContainer = inkPrimary,
            secondary = dynamicSource?.secondary ?: accent,
            onSecondary = dynamicSource?.onSecondary ?: onAccent,
            secondaryContainer = dynamicSource?.secondaryContainer ?: elevated,
            onSecondaryContainer = inkPrimary,
            tertiary = dynamicSource?.tertiary ?: positive,
            background = ground,
            onBackground = inkPrimary,
            surface = raised,
            onSurface = inkPrimary,
            surfaceVariant = elevated,
            onSurfaceVariant = inkSecondary,
            surfaceContainerLowest = ground,
            surfaceContainerLow = raised,
            surfaceContainer = elevated,
            surfaceContainerHigh = interactive,
            surfaceContainerHighest = interactive,
            outline = hairline,
            outlineVariant = specularTopEdge,
            error = danger,
            onError = raised,
            scrim = scrim,
        )
    }

/**
 * Root Compose theme provider for **Nibanus's Study Tracker**.
 *
 * - Runs natively on `minSdk = 31` (Android 12+ baseline): Material You Dynamic Color
 *   (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) is always available with zero
 *   legacy API guards.
 * - When [dynamicColor] is enabled, wallpaper-derived accents and tonal containers blend
 *   cleanly into [StudyTrackerPalette.accent], [StudyTrackerPalette.onAccent], and
 *   [StudyTrackerPalette.accentContainer] while strictly preserving Obsidian smear-free
 *   (`#090A0D`) or pure OLED (`#000000`) grounds.
 * - Automatically provides [LocalStudyTrackerPalette], [LocalStudyTrackerTypography],
 *   [LocalStudyTrackerSpacing], [LocalReduceTransparency], [LocalOledTrueBlack],
 *   [LocalPrefersReducedMotion], and [LocalHapticEngine].
 */
@Composable
fun StudyTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    oledTrueBlack: Boolean = false,
    dynamicColor: Boolean = false,
    reduceTransparency: Boolean = false,
    paletteOverride: StudyTrackerPalette? = null,
    typography: StudyTrackerTypography = DefaultStudyTrackerTypography,
    spacing: StudyTrackerSpacing = DefaultStudyTrackerSpacing,
    hapticsEnabled: Boolean = true,
    hapticIntensity: HapticIntensity = HapticIntensity.CRISP,
    prefersReducedMotionOverride: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val basePalette = when {
        paletteOverride != null -> {
            if (oledTrueBlack && paletteOverride.isDark && paletteOverride.ground != paletteOverride.pureOledBlack) {
                paletteOverride.copy(ground = paletteOverride.pureOledBlack)
            } else {
                paletteOverride
            }
        }
        darkTheme -> if (oledTrueBlack) ObsidianPureOledPalette else ObsidianStudioPalette
        else -> AlabasterPaperPalette
    }

    val dynamicScheme = if (dynamicColor) {
        val context = LocalContext.current
        if (basePalette.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }

    val resolvedPalette = if (dynamicScheme != null) {
        basePalette.copy(
            accent = dynamicScheme.primary,
            onAccent = dynamicScheme.onPrimary,
            accentContainer = dynamicScheme.primaryContainer.copy(
                alpha = if (basePalette.isDark) 0.28f else 0.34f,
            ),
        )
    } else {
        basePalette
    }

    val materialColorScheme = resolvedPalette.toMaterial3ColorScheme(dynamicSource = dynamicScheme)
    val systemReducedMotion = rememberPrefersReducedMotion()
    val effectiveReducedMotion = prefersReducedMotionOverride ?: systemReducedMotion
    val hapticEngine = rememberHapticEngine(
        enabled = hapticsEnabled,
        intensity = hapticIntensity,
    )

    CompositionLocalProvider(
        LocalStudyTrackerPalette provides resolvedPalette,
        LocalStudyTrackerTypography provides typography,
        LocalStudyTrackerSpacing provides spacing,
        LocalReduceTransparency provides reduceTransparency,
        LocalOledTrueBlack provides (oledTrueBlack && resolvedPalette.isDark),
        LocalPrefersReducedMotion provides effectiveReducedMotion,
        LocalHapticEngine provides hapticEngine,
    ) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = typography.toMaterial3Typography(),
            content = content,
        )
    }
}
