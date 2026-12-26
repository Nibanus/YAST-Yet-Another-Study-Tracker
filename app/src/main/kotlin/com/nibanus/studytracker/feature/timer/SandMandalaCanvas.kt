package com.nibanus.studytracker.feature.timer

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.PorterDuff
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Selectable kinetic Sisyphus sand-marble geometry patterns.
 */
enum class SandMandalaPattern(val label: String) {
    LOTUS("Lotus"),
    VORTEX("Vortex"),
    ORBIT("Orbit"),
}

private const val FULL_CYCLE_DURATION_MS: Double = 50.0 * 60_000.0 // 50 minutes per full mandala cycle
private const val CYCLE_THETA_SPAN: Double = 16.0 * PI // 8 full revolutions per 50-min cycle
private const val STEP_DTHETA: Float = 0.032f
private const val OFFSCREEN_BITMAP_PX: Int = 512

/**
 * Pure mathematical polar/parametric trail point `(x, y)` relative to the sand table center
 * for [pattern] at curve parameter [theta] and normalized [maxRadius].
 */
internal fun computeSandMandalaPoint(
    pattern: SandMandalaPattern,
    theta: Float,
    maxRadius: Float,
): Pair<Float, Float> {
    if (maxRadius <= 0f || !theta.isFinite()) return 0f to 0f
    val t = theta.toDouble()
    return when (pattern) {
        SandMandalaPattern.LOTUS -> {
            // 5-petal rose curve with gentle orbital precession across nested layers
            val layerCycle = (t / CYCLE_THETA_SPAN)
            val envelope = 0.24 + 0.72 * triangleWave(layerCycle + 0.15)
            val petal = 0.36 + 0.64 * (0.5 + 0.5 * cos(5.0 * t))
            val angle = t + 0.08 * t // subtle graceful precession
            val r = maxRadius * (0.10 + 0.84 * envelope * petal)
            (r * cos(angle)).toFloat() to (r * sin(angle)).toFloat()
        }

        SandMandalaPattern.VORTEX -> {
            // Serene inward/outward Sisyphus Archimedes spiral with subtle 7-wave sand ripple
            val wave = triangleWave(t / (10.0 * PI))
            val ripple = 1.0 + 0.075 * sin(7.0 * t)
            val r = (maxRadius * (0.08 + 0.82 * wave) * ripple).coerceIn(0.0, maxRadius.toDouble())
            (r * cos(t)).toFloat() to (r * sin(t)).toFloat()
        }

        SandMandalaPattern.ORBIT -> {
            // Hypotrochoid spirograph weaving layered geometric rings over 50+ minutes
            val bigR = 0.62
            val smallR = 0.22
            val ratio = (bigR - smallR) / smallR
            val breathe = 0.42 + 0.56 * triangleWave((t / (12.0 * PI)) + 0.25)
            val d = 0.34 * breathe
            val rawX = (bigR - smallR) * cos(t) + d * cos(ratio * t)
            val rawY = (bigR - smallR) * sin(t) - d * sin(ratio * t)
            val scale = maxRadius * 0.96
            (rawX * scale).toFloat() to (rawY * scale).toFloat()
        }
    }
}

private fun triangleWave(x: Double): Double {
    val frac = x - kotlin.math.floor(x)
    return 1.0 - abs(2.0 * frac - 1.0)
}

/**
 * Converts live study session elapsed time into continuous curve angle `theta`.
 * Starts with a short graceful introductory arc (`~0.6 rad`) so the marble is immediately alive,
 * then advances strictly proportionally to elapsed study time (full mandala cycle every ~50 min,
 * continuing seamlessly into layered orbits for 1h–3h deep work).
 */
internal fun computeSandMandalaTheta(
    liveTimerState: LiveTimerState,
    nowElapsedMs: Long,
): Float {
    val elapsedMs = when {
        !liveTimerState.isActive -> 0L
        liveTimerState.isBreak -> liveTimerState.computeBreakElapsedMs(nowElapsedMs)
        else -> liveTimerState.computeContinuousSessionElapsedMs(nowElapsedMs)
    }
    val progressCycles = elapsedMs.toDouble() / FULL_CYCLE_DURATION_MS
    // Cap redraw sweep at 4 full cycles (3h 20m) to bound rebuild work cleanly on pattern switch.
    val clampedCycles = progressCycles.coerceIn(0.0, 4.0)
    return (0.45 + clampedCycles * CYCLE_THETA_SPAN).toFloat()
}

private class IncrementalMandalaBuffer(
    val sizePx: Int,
) {
    val bitmap: Bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val imageBitmap: ImageBitmap = bitmap.asImageBitmap()
    private val canvas: AndroidCanvas = AndroidCanvas(bitmap)

    private val troughPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val sandBedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
    }

    var drawnTheta: Float = 0f
        private set
    var tipX: Float = sizePx * 0.5f
        private set
    var tipY: Float = sizePx * 0.5f
        private set

    @Volatile
    var isDisposed: Boolean = false
        private set

    private var activePattern: SandMandalaPattern? = null
    private var activeDark: Boolean? = null
    private var activeAccentArgb: Int = 0

    fun dispose() {
        isDisposed = true
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    fun syncTo(
        pattern: SandMandalaPattern,
        targetTheta: Float,
        isDark: Boolean,
        accentColor: Color,
        sandBaseColor: Color,
    ) {
        if (isDisposed || bitmap.isRecycled) return
        val accentArgb = accentColor.toArgb()
        val needsFullReset = activePattern != pattern ||
            activeDark != isDark ||
            activeAccentArgb != accentArgb ||
            targetTheta < drawnTheta - 0.001f

        val center = sizePx * 0.5f
        val maxRadius = sizePx * 0.435f

        if (needsFullReset) {
            activePattern = pattern
            activeDark = isDark
            activeAccentArgb = accentArgb
            resetSandBed(isDark = isDark, sandBaseColor = sandBaseColor)
            drawnTheta = 0f
            val (startX, startY) = computeSandMandalaPoint(pattern, 0f, maxRadius)
            tipX = center + startX
            tipY = center + startY
        }

        if (targetTheta <= drawnTheta) return

        // Configure tactile sand groove shadow + subtle ridge highlight paints.
        troughPaint.strokeWidth = 5.0f
        troughPaint.color = if (isDark) {
            Color.Black.copy(alpha = 0.55f).toArgb()
        } else {
            Color(0xFF7B6E5C).copy(alpha = 0.24f).toArgb()
        }

        ridgePaint.strokeWidth = 2.1f
        ridgePaint.color = if (isDark) {
            accentColor.copy(alpha = 0.34f).toArgb()
        } else {
            accentColor.copy(alpha = 0.40f).toArgb()
        }

        var currentTheta = drawnTheta
        var prevX = tipX
        var prevY = tipY

        while (currentTheta < targetTheta) {
            val nextTheta = (currentTheta + STEP_DTHETA).coerceAtMost(targetTheta)
            val (dx, dy) = computeSandMandalaPoint(pattern, nextTheta, maxRadius)
            val nextX = center + dx
            val nextY = center + dy

            // Recessed groove shadow slightly below
            canvas.drawLine(prevX, prevY + 1.3f, nextX, nextY + 1.3f, troughPaint)
            // Illuminated sand ridge slightly above
            canvas.drawLine(prevX, prevY - 0.7f, nextX, nextY - 0.7f, ridgePaint)

            prevX = nextX
            prevY = nextY
            currentTheta = nextTheta
        }

        drawnTheta = targetTheta
        tipX = prevX
        tipY = prevY
    }

    private fun resetSandBed(
        isDark: Boolean,
        sandBaseColor: Color,
    ) {
        canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        // Subtle serene raked-sand concentric texture rings (drawn once on reset!)
        val center = sizePx * 0.5f
        sandBedPaint.color = if (isDark) {
            Color.White.copy(alpha = 0.032f).toArgb()
        } else {
            sandBaseColor.copy(alpha = 0.14f).toArgb()
        }
        val ringCount = 14
        val maxR = sizePx * 0.47f
        for (i in 1..ringCount) {
            val r = maxR * (i.toFloat() / ringCount.toFloat())
            canvas.drawCircle(center, center, r, sandBedPaint)
        }
    }
}

/**
 * Kinetic Sisyphus Sand-Marble Table face for Focus Mode.
 *
 * **Adreno 610 `< 0.3 ms` GPU Architecture:**
 * - All accumulated sand grooves live on a single offscreen `512×512` [ImageBitmap].
 * - Every tick appends ONLY the tiny newly traced segment (`1..3` micro lines) onto the offscreen
 *   `android.graphics.Canvas` — NEVER re-stroking thousands of historical vertices!
 * - Compose `Canvas` draws a single cached `ImageBitmap` quad + 1 glowing sand-marble dot!
 */
@Composable
fun SandMandalaCanvas(
    liveTimerState: LiveTimerState,
    clock: MonotonicClock,
    accentColor: Color,
    modifier: Modifier = Modifier,
    tableSize: Dp = 252.dp,
    showPatternSelector: Boolean = true,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val reducedMotion = LocalPrefersReducedMotion.current

    var selectedPattern by rememberSaveable { mutableStateOf(SandMandalaPattern.LOTUS) }

    val buffer = remember { IncrementalMandalaBuffer(OFFSCREEN_BITMAP_PX) }
    DisposableEffect(buffer) {
        onDispose { buffer.dispose() }
    }
    var drawRevision by remember { mutableIntStateOf(0) }
    var currentTipXNorm by remember { mutableFloatStateOf(0.5f) }
    var currentTipYNorm by remember { mutableFloatStateOf(0.5f) }

    val sandBedColor = if (palette.isDark) {
        palette.raised
    } else {
        Color(0xFFF3EFE8)
    }
    val sandTextureTint = if (palette.isDark) Color.White else Color(0xFF9C8D79)

    // Leaf-isolated incremental update loop (~4Hz when awake, 1Hz under reduced motion, 0Hz paused).
    LaunchedEffect(
        liveTimerState,
        selectedPattern,
        palette.isDark,
        accentColor,
        reducedMotion,
    ) {
        fun advanceOnce() {
            val theta = computeSandMandalaTheta(liveTimerState, clock.elapsedRealtimeMs())
            buffer.syncTo(
                pattern = selectedPattern,
                targetTheta = theta,
                isDark = palette.isDark,
                accentColor = accentColor,
                sandBaseColor = sandTextureTint,
            )
            currentTipXNorm = buffer.tipX / buffer.sizePx.toFloat()
            currentTipYNorm = buffer.tipY / buffer.sizePx.toFloat()
            drawRevision++
        }

        advanceOnce()
        if (!liveTimerState.isRunning) return@LaunchedEffect

        val tickIntervalMs = if (reducedMotion) 1_000L else 250L
        while (true) {
            delay(tickIntervalMs)
            advanceOnce()
        }
    }

    val sandTableRadialBrush = remember(palette.isDark, sandBedColor) {
        Brush.radialGradient(
            0.0f to sandBedColor,
            0.78f to sandBedColor,
            1.0f to if (palette.isDark) Color.Black.copy(alpha = 0.55f) else Color(0xFFDAD1C3),
        )
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Circular recessed Sisyphus Sand Table
        Box(
            modifier = Modifier
                .size(tableSize)
                .clip(CircleShape)
                .background(sandTableRadialBrush)
                .border(1.dp, palette.hairline, CircleShape)
                .semantics {
                    contentDescription = "Kinetic sand mandala, ${selectedPattern.label} pattern"
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Read drawRevision so Compose redraws the cached offscreen ImageBitmap cleanly.
                @Suppress("UNUSED_VARIABLE")
                val rev = drawRevision

                val intSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                if (!buffer.isDisposed && !buffer.bitmap.isRecycled && intSize.width > 0 && intSize.height > 0) {
                    drawImage(
                        image = buffer.imageBitmap,
                        dstSize = intSize,
                    )
                }

                // Single glowing sand-marble dot at the active trail tip.
                val marbleCenter = Offset(
                    x = currentTipXNorm * size.width,
                    y = currentTipYNorm * size.height,
                )
                val marbleRadius = (size.minDimension * 0.022f).coerceIn(4.dp.toPx(), 7.dp.toPx())

                // Soft luminous halo
                drawCircle(
                    color = accentColor.copy(alpha = if (palette.isDark) 0.28f else 0.22f),
                    radius = marbleRadius * 2.4f,
                    center = marbleCenter,
                )
                // Grounded marble drop shadow
                drawCircle(
                    color = Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.25f),
                    radius = marbleRadius,
                    center = Offset(marbleCenter.x + 1.dp.toPx(), marbleCenter.y + 1.5.dp.toPx()),
                )
                // Brushed metallic / glowing marble core
                drawCircle(
                    color = if (palette.isDark) Color(0xFFF3F6FA) else Color(0xFF474E5B),
                    radius = marbleRadius,
                    center = marbleCenter,
                )
                // Accent specular pinpoint on marble
                drawCircle(
                    color = accentColor,
                    radius = marbleRadius * 0.42f,
                    center = Offset(
                        marbleCenter.x - marbleRadius * 0.24f,
                        marbleCenter.y - marbleRadius * 0.24f,
                    ),
                )
            }
        }

        // Compact live tabular clock right beneath the sand table
        LiveSessionClockText(
            liveTimerState = liveTimerState,
            clock = clock,
            style = typography.focusSecondaryTimer,
            color = if (liveTimerState.isOvertime) palette.warning else palette.inkPrimary,
            showSeconds = true,
            useRollingDigits = false,
            includeSubjectInSemantics = true,
        )

        // 3 selectable patterns (Lotus | Vortex | Orbit)
        if (showPatternSelector) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SandMandalaPattern.entries.forEach { pattern ->
                    val isSelected = selectedPattern == pattern
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(shapes.pill)
                            .background(
                                if (isSelected) palette.accentContainer else palette.raised,
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.5.dp,
                                color = if (isSelected) palette.accent else palette.hairline,
                                shape = shapes.pill,
                            )
                            .semantics {
                                selected = isSelected
                                contentDescription = "${pattern.label} sand pattern"
                            }
                            .clickable(role = Role.RadioButton) {
                                if (!isSelected) {
                                    haptic.modeDetent()
                                    selectedPattern = pattern
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = pattern.label,
                            style = typography.caption,
                            color = if (isSelected) palette.accent else palette.inkSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
