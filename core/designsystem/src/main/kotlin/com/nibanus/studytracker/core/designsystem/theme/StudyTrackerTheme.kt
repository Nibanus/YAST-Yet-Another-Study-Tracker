package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.foundation.LocalOverscrollFactory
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.DefaultFrostedBlurRadius
import com.nibanus.studytracker.core.designsystem.components.clampFrostedBlurDp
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
    val cardPadding: Dp = 18.dp,
    val rowHeight: Dp = 68.dp,
    val touchTargetMin: Dp = 48.dp,
    val capsuleHeight: Dp = 56.dp,
    val capsuleBottomGap: Dp = 10.dp,
    val navBarHeight: Dp = 64.dp,
    val hairline: Dp = 0.5.dp,
) {
    companion object {
        /**
         * Scales vertical/card padding cleanly for [density] while strictly preserving
         * `touchTargetMin = 48.dp` on all interactive controls.
         */
        fun forDensity(density: StudyTrackerDensity): StudyTrackerSpacing {
            if (density == StudyTrackerDensity.COMFORTABLE) return DefaultStudyTrackerSpacing
            val s = density.spacingScale
            return StudyTrackerSpacing(
                xxs = (4f * s).dp,
                xs = (8f * s).dp,
                sm = (12f * s).dp,
                md = (16f * s).dp,
                lg = (20f * s).dp,
                xl = (24f * s).dp,
                xxl = (32f * s).dp,
                screenHorizontal = 20.dp,
                sectionGap = (24f * s).dp,
                cardPadding = (18f * s).dp,
                rowHeight = density.rowHeightDp.dp,
                touchTargetMin = 48.dp,
                capsuleHeight = 56.dp,
                capsuleBottomGap = 10.dp,
                navBarHeight = 64.dp,
                hairline = 0.5.dp,
            )
        }
    }
}

val DefaultStudyTrackerSpacing = StudyTrackerSpacing()

val LocalStudyTrackerPalette = staticCompositionLocalOf { ObsidianStudioPalette }

/** Backward-compatible alias for [LocalStudyTrackerPalette]. */
val LocalStudyTrackerColors = LocalStudyTrackerPalette

val LocalStudyTrackerTypography = staticCompositionLocalOf { DefaultStudyTrackerTypography }
val LocalStudyTrackerSpacing = staticCompositionLocalOf { DefaultStudyTrackerSpacing }
val LocalStudyTrackerDensity = staticCompositionLocalOf { StudyTrackerDensity.COMFORTABLE }
val LocalStudyTrackerBlurRadius = staticCompositionLocalOf { DefaultFrostedBlurRadius }
val LocalCustomSubjectPalette = staticCompositionLocalOf<List<SubjectColorSlot>?> { null }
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

    val shapes: StudyTrackerShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerShapes.current

    val spacing: StudyTrackerSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerSpacing.current

    val density: StudyTrackerDensity
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerDensity.current

    /** Theme-level floating frosted blur radius, guaranteed `<= 20.dp`. */
    val blurRadius: Dp
        @Composable
        @ReadOnlyComposable
        get() = LocalStudyTrackerBlurRadius.current

    /** Active 12-slot WCAG-balanced subject color palette (custom ThemeSpec override or built-in). */
    val subjectPalette: List<SubjectColorSlot>
        @Composable
        @ReadOnlyComposable
        get() = LocalCustomSubjectPalette.current?.takeIf { it.isNotEmpty() }
            ?: if (LocalStudyTrackerPalette.current.isDark) DarkSubjectPalette else LightSubjectPalette

    /** Resolves a subject color slot safely through the active theme's subject palette. */
    @Composable
    @ReadOnlyComposable
    fun subjectColorFor(slotIndex: Int): SubjectColorSlot {
        val active = subjectPalette
        val index = Math.floorMod(slotIndex, active.size)
        return active[index]
    }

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
 * Root Compose theme provider for **Yet Another Study Tracker (YAST)**.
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
    spacing: StudyTrackerSpacing? = null,
    cornerStyle: StudyTrackerCornerStyle = StudyTrackerCornerStyle.BALANCED_SQUIRCLE,
    cornerRadiusScale: Float = 1.0f,
    continuousCorners: Boolean = true,
    shapesOverride: StudyTrackerShapes? = null,
    density: StudyTrackerDensity = StudyTrackerDensity.COMFORTABLE,
    typographyPairing: StudyTrackerTypographyPairing? = null,
    slashedZero: Boolean = false,
    blurRadiusDp: Float = DefaultFrostedBlurRadius.value,
    customSubjectPalette: List<SubjectColorSlot>? = null,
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

    val resolvedShapes = shapesOverride ?: remember(cornerStyle, cornerRadiusScale, continuousCorners) {
        StudyTrackerShapes.forStyle(
            cornerStyle = cornerStyle,
            radiusScale = cornerRadiusScale,
            continuousCorners = continuousCorners,
        )
    }

    val resolvedTypography = remember(typography, typographyPairing, slashedZero) {
        if (typographyPairing != null) {
            studyTrackerTypographyForPairing(
                pairing = typographyPairing,
                slashedZero = slashedZero,
            )
        } else {
            typography
        }
    }

    val resolvedSpacing = spacing ?: remember(density) {
        StudyTrackerSpacing.forDensity(density)
    }

    val clampedBlurRadius = remember(blurRadiusDp) {
        clampFrostedBlurDp(blurRadiusDp).dp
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
        LocalStudyTrackerTypography provides resolvedTypography,
        LocalStudyTrackerShapes provides resolvedShapes,
        LocalStudyTrackerSpacing provides resolvedSpacing,
        LocalStudyTrackerDensity provides density,
        LocalStudyTrackerBlurRadius provides clampedBlurRadius,
        LocalCustomSubjectPalette provides customSubjectPalette,
        LocalReduceTransparency provides reduceTransparency,
        LocalOledTrueBlack provides (oledTrueBlack && resolvedPalette.isDark),
        LocalPrefersReducedMotion provides effectiveReducedMotion,
        LocalHapticEngine provides hapticEngine,
        // Disable Android 13 full-screen Stretch Overscroll FBO (11.88–19.06 MB scratch
        // RenderTarget copies burning 20–27 ms GPU/frame on mid-range Adreno GPUs).
        LocalOverscrollFactory provides null,
    ) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = resolvedTypography.toMaterial3Typography(),
            shapes = resolvedShapes.toMaterial3Shapes(),
            content = content,
        )
    }
}
