package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Mandatory OpenType feature string (`tnum, lnum`) for all ticking clocks, durations,
 * KPI metrics, and tabular captions so changing digits never jitter horizontally.
 */
const val TABULAR_NUMERALS_FEATURE: String = "tnum, lnum"

/**
 * Optical `sp` typography scale for Nibanus's Study Tracker (03-design-system-ux.md §2.1).
 *
 * All sizes strictly use `sp` units to respect Android system font scaling.
 * Every timer and metric style enforces [TABULAR_NUMERALS_FEATURE] and optical display tracking.
 */
@Immutable
data class StudyTrackerTypography(
    /** Landscape desk-clock hero chronometer (`84sp`, tight `-0.03em` tracking, tabular). */
    val deskHeroTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 84.sp,
        lineHeight = 88.sp,
        letterSpacing = (-0.030).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Active Focus Mode portrait hero chronometer (`60sp`, tight `-0.025em` tracking, tabular). */
    val focusHeroTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 60.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.025).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Secondary focus clock readout (today total / Pomodoro remaining, `22sp`, tabular). */
    val focusSecondaryTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Today Home daily cumulative hero readout (`40sp`, tight `-0.020em` tracking, tabular). */
    val todayHeroTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.020).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Living Chronometer Capsule & subject row compact duration (`16sp`, tabular). */
    val capsuleTimer: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Insights headline KPI metrics (`28sp`, tabular). */
    val metric: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Top App Bar screen title (`Today`, `Timeline`, `Insights`, `Studio`). */
    val headline: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.015).em,
    ),
    /** Section header inside scroll views. */
    val title: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.008).em,
    ),
    /** Subject row names, sheet headers, and task titles. */
    val sectionLabel: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.004).em,
    ),
    /** Primary body copy, session notes, and settings descriptions. */
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.em,
    ),
    /** Compact metadata, timestamps, sub-topic labels (`tnum, lnum` ready for numeric spans). */
    val bodyCompact: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.005.em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    /** Buttons, segmented controls, tabs, and chips. */
    val label: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.005.em,
    ),
    /** Bottom navigation bar & navigation rail item labels. */
    val navLabel: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.015.em,
    ),
    /** Chart axes, heatmap day ticks, and micro telemetry badges (`tnum, lnum`). */
    val caption: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.025.em,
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
        titleLarge = title,
        titleMedium = sectionLabel,
        bodyLarge = body,
        bodyMedium = bodyCompact,
        labelLarge = label,
        labelMedium = navLabel,
        labelSmall = caption,
    )
}

val DefaultStudyTrackerTypography = StudyTrackerTypography()
