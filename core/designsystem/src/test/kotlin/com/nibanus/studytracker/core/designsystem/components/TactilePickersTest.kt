package com.nibanus.studytracker.core.designsystem.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TactilePickersTest {

    @Test
    fun tactileRulerPicker_snapsClampsAndMapsStepIndicesDeterministically() {
        // 5-minute Pomodoro ruler from 5..120m (24 ticks)
        assertThat(rulerStepCount(minValue = 5, maxValue = 120, step = 5)).isEqualTo(24)
        assertThat(snapRulerValue(rawValue = 23.2f, minValue = 5, maxValue = 120, step = 5)).isEqualTo(25)
        assertThat(snapRulerValue(rawValue = 22.4f, minValue = 5, maxValue = 120, step = 5)).isEqualTo(20)
        assertThat(snapRulerValue(rawValue = -10f, minValue = 5, maxValue = 120, step = 5)).isEqualTo(5)
        assertThat(snapRulerValue(rawValue = 999f, minValue = 5, maxValue = 120, step = 5)).isEqualTo(120)
        assertThat(snapRulerValue(rawValue = Float.NaN, minValue = 5, maxValue = 120, step = 5)).isEqualTo(5)

        assertThat(rulerIndexForValue(value = 25, minValue = 5, maxValue = 120, step = 5)).isEqualTo(4)
        assertThat(rulerValueAtIndex(index = 4, minValue = 5, maxValue = 120, step = 5)).isEqualTo(25)
        assertThat(rulerValueAtIndex(index = -3, minValue = 5, maxValue = 120, step = 5)).isEqualTo(5)
        assertThat(rulerValueAtIndex(index = 999, minValue = 5, maxValue = 120, step = 5)).isEqualTo(120)

        assertThat(isMajorRulerTick(index = 0, majorTickInterval = 5)).isTrue()
        assertThat(isMajorRulerTick(index = 5, majorTickInterval = 5)).isTrue()
        assertThat(isMajorRulerTick(index = 3, majorTickInterval = 5)).isFalse()
    }

    @Test
    fun tactileWheelTimePicker_normalizesTimeAndComputes3dPerspective() {
        assertThat(normalizeHour24(0)).isEqualTo(0)
        assertThat(normalizeHour24(24)).isEqualTo(0)
        assertThat(normalizeHour24(-1)).isEqualTo(23)
        assertThat(normalizeMinute(60)).isEqualTo(0)
        assertThat(normalizeMinute(-5)).isEqualTo(55)

        val centered = computeWheelItemVisual(0f, reducedMotion = false)
        assertThat(centered.rotationXDegrees).isEqualTo(0f)
        assertThat(centered.scaleY).isEqualTo(1f)
        assertThat(centered.alpha).isEqualTo(1f)

        val above = computeWheelItemVisual(-1f, reducedMotion = false)
        val below = computeWheelItemVisual(1f, reducedMotion = false)
        assertThat(above.rotationXDegrees).isGreaterThan(0f)
        assertThat(below.rotationXDegrees).isLessThan(0f)
        assertThat(above.alpha).isLessThan(1f)
        assertThat(below.scaleY).isLessThan(1f)

        val reduced = computeWheelItemVisual(2f, reducedMotion = true)
        assertThat(reduced.rotationXDegrees).isEqualTo(0f)
        assertThat(reduced.scaleY).isEqualTo(1f)
        assertThat(reduced.alpha).isLessThan(1f)
    }

    @Test
    fun tactilePillSlider_mapsFractionsAndQuantizesStepsCleanly() {
        val range = 0f..20f
        assertThat(fractionForSliderValue(10f, range)).isWithin(0.001f).of(0.5f)
        assertThat(fractionForSliderValue(-5f, range)).isEqualTo(0f)
        assertThat(fractionForSliderValue(50f, range)).isEqualTo(1f)
        assertThat(fractionForSliderValue(Float.NaN, range)).isEqualTo(0f)

        // Continuous mapping
        assertThat(valueForSliderFraction(0.75f, range, steps = 0)).isWithin(0.001f).of(15f)
        // Quantized mapping (steps = 3 -> 4 intervals -> 0, 5, 10, 15, 20)
        assertThat(valueForSliderFraction(0.30f, range, steps = 3)).isWithin(0.001f).of(5f)
        assertThat(valueForSliderFraction(0.45f, range, steps = 3)).isWithin(0.001f).of(10f)
        assertThat(valueForSliderFraction(1.4f, range, steps = 3)).isWithin(0.001f).of(20f)
    }

    @Test
    fun holdToConfirmButton_computesRisingHapticMilestones() {
        assertThat(computeHoldMilestoneIndex(0f)).isEqualTo(-1)
        assertThat(computeHoldMilestoneIndex(0.24f)).isEqualTo(-1)
        assertThat(computeHoldMilestoneIndex(0.25f)).isEqualTo(0)
        assertThat(computeHoldMilestoneIndex(0.55f)).isEqualTo(1)
        assertThat(computeHoldMilestoneIndex(0.80f)).isEqualTo(2)
        assertThat(computeHoldMilestoneIndex(Float.NaN)).isEqualTo(-1)
    }
}
