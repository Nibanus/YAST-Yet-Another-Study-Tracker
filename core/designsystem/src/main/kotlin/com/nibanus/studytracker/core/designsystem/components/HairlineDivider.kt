package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens

/**
 * Crisp `0.5.dp` horizontal hairline separator (03-design-system-ux.md §2.3).
 *
 * Supports optional [startIndent] / [endIndent] for clean inset subject-row dividers
 * (e.g., `startIndent = 72.dp` on Today subject rows).
 */
@Composable
fun HairlineDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = StudyTrackerThemeTokens.spacing.hairline,
    color: Color = StudyTrackerThemeTokens.palette.hairline,
    startIndent: Dp = 0.dp,
    endIndent: Dp = 0.dp,
) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = endIndent)
            .height(thickness)
            .background(color),
    )
}

/**
 * Crisp `0.5.dp` vertical hairline separator for side-by-side KPI metrics & two-pane layouts.
 */
@Composable
fun VerticalHairlineDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = StudyTrackerThemeTokens.spacing.hairline,
    color: Color = StudyTrackerThemeTokens.palette.hairline,
    topIndent: Dp = 0.dp,
    bottomIndent: Dp = 0.dp,
) {
    Spacer(
        modifier = modifier
            .fillMaxHeight()
            .padding(top = topIndent, bottom = bottomIndent)
            .width(thickness)
            .background(color),
    )
}
