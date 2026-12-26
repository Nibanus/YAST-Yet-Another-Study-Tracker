package com.nibanus.studytracker.feature.planner

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.StudyDayKey
import org.junit.Test

class PlannerUiHelpersTest {

    @Test
    fun oemBatteryGuideResolver_detectsAllMajorAndroidManufacturersWithTwoSteps() {
        val samsung = OemBatteryGuideResolver.resolve(manufacturer = "Samsung", brand = "samsung")
        assertThat(samsung.family).isEqualTo(OemFamily.SAMSUNG)
        assertThat(samsung.steps).hasSize(2)
        assertThat(samsung.oemDisplayName).contains("Samsung")

        val xiaomi = OemBatteryGuideResolver.resolve(manufacturer = "Xiaomi", brand = "POCO")
        assertThat(xiaomi.family).isEqualTo(OemFamily.XIAOMI)
        assertThat(xiaomi.steps).hasSize(2)

        val redmi = OemBatteryGuideResolver.resolve(manufacturer = "Redmi", brand = "redmi")
        assertThat(redmi.family).isEqualTo(OemFamily.XIAOMI)

        val onePlus = OemBatteryGuideResolver.resolve(manufacturer = "OnePlus", brand = "OnePlus")
        assertThat(onePlus.family).isEqualTo(OemFamily.ONEPLUS_OPPO_REALME)
        assertThat(onePlus.steps).hasSize(2)

        val realme = OemBatteryGuideResolver.resolve(manufacturer = "realme", brand = "realme")
        assertThat(realme.family).isEqualTo(OemFamily.ONEPLUS_OPPO_REALME)

        val vivo = OemBatteryGuideResolver.resolve(manufacturer = "vivo", brand = "iQOO")
        assertThat(vivo.family).isEqualTo(OemFamily.VIVO)
        assertThat(vivo.steps).hasSize(2)

        val honor = OemBatteryGuideResolver.resolve(manufacturer = "HONOR", brand = "HONOR")
        assertThat(honor.family).isEqualTo(OemFamily.HUAWEI_HONOR)
        assertThat(honor.steps).hasSize(2)

        val pixel = OemBatteryGuideResolver.resolve(manufacturer = "Google", brand = "google")
        assertThat(pixel.family).isEqualTo(OemFamily.PIXEL_STOCK)
        assertThat(pixel.steps).hasSize(2)

        val fallback = OemBatteryGuideResolver.resolve(manufacturer = "Fairphone", brand = "Fairphone")
        assertThat(fallback.family).isEqualTo(OemFamily.PIXEL_STOCK)
        assertThat(fallback.steps).hasSize(2)
    }

    @Test
    fun moveListItem_reordersForwardBackwardAndHandlesInvalidBoundsSafely() {
        val original = listOf("Math", "Physics", "CS", "History")

        assertThat(moveListItem(original, fromIndex = 0, toIndex = 2))
            .containsExactly("Physics", "CS", "Math", "History")
            .inOrder()

        assertThat(moveListItem(original, fromIndex = 3, toIndex = 1))
            .containsExactly("Math", "History", "Physics", "CS")
            .inOrder()

        assertThat(moveListItem(original, fromIndex = 2, toIndex = 2)).isEqualTo(original)
        assertThat(moveListItem(original, fromIndex = -1, toIndex = 2)).isEqualTo(original)
        assertThat(moveListItem(original, fromIndex = 1, toIndex = 10)).isEqualTo(original)
    }

    @Test
    fun datePickerUtcMillisConversion_roundTripsStudyDayKeyWithoutTimezoneDrift() {
        val samples = listOf(
            StudyDayKey(20260101),
            StudyDayKey(20261226),
            StudyDayKey(20261231),
            StudyDayKey(20280229), // leap day
        )

        samples.forEach { dayKey ->
            val utcMillis = studyDayKeyToUtcPickerMillis(dayKey)
            assertThat(utcPickerMillisToStudyDayKey(utcMillis)).isEqualTo(dayKey)
        }
    }

    @Test
    fun stationaryDragReorder_swapsSmoothlyAcrossVariableHeightsWithoutJumpOrFeedback() {
        val heights = listOf(64f, 80f, 64f) // slot tops: [0, 64, 144], centers: [32, 104, 176]

        assertThat(findSlotIndexAtY(10f, heights)).isEqualTo(0)
        assertThat(findSlotIndexAtY(90f, heights)).isEqualTo(1)
        assertThat(findSlotIndexAtY(160f, heights)).isEqualTo(2)
        assertThat(findSlotIndexAtY(-5f, heights)).isEqualTo(-1)
        assertThat(findSlotIndexAtY(250f, heights)).isEqualTo(-1)

        // Dragging item 0 (h=64) down to visualTop=76 -> center=108 > slot1 center (104) -> swaps to index 1!
        val stepDown = resolveStationaryDragStep(
            currentIndex = 0,
            draggedVisualTopY = 76f,
            rowHeightsPx = heights,
        )
        assertThat(stepDown.newIndex).isEqualTo(1)
        assertThat(stepDown.swapCount).isEqualTo(1)
        // New slot1 top is 80f (after h=80 moved to slot0), so translationY = 76 - 80 = -4f (continuous visual position!)
        assertThat(stepDown.clampedTranslationY).isWithin(0.01f).of(-4f)

        // Dragging item 2 (h=64) up to visualTop=20 (center=52) crosses slot1 (center=104) -> index 1,
        // stopping before slot0's center (32) with continuous translationY = 20 - 64 = -44f.
        val stepUpOne = resolveStationaryDragStep(
            currentIndex = 2,
            draggedVisualTopY = 20f,
            rowHeightsPx = heights,
        )
        assertThat(stepUpOne.newIndex).isEqualTo(1)
        assertThat(stepUpOne.swapCount).isEqualTo(1)
        assertThat(stepUpOne.clampedTranslationY).isWithin(0.01f).of(-44f)

        // Dragging item 2 (h=64) further up to visualTop=-2 (center=30 < slot0 center 32) crosses both -> index 0,
        // and clamps visualTop cleanly to 0f at the top boundary.
        val stepAllUp = resolveStationaryDragStep(
            currentIndex = 2,
            draggedVisualTopY = -2f,
            rowHeightsPx = heights,
        )
        assertThat(stepAllUp.newIndex).isEqualTo(0)
        assertThat(stepAllUp.swapCount).isEqualTo(2)
        assertThat(stepAllUp.clampedTranslationY).isWithin(0.01f).of(0f)

        // Over-dragging past top boundary clamps cleanly to visualTop = 0f
        val clampedTop = resolveStationaryDragStep(
            currentIndex = 0,
            draggedVisualTopY = -40f,
            rowHeightsPx = heights,
        )
        assertThat(clampedTop.newIndex).isEqualTo(0)
        assertThat(clampedTop.clampedTranslationY).isWithin(0.01f).of(0f)
    }
}
