package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE

/**
 * Immutable per-character slot descriptor used by [computeRollingCharacterSlots] and
 * [computeChangedDigitSlotIndices].
 *
 * Keying slots by [indexFromRight] ensures expanding strings (e.g. `9:59` -> `10:00`
 * or `99:59:59` -> `100:00:00`) maintain right-aligned digit correspondence.
 */
@Immutable
data class RollingCharacterSlot(
    val indexFromRight: Int,
    val char: Char,
    val isAnimatableDigit: Boolean,
    val isDimmedSecond: Boolean,
)

/**
 * Splits [text] into right-anchored [RollingCharacterSlot] items.
 *
 * When [dimTrailingSeconds] is `true` and [text] ends with `:SS` (length >= 5, matching
 * `HH:MM:SS` or `MM:SS` with a colon and two ASCII digits), the trailing 3 characters
 * (`:`, `S`, `S`) are marked [RollingCharacterSlot.isDimmedSecond] = `true`.
 */
fun computeRollingCharacterSlots(
    text: String,
    dimTrailingSeconds: Boolean = false,
): List<RollingCharacterSlot> {
    if (text.isEmpty()) return emptyList()
    val hasDimmedTrailingSeconds = dimTrailingSeconds && hasTrailingSecondsSuffix(text)
    val dimStartIndex = if (hasDimmedTrailingSeconds) text.length - 3 else text.length
    val lastIdx = text.lastIndex

    return List(text.length) { index ->
        val ch = text[index]
        RollingCharacterSlot(
            indexFromRight = lastIdx - index,
            char = ch,
            isAnimatableDigit = ch in '0'..'9',
            isDimmedSecond = index >= dimStartIndex,
        )
    }
}

/**
 * Returns the set of right-anchored slot indices (`indexFromRight`) whose animatable digit
 * changed between [previous] and [current]. Unchanged digits and punctuation are excluded.
 */
fun computeChangedDigitSlotIndices(
    previous: String,
    current: String,
): Set<Int> {
    if (previous == current) return emptySet()
    val prevByRight = computeRollingCharacterSlots(previous).associateBy { it.indexFromRight }
    val currSlots = computeRollingCharacterSlots(current)
    val changed = LinkedHashSet<Int>()
    for (slot in currSlots) {
        if (!slot.isAnimatableDigit) continue
        val prior = prevByRight[slot.indexFromRight]
        if (prior == null || !prior.isAnimatableDigit || prior.char != slot.char) {
            changed.add(slot.indexFromRight)
        }
    }
    return changed
}

private fun hasTrailingSecondsSuffix(text: String): Boolean {
    if (text.length < 5) return false
    val n = text.length
    return text[n - 3] == ':' && text[n - 2] in '0'..'9' && text[n - 1] in '0'..'9'
}

/**
 * Zero-subcomposition, leaf-isolated tabular numeric readout for ticking timers & KPI metrics.
 *
 * - Reads [textProvider] strictly inside this leaf so 1Hz ticks never recompose parent screens.
 * - Eliminates `BoxWithConstraints` subcomposition and per-character `AnimatedContent` scopes
 *   on ticking clocks for rock-solid zero-jank frame times on mid-range hardware.
 * - Enforces `fontFeatureSettings = "tnum, lnum"` so digits stay locked on a fixed advance width.
 * - Supports dimmed trailing `:SS` hierarchy ([dimTrailingSeconds]) via lightweight
 *   [buildAnnotatedString] without allocating intermediate substrings.
 * - Uses native Compose [TextAutoSize.StepBased] ONLY when [autoSizeMinFontSize] is specified,
 *   scaling line height proportionally in `em` units so `100:00:00` or `1.3x` font scale never clips.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun RollingTabularText(
    textProvider: () -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.todayHeroTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    rollUpOnIncrease: Boolean = true,
    dimTrailingSeconds: Boolean = false,
    secondsAlpha: Float = 0.48f,
    autoSizeMinFontSize: TextUnit? = null,
) {
    val autoSize = remember(autoSizeMinFontSize, style.fontSize) {
        if (
            autoSizeMinFontSize != null &&
            autoSizeMinFontSize.isSpecified &&
            style.fontSize.isSpecified
        ) {
            val maxSp = style.fontSize.value
            val minSp = autoSizeMinFontSize.value.coerceIn(1f, maxSp)
            TextAutoSize.StepBased(
                minFontSize = minSp.sp,
                maxFontSize = maxSp.sp,
                stepSize = 1.sp,
            )
        } else {
            null
        }
    }

    val effectiveStyle = remember(style, autoSize) {
        val withTabular = if (style.fontFeatureSettings?.contains("tnum") == true) {
            style
        } else {
            style.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE)
        }
        if (
            autoSize != null &&
            withTabular.fontSize.isSpecified &&
            withTabular.lineHeight.isSpecified
        ) {
            val lineHeightEm = (withTabular.lineHeight.value / withTabular.fontSize.value)
                .coerceAtLeast(1.0f)
            withTabular.copy(lineHeight = lineHeightEm.em)
        } else {
            withTabular
        }
    }

    val currentText = textProvider()
    val shouldDimSeconds = dimTrailingSeconds && hasTrailingSecondsSuffix(currentText)

    if (shouldDimSeconds) {
        val clampedSecondsAlpha = secondsAlpha.coerceIn(0.15f, 1f)
        val dimmedColor = color.copy(alpha = color.alpha * clampedSecondsAlpha)
        val annotated = remember(currentText, dimmedColor) {
            val splitAt = currentText.length - 3
            buildAnnotatedString {
                append(currentText, 0, splitAt)
                withStyle(SpanStyle(color = dimmedColor)) {
                    append(currentText, splitAt, currentText.length)
                }
            }
        }
        if (autoSize != null) {
            BasicText(
                text = annotated,
                modifier = modifier,
                style = effectiveStyle,
                color = ColorProducer { color },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                autoSize = autoSize,
            )
        } else {
            Text(
                text = annotated,
                modifier = modifier,
                style = effectiveStyle,
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    } else if (autoSize != null) {
        BasicText(
            text = currentText,
            modifier = modifier,
            style = effectiveStyle,
            color = ColorProducer { color },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            autoSize = autoSize,
        )
    } else {
        Text(
            text = currentText,
            modifier = modifier,
            style = effectiveStyle,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

/**
 * Leaf-isolated 1Hz tabular timer readout wrapping [RollingTabularText] + [formatElapsedMillis].
 *
 * Reads [elapsedMsProvider] strictly inside this leaf so parent screens never recompose at 1Hz.
 */
@Composable
fun LiveRollingTimerText(
    elapsedMsProvider: () -> Long,
    modifier: Modifier = Modifier,
    style: TextStyle = StudyTrackerThemeTokens.typography.todayHeroTimer,
    color: Color = StudyTrackerThemeTokens.palette.inkPrimary,
    showSeconds: Boolean = true,
    alwaysShowHours: Boolean = true,
    rollUpOnIncrease: Boolean = true,
    dimTrailingSeconds: Boolean = false,
    secondsAlpha: Float = 0.48f,
    autoSizeMinFontSize: TextUnit? = null,
) {
    RollingTabularText(
        textProvider = {
            formatElapsedMillis(
                elapsedMs = elapsedMsProvider(),
                showSeconds = showSeconds,
                alwaysShowHours = alwaysShowHours,
            )
        },
        modifier = modifier,
        style = style,
        color = color,
        rollUpOnIncrease = rollUpOnIncrease,
        dimTrailingSeconds = dimTrailingSeconds,
        secondsAlpha = secondsAlpha,
        autoSizeMinFontSize = autoSizeMinFontSize,
    )
}
