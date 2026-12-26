package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecurrenceMaskTest {

    @Test
    fun constants_matchExactIso7BitPositions() {
        assertThat(RecurrenceMask.NONE).isEqualTo(0)
        assertThat(RecurrenceMask.MONDAY).isEqualTo(1)
        assertThat(RecurrenceMask.TUESDAY).isEqualTo(2)
        assertThat(RecurrenceMask.WEDNESDAY).isEqualTo(4)
        assertThat(RecurrenceMask.THURSDAY).isEqualTo(8)
        assertThat(RecurrenceMask.FRIDAY).isEqualTo(16)
        assertThat(RecurrenceMask.SATURDAY).isEqualTo(32)
        assertThat(RecurrenceMask.SUNDAY).isEqualTo(64)
        assertThat(RecurrenceMask.WEEKDAYS).isEqualTo(0b0011111)
        assertThat(RecurrenceMask.WEEKENDS).isEqualTo(0b1100000)
        assertThat(RecurrenceMask.EVERY_DAY).isEqualTo(0b1111111)
    }

    @Test
    fun isScheduledForDay_mapsMonThroughSunAccurately() {
        // 2026-12-21 is Monday .. 2026-12-27 is Sunday
        val mon = StudyDayKey(20261221)
        val wed = StudyDayKey(20261223)
        val fri = StudyDayKey(20261225)
        val sat = StudyDayKey(20261226)
        val sun = StudyDayKey(20261227)

        val mwf = RecurrenceMask.MONDAY or RecurrenceMask.WEDNESDAY or RecurrenceMask.FRIDAY
        assertThat(RecurrenceMask.isScheduledForDay(mwf, mon)).isTrue()
        assertThat(RecurrenceMask.isScheduledForDay(mwf, wed)).isTrue()
        assertThat(RecurrenceMask.isScheduledForDay(mwf, fri)).isTrue()
        assertThat(RecurrenceMask.isScheduledForDay(mwf, sat)).isFalse()
        assertThat(RecurrenceMask.isScheduledForDay(mwf, sun)).isFalse()

        assertThat(RecurrenceMask.isScheduledForDay(RecurrenceMask.WEEKDAYS, fri)).isTrue()
        assertThat(RecurrenceMask.isScheduledForDay(RecurrenceMask.WEEKDAYS, sat)).isFalse()
        assertThat(RecurrenceMask.isScheduledForDay(RecurrenceMask.WEEKENDS, sat)).isTrue()
        assertThat(RecurrenceMask.isScheduledForDay(RecurrenceMask.WEEKENDS, sun)).isTrue()
        assertThat(RecurrenceMask.isScheduledForDay(RecurrenceMask.WEEKENDS, mon)).isFalse()
        assertThat(RecurrenceMask.isScheduledForDay(RecurrenceMask.NONE, mon)).isFalse()
    }

    @Test
    fun toggleWeekday_andLabelSummary_behaveDeterministically() {
        var mask = RecurrenceMask.NONE
        assertThat(RecurrenceMask.labelSummary(mask)).isEqualTo("None")
        assertThat(RecurrenceMask.isRecurring(mask)).isFalse()

        mask = RecurrenceMask.toggleWeekday(mask, 1) // Mon
        mask = RecurrenceMask.toggleWeekday(mask, 3) // Wed
        mask = RecurrenceMask.toggleWeekday(mask, 5) // Fri
        assertThat(RecurrenceMask.isRecurring(mask)).isTrue()
        assertThat(RecurrenceMask.labelSummary(mask)).isEqualTo("Mon, Wed, Fri")
        assertThat(RecurrenceMask.toIsoWeekdays(mask)).containsExactly(1, 3, 5).inOrder()

        // Toggling Wed off leaves Mon, Fri
        mask = RecurrenceMask.toggleWeekday(mask, 3)
        assertThat(RecurrenceMask.labelSummary(mask)).isEqualTo("Mon, Fri")

        // Standard preset summaries
        assertThat(RecurrenceMask.labelSummary(RecurrenceMask.EVERY_DAY)).isEqualTo("Every day")
        assertThat(RecurrenceMask.labelSummary(RecurrenceMask.WEEKDAYS)).isEqualTo("Weekdays")
        assertThat(RecurrenceMask.labelSummary(RecurrenceMask.WEEKENDS)).isEqualTo("Weekends")

        // High bits above bit 6 are stripped cleanly by normalize
        assertThat(RecurrenceMask.normalize(0xFF)).isEqualTo(RecurrenceMask.EVERY_DAY)
    }
}
