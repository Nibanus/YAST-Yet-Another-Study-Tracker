package com.nibanus.studytracker.core.designsystem.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RollingTabularTextTest {

    @Test
    fun computeRollingCharacterSlots_anchorsIndicesFromRightAndFlagsDigits() {
        val slots = computeRollingCharacterSlots("04:32:18", dimTrailingSeconds = true)
        assertThat(slots).hasSize(8)

        // Rightmost character ('8') has indexFromRight == 0; leftmost ('0') has indexFromRight == 7.
        assertThat(slots.map { it.indexFromRight }).containsExactly(7, 6, 5, 4, 3, 2, 1, 0).inOrder()
        assertThat(slots.map { it.isAnimatableDigit })
            .containsExactly(true, true, false, true, true, false, true, true)
            .inOrder()

        // Trailing ":18" (last 3 slots) are dimmed when dimTrailingSeconds == true.
        assertThat(slots.map { it.isDimmedSecond })
            .containsExactly(false, false, false, false, false, true, true, true)
            .inOrder()
    }

    @Test
    fun computeRollingCharacterSlots_doesNotDimNonSecondStringsOrWhenDisabled() {
        val disabled = computeRollingCharacterSlots("04:32:18", dimTrailingSeconds = false)
        assertThat(disabled.none { it.isDimmedSecond }).isTrue()

        val metric = computeRollingCharacterSlots("34h 18m", dimTrailingSeconds = true)
        assertThat(metric.none { it.isDimmedSecond }).isTrue()

        val shortStr = computeRollingCharacterSlots(":18", dimTrailingSeconds = true)
        assertThat(shortStr.none { it.isDimmedSecond }).isTrue()

        val hundredHours = computeRollingCharacterSlots("100:00:05", dimTrailingSeconds = true)
        assertThat(hundredHours.takeLast(3).all { it.isDimmedSecond }).isTrue()
        assertThat(hundredHours.dropLast(3).none { it.isDimmedSecond }).isTrue()
    }

    @Test
    fun computeChangedDigitSlotIndices_onlyReportsChangedNumericSlots() {
        // Single second increment: only rightmost digit (indexFromRight == 0) changed.
        assertThat(computeChangedDigitSlotIndices("04:32:18", "04:32:19"))
            .containsExactly(0)

        // Minute rollover: seconds (0, 1) and minute ones (3) changed; colon (2) ignored.
        assertThat(computeChangedDigitSlotIndices("04:32:59", "04:33:00"))
            .containsExactly(0, 1, 3)

        // Length growth 9:59 -> 10:00 preserves rightmost slot alignment and adds new leading slot (4).
        assertThat(computeChangedDigitSlotIndices("9:59", "10:00"))
            .containsExactly(0, 1, 3, 4)

        // Length growth 99:59:59 -> 100:00:00 flags all changed digit slots including new hundreds slot (8).
        assertThat(computeChangedDigitSlotIndices("99:59:59", "100:00:00"))
            .containsExactly(0, 1, 3, 4, 6, 7, 8)

        // Identical text reports empty set.
        assertThat(computeChangedDigitSlotIndices("12:34:56", "12:34:56")).isEmpty()
    }
}
