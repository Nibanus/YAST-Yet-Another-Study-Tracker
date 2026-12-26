package com.nibanus.studytracker.core.designsystem.motion

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
 * Zero-overhead, `Modifier.Node`-backed tactile press compression using draw-phase
 * `placeWithLayer` scaling.
 *
 * - Eliminates deprecated `Modifier.composed {}`, eager `Animatable` allocations, idle
 *   `LaunchedEffect`s, and idle `graphicsLayer` RenderNodes during composition and scroll.
 * - While idle (`scale == 1f`), places directly with `place(0, 0)` (zero layer allocation).
 * - Lazily allocates its [Animatable] and layer strictly when pressed, reading animated scale
 *   inside the layer block so 120Hz press/settle frames skip Composition and Measurement.
 * - Never consumes pointer events, allowing sibling/child `clickable` and parent scrolling to
 *   operate uninterrupted.
 * - Respects [LocalPrefersReducedMotion]: disables scale animation when Reduced Motion is active.
 *
 * @param pressedScale Target uniform scale while pressed (default `0.97f`).
 * @param enabled Whether tactile press scaling is active.
 * @param interactionSource Optional shared [InteractionSource] (e.g., from `clickable`);
 *   when omitted, tracks pointer-down non-intrusively via [PointerInputModifierNode].
 */
fun Modifier.tactilePressScale(
    pressedScale: Float = 0.97f,
    enabled: Boolean = true,
    interactionSource: InteractionSource? = null,
): Modifier = this then TactilePressScaleElement(
    pressedScale = pressedScale.coerceIn(0.85f, 1.0f),
    enabled = enabled,
    interactionSource = interactionSource,
)

private data class TactilePressScaleElement(
    val pressedScale: Float,
    val enabled: Boolean,
    val interactionSource: InteractionSource?,
) : ModifierNodeElement<TactilePressScaleNode>() {

    override fun create(): TactilePressScaleNode = TactilePressScaleNode(
        pressedScale = pressedScale,
        enabled = enabled,
        interactionSource = interactionSource,
    )

    override fun update(node: TactilePressScaleNode) {
        node.update(
            pressedScale = pressedScale,
            enabled = enabled,
            interactionSource = interactionSource,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tactilePressScale"
        properties["pressedScale"] = pressedScale
        properties["enabled"] = enabled
        properties["interactionSource"] = interactionSource
    }
}

private class TactilePressScaleNode(
    private var pressedScale: Float,
    private var enabled: Boolean,
    private var interactionSource: InteractionSource?,
) : Modifier.Node(),
    LayoutModifierNode,
    PointerInputModifierNode,
    CompositionLocalConsumerModifierNode {

    override val shouldAutoInvalidate: Boolean = false

    private var trackedPointerId: PointerId? = null
    private var interactionJob: Job? = null
    private var animJob: Job? = null
    private var pressCount: Int = 0
    private var isPressed: Boolean = false
    private var isLayerActive: Boolean = false
    private var scaleState: MutableFloatState? = null
    private var scaleAnim: Animatable<Float, AnimationVector1D>? = null

    override fun onAttach() {
        if (enabled && interactionSource != null) {
            observeInteractions(checkNotNull(interactionSource))
        }
    }

    override fun onDetach() {
        interactionJob?.cancel()
        interactionJob = null
        animJob?.cancel()
        animJob = null
        trackedPointerId = null
        pressCount = 0
        isPressed = false
        isLayerActive = false
        scaleState?.floatValue = 1f
    }

    fun update(
        pressedScale: Float,
        enabled: Boolean,
        interactionSource: InteractionSource?,
    ) {
        val sourceChanged = this.interactionSource != interactionSource
        val enabledChanged = this.enabled != enabled
        val scaleChanged = this.pressedScale != pressedScale

        this.pressedScale = pressedScale
        this.enabled = enabled
        this.interactionSource = interactionSource

        if (sourceChanged || enabledChanged) {
            interactionJob?.cancel()
            interactionJob = null
            pressCount = 0
            trackedPointerId = null

            if (!enabled) {
                snapToRest()
            } else if (isAttached && interactionSource != null) {
                observeInteractions(interactionSource)
            }
        } else if (scaleChanged && isPressed && enabled && isAttached) {
            animateScale(target = pressedScale, pressed = true)
        }
    }

    private fun observeInteractions(source: InteractionSource) {
        interactionJob?.cancel()
        interactionJob = coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressCount += 1
                        setPressed(true)
                    }
                    is PressInteraction.Release,
                    is PressInteraction.Cancel,
                    -> {
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                        if (pressCount == 0) {
                            setPressed(false)
                        }
                    }
                }
            }
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (!enabled || interactionSource != null || pass != PointerEventPass.Final) return

        val currentTracked = trackedPointerId
        if (currentTracked == null) {
            val down = pointerEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
            if (down != null) {
                trackedPointerId = down.id
                setPressed(true)
            }
        } else {
            val change = pointerEvent.changes.firstOrNull { it.id == currentTracked }
            if (change == null || !change.pressed || (change.positionChanged() && change.isConsumed)) {
                trackedPointerId = null
                setPressed(false)
            }
        }
    }

    override fun onCancelPointerInput() {
        if (trackedPointerId != null) {
            trackedPointerId = null
            setPressed(false)
        }
    }

    private fun setPressed(pressed: Boolean) {
        if (isPressed == pressed) return
        isPressed = pressed
        if (!isAttached) return

        val reducedMotion = currentValueOf(LocalPrefersReducedMotion)
        if (!enabled || reducedMotion) {
            snapToRest()
            return
        }
        animateScale(target = if (pressed) pressedScale else 1f, pressed = pressed)
    }

    private fun animateScale(target: Float, pressed: Boolean) {
        val state = scaleState ?: mutableFloatStateOf(1f).also { scaleState = it }
        if (!isLayerActive) {
            isLayerActive = true
            invalidatePlacement()
        }
        val spec = if (pressed) StudyTrackerMotion.SpringPress else StudyTrackerMotion.SpringSettle
        animJob?.cancel()
        animJob = coroutineScope.launch {
            val anim = scaleAnim ?: Animatable(state.floatValue).also { scaleAnim = it }
            if (anim.value != state.floatValue) {
                anim.snapTo(state.floatValue)
            }
            anim.animateTo(targetValue = target, animationSpec = spec) {
                state.floatValue = value
            }
            state.floatValue = target
            if (!isPressed && target == 1f && isLayerActive) {
                isLayerActive = false
                if (isAttached) invalidatePlacement()
            }
        }
    }

    private fun snapToRest() {
        isPressed = false
        animJob?.cancel()
        animJob = null
        scaleState?.floatValue = 1f
        if (isLayerActive) {
            isLayerActive = false
            if (isAttached) invalidatePlacement()
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val activeScaleState = scaleState
            if (!isLayerActive || activeScaleState == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val s = activeScaleState.floatValue
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }
}
