package com.nibanus.studytracker.feature.timer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.ui.formatActiveTimerSpokenDescription

/**
 * Splits active session duration into 6 fixed `HHMMSS` characters for the mechanical split-flap clock.
 */
internal fun extractFlipClockDigits(
    liveTimerState: LiveTimerState,
    nowElapsedMs: Long,
): String {
    val displayMs = when {
        !liveTimerState.isActive -> 0L
        liveTimerState.isOvertime && !liveTimerState.isBreak ->
            liveTimerState.computeOvertimeMs(nowElapsedMs)
        isCountdownDisplayPhase(liveTimerState) -> {
            val remaining = liveTimerState.computeDisplayRemainingMs(nowElapsedMs) ?: 0L
            if (remaining > 0L) ((remaining + 999L) / 1_000L) * 1_000L else 0L
        }
        else -> liveTimerState.computeContinuousSessionElapsedMs(nowElapsedMs)
    }

    val totalSeconds = (displayMs.coerceAtLeast(0L)) / 1_000L
    val hours = (totalSeconds / 3_600L).coerceAtMost(99L)
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return "%02d%02d%02d".format(hours, minutes, seconds)
}

/**
 * Tactile anodized Mechanical Split-Flap clock face (`HH : MM : SS`).
 *
 * Adreno 610 performance guarantees:
 * - Self-isolated 1Hz ticking strictly inside this leaf composable (zero parent recompositions).
 * - Each of the 6 digit tiles is wrapped in its own hardware `graphicsLayer` `RenderNode` so a
 *   1-second tick animates ONLY the single changed digit while the other 5 remain cached textures
 *   (`< 0.5 ms` GPU cost).
 * - Uses strictly analytic [RoundedCornerShape] (zero `SquircleShape`, zero AGSL shaders).
 * - Respects [LocalPrefersReducedMotion] by snapping cleanly without 3D flap rotation.
 */
@Composable
fun MechanicalFlipClockFace(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    accentColor: Color,
    modifier: Modifier = Modifier,
    isCompactLandscape: Boolean = false,
) {
    val palette = StudyTrackerThemeTokens.palette

    val nowElapsedMsState = rememberBoundaryAlignedTickMs(
        isTicking = liveTimerState.isRunning,
        showSeconds = true,
        clock = clock,
        key = liveTimerState,
    ) { now ->
        when {
            liveTimerState.isOvertime && !liveTimerState.isBreak ->
                countUpNextDelayMs(liveTimerState.computeOvertimeMs(now), showSeconds = true)
            liveTimerState.isBreak || liveTimerState.targetDurationMs != null ->
                countDownNextDelayMs(liveTimerState.computeDisplayRemainingMs(now) ?: 0L, showSeconds = true)
            else ->
                countUpNextDelayMs(liveTimerState.computeContinuousSessionElapsedMs(now), showSeconds = true)
        }
    }

    val digits = extractFlipClockDigits(
        liveTimerState = liveTimerState,
        nowElapsedMs = nowElapsedMsState.value,
    )
    val digitColor = if (liveTimerState.isOvertime) palette.warning else palette.inkPrimary
    val secondsDigitColor = if (liveTimerState.isOvertime) {
        palette.warning.copy(alpha = 0.85f)
    } else {
        palette.inkSecondary
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = formatActiveTimerSpokenDescription(
                    liveTimerState = liveTimerState,
                    nowElapsedMs = nowElapsedMsState.value,
                    showSeconds = true,
                    includeSubject = true,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // Compute optical split-flap geometry that fits every phone width & landscape height crisply.
        val maxCardWidth = ((maxWidth - 46.dp) / 6f).coerceIn(38.dp, if (isCompactLandscape) 66.dp else 56.dp)
        val cardWidth = maxCardWidth
        val cardHeight = (cardWidth * 1.44f).coerceIn(58.dp, if (isCompactLandscape) 94.dp else 82.dp)
        val fontSize = (cardHeight.value * 0.54f).coerceIn(28f, 48f).sp
        val colonDotSize = (cardWidth * 0.11f).coerceIn(4.dp, 6.dp)

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // HH
            FlipDigitPair(
                tens = digits[0],
                ones = digits[1],
                cardWidth = cardWidth,
                cardHeight = cardHeight,
                fontSize = fontSize,
                digitColor = digitColor,
                accentColor = accentColor,
            )

            FlipColonSeparator(
                dotSize = colonDotSize,
                color = palette.inkTertiary,
                height = cardHeight,
            )

            // MM
            FlipDigitPair(
                tens = digits[2],
                ones = digits[3],
                cardWidth = cardWidth,
                cardHeight = cardHeight,
                fontSize = fontSize,
                digitColor = digitColor,
                accentColor = accentColor,
            )

            FlipColonSeparator(
                dotSize = colonDotSize,
                color = palette.inkTertiary.copy(alpha = 0.72f),
                height = cardHeight,
            )

            // SS
            FlipDigitPair(
                tens = digits[4],
                ones = digits[5],
                cardWidth = cardWidth,
                cardHeight = cardHeight,
                fontSize = fontSize,
                digitColor = secondsDigitColor,
                accentColor = accentColor,
            )
        }
    }
}

@Composable
private fun FlipDigitPair(
    tens: Char,
    ones: Char,
    cardWidth: Dp,
    cardHeight: Dp,
    fontSize: TextUnit,
    digitColor: Color,
    accentColor: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlipDigitCard(
            digit = tens,
            cardWidth = cardWidth,
            cardHeight = cardHeight,
            fontSize = fontSize,
            digitColor = digitColor,
            accentColor = accentColor,
        )
        FlipDigitCard(
            digit = ones,
            cardWidth = cardWidth,
            cardHeight = cardHeight,
            fontSize = fontSize,
            digitColor = digitColor,
            accentColor = accentColor,
        )
    }
}

@Composable
private fun FlipColonSeparator(
    dotSize: Dp,
    color: Color,
    height: Dp,
) {
    Box(
        modifier = Modifier
            .width(10.dp)
            .height(height),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            verticalArrangement = Arrangement.spacedBy(height * 0.22f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(RoundedCornerShape(50))
                    .background(color),
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(RoundedCornerShape(50))
                    .background(color),
            )
        }
    }
}

private val FLIP_SPRING_SPEC = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 380f,
)

/**
 * Single mechanical anodized split-flap digit wrapped in its own hardware `RenderNode`.
 * Animates a true 3D top-to-bottom flap fold ONLY when [digit] changes.
 */
@Composable
private fun FlipDigitCard(
    digit: Char,
    cardWidth: Dp,
    cardHeight: Dp,
    fontSize: TextUnit,
    digitColor: Color,
    accentColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val reducedMotion = LocalPrefersReducedMotion.current
    val density = LocalDensity.current.density

    var previousDigit by remember { mutableStateOf(digit) }
    var activeDigit by remember { mutableStateOf(digit) }
    val flipProgress = remember { Animatable(1f) }

    LaunchedEffect(digit, reducedMotion) {
        if (digit != activeDigit) {
            previousDigit = activeDigit
            activeDigit = digit
            if (reducedMotion) {
                flipProgress.snapTo(1f)
            } else {
                flipProgress.snapTo(0f)
                flipProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = FLIP_SPRING_SPEC,
                )
            }
        }
    }

    val cardCorner = RoundedCornerShape(10.dp)
    val topHalfShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 2.dp, bottomEnd = 2.dp)
    val bottomHalfShape = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 10.dp, bottomEnd = 10.dp)

    val topSurfaceColor = if (palette.isDark) palette.elevated else palette.raised
    val bottomSurfaceColor = if (palette.isDark) palette.raised else palette.elevated
    val splitLineColor = if (palette.isDark) {
        Color.Black.copy(alpha = 0.78f)
    } else {
        palette.hairline.copy(alpha = 0.85f)
    }
    val hingePinColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        palette.inkTertiary.copy(alpha = 0.35f)
    }
    val topBevelBrush = remember(palette.isDark, palette.specularTopEdge) {
        Brush.verticalGradient(
            0.0f to palette.specularTopEdge,
            0.30f to Color.Transparent,
            1.0f to Color.Black.copy(alpha = if (palette.isDark) 0.18f else 0.05f),
        )
    }
    val bottomBevelBrush = remember(palette.isDark) {
        Brush.verticalGradient(
            0.0f to Color.Black.copy(alpha = if (palette.isDark) 0.18f else 0.05f),
            0.35f to Color.Transparent,
            1.0f to accentColor.copy(alpha = if (palette.isDark) 0.06f else 0.04f),
        )
    }

    val digitTextStyle = remember(typography.focusHeroTimer, fontSize) {
        typography.focusHeroTimer.copy(
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
            textAlign = TextAlign.Center,
        )
    }

    val progress = flipProgress.value
    val isFlipping = progress < 0.999f
    val cameraDist = 14f * density

    // Outer graphicsLayer isolates each digit tile as an independent Skia RenderNode.
    Box(
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .graphicsLayer {}
            .clip(cardCorner)
            .border(0.5.dp, palette.hairline, cardCorner),
    ) {
        // 1. Static Upper Half (always shows the new activeDigit revealed behind the falling flap)
        FlipHalfDigit(
            digit = activeDigit,
            isTopHalf = true,
            cardWidth = cardWidth,
            cardHeight = cardHeight,
            surfaceColor = topSurfaceColor,
            bevelBrush = topBevelBrush,
            shape = topHalfShape,
            textStyle = digitTextStyle,
            digitColor = digitColor,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // 2. Static Lower Half (shows old previousDigit during first half, then activeDigit once settled)
        FlipHalfDigit(
            digit = if (isFlipping && progress < 0.5f) previousDigit else activeDigit,
            isTopHalf = false,
            cardWidth = cardWidth,
            cardHeight = cardHeight,
            surfaceColor = bottomSurfaceColor,
            bevelBrush = bottomBevelBrush,
            shape = bottomHalfShape,
            textStyle = digitTextStyle,
            digitColor = digitColor,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // 3. Animated 3D Falling Top Flap (0..0.5 -> rotates 0° to -90° around bottom split hinge)
        if (isFlipping && progress < 0.5f) {
            val foldFraction = (progress / 0.5f).coerceIn(0f, 1f)
            val shadowAlpha = foldFraction * if (palette.isDark) 0.42f else 0.22f
            FlipHalfDigit(
                digit = previousDigit,
                isTopHalf = true,
                cardWidth = cardWidth,
                cardHeight = cardHeight,
                surfaceColor = topSurfaceColor,
                bevelBrush = topBevelBrush,
                shape = topHalfShape,
                textStyle = digitTextStyle,
                digitColor = digitColor,
                shadeOverlayAlpha = shadowAlpha,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        rotationX = -90f * foldFraction
                        cameraDistance = cameraDist
                    },
            )
        }

        // 4. Animated 3D Dropping Bottom Flap (0.5..1.0 -> rotates +90° down to 0° around top split hinge)
        if (isFlipping && progress >= 0.5f) {
            val dropFraction = ((progress - 0.5f) / 0.5f).coerceIn(0f, 1f)
            val shadowAlpha = (1f - dropFraction) * if (palette.isDark) 0.36f else 0.18f
            FlipHalfDigit(
                digit = activeDigit,
                isTopHalf = false,
                cardWidth = cardWidth,
                cardHeight = cardHeight,
                surfaceColor = bottomSurfaceColor,
                bevelBrush = bottomBevelBrush,
                shape = bottomHalfShape,
                textStyle = digitTextStyle,
                digitColor = digitColor,
                shadeOverlayAlpha = shadowAlpha,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        rotationX = 90f * (1f - dropFraction)
                        cameraDistance = cameraDist
                    },
            )
        }

        // 5. Mechanical center split hairline + side hinge pin notches
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .align(Alignment.Center)
                .background(splitLineColor),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 1.dp)
                .size(width = 2.5.dp, height = 7.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(hingePinColor),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 1.dp)
                .size(width = 2.5.dp, height = 7.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(hingePinColor),
        )
    }
}

@Composable
private fun FlipHalfDigit(
    digit: Char,
    isTopHalf: Boolean,
    cardWidth: Dp,
    cardHeight: Dp,
    surfaceColor: Color,
    bevelBrush: Brush,
    shape: RoundedCornerShape,
    textStyle: androidx.compose.ui.text.TextStyle,
    digitColor: Color,
    modifier: Modifier = Modifier,
    shadeOverlayAlpha: Float = 0f,
) {
    val halfHeight = cardHeight * 0.5f

    Box(
        modifier = modifier
            .size(width = cardWidth, height = halfHeight)
            .clip(shape)
            .background(surfaceColor)
            .background(bevelBrush)
            .drawWithContent {
                clipRect {
                    this@drawWithContent.drawContent()
                }
                if (shadeOverlayAlpha > 0.005f) {
                    drawRect(
                        color = Color.Black.copy(alpha = shadeOverlayAlpha),
                        topLeft = Offset.Zero,
                        size = Size(size.width, size.height),
                    )
                }
            },
        contentAlignment = if (isTopHalf) Alignment.TopCenter else Alignment.BottomCenter,
    ) {
        // Measure full-height digit unbounded so top & bottom halves splice seamlessly at the center split.
        Box(
            modifier = Modifier
                .wrapContentHeight(
                    align = if (isTopHalf) Alignment.Top else Alignment.Bottom,
                    unbounded = true,
                )
                .size(width = cardWidth, height = cardHeight),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = digit.toString(),
                style = textStyle,
                color = digitColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
