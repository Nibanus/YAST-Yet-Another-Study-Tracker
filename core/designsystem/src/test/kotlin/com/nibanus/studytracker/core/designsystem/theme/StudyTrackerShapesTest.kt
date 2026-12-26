package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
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

        assertThat(crisp.dockCornerDp.value).isLessThan(balanced.dockCornerDp.value)
        assertThat(balanced.dockCornerDp.value).isLessThan(soft.dockCornerDp.value)

        assertThat(balanced.cardCornerDp).isEqualTo(22.dp)
        assertThat(balanced.sheetCornerDp).isEqualTo(28.dp)
        assertThat(balanced.capsuleCornerDp).isEqualTo(28.dp)
        assertThat(balanced.dockCornerDp).isEqualTo(28.dp)
        assertThat(balanced.controlCornerDp).isEqualTo(14.dp)
        assertThat(balanced.chipCornerDp).isEqualTo(12.dp)
        assertThat(balanced.blockCornerDp).isEqualTo(10.dp)
        assertThat(balanced.tileCornerDp).isEqualTo(6.dp)
        assertThat(balanced.pill).isEqualTo(CircleShape)
    }

    @Test
    fun studyTrackerShapes_allSlotsProduceHardwareAnalyticRoundedOutlines() {
        val density = Density(density = 2.75f, fontScale = 1f)
        val sampleSize = Size(width = 360f, height = 140f)

        for (style in StudyTrackerCornerStyle.entries) {
            val shapes = StudyTrackerShapes.forStyle(style)
            val uniformSlots = listOf(
                shapes.tile,
                shapes.block,
                shapes.chip,
                shapes.control,
                shapes.card,
                shapes.pill,
                shapes.capsule,
                shapes.dock,
            )
            for (slot in uniformSlots) {
                assertThat(slot).isInstanceOf(RoundedCornerShape::class.java)
                val outline = slot.createOutline(sampleSize, LayoutDirection.Ltr, density)
                assertThat(outline).isInstanceOf(Outline.Rounded::class.java)
            }

            // Sheet uses top-only RoundedCornerShape (0dp bottom corners).
            assertThat(shapes.sheet).isInstanceOf(RoundedCornerShape::class.java)
            val expectedTopPx = with(density) { shapes.sheetCornerDp.toPx() }
            assertThat(shapes.sheet.topStart.toPx(sampleSize, density)).isWithin(0.01f).of(expectedTopPx)
            assertThat(shapes.sheet.topEnd.toPx(sampleSize, density)).isWithin(0.01f).of(expectedTopPx)
            assertThat(shapes.sheet.bottomStart.toPx(sampleSize, density)).isEqualTo(0f)
            assertThat(shapes.sheet.bottomEnd.toPx(sampleSize, density)).isEqualTo(0f)
        }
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

        assertThat(compact.rowHeight).isEqualTo(56.dp)
        assertThat(comfortable.rowHeight).isEqualTo(70.dp)
        assertThat(spacious.rowHeight).isEqualTo(76.dp)

        // Generous Apple breathing-room defaults on COMFORTABLE.
        assertThat(comfortable.screenHorizontal).isEqualTo(22.dp)
        assertThat(comfortable.sectionGap).isEqualTo(28.dp)
        assertThat(comfortable.cardPadding).isEqualTo(20.dp)

        // Horizontal breathing margin stays generous across all densities; vertical rhythm scales.
        assertThat(compact.screenHorizontal).isEqualTo(22.dp)
        assertThat(spacious.screenHorizontal).isEqualTo(22.dp)
        assertThat(compact.sectionGap.value).isLessThan(comfortable.sectionGap.value)
        assertThat(spacious.sectionGap.value).isGreaterThan(comfortable.sectionGap.value)
        assertThat(compact.cardPadding.value).isLessThan(comfortable.cardPadding.value)
        assertThat(spacious.cardPadding.value).isGreaterThan(comfortable.cardPadding.value)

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
    fun agslSurfaceGrain_disabledByDefaultAndGatesApi33ReduceTransparencyAndOpacityCeiling() {
        assertThat(clampSurfaceGrainOpacity(-0.2f)).isEqualTo(0f)
        assertThat(clampSurfaceGrainOpacity(Float.NaN)).isEqualTo(0f)
        assertThat(clampSurfaceGrainOpacity(0.5f)).isEqualTo(MAX_SURFACE_GRAIN_OPACITY)
        assertThat(clampSurfaceGrainOpacity(0.02f)).isEqualTo(0.02f)

        // Disabled by default even on API 33+ unless explicitly opted in.
        assertThat(
            shouldRenderSurfaceGrain(sdkInt = 33, enabled = true, reduceTransparency = false, opacity = 0.02f),
        ).isFalse()

        // Explicit opt-in still gates API 31–32.
        assertThat(
            shouldRenderSurfaceGrain(
                sdkInt = 31,
                enabled = true,
                reduceTransparency = false,
                opacity = 0.02f,
                explicitOptIn = true,
            ),
        ).isFalse()
        assertThat(
            shouldRenderSurfaceGrain(
                sdkInt = 32,
                enabled = true,
                reduceTransparency = false,
                opacity = 0.02f,
                explicitOptIn = true,
            ),
        ).isFalse()

        // Explicit opt-in still gates reduceTransparency == true.
        assertThat(
            shouldRenderSurfaceGrain(
                sdkInt = 33,
                enabled = true,
                reduceTransparency = true,
                opacity = 0.02f,
                explicitOptIn = true,
            ),
        ).isFalse()

        // API 33+ with explicit opt-in & enabled: allowed.
        assertThat(
            shouldRenderSurfaceGrain(
                sdkInt = 33,
                enabled = true,
                reduceTransparency = false,
                opacity = 0.02f,
                explicitOptIn = true,
            ),
        ).isTrue()
    }
}
