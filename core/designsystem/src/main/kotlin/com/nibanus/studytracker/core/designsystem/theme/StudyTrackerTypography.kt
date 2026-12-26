package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Mandatory OpenType feature string (`tnum, lnum`) for all ticking clocks, durations,
 * KPI metrics, and tabular captions so changing digits never jitter horizontally.
 */
const val TABULAR_NUMERALS_FEATURE: String = "tnum, lnum"

/** Optional OpenType feature string adding slashed zeros (`tnum, lnum, zero`) for horology faces. */
const val TABULAR_SLASHED_ZERO_FEATURE: String = "tnum, lnum, zero"

/**
 * Curated typography pairings exposed cleanly from `:core:designsystem` so `:app`'s
 * Theme Studio and `ThemeResolver` can switch type character with zero font-jitter.
 */
@Immutable
enum class StudyTrackerTypographyPairing(val displayName: String) {
    /** Clean Swiss neo-grotesk precision (default). */
    SWISS_SANS("Swiss Sans"),

    /** Editorial serif display headings paired with crisp tabular sans numerals. */
    EDITORIAL_SERIF("Editorial Serif"),

    /** Precision monospace chronometer numerals paired with calm neutral sans UI. */
    MONO_CHRONO("Mono Chrono"),

    /** Softly weighted, open-tracked calm sans pairing for long daylight study sessions. */
    ROUNDED_CLEAN("Rounded Clean"),
}

/**
 * Optical `sp` typography scale for Yet Another Study Tracker (YAST) (03-design-system-ux.md §2.1).
 *
 * All `fontSize`, `lineHeight`, and `letterSpacing` tokens strictly use `sp` units (never `em`)
 * so Android system font scaling is respected and Material3 [androidx.compose.ui.text.lerp]
 * transitions (such as `OutlinedTextField` floating labels between `bodyLarge` and `bodySmall`)
 * never throw `IllegalArgumentException: Cannot perform operation for Em and Sp`.
 * Every timer and metric style enforces [TABULAR_NUMERALS_FEATURE] and optical display tracking.
 */
@Immutable
data class StudyTrackerTypography(
    /** Landscape desk-clock hero chronometer (`84sp`, tight `-2.52sp` tracking, tabular). */
    val deskHeroTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 84.sp,
        lineHeight = 88.sp,
        letterSpacing = (-2.52).sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Active Focus Mode portrait hero chronometer (`60sp`, tight `-1.5sp` tracking, tabular). */
    val focusHeroTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 60.sp,
        lineHeight = 64.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Secondary focus clock readout (today total / Pomodoro remaining, `22sp`, tabular). */
    val focusSecondaryTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.33).sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Today Home daily cumulative hero readout (`40sp`, tight `-0.8sp` tracking, tabular). */
    val todayHeroTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Living Chronometer Capsule & subject row compact duration (`16sp`, tabular). */
    val capsuleTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Insights headline KPI metrics (`28sp`, tabular). */
    val metric: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.42).sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Top App Bar screen title (`Today`, `Timeline`, `Insights`, `Studio`). */
    val headline: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.36).sp,
    ),
    /** Section header inside scroll views. */
    val title: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.136).sp,
    ),
    /** Subject row names, sheet headers, and task titles. */
    val sectionLabel: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.064).sp,
    ),
    /** Primary body copy, session notes, and settings descriptions. */
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    /** Compact metadata, timestamps, sub-topic labels (`tnum, lnum` ready for numeric spans). */
    val bodyCompact: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.065.sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Buttons, segmented controls, tabs, and chips. */
    val label: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.07.sp,
    ),
    /** Bottom navigation bar & navigation rail item labels. */
    val navLabel: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.18.sp,
    ),
    /** Chart axes, heatmap day ticks, and micro telemetry badges (`tnum, lnum`). */
    val caption: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.275.sp,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
) {
    // Compatibility aliases aligned with 03-design-system-ux.md §2.1 & existing MainActivity references.
    val timerDeskHero: TextStyle get() = deskHeroTimer
    val timerFocusHero: TextStyle get() = focusHeroTimer
    val timerTodayTotal: TextStyle get() = todayHeroTimer
    val metricPrimary: TextStyle get() = metric
    val headlineScreen: TextStyle get() = headline
    val titleSection: TextStyle get() = title
    val titleRow: TextStyle get() = sectionLabel
    val timerRowCompact: TextStyle get() = capsuleTimer
    val bodyPrimary: TextStyle get() = body
    val bodySecondary: TextStyle get() = bodyCompact
    val labelControl: TextStyle get() = label
    val labelNav: TextStyle get() = navLabel
    val captionData: TextStyle get() = caption

    fun toMaterial3Typography(): Typography = Typography(
        displayLarge = focusHeroTimer,
        displayMedium = todayHeroTimer,
        displaySmall = focusSecondaryTimer,
        headlineLarge = metric,
        headlineMedium = headline,
        headlineSmall = headline.copy(
            fontSize = 20.sp,
            lineHeight = 26.sp,
            letterSpacing = (-0.2).sp,
        ),
        titleLarge = title,
        titleMedium = sectionLabel,
        titleSmall = sectionLabel.copy(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.07.sp,
        ),
        bodyLarge = body,
        bodyMedium = bodyCompact,
        bodySmall = bodyCompact.copy(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.18.sp,
        ),
        labelLarge = label,
        labelMedium = navLabel,
        labelSmall = caption,
    )

    companion object
}

val DefaultStudyTrackerTypography = StudyTrackerTypography()

/**
 * Resolves a [StudyTrackerTypography] configured for [pairing], preserving mandatory
 * `tnum, lnum` OpenType tabular numerals on every timer, metric, and caption token.
 */
fun StudyTrackerTypography.Companion.forPairing(
    pairing: StudyTrackerTypographyPairing,
    slashedZero: Boolean = false,
): StudyTrackerTypography = studyTrackerTypographyForPairing(
    pairing = pairing,
    slashedZero = slashedZero,
)

/**
 * Builds a [StudyTrackerTypography] for the requested [pairing] and optional [slashedZero]
 * OpenType feature flag while strictly preserving tabular numeral enforcement.
 */
fun studyTrackerTypographyForPairing(
    pairing: StudyTrackerTypographyPairing,
    slashedZero: Boolean = false,
): StudyTrackerTypography {
    val base = DefaultStudyTrackerTypography
    val numFeature = if (slashedZero) TABULAR_SLASHED_ZERO_FEATURE else TABULAR_NUMERALS_FEATURE

    return when (pairing) {
        StudyTrackerTypographyPairing.SWISS_SANS -> base.copy(
            deskHeroTimer = base.deskHeroTimer.copy(fontFeatureSettings = numFeature),
            focusHeroTimer = base.focusHeroTimer.copy(fontFeatureSettings = numFeature),
            focusSecondaryTimer = base.focusSecondaryTimer.copy(fontFeatureSettings = numFeature),
            todayHeroTimer = base.todayHeroTimer.copy(fontFeatureSettings = numFeature),
            capsuleTimer = base.capsuleTimer.copy(fontFeatureSettings = numFeature),
            metric = base.metric.copy(fontFeatureSettings = numFeature),
            bodyCompact = base.bodyCompact.copy(fontFeatureSettings = numFeature),
            caption = base.caption.copy(fontFeatureSettings = numFeature),
        )

        StudyTrackerTypographyPairing.EDITORIAL_SERIF -> base.copy(
            deskHeroTimer = base.deskHeroTimer.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.ExtraLight,
                fontFeatureSettings = numFeature,
            ),
            focusHeroTimer = base.focusHeroTimer.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Light,
                fontFeatureSettings = numFeature,
            ),
            focusSecondaryTimer = base.focusSecondaryTimer.copy(fontFeatureSettings = numFeature),
            todayHeroTimer = base.todayHeroTimer.copy(fontFeatureSettings = numFeature),
            capsuleTimer = base.capsuleTimer.copy(fontFeatureSettings = numFeature),
            metric = base.metric.copy(
                fontFamily = FontFamily.Serif,
                fontFeatureSettings = numFeature,
            ),
            headline = base.headline.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.24).sp,
            ),
            title = base.title.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
            ),
            bodyCompact = base.bodyCompact.copy(fontFeatureSettings = numFeature),
            caption = base.caption.copy(fontFeatureSettings = numFeature),
        )

        StudyTrackerTypographyPairing.MONO_CHRONO -> base.copy(
            deskHeroTimer = base.deskHeroTimer.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Light,
                letterSpacing = (-3.36).sp,
                fontFeatureSettings = numFeature,
            ),
            focusHeroTimer = base.focusHeroTimer.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-2.1).sp,
                fontFeatureSettings = numFeature,
            ),
            focusSecondaryTimer = base.focusSecondaryTimer.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = numFeature,
            ),
            todayHeroTimer = base.todayHeroTimer.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = (-1.2).sp,
                fontFeatureSettings = numFeature,
            ),
            capsuleTimer = base.capsuleTimer.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = numFeature,
            ),
            metric = base.metric.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = numFeature,
            ),
            bodyCompact = base.bodyCompact.copy(fontFeatureSettings = numFeature),
            caption = base.caption.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = numFeature,
            ),
        )

        StudyTrackerTypographyPairing.ROUNDED_CLEAN -> base.copy(
            deskHeroTimer = base.deskHeroTimer.copy(
                fontWeight = FontWeight.Normal,
                letterSpacing = (-1.26).sp,
                fontFeatureSettings = numFeature,
            ),
            focusHeroTimer = base.focusHeroTimer.copy(
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.72).sp,
                fontFeatureSettings = numFeature,
            ),
            focusSecondaryTimer = base.focusSecondaryTimer.copy(fontFeatureSettings = numFeature),
            todayHeroTimer = base.todayHeroTimer.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.4).sp,
                fontFeatureSettings = numFeature,
            ),
            capsuleTimer = base.capsuleTimer.copy(fontFeatureSettings = numFeature),
            metric = base.metric.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = numFeature,
            ),
            headline = base.headline.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.12).sp,
            ),
            bodyCompact = base.bodyCompact.copy(fontFeatureSettings = numFeature),
            caption = base.caption.copy(fontFeatureSettings = numFeature),
        )
    }
}
