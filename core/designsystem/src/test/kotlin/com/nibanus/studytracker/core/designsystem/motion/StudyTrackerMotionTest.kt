package com.nibanus.studytracker.core.designsystem.motion

import androidx.compose.animation.core.Spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StudyTrackerMotionTest {

    @Test
    fun rubberBandOffset_returnsZeroForZeroDistanceOrInvalidParams() {
        assertThat(rubberBandOffset(distance = 0f, dimension = 300f)).isEqualTo(0f)
        assertThat(rubberBandOffset(distance = 120f, dimension = 0f)).isEqualTo(0f)
        assertThat(rubberBandOffset(distance = 120f, dimension = -50f)).isEqualTo(0f)
        assertThat(rubberBandOffset(distance = 120f, dimension = 300f, constant = 0f)).isEqualTo(0f)
        assertThat(rubberBandOffset(distance = 120f, dimension = 300f, constant = -0.5f)).isEqualTo(0f)
    }

    @Test
    fun rubberBandOffset_isOddSymmetricMonotonicAndStrictlyBoundedByDimension() {
        val dimension = 240f
        val d1 = 40f
        val d2 = 160f
        val dHuge = 1_000_000f

        val r1 = rubberBandOffset(d1, dimension)
        val r2 = rubberBandOffset(d2, dimension)
        val rHuge = rubberBandOffset(dHuge, dimension)

        // Exact analytical value: (40 * 240 * 0.55) / (240 + 0.55 * 40) = 5280 / 262
        assertThat(r1).isWithin(0.001f).of(5280f / 262f)
        assertThat(r2).isGreaterThan(r1)
        assertThat(rHuge).isLessThan(dimension)
        assertThat(rHuge).isGreaterThan(dimension * 0.99f)

        // Odd symmetry for opposite drag direction
        assertThat(rubberBandOffset(-d2, dimension)).isWithin(0.0001f).of(-r2)
    }

    @Test
    fun projectMomentum_matchesAppleExponentialDecelerationFormula() {
        assertThat(projectMomentum(0f)).isEqualTo(0f)

        // 1000 px/s at decelRate 0.998 -> (1000 / 1000) * 0.998 / 0.002 = 499 px
        assertThat(projectMomentum(velocityPxPerSec = 1000f, decelRate = 0.998f))
            .isWithin(0.05f)
            .of(499f)

        // Opposite sign symmetry
        assertThat(projectMomentum(velocityPxPerSec = -1000f, decelRate = 0.998f))
            .isWithin(0.05f)
            .of(-499f)

        // Tighter capsule deceleration (0.992): (1000 / 1000) * 0.992 / 0.008 = 124 px
        assertThat(projectMomentum(velocityPxPerSec = 1000f, decelRate = 0.992f))
            .isWithin(0.05f)
            .of(124f)

        // Endpoint convenience adds currentPx
        assertThat(projectEndpoint(currentPx = 100f, velocityPxPerSec = 1000f, decelRate = 0.992f))
            .isWithin(0.05f)
            .of(224f)
    }

    @Test
    fun projectMomentum_clampsOutOfRangeDecelRatesWithoutInfinityOrNaN() {
        val high = projectMomentum(velocityPxPerSec = 500f, decelRate = 1.5f)
        val low = projectMomentum(velocityPxPerSec = 500f, decelRate = -0.2f)
        assertThat(high.isFinite()).isTrue()
        assertThat(low.isFinite()).isTrue()
    }

    @Test
    fun springTokens_matchSpecificationAndRespectReducedMotion() {
        assertThat(StudyTrackerMotion.SpringPress.dampingRatio).isEqualTo(Spring.DampingRatioNoBouncy)
        assertThat(StudyTrackerMotion.SpringPress.stiffness).isEqualTo(1600f)

        assertThat(StudyTrackerMotion.SpringDetent.dampingRatio).isEqualTo(0.78f)
        assertThat(StudyTrackerMotion.SpringDetent.stiffness).isEqualTo(550f)

        assertThat(StudyTrackerMotion.SpringSheet.dampingRatio).isEqualTo(Spring.DampingRatioNoBouncy)
        assertThat(StudyTrackerMotion.SpringSheet.stiffness).isEqualTo(460f)

        assertThat(StudyTrackerMotion.SpringMorph.dampingRatio).isEqualTo(Spring.DampingRatioNoBouncy)
        assertThat(StudyTrackerMotion.SpringMorph.stiffness).isEqualTo(420f)

        assertThat(StudyTrackerMotion.SpringSettle.dampingRatio).isEqualTo(Spring.DampingRatioNoBouncy)
        assertThat(StudyTrackerMotion.SpringSettle.stiffness).isEqualTo(1200f)

        assertThat(StudyTrackerMotion.SpringExitFast.dampingRatio).isEqualTo(Spring.DampingRatioNoBouncy)
        assertThat(StudyTrackerMotion.SpringExitFast.stiffness).isEqualTo(1400f)

        // Reduced motion removes overshoot from underdamped springs
        val clampedDetent = StudyTrackerMotion.SpringDetent.respectingReducedMotion(reducedMotion = true)
        assertThat(clampedDetent.dampingRatio).isEqualTo(Spring.DampingRatioNoBouncy)
        assertThat(clampedDetent.stiffness).isAtLeast(1200f)
    }

    @Test
    fun tactilePressScale_usesZeroOverheadModifierNodeElementInsteadOfComposed() {
        val modA = Modifier.tactilePressScale(pressedScale = 0.96f, enabled = true)
        val modB = Modifier.tactilePressScale(pressedScale = 0.96f, enabled = true)
        val modClamped = Modifier.tactilePressScale(pressedScale = 0.50f, enabled = true)
        val modMin = Modifier.tactilePressScale(pressedScale = 0.85f, enabled = true)

        assertThat(modA).isInstanceOf(ModifierNodeElement::class.java)
        assertThat(modA).isEqualTo(modB)
        assertThat(modClamped).isEqualTo(modMin)
    }
}
