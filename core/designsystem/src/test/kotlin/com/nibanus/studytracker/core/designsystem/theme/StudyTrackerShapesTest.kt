package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.designsystem.components.MAX_SURFACE_GRAIN_OPACITY
import com.nibanus.studytracker.core.designsystem.components.clampSurfaceGrainOpacity
import com.nibanus.studytracker.core.designsystem.components.shouldRenderSurfaceGrain
import org.junit.Test

class StudyTrackerShapesTest {

    @Test
    fun studyTrackerShapes_scalesCornerRadiiAcrossAllThreeCornerStyles() {
        val crisp = StudyTrackerShapes.forStyle(StudyTrackerCornerStyle.CRISP)
        val balanced = StudyTrackerShapes.forStyle(StudyTrackerCornerStyle.BALANCED_SQUIRCLE)
        val soft = StudyTrackerShapes.forStyle(StudyTrackerCornerStyle.SOFT_SQUIRCLE)

        assertThat(crisp.cardCornerDp.value).isLessThan(balanced.cardCornerDp.value)
        assertThat(balanced.cardCornerDp.value).isLessThan(soft.cardCornerDp.value)

        assertThat(crisp.capsuleCornerDp.value).isLessThan(balanced.capsuleCornerDp.value)
        assertThat(balanced.capsuleCornerDp.value).isLessThan(soft.capsuleCornerDp.value)

        assertThat(balanced.cardCornerDp).isEqualTo(20.dp)
        assertThat(balanced.sheetCornerDp).isEqualTo(28.dp)
        assertThat(balanced.capsuleCornerDp).isEqualTo(28.dp)
        assertThat(balanced.dockCornerDp).isEqualTo(32.dp)
        assertThat(balanced.chipCornerDp).isEqualTo(10.dp)
        assertThat(balanced.tileCornerDp).isEqualTo(8.dp)
    }

    @Test
    fun studyTrackerShapes_clampsRadiusScaleAndMapsMaterial3Shapes() {
        val minScaled = StudyTrackerShapes.forStyle(
            cornerStyle = StudyTrackerCornerStyle.BALANCED_SQUIRCLE,
            radiusScale = 0.05f,
        )
        assertThat(minScaled.radiusScale).isEqualTo(MIN_CORNER_RADIUS_SCALE)

        val maxScaled = StudyTrackerShapes.forStyle(
            cornerStyle = StudyTrackerCornerStyle.BALANCED_SQUIRCLE,
            radiusScale = 4.0f,
        )
        assertThat(maxScaled.radiusScale).isEqualTo(MAX_CORNER_RADIUS_SCALE)

        val nanScaled = StudyTrackerShapes.forStyle(
            cornerStyle = StudyTrackerCornerStyle.BALANCED_SQUIRCLE,
            radiusScale = Float.NaN,
            continuousCorners = false,
        )
        assertThat(nanScaled.radiusScale).isEqualTo(1.0f)
        assertThat(nanScaled.continuousCorners).isFalse()

        val m3 = maxScaled.toMaterial3Shapes()
        assertThat(m3.extraSmall).isEqualTo(maxScaled.tile)
        assertThat(m3.small).isEqualTo(maxScaled.chip)
        assertThat(m3.medium).isEqualTo(maxScaled.control)
        assertThat(m3.large).isEqualTo(maxScaled.card)
        assertThat(m3.extraLarge).isEqualTo(maxScaled.sheet)
    }

    @Test
    fun studyTrackerDensity_scalesRowHeightWhilePreserving48DpTouchTarget() {
        val compact = StudyTrackerSpacing.forDensity(StudyTrackerDensity.COMPACT)
        val comfortable = StudyTrackerSpacing.forDensity(StudyTrackerDensity.COMFORTABLE)
        val spacious = StudyTrackerSpacing.forDensity(StudyTrackerDensity.SPACIOUS)

        assertThat(compact.rowHeight).isEqualTo(52.dp)
        assertThat(comfortable.rowHeight).isEqualTo(60.dp)
        assertThat(spacious.rowHeight).isEqualTo(68.dp)

        // Minimum accessible tap target is invariant across all density profiles.
        assertThat(compact.touchTargetMin).isEqualTo(48.dp)
        assertThat(comfortable.touchTargetMin).isEqualTo(48.dp)
        assertThat(spacious.touchTargetMin).isEqualTo(48.dp)
    }

    @Test
    fun typographyPairings_alwaysEnforceTabularNumerals() {
        for (pairing in StudyTrackerTypographyPairing.entries) {
            val regular = StudyTrackerTypography.forPairing(pairing, slashedZero = false)
            assertThat(regular.deskHeroTimer.fontFeatureSettings).isEqualTo(TABULAR_NUMERALS_FEATURE)
            assertThat(regular.todayHeroTimer.fontFeatureSettings).isEqualTo(TABULAR_NUMERALS_FEATURE)
            assertThat(regular.capsuleTimer.fontFeatureSettings).isEqualTo(TABULAR_NUMERALS_FEATURE)
            assertThat(regular.metric.fontFeatureSettings).isEqualTo(TABULAR_NUMERALS_FEATURE)

            val slashed = StudyTrackerTypography.forPairing(pairing, slashedZero = true)
            assertThat(slashed.deskHeroTimer.fontFeatureSettings).isEqualTo(TABULAR_SLASHED_ZERO_FEATURE)
            assertThat(slashed.todayHeroTimer.fontFeatureSettings).isEqualTo(TABULAR_SLASHED_ZERO_FEATURE)
        }
    }

    @Test
    fun agslSurfaceGrain_gatesApi33ReduceTransparencyAndOpacityCeiling() {
        assertThat(clampSurfaceGrainOpacity(-0.2f)).isEqualTo(0f)
        assertThat(clampSurfaceGrainOpacity(Float.NaN)).isEqualTo(0f)
        assertThat(clampSurfaceGrainOpacity(0.5f)).isEqualTo(MAX_SURFACE_GRAIN_OPACITY)
        assertThat(clampSurfaceGrainOpacity(0.02f)).isEqualTo(0.02f)

        // API 31–32: no-op
        assertThat(
            shouldRenderSurfaceGrain(sdkInt = 31, enabled = true, reduceTransparency = false, opacity = 0.02f),
        ).isFalse()
        assertThat(
            shouldRenderSurfaceGrain(sdkInt = 32, enabled = true, reduceTransparency = false, opacity = 0.02f),
        ).isFalse()

        // API 33+ with reduceTransparency == true: no-op
        assertThat(
            shouldRenderSurfaceGrain(sdkInt = 33, enabled = true, reduceTransparency = true, opacity = 0.02f),
        ).isFalse()

        // API 33+ normal: enabled
        assertThat(
            shouldRenderSurfaceGrain(sdkInt = 33, enabled = true, reduceTransparency = false, opacity = 0.02f),
        ).isTrue()
    }
}
