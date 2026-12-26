package com.nibanus.studytracker.core.designsystem.components

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.rememberHazeState

/** Hard GPU frosted blur ceiling enforced across the entire app (`<= 20.dp`). */
const val MAX_FROSTED_BLUR_DP: Float = 20f

/** Hard [Dp] ceiling for frosted floating chrome blur (`20.dp`). */
val MaxFrostedBlurRadius: Dp = MAX_FROSTED_BLUR_DP.dp

/** Default frosted floating chrome blur radius (`18.dp`, safely under the `20.dp` ceiling). */
val DefaultFrostedBlurRadius: Dp = 18.dp

/**
 * Hardware-tiered rendering mode for bounded frosted chrome (03-design-system-ux.md §2.4).
 */
@Immutable
enum class FrostedRenderTier {
    /** Tier A: Native Android 12+ GPU RenderEffect blur (`<= 20.dp`, opt-in). */
    GPU_FROSTED,

    /** Tier B: Zero-jank Satin Translucent Glass (default on Android Skia OpenGL, Power Save, Low-RAM, or `0.dp` blur). */
    TRANSLUCENT_FALLBACK,

    /** Tier C: `100%` opaque surface with high-contrast outline (`reduceTransparency = true`). */
    OPAQUE_REDUCED_TRANSPARENCY,
}

/**
 * Clamps a requested blur radius in `dp` strictly into `[0f, 20f]`.
 */
fun clampFrostedBlurDp(requestedBlurDp: Float): Float =
    if (requestedBlurDp.isNaN()) 0f else requestedBlurDp.coerceIn(0f, MAX_FROSTED_BLUR_DP)

/**
 * Clamps a requested [Dp] blur radius strictly into `[0.dp, 20.dp]`.
 */
fun clampFrostedBlurRadius(requestedBlur: Dp): Dp =
    clampFrostedBlurDp(requestedBlur.value).dp

/**
 * Deterministically selects the frosted chrome rendering tier from runtime device & user signals.
 */
fun resolveFrostedRenderTier(
    requestedBlurDp: Float,
    isPowerSaveMode: Boolean,
    isLowRamDevice: Boolean,
    reduceTransparency: Boolean,
): FrostedRenderTier = when {
    reduceTransparency -> FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY
    isPowerSaveMode || isLowRamDevice || clampFrostedBlurDp(requestedBlurDp) <= 0f ->
        FrostedRenderTier.TRANSLUCENT_FALLBACK
    else -> FrostedRenderTier.GPU_FROSTED
}

/**
 * Resolves the active render tier for [FrostedSurface], taking the default-off
 * [enableLiveBackdropBlur] gate and [hasHazeState] availability into account.
 */
fun resolveEffectiveFrostedTier(
    requestedBlurDp: Float,
    isPowerSaveMode: Boolean,
    isLowRamDevice: Boolean,
    reduceTransparency: Boolean,
    enableLiveBackdropBlur: Boolean = false,
    hasHazeState: Boolean = true,
): FrostedRenderTier = when {
    reduceTransparency -> FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY
    !enableLiveBackdropBlur || !hasHazeState -> FrostedRenderTier.TRANSLUCENT_FALLBACK
    else -> resolveFrostedRenderTier(
        requestedBlurDp = requestedBlurDp,
        isPowerSaveMode = isPowerSaveMode,
        isLowRamDevice = isLowRamDevice,
        reduceTransparency = false,
    )
}

/**
 * Returns the exact effective blur radius in `dp` (`0f` whenever fallback or reduce-transparency
 * is active, otherwise strictly `<= 20f`).
 */
fun resolveEffectiveBlurDp(
    requestedBlurDp: Float,
    isPowerSaveMode: Boolean,
    isLowRamDevice: Boolean,
    reduceTransparency: Boolean,
): Float = when (
    resolveFrostedRenderTier(
        requestedBlurDp = requestedBlurDp,
        isPowerSaveMode = isPowerSaveMode,
        isLowRamDevice = isLowRamDevice,
        reduceTransparency = reduceTransparency,
    )
) {
    FrostedRenderTier.GPU_FROSTED -> clampFrostedBlurDp(requestedBlurDp)
    FrostedRenderTier.TRANSLUCENT_FALLBACK,
    FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY,
    -> 0f
}

/**
 * Resolves the shadow elevation for [FrostedSurface].
 *
 * Defaults to `0.dp` so Skia OpenGL skips expensive RenderNode shadow geometry/blur passes on
 * floating chrome; callers may still opt into an explicit elevation if needed.
 */
fun resolveFrostedShadowElevation(
    effectiveTier: FrostedRenderTier,
    shadowElevation: Dp = Dp.Unspecified,
): Dp = when {
    effectiveTier == FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY -> 0.dp
    shadowElevation.isSpecified -> shadowElevation.coerceAtLeast(0.dp)
    else -> 0.dp
}

/**
 * Snapshot of hardware/power signals governing whether live GPU backdrop blur is permitted.
 */
@Immutable
data class DeviceBlurCapability(
    val isPowerSaveMode: Boolean,
    val isLowRamDevice: Boolean,
)

/**
 * CompositionLocal for sharing a root backdrop [HazeState] between scrollable screen content
 * (`Modifier.hazeSource(hazeState)`) and bounded floating chrome ([FrostedSurface]).
 */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Remembers a [HazeState] synced to [enableLiveBackdropBlur] and live device blur capability.
 *
 * Defaults [enableLiveBackdropBlur] to `false` so Skia OpenGL avoids expensive per-frame
 * offscreen RenderTarget captures and 50px Gaussian `RenderEffect` passes by default.
 */
@Composable
fun rememberStudyTrackerHazeState(
    reduceTransparency: Boolean = StudyTrackerThemeTokens.reduceTransparency,
    enableLiveBackdropBlur: Boolean = false,
): HazeState {
    val blurAllowed = if (!enableLiveBackdropBlur || reduceTransparency) {
        false
    } else {
        val capability = rememberDeviceBlurCapability()
        !capability.isPowerSaveMode && !capability.isLowRamDevice
    }
    return rememberHazeState(blurEnabled = blurAllowed)
}

/**
 * Observes `ActivityManager.isLowRamDevice` and live `PowerManager.isPowerSaveMode` transitions.
 * Safe in Compose Previews (`LocalInspectionMode`).
 */
@Composable
fun rememberDeviceBlurCapability(): DeviceBlurCapability {
    if (LocalInspectionMode.current) {
        return DeviceBlurCapability(isPowerSaveMode = false, isLowRamDevice = false)
    }

    val context = LocalContext.current
    val isLowRam = remember(context) {
        runCatching {
            context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        }.getOrDefault(false)
    }

    fun readPowerSaveMode(): Boolean = runCatching {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }.getOrDefault(false)

    var isPowerSave by remember(context) { mutableStateOf(readPowerSaveMode()) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                    isPowerSave = readPowerSaveMode()
                }
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            true
        }.getOrDefault(false)

        onDispose {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    return DeviceBlurCapability(
        isPowerSaveMode = isPowerSave,
        isLowRamDevice = isLowRam,
    )
}

/**
 * Bounded floating chrome surface delivering zero-jank **Apple-grade Satin Translucent Glass**
 * by default (`enableLiveBackdropBlur = false`), with optional Haze `1.7.2` live GPU backdrop
 * blur strictly capped at `<= 20.dp` when explicitly opted in.
 *
 * ## Zero-Jank Satin Glass Default (Skia OpenGL Hardware Fast Path)
 * When [enableLiveBackdropBlur] is `false` (default):
 * - Renders `surfaceColor` at crisp translucent density (`90%` dark / `95%` light),
 * - Layers a subtle vertical satin sheen (`Brush.verticalGradient`),
 * - Traces a crisp `0.5.dp` top-left specular hairline (`opticalSpecularRim`),
 * - Casts a native hardware `RoundedCornerShape` shadow — **ZERO `hazeEffect` and ZERO
 *   offscreen RenderTarget capture**.
 *
 * ## Strict Placement Contract (03-design-system-ux.md §2.4 & 04-analytics-themes.md §2.2.1)
 * **RESERVED EXCLUSIVELY FOR THE 3 BOUNDED FLOATING CHROME SURFACES:**
 * 1. **Living Chronometer Capsule** (persistent floating Active-Timer pill)
 * 2. **Bottom Navigation Bar / Floating Navigation Rail Dock**
 * 3. **Floating Chart Inspection Tooltip**
 *
 * @param hazeState Optional backdrop [HazeState]; only attached when [enableLiveBackdropBlur] is `true`.
 * @param blurRadius Desired GPU blur radius when live blur is enabled; strictly clamped to `[0.dp, 20.dp]`.
 * @param reduceTransparency Overrides [StudyTrackerThemeTokens.reduceTransparency] when needed.
 * @param enableSurfaceGrain Opt-in static AGSL film grain (`false` by default to eliminate per-pixel `sin()` cost).
 * @param enableLiveBackdropBlur Opt-in live Haze `RenderEffect` blur (`false` by default for 120Hz zero-jank performance).
 */
@Composable
fun FrostedSurface(
    hazeState: HazeState? = LocalHazeState.current,
    modifier: Modifier = Modifier,
    shape: Shape = StudyTrackerThemeTokens.shapes.capsule,
    blurRadius: Dp = StudyTrackerThemeTokens.blurRadius,
    surfaceColor: Color = StudyTrackerThemeTokens.palette.elevated,
    borderColor: Color = StudyTrackerThemeTokens.palette.hairline,
    specularTopColor: Color = StudyTrackerThemeTokens.palette.specularTopEdge,
    reduceTransparency: Boolean = StudyTrackerThemeTokens.reduceTransparency,
    ambientGlowColor: Color = Color.Transparent,
    enableSurfaceGrain: Boolean = false,
    shadowElevation: Dp = Dp.Unspecified,
    enableLiveBackdropBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val clampedBlur = clampFrostedBlurRadius(blurRadius)
    val effectiveTier = if (!enableLiveBackdropBlur || reduceTransparency || hazeState == null) {
        resolveEffectiveFrostedTier(
            requestedBlurDp = clampedBlur.value,
            isPowerSaveMode = false,
            isLowRamDevice = false,
            reduceTransparency = reduceTransparency,
            enableLiveBackdropBlur = enableLiveBackdropBlur,
            hasHazeState = hazeState != null,
        )
    } else {
        val capability = rememberDeviceBlurCapability()
        resolveEffectiveFrostedTier(
            requestedBlurDp = clampedBlur.value,
            isPowerSaveMode = capability.isPowerSaveMode,
            isLowRamDevice = capability.isLowRamDevice,
            reduceTransparency = false,
            enableLiveBackdropBlur = true,
            hasHazeState = true,
        )
    }

    val resolvedShadowElevation = resolveFrostedShadowElevation(
        effectiveTier = effectiveTier,
        shadowElevation = shadowElevation,
    )
    val shadowModifier = if (resolvedShadowElevation > 0.dp) {
        Modifier.shadow(
            elevation = resolvedShadowElevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = if (palette.isDark) 0.24f else 0.08f),
            spotColor = Color.Black.copy(alpha = if (palette.isDark) 0.30f else 0.10f),
        )
    } else {
        Modifier
    }
    val resolvedBorderColor = if (!palette.isDark && resolvedShadowElevation == 0.dp) {
        borderColor.copy(alpha = (borderColor.alpha * 1.45f).coerceAtMost(0.22f))
    } else {
        borderColor
    }

    val surfaceModifier = when (effectiveTier) {
        FrostedRenderTier.GPU_FROSTED -> {
            val activeTintAlpha = if (palette.isDark) 0.68f else 0.76f
            val fallbackTintAlpha = if (palette.isDark) 0.90f else 0.95f
            val noiseFactor = if (enableSurfaceGrain) 0.02f else 0f
            val style = remember(surfaceColor, clampedBlur, activeTintAlpha, fallbackTintAlpha, noiseFactor) {
                HazeStyle(
                    backgroundColor = surfaceColor,
                    tint = HazeTint(color = surfaceColor.copy(alpha = activeTintAlpha)),
                    blurRadius = clampedBlur,
                    noiseFactor = noiseFactor,
                    fallbackTint = HazeTint(color = surfaceColor.copy(alpha = fallbackTintAlpha)),
                )
            }
            val grainModifier = if (enableSurfaceGrain) {
                Modifier.subtleSurfaceGrain(
                    opacity = if (palette.isDark) 0.020f else 0.014f,
                    enabled = true,
                    reduceTransparency = false,
                )
            } else {
                Modifier
            }
            Modifier
                .then(shadowModifier)
                .clip(shape)
                .hazeEffect(state = checkNotNull(hazeState), style = style) {
                    blurEnabled = true
                    this.blurRadius = clampedBlur
                }
                .then(grainModifier)
                .opticalSpecularRim(
                    shape = shape,
                    borderWidth = 0.5.dp,
                    highlightColor = specularTopColor,
                    borderColor = resolvedBorderColor,
                    ambientGlowColor = ambientGlowColor,
                )
        }

        FrostedRenderTier.TRANSLUCENT_FALLBACK -> {
            val satinAlpha = if (palette.isDark) 0.90f else 0.95f
            val satinSheenBrush = remember(palette.isDark) {
                if (palette.isDark) {
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.06f),
                        0.45f to Color.White.copy(alpha = 0.015f),
                        1.0f to Color.Black.copy(alpha = 0.06f),
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.52f),
                        0.48f to Color.White.copy(alpha = 0.10f),
                        1.0f to Color.Transparent,
                    )
                }
            }
            Modifier
                .then(shadowModifier)
                .clip(shape)
                .background(color = surfaceColor.copy(alpha = satinAlpha), shape = shape)
                .background(brush = satinSheenBrush, shape = shape)
                .opticalSpecularRim(
                    shape = shape,
                    borderWidth = 0.5.dp,
                    highlightColor = specularTopColor,
                    borderColor = resolvedBorderColor,
                    ambientGlowColor = ambientGlowColor,
                )
        }

        FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY -> {
            val highContrastOutline = palette.inkSecondary.copy(alpha = 0.45f)
            Modifier
                .clip(shape)
                .background(color = surfaceColor.copy(alpha = 1f), shape = shape)
                .border(width = 1.dp, color = highContrastOutline, shape = shape)
        }
    }

    Box(
        modifier = modifier.then(surfaceModifier),
        content = content,
    )
}
