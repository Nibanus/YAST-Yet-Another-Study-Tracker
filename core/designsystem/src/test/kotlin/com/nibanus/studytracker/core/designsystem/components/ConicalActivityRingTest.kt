package com.nibanus.studytracker.core.designsystem.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ConicalActivityRingTest {

    @Test
    fun computeConicalRingGeometry_handlesZeroNegativeAndInvalidInputs() {
        val zero = computeConicalRingGeometry(0f)
        assertThat(zero.clampedProgress).isEqualTo(0f)
        assertThat(zero.completedLaps).isEqualTo(0)
        assertThat(zero.primarySweepDegrees).isEqualTo(0f)
        assertThat(zero.overflowSweepDegrees).isEqualTo(0f)
        assertThat(zero.hasOverflowLap).isFalse()
        assertThat(zero.tipAngleDegrees).isEqualTo(-90f)

        assertThat(computeConicalRingGeometry(-0.4f)).isEqualTo(zero)
        assertThat(computeConicalRingGeometry(Float.NaN)).isEqualTo(zero)
        assertThat(computeConicalRingGeometry(Float.NEGATIVE_INFINITY)).isEqualTo(zero)
    }

    @Test
    fun computeConicalRingGeometry_computesSingleLapSweepsAndTipAngles() {
        val quarter = computeConicalRingGeometry(0.25f)
        assertThat(quarter.completedLaps).isEqualTo(0)
        assertThat(quarter.primarySweepDegrees).isWithin(0.01f).of(90f)
        assertThat(quarter.overflowSweepDegrees).isEqualTo(0f)
        assertThat(quarter.hasOverflowLap).isFalse()
        assertThat(quarter.tipAngleDegrees).isWithin(0.01f).of(0f)

        val full = computeConicalRingGeometry(1.0f)
        assertThat(full.completedLaps).isEqualTo(1)
        assertThat(full.primarySweepDegrees).isWithin(0.01f).of(360f)
        assertThat(full.overflowSweepDegrees).isEqualTo(0f)
        assertThat(full.hasOverflowLap).isFalse()
        assertThat(full.tipAngleDegrees).isWithin(0.01f).of(270f)
    }

    @Test
    fun computeConicalRingGeometry_computesMultiLapOverflowPasses() {
        val lapOneQuarter = computeConicalRingGeometry(1.25f)
        assertThat(lapOneQuarter.completedLaps).isEqualTo(1)
        assertThat(lapOneQuarter.primarySweepDegrees).isWithin(0.01f).of(360f)
        assertThat(lapOneQuarter.overflowSweepDegrees).isWithin(0.01f).of(90f)
        assertThat(lapOneQuarter.hasOverflowLap).isTrue()
        assertThat(lapOneQuarter.tipAngleDegrees).isWithin(0.01f).of(0f)

        val exactTwoLaps = computeConicalRingGeometry(2.0f)
        assertThat(exactTwoLaps.completedLaps).isEqualTo(2)
        assertThat(exactTwoLaps.primarySweepDegrees).isWithin(0.01f).of(360f)
        assertThat(exactTwoLaps.overflowSweepDegrees).isWithin(0.01f).of(360f)
        assertThat(exactTwoLaps.hasOverflowLap).isTrue()

        val twoAndHalf = computeConicalRingGeometry(2.5f)
        assertThat(twoAndHalf.completedLaps).isEqualTo(2)
        assertThat(twoAndHalf.overflowSweepDegrees).isWithin(0.01f).of(180f)
        assertThat(twoAndHalf.tipAngleDegrees).isWithin(0.01f).of(90f)
    }
}
