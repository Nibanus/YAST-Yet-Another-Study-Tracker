package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import kotlin.math.roundToInt

/**
 * Immutable per-character slot descriptor used by [RollingTabularText].
 *
 * Keying slots by [indexFromRight] ensures expanding strings (e.g. `9:59` -> `10:00`
 * or `99:59:59` -> `100:00:00`) never reshuffle existing rightmost digit animations.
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

private val RollingDigitSpring = spring<androidx.compose.ui.unit.IntOffset>(
    dampingRatio = 0.86f,
    stiffness = 720f,
)

/**
 * Consumer-flagship odometer-style rolling tabular numeric readout.
 *
 * - Accepts a lambda [textProvider] so 1Hz ticking state reads stay isolated inside this leaf.
 * - Enforces `fontFeatureSettings = "tnum, lnum"` on every character so digits never jitter.
 * - Animates ONLY changed numeric digits via vertical spring physics (`~160ms`), while static
 *   punctuation (`:`, `.`, `+`, `-`, `%`) renders with zero `AnimatedContent` overhead.
 * - Supports dimmed trailing `:SS` hierarchy ([dimTrailingSeconds]) to calm visual anxiety.
 * - Immediately swaps with zero animation frames when [LocalPrefersReducedMotion] is `true`.
 * - Optional [autoSizeMinFontSize] steps down font size cleanly inside narrow widths so
 *   `100:00:00` or `1.3x` accessibility font scale never clips horizontally.
 */
@Composable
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
    val reducedMotion = LocalPrefersReducedMotion.current
    val baseTabularStyle = remember(style) {
        if (style.fontFeatureSettings?.contains("tnum") == true) {
            style
        } else {
            style.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE)
        }
    }

    if (autoSizeMinFontSize != null && autoSizeMinFontSize.isSpecified && baseTabularStyle.fontSize.isSpecified) {
        val textMeasurer = rememberTextMeasurer()
        BoxWithConstraints(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            val currentText = textProvider()
            val maxWidthPx = constraints.maxWidth
            val fittedStyle = remember(
                currentText.length,
                maxWidthPx,
                baseTabularStyle,
                autoSizeMinFontSize,
            ) {
                resolveAutoSizedTextStyle(
                    sampleText = currentText,
                    baseStyle = baseTabularStyle,
                    minFontSize = autoSizeMinFontSize,
                    maxWidthPx = maxWidthPx,
                    textMeasurer = textMeasurer,
                )
            }
            RollingTabularTextContent(
                text = currentText,
                style = fittedStyle,
                color = color,
                rollUpOnIncrease = rollUpOnIncrease,
                dimTrailingSeconds = dimTrailingSeconds,
                secondsAlpha = secondsAlpha,
                reducedMotion = reducedMotion,
                modifier = Modifier,
            )
        }
    } else {
        val currentText = textProvider()
        RollingTabularTextContent(
            text = currentText,
            style = baseTabularStyle,
            color = color,
            rollUpOnIncrease = rollUpOnIncrease,
            dimTrailingSeconds = dimTrailingSeconds,
            secondsAlpha = secondsAlpha,
            reducedMotion = reducedMotion,
            modifier = modifier,
        )
    }
}

@Composable
private fun RollingTabularTextContent(
    text: String,
    style: TextStyle,
    color: Color,
    rollUpOnIncrease: Boolean,
    dimTrailingSeconds: Boolean,
    secondsAlpha: Float,
    reducedMotion: Boolean,
    modifier: Modifier,
) {
    val clampedSecondsAlpha = secondsAlpha.coerceIn(0.15f, 1f)
    val dimmedColor = color.copy(alpha = color.alpha * clampedSecondsAlpha)

    if (reducedMotion) {
        val annotated = remember(text, dimTrailingSeconds, color, dimmedColor) {
            buildAnnotatedString {
                if (dimTrailingSeconds && hasTrailingSecondsSuffix(text)) {
                    val splitAt = text.length - 3
                    append(text.substring(0, splitAt))
                    withStyle(SpanStyle(color = dimmedColor)) {
                        append(text.substring(splitAt))
                    }
                } else {
                    append(text)
                }
            }
        }
        Text(
            text = annotated,
            modifier = modifier,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
        return
    }

    val slots = computeRollingCharacterSlots(
        text = text,
        dimTrailingSeconds = dimTrailingSeconds,
    )

    Row(
        modifier = modifier
            .clipToBounds()
            .semantics(mergeDescendants = true) {
                contentDescription = text
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        for (slot in slots) {
            val slotColor = if (slot.isDimmedSecond) dimmedColor else color
            key(slot.indexFromRight) {
                if (!slot.isAnimatableDigit) {
                    Text(
                        text = slot.char.toString(),
                        style = style,
                        color = slotColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                } else {
                    AnimatedContent(
                        targetState = slot.char,
                        transitionSpec = {
                            val enterFraction = if (rollUpOnIncrease) 0.65f else -0.65f
                            val exitFraction = if (rollUpOnIncrease) -0.65f else 0.65f
                            (slideInVertically(
                                animationSpec = RollingDigitSpring,
                                initialOffsetY = { (it * enterFraction).roundToInt() },
                            ) + fadeIn(animationSpec = tween(durationMillis = 90)))
                                .togetherWith(
                                    slideOutVertically(
                                        animationSpec = RollingDigitSpring,
                                        targetOffsetY = { (it * exitFraction).roundToInt() },
                                    ) + fadeOut(animationSpec = tween(durationMillis = 70)),
                                )
                                .using(SizeTransform(clip = false))
                        },
                        label = "rollingDigit_${slot.indexFromRight}",
                    ) { digit ->
                        Text(
                            text = digit.toString(),
                            style = style,
                            color = slotColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

private fun resolveAutoSizedTextStyle(
    sampleText: String,
    baseStyle: TextStyle,
    minFontSize: TextUnit,
    maxWidthPx: Int,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
): TextStyle {
    if (sampleText.isEmpty() || maxWidthPx <= 0 || maxWidthPx == Constraints.Infinity) return baseStyle
    val maxSp = baseStyle.fontSize.value
    val minSp = minFontSize.value.coerceAtMost(maxSp)
    if (maxSp <= minSp) return baseStyle

    // Replace digits with '8' (widest tabular glyph) so layout stays rock-steady as seconds tick.
    val probe = sampleText.map { if (it in '0'..'9') '8' else it }.joinToString("")
    var candidateSp = maxSp
    while (candidateSp > minSp) {
        val ratio = candidateSp / maxSp
        val candidateLineHeight = if (baseStyle.lineHeight.isSpecified) {
            (baseStyle.lineHeight.value * ratio).sp
        } else {
            TextUnit.Unspecified
        }
        val candidate = baseStyle.copy(
            fontSize = candidateSp.sp,
            lineHeight = candidateLineHeight,
        )
        val measured = textMeasurer.measure(
            text = probe,
            style = candidate,
            maxLines = 1,
            softWrap = false,
        )
        if (measured.size.width <= maxWidthPx) {
            return candidate
        }
        candidateSp = (candidateSp - 2f).coerceAtLeast(minSp)
    }

    val minRatio = minSp / maxSp
    return baseStyle.copy(
        fontSize = minSp.sp,
        lineHeight = if (baseStyle.lineHeight.isSpecified) {
            (baseStyle.lineHeight.value * minRatio).sp
        } else {
            TextUnit.Unspecified
        },
    )
}

/**
 * Leaf-isolated 1Hz rolling timer readout wrapping [RollingTabularText] + [formatElapsedMillis].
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
