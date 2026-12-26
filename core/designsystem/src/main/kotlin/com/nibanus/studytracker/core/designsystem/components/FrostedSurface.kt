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
    /** Tier A: Native Android 12+ GPU RenderEffect blur (`<= 20.dp`). */
    GPU_FROSTED,

    /** Tier B: Zero-blur translucent scrim (Power Save Mode, Low-RAM device, or `0.dp` blur). */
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
 * Remembers a [HazeState] synced to live device blur capability (Power Save & Low-RAM).
 */
@Composable
fun rememberStudyTrackerHazeState(
    reduceTransparency: Boolean = StudyTrackerThemeTokens.reduceTransparency,
): HazeState {
    val capability = rememberDeviceBlurCapability()
    val blurAllowed = !reduceTransparency && !capability.isPowerSaveMode && !capability.isLowRamDevice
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
 * Bounded frosted-glass container wrapping Haze `1.7.2` with a hard **`20.dp` blur ceiling**,
 * crisp `0.5.dp` hairline border + top specular highlight, and automatic zero-blur fallback
 * under Android Power Save Mode, Low-RAM devices, or Reduce Transparency.
 *
 * ## Strict Placement Contract (03-design-system-ux.md §2.4 & 04-analytics-themes.md §2.2.1)
 * **RESERVED EXCLUSIVELY FOR THE 3 BOUNDED FLOATING CHROME SURFACES:**
 * 1. **Living Chronometer Capsule** (persistent floating Active-Timer pill)
 * 2. **Bottom Navigation Bar / Floating Navigation Rail Dock**
 * 3. **Floating Chart Inspection Tooltip**
 *
 * **NEVER** use [FrostedSurface] on scrolling cards inside `LazyColumn`, subject rows, or
 * modal bottom sheets — those must render on crisp opaque/tonal surfaces (`palette.raised` /
 * `palette.elevated`) with `0.5.dp` hairlines to preserve locked 120Hz frame budgets and
 * avoid stacked translucency artifacts.
 *
 * @param hazeState Backdrop [HazeState] wired via `Modifier.hazeSource(hazeState)` on the
 *   underlying content layer. If `null`, degrades cleanly to Tier B / Tier C fallback.
 * @param blurRadius Desired GPU blur radius; strictly clamped to `<= 20.dp` (`[0.dp, 20.dp]`).
 * @param reduceTransparency Overrides [StudyTrackerThemeTokens.reduceTransparency] when needed.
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
    enableSurfaceGrain: Boolean = true,
    shadowElevation: Dp = Dp.Unspecified,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val capability = rememberDeviceBlurCapability()
    val clampedBlur = clampFrostedBlurRadius(blurRadius)
    val requestedTier = resolveFrostedRenderTier(
        requestedBlurDp = clampedBlur.value,
        isPowerSaveMode = capability.isPowerSaveMode,
        isLowRamDevice = capability.isLowRamDevice,
        reduceTransparency = reduceTransparency,
    )
    val effectiveTier = if (hazeState == null && requestedTier == FrostedRenderTier.GPU_FROSTED) {
        FrostedRenderTier.TRANSLUCENT_FALLBACK
    } else {
        requestedTier
    }

    val resolvedShadowElevation = when {
        effectiveTier == FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY -> 0.dp
        shadowElevation.isSpecified -> shadowElevation.coerceAtLeast(0.dp)
        palette.isDark -> 4.dp
        else -> 10.dp
    }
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

    val surfaceModifier = when (effectiveTier) {
        FrostedRenderTier.GPU_FROSTED -> {
            val activeTintAlpha = if (palette.isDark) 0.68f else 0.76f
            val fallbackTintAlpha = if (palette.isDark) 0.90f else 0.93f
            val style = remember(surfaceColor, clampedBlur, activeTintAlpha, fallbackTintAlpha) {
                HazeStyle(
                    backgroundColor = surfaceColor,
                    tint = HazeTint(color = surfaceColor.copy(alpha = activeTintAlpha)),
                    blurRadius = clampedBlur,
                    noiseFactor = 0.02f,
                    fallbackTint = HazeTint(color = surfaceColor.copy(alpha = fallbackTintAlpha)),
                )
            }
            Modifier
                .then(shadowModifier)
                .clip(shape)
                .hazeEffect(state = checkNotNull(hazeState), style = style) {
                    blurEnabled = true
                    this.blurRadius = clampedBlur
                }
                .subtleSurfaceGrain(
                    opacity = if (palette.isDark) 0.020f else 0.014f,
                    enabled = enableSurfaceGrain,
                    reduceTransparency = false,
                )
                .opticalSpecularRim(
                    shape = shape,
                    borderWidth = 0.5.dp,
                    highlightColor = specularTopColor,
                    borderColor = borderColor,
                    ambientGlowColor = ambientGlowColor,
                )
        }

        FrostedRenderTier.TRANSLUCENT_FALLBACK -> {
            val fallbackAlpha = if (palette.isDark) 0.90f else 0.93f
            Modifier
                .then(shadowModifier)
                .clip(shape)
                .background(color = surfaceColor.copy(alpha = fallbackAlpha), shape = shape)
                .opticalSpecularRim(
                    shape = shape,
                    borderWidth = 0.5.dp,
                    highlightColor = specularTopColor,
                    borderColor = borderColor,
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
