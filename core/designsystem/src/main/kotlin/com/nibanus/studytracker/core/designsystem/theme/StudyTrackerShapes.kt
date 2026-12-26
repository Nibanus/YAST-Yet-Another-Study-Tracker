package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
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
import sv.lib.squircleshape.CornerSmoothing
import sv.lib.squircleshape.SquircleShape
import sv.lib.squircleshape.drawSquircle

/** Minimum permitted corner radius scale factor matching `ThemeSpecV1` guardrails. */
const val MIN_CORNER_RADIUS_SCALE: Float = 0.5f

/** Maximum permitted corner radius scale factor matching `ThemeSpecV1` guardrails. */
const val MAX_CORNER_RADIUS_SCALE: Float = 1.5f

/**
 * Geometric corner personality profiles for Nibanus's Study Tracker.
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
    /** Organic pebble-calm superellipse feel (`1.30x` radii, `CornerSmoothing.High`). */
    SOFT_SQUIRCLE(
        scaleMultiplier = 1.30f,
        cardSmoothing = CornerSmoothing.High,
        controlSmoothing = CornerSmoothing.High,
    ),

    /** Default Apple-caliber G2 superellipse balance (`1.0x` radii, `Medium`/`High` smoothing). */
    BALANCED_SQUIRCLE(
        scaleMultiplier = 1.0f,
        cardSmoothing = CornerSmoothing.High,
        controlSmoothing = CornerSmoothing.Medium,
    ),

    /** Swiss / Braun industrial instrument crispness (`0.55x` radii, `CornerSmoothing.Small`). */
    CRISP(
        scaleMultiplier = 0.55f,
        cardSmoothing = CornerSmoothing.Small,
        controlSmoothing = CornerSmoothing.Small,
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
    /** Dense analyst layout (`0.82x` spacing, `52.dp` subject row height). */
    COMPACT(spacingScale = 0.82f, rowHeightDp = 52f),

    /** Balanced flagship default (`1.00x` spacing, `60.dp` subject row height). */
    COMFORTABLE(spacingScale = 1.00f, rowHeightDp = 60f),

    /** Serene spacious rhythm (`1.18x` spacing, `68.dp` subject row height). */
    SPACIOUS(spacingScale = 1.18f, rowHeightDp = 68f),
}

/**
 * Tokenized G2 continuous squircle shape scale backed by `com.stoyanvuchev:squircle-shape`.
 *
 * Eliminates abrupt circular-arc curvature kinks across cards, bottom sheets, chips,
 * floating chronometer capsules, navigation docks, and timeline blocks.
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
    /** Timeline heatmap cells and micro tiles (`8.dp` balanced). */
    val tile: CornerBasedShape,
    /** Continuous timeline study blocks and chart bars (`10.dp` balanced). */
    val block: CornerBasedShape,
    /** Filter chips, D-Day badges, and compact status pills (`10.dp` balanced). */
    val chip: CornerBasedShape,
    /** Buttons, pill sliders, text inputs, and wheel highlight frames (`14.dp` balanced). */
    val control: CornerBasedShape,
    /** Level-1 grouped cards and Insights bento containers (`20.dp` balanced). */
    val card: CornerBasedShape,
    /** Modal bottom sheets with top-only continuous superellipse corners (`28.dp` balanced). */
    val sheet: CornerBasedShape,
    /** Full capsule / stadium pill controls (`50%` corner radius). */
    val pill: CornerBasedShape,
    /** Floating Living Chronometer Capsule (`28.dp` balanced). */
    val capsule: CornerBasedShape,
    /** Floating Bottom Navigation Bar / Rail Dock (`32.dp` balanced). */
    val dock: CornerBasedShape,
) {
    /**
     * Maps the G2 squircle scale cleanly into Material 3's [Shapes] hierarchy so stock
     * Material components (sheets, menus, buttons) inherit the exact same corner curvature.
     */
    fun toMaterial3Shapes(): Shapes = Shapes(
        extraSmall = tile,
        small = chip,
        medium = control,
        large = card,
        extraLarge = sheet,
    )

    companion object {
        private const val BASE_TILE_DP = 8f
        private const val BASE_BLOCK_DP = 10f
        private const val BASE_CHIP_DP = 10f
        private const val BASE_CONTROL_DP = 14f
        private const val BASE_CARD_DP = 20f
        private const val BASE_SHEET_DP = 28f
        private const val BASE_CAPSULE_DP = 28f
        private const val BASE_DOCK_DP = 32f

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
            val cardSmoothing = if (continuousCorners) cornerStyle.cardSmoothing else CornerSmoothing.None
            val controlSmoothing = if (continuousCorners) cornerStyle.controlSmoothing else CornerSmoothing.None

            val tileDp = (BASE_TILE_DP * factor).coerceIn(2f, 16f).dp
            val blockDp = (BASE_BLOCK_DP * factor).coerceIn(3f, 18f).dp
            val chipDp = (BASE_CHIP_DP * factor).coerceIn(4f, 20f).dp
            val controlDp = (BASE_CONTROL_DP * factor).coerceIn(6f, 24f).dp
            val cardDp = (BASE_CARD_DP * factor).coerceIn(8f, 32f).dp
            val sheetDp = (BASE_SHEET_DP * factor).coerceIn(12f, 40f).dp
            val capsuleDp = (BASE_CAPSULE_DP * factor).coerceIn(14f, 36f).dp
            val dockDp = (BASE_DOCK_DP * factor).coerceIn(16f, 40f).dp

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
                tile = SquircleShape(radius = tileDp, smoothing = controlSmoothing),
                block = SquircleShape(radius = blockDp, smoothing = controlSmoothing),
                chip = SquircleShape(radius = chipDp, smoothing = controlSmoothing),
                control = SquircleShape(radius = controlDp, smoothing = controlSmoothing),
                card = SquircleShape(radius = cardDp, smoothing = cardSmoothing),
                sheet = SquircleShape(
                    topStart = sheetDp,
                    topEnd = sheetDp,
                    bottomStart = 0.dp,
                    bottomEnd = 0.dp,
                    smoothing = cardSmoothing,
                ),
                pill = SquircleShape(percent = 50, smoothing = controlSmoothing),
                capsule = SquircleShape(radius = capsuleDp, smoothing = cardSmoothing),
                dock = SquircleShape(radius = dockDp, smoothing = cardSmoothing),
            )
        }
    }
}

val DefaultStudyTrackerShapes: StudyTrackerShapes = StudyTrackerShapes.forStyle()

val LocalStudyTrackerShapes = staticCompositionLocalOf { DefaultStudyTrackerShapes }

/**
 * Convenience Canvas helper wrapping `squircle-shape`'s [drawSquircle] with solid [Color] fill
 * for Timeline blocks, Insights chart columns, and heatmap cells.
 */
fun DrawScope.drawStudySquircle(
    color: Color,
    topLeft: Offset = Offset.Zero,
    size: Size = this.size,
    topLeftCornerPx: Float = 0f,
    topRightCornerPx: Float = topLeftCornerPx,
    bottomLeftCornerPx: Float = topLeftCornerPx,
    bottomRightCornerPx: Float = topLeftCornerPx,
    smoothing: Int = CornerSmoothing.Medium,
    style: DrawStyle = Fill,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    if (size.width <= 0f || size.height <= 0f) return
    drawSquircle(
        color = color,
        topLeft = topLeft,
        size = size,
        topLeftCorner = topLeftCornerPx,
        topRightCorner = topRightCornerPx,
        bottomLeftCorner = bottomLeftCornerPx,
        bottomRightCorner = bottomRightCornerPx,
        smoothing = smoothing,
        style = style,
        alpha = alpha,
        colorFilter = colorFilter,
        blendMode = blendMode,
    )
}

/**
 * Convenience Canvas helper wrapping `squircle-shape`'s [drawSquircle] with a [Brush] fill
 * for porcelain Timeline blocks, specular chart bars, and gradient surfaces.
 */
fun DrawScope.drawStudySquircle(
    brush: Brush,
    topLeft: Offset = Offset.Zero,
    size: Size = this.size,
    topLeftCornerPx: Float = 0f,
    topRightCornerPx: Float = topLeftCornerPx,
    bottomLeftCornerPx: Float = topLeftCornerPx,
    bottomRightCornerPx: Float = topLeftCornerPx,
    smoothing: Int = CornerSmoothing.Medium,
    style: DrawStyle = Fill,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    if (size.width <= 0f || size.height <= 0f) return
    drawSquircle(
        brush = brush,
        topLeft = topLeft,
        size = size,
        topLeftCorner = topLeftCornerPx,
        topRightCorner = topRightCornerPx,
        bottomLeftCorner = bottomLeftCornerPx,
        bottomRightCorner = bottomRightCornerPx,
        smoothing = smoothing,
        style = style,
        alpha = alpha,
        colorFilter = colorFilter,
        blendMode = blendMode,
    )
}
