package com.nibanus.studytracker.core.designsystem.motion

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import kotlin.math.abs

/**
 * Fluid spring & easing physics tokens derived from docs/plan/03-design-system-ux.md §5.
 *
 * - Routine transitions are critically damped (`dampingRatio = 1.0f`, zero frivolous bounce).
 * - Underdamped springs (`dampingRatio < 1.0f`) are earned only by direct physical momentum
 *   (flick release, segmented detent, reorder drop).
 */
@Immutable
object StudyTrackerMotion {
    /** Touch-down acknowledgment (`1.0 -> 0.95..0.97`, ~110ms, NoBouncy). */
    val SpringPress: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1600f,
    )

    /** Tactile detent snap: segmented pill indicator, reorder drop, dial notch (~290ms). */
    val SpringDetent: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 550f,
    )

    /** Programmatic bottom sheet open/dismiss (~260ms, NoBouncy). */
    val SpringSheet: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 460f,
    )

    /** Gesture-flung bottom sheet carrying thumb velocity (~310ms). */
    val SpringSheetFlick: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 440f,
    )

    /** Programmatic Capsule <-> Active Focus Mode shared-bounds morph (~280ms, NoBouncy). */
    val SpringMorph: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 420f,
    )

    /** Gesture-released Capsule <-> Focus Mode morph carrying flick momentum (~330ms). */
    val SpringMorphFlick: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
    )

    /** Press release, chip toggle settle, hold-cancel snap-back (~140ms, NoBouncy). */
    val SpringSettle: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1200f,
    )

    /** Fast outgoing overlay, chart tooltip dismiss, snackbar exit (~130ms, NoBouncy). */
    val SpringExitFast: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1400f,
    )

    /** Crisp exponential deceleration for opacity & color tint transitions (never bouncy). */
    val DecelerateEasing: Easing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f)

    /** Reduced-motion cross-fade spec (`180ms`). */
    val ReducedMotionFadeSpec: AnimationSpec<Float> = tween(
        durationMillis = 180,
        easing = FastOutSlowInEasing,
    )

    fun <T> springPress(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1600f,
    )

    fun <T> springDetent(): SpringSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = 550f,
    )

    fun <T> springSheet(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 460f,
    )

    fun <T> springSheetFlick(): SpringSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 440f,
    )

    fun <T> springMorph(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 420f,
    )

    fun <T> springMorphFlick(): SpringSpec<T> = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
    )

    fun <T> springSettle(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1200f,
    )

    fun <T> springExitFast(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1400f,
    )
}

// Top-level token aliases for ergonomic call-site imports.
val SpringPress: SpringSpec<Float> = StudyTrackerMotion.SpringPress
val SpringDetent: SpringSpec<Float> = StudyTrackerMotion.SpringDetent
val SpringSheet: SpringSpec<Float> = StudyTrackerMotion.SpringSheet
val SpringMorph: SpringSpec<Float> = StudyTrackerMotion.SpringMorph
val SpringSettle: SpringSpec<Float> = StudyTrackerMotion.SpringSettle
val SpringExitFast: SpringSpec<Float> = StudyTrackerMotion.SpringExitFast

/**
 * Clamps any underdamped [SpringSpec] to a critically damped (`1.0f`), fast settle
 * whenever [reducedMotion] is enabled so vestibular bounce is eliminated.
 */
fun <T> SpringSpec<T>.respectingReducedMotion(reducedMotion: Boolean): SpringSpec<T> =
    if (!reducedMotion) {
        this
    } else {
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = maxOf(stiffness, 1200f),
            visibilityThreshold = visibilityThreshold,
        )
    }

/**
 * CompositionLocal carrying the effective Reduced Motion preference (system setting or app override).
 */
val LocalPrefersReducedMotion = staticCompositionLocalOf { false }

/**
 * Observes Android's `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` live.
 * Safe in Compose Previews (`LocalInspectionMode`) and automatically unregisters its observer.
 */
@Composable
fun rememberPrefersReducedMotion(): Boolean {
    if (LocalInspectionMode.current) return false

    val context = LocalContext.current
    fun readScaleZero(): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }.getOrDefault(false)

    var prefersReducedMotion by remember(context) { mutableStateOf(readScaleZero()) }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                prefersReducedMotion = readScaleZero()
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(uri, false, observer)
            true
        }.getOrDefault(false)

        onDispose {
            if (registered) {
                runCatching { resolver.unregisterContentObserver(observer) }
            }
        }
    }

    return prefersReducedMotion
}

/**
 * Progressive Apple-style rubber-band resistance when dragging past a hard boundary.
 *
 * Asymptotically approaches `±dimension` without ever crossing it, while preserving
 * exact odd symmetry (`rubberBandOffset(-d) == -rubberBandOffset(d)`).
 *
 * @param distance Raw signed overshoot distance past the boundary (px).
 * @param dimension Characteristic resistance length along the drag axis (px). Must be `> 0`.
 * @param constant Initial resistance factor (`0.55f` default). Must be `> 0`.
 */
fun rubberBandOffset(
    distance: Float,
    dimension: Float,
    constant: Float = 0.55f,
): Float {
    if (distance == 0f || dimension <= 0f || constant <= 0f) return 0f
    return (distance * dimension * constant) / (dimension + constant * abs(distance))
}

/**
 * Apple Fluid Interfaces exponential momentum projection.
 *
 * Returns the projected signed displacement (in pixels) from the release point so
 * sheets and the Living Chronometer Capsule commit toward where a flick is headed.
 *
 * @param velocityPxPerSec Gesture release velocity in pixels per second.
 * @param decelRate Per-millisecond deceleration rate in `(0, 1)`.
 *   Use `0.998f` for bottom sheets & full-screen morphs, `0.992f` for tighter capsules.
 */
fun projectMomentum(
    velocityPxPerSec: Float,
    decelRate: Float = 0.998f,
): Float {
    if (velocityPxPerSec == 0f) return 0f
    val rate = decelRate.coerceIn(0.0001f, 0.9999f)
    return (velocityPxPerSec / 1000f) * rate / (1f - rate)
}

/**
 * Convenience helper returning `currentPx + projectMomentum(velocityPxPerSec, decelRate)`.
 */
fun projectEndpoint(
    currentPx: Float,
    velocityPxPerSec: Float,
    decelRate: Float = 0.998f,
): Float = currentPx + projectMomentum(velocityPxPerSec = velocityPxPerSec, decelRate = decelRate)

/**
 * Zero-layout-thrash tactile press compression using draw-phase [graphicsLayer] scale.
 *
 * - Compresses immediately on pointer-down with [SpringPress] and releases via [SpringSettle].
 * - Reads the animated scale strictly inside `graphicsLayer { ... }` so 120Hz animation frames
 *   skip Composition and Layout phases completely.
 * - Never consumes pointer events, allowing sibling/child `clickable` and parent scrolling to
 *   operate uninterrupted.
 * - Respects [LocalPrefersReducedMotion]: disables scale animation when Reduced Motion is active.
 *
 * @param pressedScale Target uniform scale while pressed (default `0.97f`).
 * @param enabled Whether tactile press scaling is active.
 * @param interactionSource Optional shared [InteractionSource] (e.g., from `clickable`);
 *   when omitted, tracks pointer-down non-intrusively via [pointerInput].
 */
fun Modifier.tactilePressScale(
    pressedScale: Float = 0.97f,
    enabled: Boolean = true,
    interactionSource: InteractionSource? = null,
): Modifier = composed {
    val reducedMotion = LocalPrefersReducedMotion.current
    val clampedScale = pressedScale.coerceIn(0.85f, 1.0f)

    val isPressed = if (interactionSource != null) {
        interactionSource.collectIsPressedAsState().value
    } else {
        var pointerPressed by remember { mutableStateOf(false) }
        LaunchedEffect(enabled) {
            if (!enabled) pointerPressed = false
        }
        val pressModifier = if (enabled) {
            Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pointerPressed = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed || (change.positionChanged() && change.isConsumed)) {
                                break
                            }
                        }
                    } finally {
                        pointerPressed = false
                    }
                }
            }
        } else {
            Modifier
        }
        val scaleAnim = remember { Animatable(1f) }
        LaunchedEffect(pointerPressed, enabled, reducedMotion, clampedScale) {
            val target = if (enabled && pointerPressed && !reducedMotion) clampedScale else 1f
            if (reducedMotion) {
                scaleAnim.snapTo(1f)
            } else {
                val spec = if (pointerPressed) StudyTrackerMotion.SpringPress else StudyTrackerMotion.SpringSettle
                scaleAnim.animateTo(targetValue = target, animationSpec = spec)
            }
        }
        return@composed this
            .then(pressModifier)
            .graphicsLayer {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
    }

    val scaleAnim = remember { Animatable(1f) }
    LaunchedEffect(isPressed, enabled, reducedMotion, clampedScale) {
        val target = if (enabled && isPressed && !reducedMotion) clampedScale else 1f
        if (reducedMotion) {
            scaleAnim.snapTo(1f)
        } else {
            val spec = if (isPressed) StudyTrackerMotion.SpringPress else StudyTrackerMotion.SpringSettle
            scaleAnim.animateTo(targetValue = target, animationSpec = spec)
        }
    }

    this.graphicsLayer {
        val s = scaleAnim.value
        scaleX = s
        scaleY = s
    }
}
