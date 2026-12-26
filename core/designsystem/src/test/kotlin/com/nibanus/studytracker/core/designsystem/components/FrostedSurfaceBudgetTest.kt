package com.nibanus.studytracker.core.designsystem.components

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FrostedSurfaceBudgetTest {

    @Test
    fun clampFrostedBlur_enforcesHard20DpCeilingAndNonNegativeFloor() {
        assertThat(clampFrostedBlurDp(0f)).isEqualTo(0f)
        assertThat(clampFrostedBlurDp(12.5f)).isEqualTo(12.5f)
        assertThat(clampFrostedBlurDp(20f)).isEqualTo(20f)
        assertThat(clampFrostedBlurDp(24f)).isEqualTo(20f)
        assertThat(clampFrostedBlurDp(100f)).isEqualTo(20f)
        assertThat(clampFrostedBlurDp(Float.POSITIVE_INFINITY)).isEqualTo(20f)
        assertThat(clampFrostedBlurDp(-5f)).isEqualTo(0f)
        assertThat(clampFrostedBlurDp(Float.NaN)).isEqualTo(0f)

        assertThat(clampFrostedBlurRadius(32.dp)).isEqualTo(MaxFrostedBlurRadius)
        assertThat(clampFrostedBlurRadius((-4).dp)).isEqualTo(0.dp)
        assertThat(clampFrostedBlurRadius(18.dp)).isEqualTo(18.dp)
    }

    @Test
    fun resolveFrostedRenderTier_appliesHardwarePowerAndAccessibilityFallbacks() {
        // Tier A: full GPU frosted chrome capped at 20dp
        assertThat(
            resolveFrostedRenderTier(
                requestedBlurDp = 28f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = false,
            ),
        ).isEqualTo(FrostedRenderTier.GPU_FROSTED)
        assertThat(
            resolveEffectiveBlurDp(
                requestedBlurDp = 28f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = false,
            ),
        ).isEqualTo(20f)

        // Tier B: Power Save Mode forces zero blur translucent scrim
        assertThat(
            resolveFrostedRenderTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = true,
                isLowRamDevice = false,
                reduceTransparency = false,
            ),
        ).isEqualTo(FrostedRenderTier.TRANSLUCENT_FALLBACK)
        assertThat(
            resolveEffectiveBlurDp(
                requestedBlurDp = 18f,
                isPowerSaveMode = true,
                isLowRamDevice = false,
                reduceTransparency = false,
            ),
        ).isEqualTo(0f)

        // Tier B: Low-RAM device forces zero blur translucent scrim
        assertThat(
            resolveFrostedRenderTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = true,
                reduceTransparency = false,
            ),
        ).isEqualTo(FrostedRenderTier.TRANSLUCENT_FALLBACK)
        assertThat(
            resolveEffectiveBlurDp(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = true,
                reduceTransparency = false,
            ),
        ).isEqualTo(0f)

        // Tier B: Requested 0dp blur uses translucent fallback
        assertThat(
            resolveFrostedRenderTier(
                requestedBlurDp = 0f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = false,
            ),
        ).isEqualTo(FrostedRenderTier.TRANSLUCENT_FALLBACK)

        // Tier C: Reduce Transparency takes highest precedence -> opaque zero blur
        assertThat(
            resolveFrostedRenderTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = true,
            ),
        ).isEqualTo(FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY)
        assertThat(
            resolveEffectiveBlurDp(
                requestedBlurDp = 18f,
                isPowerSaveMode = true,
                isLowRamDevice = true,
                reduceTransparency = true,
            ),
        ).isEqualTo(0f)
    }

    @Test
    fun resolveEffectiveFrostedTier_defaultsToSatinGlassUnlessLiveBackdropBlurOptedIn() {
        // Default (enableLiveBackdropBlur = false) selects Satin Translucent Glass (zero Haze pass).
        assertThat(
            resolveEffectiveFrostedTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = false,
            ),
        ).isEqualTo(FrostedRenderTier.TRANSLUCENT_FALLBACK)

        // Reduce Transparency still wins over Satin Glass default.
        assertThat(
            resolveEffectiveFrostedTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = true,
                enableLiveBackdropBlur = false,
            ),
        ).isEqualTo(FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY)

        // Opting in to live backdrop blur with HazeState enables GPU_FROSTED.
        assertThat(
            resolveEffectiveFrostedTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = false,
                enableLiveBackdropBlur = true,
                hasHazeState = true,
            ),
        ).isEqualTo(FrostedRenderTier.GPU_FROSTED)

        // Missing HazeState degrades cleanly to Satin Translucent Glass even when opted in.
        assertThat(
            resolveEffectiveFrostedTier(
                requestedBlurDp = 18f,
                isPowerSaveMode = false,
                isLowRamDevice = false,
                reduceTransparency = false,
                enableLiveBackdropBlur = true,
                hasHazeState = false,
            ),
        ).isEqualTo(FrostedRenderTier.TRANSLUCENT_FALLBACK)
    }

    @Test
    fun resolveFrostedShadowElevation_defaultsToZeroDpToSkipShadowBlurPass() {
        assertThat(resolveFrostedShadowElevation(FrostedRenderTier.TRANSLUCENT_FALLBACK)).isEqualTo(0.dp)
        assertThat(resolveFrostedShadowElevation(FrostedRenderTier.GPU_FROSTED)).isEqualTo(0.dp)
        assertThat(resolveFrostedShadowElevation(FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY)).isEqualTo(0.dp)

        // Explicit elevation still works on non-opaque tiers, clamped non-negative.
        assertThat(resolveFrostedShadowElevation(FrostedRenderTier.TRANSLUCENT_FALLBACK, 6.dp)).isEqualTo(6.dp)
        assertThat(resolveFrostedShadowElevation(FrostedRenderTier.TRANSLUCENT_FALLBACK, (-4).dp)).isEqualTo(0.dp)
        assertThat(resolveFrostedShadowElevation(FrostedRenderTier.OPAQUE_REDUCED_TRANSPARENCY, 6.dp)).isEqualTo(0.dp)
    }
}
