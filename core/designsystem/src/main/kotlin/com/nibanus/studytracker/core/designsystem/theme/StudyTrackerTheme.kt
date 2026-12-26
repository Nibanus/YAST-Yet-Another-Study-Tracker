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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

val LocalStudyTrackerColors = staticCompositionLocalOf { ObsidianStudioColors }
val LocalStudyTrackerTypography = staticCompositionLocalOf { DefaultStudyTrackerTypography }

object StudyTrackerThemeTokens {
    val colors: StudyTrackerColors
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerColors.current

    val typography: StudyTrackerTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerTypography.current
}

private fun StudyTrackerColors.toMaterial3ColorScheme(): ColorScheme =
    if (isDark) {
        darkColorScheme(
            primary = accentPrimary,
            primaryContainer = accentContainer,
            background = surfaceGround,
            onBackground = inkPrimary,
            surface = surfaceLevel1,
            onSurface = inkPrimary,
            surfaceVariant = surfaceLevel2,
            onSurfaceVariant = inkSecondary,
            surfaceContainerLowest = surfaceGround,
            surfaceContainerLow = surfaceLevel1,
            surfaceContainer = surfaceLevel2,
            surfaceContainerHigh = surfaceLevel3,
            outline = borderHairline,
            outlineVariant = borderSpecular,
            error = stateDestructive,
            scrim = scrimModal,
        )
    } else {
        lightColorScheme(
            primary = accentPrimary,
            primaryContainer = accentContainer,
            background = surfaceGround,
            onBackground = inkPrimary,
            surface = surfaceLevel1,
            onSurface = inkPrimary,
            surfaceVariant = surfaceLevel2,
            onSurfaceVariant = inkSecondary,
            surfaceContainerLowest = surfaceGround,
            surfaceContainerLow = surfaceLevel1,
            surfaceContainer = surfaceLevel2,
            surfaceContainerHigh = surfaceLevel3,
            outline = borderHairline,
            outlineVariant = borderSpecular,
            error = stateDestructive,
            scrim = scrimModal,
        )
    }

/**
 * Root Compose theme for Nibanus's Study Tracker.
 * Android 12+ (minSdk 31) baseline allows native Material You Dynamic Color opt-in without legacy API guards.
 */
@Composable
fun StudyTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val baseTokens = if (darkTheme) ObsidianStudioColors else AlabasterPaperColors
    val colorScheme = if (dynamicColor) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        baseTokens.toMaterial3ColorScheme()
    }
    val resolvedTokens = if (dynamicColor) {
        baseTokens.copy(
            surfaceGround = colorScheme.background,
            surfaceLevel1 = colorScheme.surfaceContainerLow,
            surfaceLevel2 = colorScheme.surfaceContainer,
            surfaceLevel3 = colorScheme.surfaceContainerHigh,
            accentPrimary = colorScheme.primary,
            accentContainer = colorScheme.primaryContainer,
        )
    } else {
        baseTokens
    }

    CompositionLocalProvider(
        LocalStudyTrackerColors provides resolvedTokens,
        LocalStudyTrackerTypography provides DefaultStudyTrackerTypography,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DefaultStudyTrackerTypography.toMaterial3Typography(),
            content = content,
        )
    }
}
