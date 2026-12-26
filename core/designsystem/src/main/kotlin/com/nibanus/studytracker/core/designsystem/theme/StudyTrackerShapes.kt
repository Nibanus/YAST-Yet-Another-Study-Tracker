package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Minimum permitted corner radius scale factor matching `ThemeSpecV1` guardrails. */
const val MIN_CORNER_RADIUS_SCALE: Float = 0.5f

/** Maximum permitted corner radius scale factor matching `ThemeSpecV1` guardrails. */
const val MAX_CORNER_RADIUS_SCALE: Float = 1.5f

private const val CORNER_SMOOTHING_HIGH: Int = 80
private const val CORNER_SMOOTHING_MEDIUM: Int = 67
private const val CORNER_SMOOTHING_SMALL: Int = 55

/**
 * Geometric corner personality profiles for Yet Another Study Tracker (YAST).
 *
 * Kept self-contained inside `:core:designsystem` so `:app`'s `ThemeResolver` can map
 * persisted `ThemeSpecV1.geometry.cornerProfile` cleanly without module cycles.
 */
@Immutable
enum class StudyTrackerCornerStyle(
    val scaleMultiplier: Float,
    val cardSmoothing: Int,
    val controlSmoothing: Int,
) {
    /** Organic pebble-calm rounded feel (`1.30x` radii). */
    SOFT_SQUIRCLE(
        scaleMultiplier = 1.30f,
        cardSmoothing = CORNER_SMOOTHING_HIGH,
        controlSmoothing = CORNER_SMOOTHING_HIGH,
    ),

    /** Default Apple-proportioned analytic rounded balance (`1.0x` radii). */
    BALANCED_SQUIRCLE(
        scaleMultiplier = 1.0f,
        cardSmoothing = CORNER_SMOOTHING_HIGH,
        controlSmoothing = CORNER_SMOOTHING_MEDIUM,
    ),

    /** Swiss / Braun industrial instrument crispness (`0.55x` radii). */
    CRISP(
        scaleMultiplier = 0.55f,
        cardSmoothing = CORNER_SMOOTHING_SMALL,
        controlSmoothing = CORNER_SMOOTHING_SMALL,
    ),
}

/**
 * Spatial density profiles controlling vertical breathing room while preserving
 * `>= 48.dp` accessible tap targets across every interactive control.
 */
@Immutable
enum class StudyTrackerDensity(
    val spacingScale: Float,
    val rowHeightDp: Float,
) {
    /** Dense analyst layout (`0.82x` spacing, `56.dp` subject row height). */
    COMPACT(spacingScale = 0.82f, rowHeightDp = 56f),

    /** Generous flagship default (`1.00x` spacing, `68.dp` subject row height). */
    COMFORTABLE(spacingScale = 1.00f, rowHeightDp = 68f),

    /** Serene spacious rhythm (`1.18x` spacing, `76.dp` subject row height). */
    SPACIOUS(spacingScale = 1.18f, rowHeightDp = 76f),
}

/**
 * Hardware-accelerated analytic [RoundedCornerShape] scale (`Outline.Rounded`) across every
 * surface slot in Yet Another Study Tracker (YAST).
 *
 * Uses native Skia OpenGL analytic rounded-rectangle outlines rather than generic Bezier `Path`
 * outlines (`Outline.Generic`), completely eliminating MSAA stencil clip attachments and software
 * shadow fallbacks while preserving refined Apple-proportioned corner radii.
 */
@Immutable
data class StudyTrackerShapes(
    val cornerStyle: StudyTrackerCornerStyle,
    val radiusScale: Float,
    val continuousCorners: Boolean,
    val tileCornerDp: Dp,
    val blockCornerDp: Dp,
    val chipCornerDp: Dp,
    val controlCornerDp: Dp,
    val cardCornerDp: Dp,
    val sheetCornerDp: Dp,
    val capsuleCornerDp: Dp,
    val dockCornerDp: Dp,
    /** Timeline heatmap cells and micro tiles (`6.dp` balanced). */
    val tile: CornerBasedShape,
    /** Continuous timeline study blocks and chart bars (`10.dp` balanced). */
    val block: CornerBasedShape,
    /** Filter chips, D-Day badges, and compact status pills (`12.dp` balanced). */
    val chip: CornerBasedShape,
    /** Buttons, pill sliders, text inputs, and wheel highlight frames (`14.dp` balanced). */
    val control: CornerBasedShape,
    /** Level-1 grouped cards and Insights bento containers (`22.dp` balanced). */
    val card: CornerBasedShape,
    /** Modal bottom sheets with top-only analytic rounded corners (`28.dp` balanced). */
    val sheet: CornerBasedShape,
    /** Full capsule / stadium pill controls (`CircleShape`). */
    val pill: CornerBasedShape,
    /** Floating Living Chronometer Capsule (`28.dp` balanced). */
    val capsule: CornerBasedShape,
    /** Floating Bottom Navigation Bar / Rail Dock (`28.dp` balanced). */
    val dock: CornerBasedShape,
) {
    /**
     * Maps the analytic shape scale cleanly into Material 3's [Shapes] hierarchy so stock
     * Material components (sheets, menus, buttons) inherit the exact same hardware-fast radii.
     */
    fun toMaterial3Shapes(): Shapes = Shapes(
        extraSmall = tile,
        small = chip,
        medium = control,
        large = card,
        extraLarge = sheet,
    )

    companion object {
        private const val BASE_TILE_DP = 6f
        private const val BASE_BLOCK_DP = 10f
        private const val BASE_CHIP_DP = 12f
        private const val BASE_CONTROL_DP = 14f
        private const val BASE_CARD_DP = 22f
        private const val BASE_SHEET_DP = 28f
        private const val BASE_CAPSULE_DP = 28f
        private const val BASE_DOCK_DP = 28f

        /**
         * Deterministically builds a complete [StudyTrackerShapes] scale from [cornerStyle],
         * optional [radiusScale] (`[0.5f, 1.5f]`), and [continuousCorners].
         */
        fun forStyle(
            cornerStyle: StudyTrackerCornerStyle = StudyTrackerCornerStyle.BALANCED_SQUIRCLE,
            radiusScale: Float = 1.0f,
            continuousCorners: Boolean = true,
        ): StudyTrackerShapes {
            val safeScale = if (radiusScale.isNaN()) {
                1.0f
            } else {
                radiusScale.coerceIn(MIN_CORNER_RADIUS_SCALE, MAX_CORNER_RADIUS_SCALE)
            }
            val factor = cornerStyle.scaleMultiplier * safeScale

            val tileDp = (BASE_TILE_DP * factor).coerceIn(2f, 16f).dp
            val blockDp = (BASE_BLOCK_DP * factor).coerceIn(3f, 18f).dp
            val chipDp = (BASE_CHIP_DP * factor).coerceIn(4f, 20f).dp
            val controlDp = (BASE_CONTROL_DP * factor).coerceIn(6f, 24f).dp
            val cardDp = (BASE_CARD_DP * factor).coerceIn(8f, 34f).dp
            val sheetDp = (BASE_SHEET_DP * factor).coerceIn(12f, 40f).dp
            val capsuleDp = (BASE_CAPSULE_DP * factor).coerceIn(14f, 40f).dp
            val dockDp = (BASE_DOCK_DP * factor).coerceIn(14f, 40f).dp

            return StudyTrackerShapes(
                cornerStyle = cornerStyle,
                radiusScale = safeScale,
                continuousCorners = continuousCorners,
                tileCornerDp = tileDp,
                blockCornerDp = blockDp,
                chipCornerDp = chipDp,
                controlCornerDp = controlDp,
                cardCornerDp = cardDp,
                sheetCornerDp = sheetDp,
                capsuleCornerDp = capsuleDp,
                dockCornerDp = dockDp,
                tile = RoundedCornerShape(size = tileDp),
                block = RoundedCornerShape(size = blockDp),
                chip = RoundedCornerShape(size = chipDp),
                control = RoundedCornerShape(size = controlDp),
                card = RoundedCornerShape(size = cardDp),
                sheet = RoundedCornerShape(
                    topStart = sheetDp,
                    topEnd = sheetDp,
                    bottomStart = 0.dp,
                    bottomEnd = 0.dp,
                ),
                pill = CircleShape,
                capsule = RoundedCornerShape(size = capsuleDp),
                dock = RoundedCornerShape(size = dockDp),
            )
        }
    }
}

val DefaultStudyTrackerShapes: StudyTrackerShapes = StudyTrackerShapes.forStyle()

val LocalStudyTrackerShapes = staticCompositionLocalOf { DefaultStudyTrackerShapes }

private fun resolveAnalyticCornerRadius(
    size: Size,
    topLeftCornerPx: Float,
    topRightCornerPx: Float,
    bottomLeftCornerPx: Float,
    bottomRightCornerPx: Float,
): CornerRadius {
    val maxCorner = minOf(size.width, size.height) * 0.5f
    if (maxCorner <= 0f) return CornerRadius.Zero
    val raw = maxOf(
        if (topLeftCornerPx.isFinite()) topLeftCornerPx else 0f,
        if (topRightCornerPx.isFinite()) topRightCornerPx else 0f,
        if (bottomLeftCornerPx.isFinite()) bottomLeftCornerPx else 0f,
        if (bottomRightCornerPx.isFinite()) bottomRightCornerPx else 0f,
    ).coerceIn(0f, maxCorner)
    return if (raw <= 0f) CornerRadius.Zero else CornerRadius(raw, raw)
}

/**
 * Hardware-fast analytic Canvas helper drawing a rounded rectangle via [DrawScope.drawRoundRect]
 * with solid [Color] fill for Timeline blocks, Insights chart columns, and heatmap cells.
 *
 * Emits zero per-frame Bezier `Path` allocations and zero MSAA stencil clip masks on Skia OpenGL.
 */
@Suppress("UNUSED_PARAMETER")
fun DrawScope.drawStudySquircle(
    color: Color,
    topLeft: Offset = Offset.Zero,
    size: Size = this.size,
    topLeftCornerPx: Float = 0f,
    topRightCornerPx: Float = topLeftCornerPx,
    bottomLeftCornerPx: Float = topLeftCornerPx,
    bottomRightCornerPx: Float = topLeftCornerPx,
    smoothing: Int = CORNER_SMOOTHING_MEDIUM,
    style: DrawStyle = Fill,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val cornerRadius = resolveAnalyticCornerRadius(
        size = size,
        topLeftCornerPx = topLeftCornerPx,
        topRightCornerPx = topRightCornerPx,
        bottomLeftCornerPx = bottomLeftCornerPx,
        bottomRightCornerPx = bottomRightCornerPx,
    )
    drawRoundRect(
        color = color,
        topLeft = topLeft,
        size = size,
        cornerRadius = cornerRadius,
        style = style,
        alpha = alpha,
        colorFilter = colorFilter,
        blendMode = blendMode,
    )
}

/**
 * Hardware-fast analytic Canvas helper drawing a rounded rectangle via [DrawScope.drawRoundRect]
 * with a [Brush] fill for porcelain Timeline blocks, specular chart bars, and gradient surfaces.
 *
 * Emits zero per-frame Bezier `Path` allocations and zero MSAA stencil clip masks on Skia OpenGL.
 */
@Suppress("UNUSED_PARAMETER")
fun DrawScope.drawStudySquircle(
    brush: Brush,
    topLeft: Offset = Offset.Zero,
    size: Size = this.size,
    topLeftCornerPx: Float = 0f,
    topRightCornerPx: Float = topLeftCornerPx,
    bottomLeftCornerPx: Float = topLeftCornerPx,
    bottomRightCornerPx: Float = topLeftCornerPx,
    smoothing: Int = CORNER_SMOOTHING_MEDIUM,
    style: DrawStyle = Fill,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val cornerRadius = resolveAnalyticCornerRadius(
        size = size,
        topLeftCornerPx = topLeftCornerPx,
        topRightCornerPx = topRightCornerPx,
        bottomLeftCornerPx = bottomLeftCornerPx,
        bottomRightCornerPx = bottomRightCornerPx,
    )
    drawRoundRect(
        brush = brush,
        topLeft = topLeft,
        size = size,
        cornerRadius = cornerRadius,
        style = style,
        alpha = alpha,
        colorFilter = colorFilter,
        blendMode = blendMode,
    )
}
