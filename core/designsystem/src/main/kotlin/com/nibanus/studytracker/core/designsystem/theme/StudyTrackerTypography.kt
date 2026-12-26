package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

const val TABULAR_NUMERALS_FEATURE: String = "tnum, lnum"

/**
 * Optical typography scale enforcing strict tabular numerals ("tnum, lnum")
 * across all timers, durations, KPIs, and data captions (03-design-system-ux.md §2.1).
 */
@Immutable
data class StudyTrackerTypography(
    val timerDeskHero: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 84.sp,
        lineHeight = 88.sp,
        letterSpacing = (-0.030).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    val timerFocusHero: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 60.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.025).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    val timerTodayTotal: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.020).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    val metricPrimary: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    val headlineScreen: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.015).em,
    ),
    val titleSection: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.008).em,
    ),
    val titleRow: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.004).em,
    ),
    val timerRowCompact: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    val bodyPrimary: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.em,
    ),
    val bodySecondary: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.005.em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
    val labelControl: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.005.em,
    ),
    val labelNav: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.015.em,
    ),
    val captionData: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.025.em,
        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
    ),
) {
    fun toMaterial3Typography(): Typography = Typography(
        displayLarge = timerFocusHero,
        displayMedium = timerTodayTotal,
        headlineLarge = metricPrimary,
        headlineMedium = headlineScreen,
        titleLarge = titleSection,
        titleMedium = titleRow,
        bodyLarge = bodyPrimary,
        bodyMedium = bodySecondary,
        labelLarge = labelControl,
        labelMedium = labelNav,
        labelSmall = captionData,
    )
}

val DefaultStudyTrackerTypography = StudyTrackerTypography()
