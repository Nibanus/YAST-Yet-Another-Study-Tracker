package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE

/**
 * Deterministically formats an elapsed duration in milliseconds as a zero-padded tabular clock
 * string (`HH:MM:SS`, `MM:SS`, or `HH:MM`). Negative inputs are safely clamped to `0L`.
 */
fun formatElapsedMillis(
    elapsedMs: Long,
    showSeconds: Boolean = true,
    alwaysShowHours: Boolean = true,
): String {
    val totalSeconds = elapsedMs.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L

    return when {
        !showSeconds -> buildString(8) {
            appendTwoOrMoreDigits(hours)
            append(':')
            appendTwoDigits(minutes)
        }
        alwaysShowHours || hours > 0L -> buildString(10) {
            appendTwoOrMoreDigits(hours)
            append(':')
            appendTwoDigits(minutes)
            append(':')
            appendTwoDigits(seconds)
        }
        else -> buildString(5) {
            appendTwoDigits(minutes)
            append(':')
            appendTwoDigits(seconds)
        }
    }
}

private fun StringBuilder.appendTwoDigits(value: Long) {
    if (value < 10L) append('0')
    append(value)
}

private fun StringBuilder.appendTwoOrMoreDigits(value: Long) {
    if (value < 10L) append('0')
    append(value)
}

/**
 * Zero-parent-recomposition leaf timer readout.
 *
 * Accepts a lambda [elapsedMsProvider] (`() -> Long`) instead of a raw `Long` so 1Hz chronometer
 * state reads are isolated strictly inside this leaf composable — parent screens, rows, and
 * capsules never recompose when the second ticks!
 *
 * Always enforces `fontFeatureSettings = "tnum, lnum"` to prevent horizontal digit jitter,
 * and intentionally omits `LiveRegionMode.Polite` so TalkBack never interrupts itself at 1Hz
 * (03-design-system-ux.md §7.1).
 */
@Composable
fun TabularTimerText(
    elapsedMsProvider: () -> Long,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.capsuleTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    showSeconds: Boolean = true,
    alwaysShowHours: Boolean = true,
    textAlign: TextAlign? = null,
) {
    val tabularStyle = remember(style) {
        if (style.fontFeatureSettings == TABULAR_NUMERALS_FEATURE) {
            style
        } else {
            style.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE)
        }
    }
    val formatted = formatElapsedMillis(
        elapsedMs = elapsedMsProvider(),
        showSeconds = showSeconds,
        alwaysShowHours = alwaysShowHours,
    )
    Text(
        text = formatted,
        modifier = modifier,
        color = color,
        style = tabularStyle,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = textAlign,
    )
}

/**
 * Zero-parent-recomposition leaf composable for custom formatted tabular metrics/readouts
 * (e.g., `"04h 32m"`, `"D-42"`, `"12:45 left"`).
 */
@Composable
fun TabularFormattedText(
    textProvider: () -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.capsuleTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    textAlign: TextAlign? = null,
) {
    val tabularStyle = remember(style) {
        if (style.fontFeatureSettings == TABULAR_NUMERALS_FEATURE) {
            style
        } else {
            style.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE)
        }
    }
    Text(
        text = textProvider(),
        modifier = modifier,
        color = color,
        style = tabularStyle,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}
