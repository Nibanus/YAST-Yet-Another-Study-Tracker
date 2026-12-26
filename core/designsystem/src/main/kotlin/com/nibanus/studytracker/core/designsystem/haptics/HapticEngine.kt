package com.nibanus.studytracker.core.designsystem.haptics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView

/** Minimum interval in milliseconds between rapid scrub/ratchet haptic ticks (03 §6.3). */
const val SCRUB_HAPTIC_MIN_INTERVAL_MS: Long = 24L

/** Minimum interval in milliseconds between drag-to-reorder swap ticks. */
const val REORDER_SWAP_MIN_INTERVAL_MS: Long = 30L

/** Minimum interval in milliseconds between rejected-action double-thud cues. */
const val REJECT_HAPTIC_MIN_INTERVAL_MS: Long = 250L

/**
 * User-configurable haptic strength profile (03-design-system-ux.md §6.1).
 */
@Immutable
enum class HapticIntensity(val amplitudeScale: Float) {
    /** Default full tactile expression (`100%` primitive scale). */
    CRISP(1.0f),

    /** Gentler scaled amplitudes (`65%`) for quiet desks and late-night sessions. */
    SUBTLE(0.65f),

    /** Completely silent haptics. */
    OFF(0f),
}

/**
 * Pure monotonic rate-limiter guaranteeing scrub & reorder haptics never saturate the actuator.
 */
class HapticThrottle(
    private val minIntervalMs: Long = SCRUB_HAPTIC_MIN_INTERVAL_MS,
) {
    private var lastTriggerMs: Long = Long.MIN_VALUE

    /**
     * Returns `true` and records [nowElapsedMs] if at least [minIntervalMs] have elapsed
     * since the previous accepted trigger; otherwise returns `false`.
     */
    fun tryAcquire(nowElapsedMs: Long): Boolean {
        val last = lastTriggerMs
        if (last != Long.MIN_VALUE && (nowElapsedMs - last) < minIntervalMs) {
            return false
        }
        lastTriggerMs = nowElapsedMs
        return true
    }

    fun reset() {
        lastTriggerMs = Long.MIN_VALUE
    }
}

/**
 * 2-tier Android 12+ (`minSdk = 31`) semantic haptic engine aligned with
 * docs/plan/03-design-system-ux.md §6.
 *
 * - **Tier 1 (LRA motors supporting primitives):** Uses native `VibratorManager.defaultVibrator`
 *   with `VibrationEffect.Composition` primitives (`CLICK`, `TICK`, `LOW_TICK`, `THUD`,
 *   `QUICK_RISE`, `SLOW_RISE`, `QUICK_FALL`, `SPIN`).
 * - **Tier 2 (Motor-capability fallback):** Falls back cleanly to semantic
 *   `View.performHapticFeedback(HapticFeedbackConstants.*)` on partial-primitive or ERM motors
 *   without ever firing crude buzzing `createOneShot` blasts.
 */
@Stable
interface HapticEngine {
    val isEnabled: Boolean
    val supportsLraPrimitives: Boolean

    /** Crisp upward ignition when starting or resuming a timer. */
    fun timerStart()

    /** Grounded settle when pausing an active session. */
    fun timerPause()

    /** Decisive final closure when committing/stopping a session. */
    fun timerStop()

    /** Crisp mechanical switch when switching active subjects. */
    fun subjectSwitch()

    /** Tight precision notch for segmented pill selectors & timer mode detents. */
    fun modeDetent()

    /** Gentle magnetic landing when a bottom sheet or Living Chronometer Capsule snaps. */
    fun sheetSnap()

    /**
     * Micro-ratchet tick when scrubbing across chart buckets or timeline cells.
     * Built-in `>= 24ms` throttle via `SystemClock.elapsedRealtime()`.
     *
     * @param emphasis Pass `true` when crossing a notable peak or `>= 100%` goal detent.
     */
    fun scrubTick(emphasis: Boolean = false)

    /** Warm harmonic milestone cadence on daily goal or Pomodoro completion. */
    fun goalReached()

    /** Restrained tactile acknowledgment for lightweight controls. */
    fun subtleTap()

    /**
     * Rising tension tick during hold-to-confirm gestures (e.g., hold Stop & Save).
     *
     * @param progress Normalized hold progress in `[0f, 1f]`.
     */
    fun holdTick(progress: Float = 0.5f)

    /** Commit detent when a drag crosses the Capsule/Sheet activation threshold. */
    fun gestureThreshold()

    /** Quiet double-thud denial when an invalid action or boundary lock is hit. */
    fun actionRejected()

    /** Drag-to-reorder lift acknowledgment. */
    fun reorderLift()

    /** Drag-to-reorder slot crossing tick (throttled `>= 30ms`). */
    fun reorderSwap()

    /** Drag-to-reorder drop settle. */
    fun reorderDrop()
}

/**
 * Silent no-op [HapticEngine] used when haptics are disabled or inside Compose Previews.
 */
@Immutable
object NoOpHapticEngine : HapticEngine {
    override val isEnabled: Boolean = false
    override val supportsLraPrimitives: Boolean = false
    override fun timerStart() = Unit
    override fun timerPause() = Unit
    override fun timerStop() = Unit
    override fun subjectSwitch() = Unit
    override fun modeDetent() = Unit
    override fun sheetSnap() = Unit
    override fun scrubTick(emphasis: Boolean) = Unit
    override fun goalReached() = Unit
    override fun subtleTap() = Unit
    override fun holdTick(progress: Float) = Unit
    override fun gestureThreshold() = Unit
    override fun actionRejected() = Unit
    override fun reorderLift() = Unit
    override fun reorderSwap() = Unit
    override fun reorderDrop() = Unit
}

/**
 * Native Android 12+ (`minSdk = 31`) implementation querying `VibratorManager.defaultVibrator`
 * primitive capabilities once at construction and routing cleanly between Tier 1 LRA
 * compositions and Tier 2 `HapticFeedbackConstants` fallbacks.
 */
@Stable
class AndroidHapticEngine(
    private val context: Context,
    private val view: View,
    private val intensity: HapticIntensity = HapticIntensity.CRISP,
) : HapticEngine {
    private val vibrator: Vibrator? = runCatching {
        context.getSystemService(VibratorManager::class.java)
            ?.defaultVibrator
            ?.takeIf { it.hasVibrator() }
    }.getOrNull()

    private val hasClick: Boolean
    private val hasTick: Boolean
    private val hasLowTick: Boolean
    private val hasThud: Boolean
    private val hasQuickRise: Boolean
    private val hasSlowRise: Boolean
    private val hasQuickFall: Boolean
    private val hasSpin: Boolean

    override val supportsLraPrimitives: Boolean
    override val isEnabled: Boolean
        get() = intensity != HapticIntensity.OFF && isSystemHapticFeedbackEnabled()

    private val scrubThrottle = HapticThrottle(SCRUB_HAPTIC_MIN_INTERVAL_MS)
    private val reorderSwapThrottle = HapticThrottle(REORDER_SWAP_MIN_INTERVAL_MS)
    private val rejectThrottle = HapticThrottle(REJECT_HAPTIC_MIN_INTERVAL_MS)

    init {
        val v = vibrator
        if (v != null) {
            val probed = runCatching {
                v.arePrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                )
            }.getOrNull()

            hasClick = probed?.getOrNull(0) == true
            hasTick = probed?.getOrNull(1) == true
            hasLowTick = probed?.getOrNull(2) == true
            hasThud = probed?.getOrNull(3) == true
            hasQuickRise = probed?.getOrNull(4) == true
            hasSlowRise = probed?.getOrNull(5) == true
            hasQuickFall = probed?.getOrNull(6) == true
            hasSpin = probed?.getOrNull(7) == true

            supportsLraPrimitives = runCatching {
                v.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                )
            }.getOrDefault(false) || (hasClick && hasTick && hasThud)
        } else {
            hasClick = false
            hasTick = false
            hasLowTick = false
            hasThud = false
            hasQuickRise = false
            hasSlowRise = false
            hasQuickFall = false
            hasSpin = false
            supportsLraPrimitives = false
        }
    }

    override fun timerStart() {
        if (!isEnabled) return
        if (hasQuickRise && hasClick) {
            vibrateComposition(fallbackConstant = HapticFeedbackConstants.CONFIRM) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, scaled(0.45f))
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.85f), 18)
            }
        } else {
            performViewFallback(HapticFeedbackConstants.CONFIRM)
        }
    }

    override fun timerPause() {
        if (!isEnabled) return
        val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (hasClick && hasQuickFall) {
            vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.55f))
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, scaled(0.40f), 20)
            }
        } else {
            performViewFallback(fallback)
        }
    }

    override fun timerStop() {
        if (!isEnabled) return
        if (hasThud && hasClick) {
            vibrateComposition(fallbackConstant = HapticFeedbackConstants.CONFIRM) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scaled(0.65f))
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.75f), 35)
            }
        } else {
            performViewFallback(HapticFeedbackConstants.CONFIRM)
        }
    }

    override fun subjectSwitch() {
        if (!isEnabled) return
        if (hasClick) {
            vibrateComposition(fallbackConstant = HapticFeedbackConstants.CONTEXT_CLICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.60f))
            }
        } else {
            performViewFallback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    override fun modeDetent() {
        if (!isEnabled) return
        val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (hasTick) {
            vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(0.45f))
            }
        } else {
            performViewFallback(fallback)
        }
    }

    override fun sheetSnap() {
        if (!isEnabled) return
        when {
            hasThud -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.GESTURE_END) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scaled(0.32f))
            }
            hasTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.GESTURE_END) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(0.35f))
            }
            else -> performViewFallback(HapticFeedbackConstants.GESTURE_END)
        }
    }

    override fun scrubTick(emphasis: Boolean) {
        if (!isEnabled) return
        if (!scrubThrottle.tryAcquire(SystemClock.elapsedRealtime())) return

        val fallback = if (emphasis) {
            HapticFeedbackConstants.CONTEXT_CLICK
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }

        when {
            emphasis && hasClick -> vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.55f))
            }
            hasLowTick -> vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scaled(0.35f))
            }
            hasTick -> vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(0.30f))
            }
            else -> performViewFallback(fallback)
        }
    }

    override fun goalReached() {
        if (!isEnabled) return
        when {
            hasSlowRise && hasClick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CONFIRM) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, scaled(0.50f))
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.70f), 40)
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.95f), 70)
            }
            hasSpin && hasClick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CONFIRM) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, scaled(0.50f))
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.85f), 55)
            }
            else -> performViewFallback(HapticFeedbackConstants.CONFIRM)
        }
    }

    override fun subtleTap() {
        if (!isEnabled) return
        when {
            hasLowTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CLOCK_TICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scaled(0.32f))
            }
            hasTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CLOCK_TICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(0.28f))
            }
            else -> performViewFallback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    override fun holdTick(progress: Float) {
        if (!isEnabled) return
        val clamped = progress.coerceIn(0f, 1f)
        val risingAmplitude = 0.22f + (0.28f * clamped)
        when {
            clamped >= 1f && hasClick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CONFIRM) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scaled(0.85f))
            }
            hasLowTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CLOCK_TICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scaled(risingAmplitude))
            }
            hasTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CLOCK_TICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(risingAmplitude))
            }
            else -> performViewFallback(
                if (clamped >= 1f) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CLOCK_TICK,
            )
        }
    }

    override fun gestureThreshold() {
        if (!isEnabled) return
        val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        if (hasTick) {
            vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(0.50f))
            }
        } else {
            performViewFallback(fallback)
        }
    }

    override fun actionRejected() {
        if (!isEnabled) return
        if (!rejectThrottle.tryAcquire(SystemClock.elapsedRealtime())) return
        if (hasThud) {
            vibrateComposition(fallbackConstant = HapticFeedbackConstants.REJECT) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scaled(0.50f))
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scaled(0.35f), 45)
            }
        } else {
            performViewFallback(HapticFeedbackConstants.REJECT)
        }
    }

    override fun reorderLift() {
        if (!isEnabled) return
        val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.DRAG_START
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        if (hasQuickRise) {
            vibrateComposition(fallbackConstant = fallback) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, scaled(0.45f))
            }
        } else {
            performViewFallback(fallback)
        }
    }

    override fun reorderSwap() {
        if (!isEnabled) return
        if (!reorderSwapThrottle.tryAcquire(SystemClock.elapsedRealtime())) return
        when {
            hasLowTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CLOCK_TICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scaled(0.35f))
            }
            hasTick -> vibrateComposition(fallbackConstant = HapticFeedbackConstants.CLOCK_TICK) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scaled(0.30f))
            }
            else -> performViewFallback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    override fun reorderDrop() {
        if (!isEnabled) return
        if (hasThud) {
            vibrateComposition(fallbackConstant = HapticFeedbackConstants.GESTURE_END) {
                addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scaled(0.45f))
            }
        } else {
            performViewFallback(HapticFeedbackConstants.GESTURE_END)
        }
    }

    private fun scaled(baseAmplitude: Float): Float =
        (baseAmplitude * intensity.amplitudeScale).coerceIn(0.05f, 1.0f)

    private inline fun vibrateComposition(
        fallbackConstant: Int,
        build: VibrationEffect.Composition.() -> Unit,
    ) {
        val v = vibrator
        if (v == null) {
            performViewFallback(fallbackConstant)
            return
        }
        val succeeded = runCatching {
            val effect = VibrationEffect.startComposition().apply(build).compose()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_TOUCH)
                    .build()
                v.vibrate(effect, attrs)
            } else {
                v.vibrate(effect)
            }
            true
        }.getOrDefault(false)

        if (!succeeded) {
            performViewFallback(fallbackConstant)
        }
    }

    private fun performViewFallback(constant: Int) {
        runCatching {
            view.performHapticFeedback(constant)
        }
    }

    @Suppress("DEPRECATION")
    private fun isSystemHapticFeedbackEnabled(): Boolean = runCatching {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
        ) != 0
    }.getOrDefault(true)
}

/** CompositionLocal providing the active [HapticEngine] to all design-system and UI components. */
val LocalHapticEngine = staticCompositionLocalOf<HapticEngine> { NoOpHapticEngine }

/**
 * Remembers a lifecycle-safe 2-tier Android 12+ [HapticEngine].
 * Returns [NoOpHapticEngine] automatically when [enabled] is `false`, [intensity] is [HapticIntensity.OFF],
 * or inside Compose Previews (`LocalInspectionMode`).
 */
@Composable
fun rememberHapticEngine(
    enabled: Boolean = true,
    intensity: HapticIntensity = HapticIntensity.CRISP,
): HapticEngine {
    if (LocalInspectionMode.current || !enabled || intensity == HapticIntensity.OFF) {
        return NoOpHapticEngine
    }
    val context = LocalContext.current
    val view = LocalView.current
    return remember(view, intensity) {
        AndroidHapticEngine(
            context = context.applicationContext ?: context,
            view = view,
            intensity = intensity,
        )
    }
}
