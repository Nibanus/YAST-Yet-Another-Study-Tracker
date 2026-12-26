package com.nibanus.studytracker.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DurationFormatterTest {

    @Test
    fun formatHhMmSs_formatsZeroSubHourMultiHourAndTripleDigitHours() {
        assertThat(DurationFormatter.formatHhMmSs(0L)).isEqualTo("00:00:00")
        assertThat(DurationFormatter.formatHhMmSs(-5_000L)).isEqualTo("00:00:00")
        assertThat(DurationFormatter.formatHhMmSs(999L)).isEqualTo("00:00:00")
        assertThat(DurationFormatter.formatHhMmSs(5_000L)).isEqualTo("00:00:05")
        assertThat(DurationFormatter.formatHhMmSs(5 * 60_000L + 9_000L)).isEqualTo("00:05:09")
        assertThat(DurationFormatter.formatHhMmSs(3_600_000L + 23 * 60_000L + 45_000L)).isEqualTo("01:23:45")
        assertThat(DurationFormatter.formatHhMmSs(100L * 3_600_000L + 5 * 60_000L + 9_000L))
            .isEqualTo("100:05:09")
    }

    @Test
    fun formatMmSs_formatsCumulativeMinutes() {
        assertThat(DurationFormatter.formatMmSs(0L)).isEqualTo("00:00")
        assertThat(DurationFormatter.formatMmSs(25 * 60_000L)).isEqualTo("25:00")
        assertThat(DurationFormatter.formatMmSs(90 * 60_000L + 5_000L)).isEqualTo("90:05")
    }

    @Test
    fun formatAdaptive_switchesAtOneHourBoundary() {
        assertThat(DurationFormatter.formatAdaptive(59 * 60_000L + 59_000L)).isEqualTo("59:59")
        assertThat(DurationFormatter.formatAdaptive(60 * 60_000L)).isEqualTo("01:00:00")
    }

    @Test
    fun formatHhMmAndSecondsPadded_matchExpectedSlices() {
        val ms = 2 * 3_600_000L + 7 * 60_000L + 4_000L
        assertThat(DurationFormatter.formatHhMm(ms)).isEqualTo("02:07")
        assertThat(DurationFormatter.formatSecondsPadded(ms)).isEqualTo("04")
    }

    @Test
    fun formatCompact_handlesAllRangesAndOptions() {
        assertThat(DurationFormatter.formatCompact(0L)).isEqualTo("0m")
        assertThat(DurationFormatter.formatCompact(-10_000L)).isEqualTo("0m")
        assertThat(DurationFormatter.formatCompact(45_000L)).isEqualTo("45s")
        assertThat(DurationFormatter.formatCompact(45_000L, showSecondsUnderMinute = false))
            .isEqualTo("<1m")
        assertThat(DurationFormatter.formatCompact(12 * 60_000L + 30_000L)).isEqualTo("12m")
        assertThat(DurationFormatter.formatCompact(2 * 3_600_000L)).isEqualTo("2h")
        assertThat(DurationFormatter.formatCompact(2 * 3_600_000L, showZeroMinutes = true))
            .isEqualTo("2h 0m")
        assertThat(DurationFormatter.formatCompact(3 * 3_600_000L + 42 * 60_000L)).isEqualTo("3h 42m")
    }

    @Test
    fun formatSignedDelta_prefixesPositiveAndNegativeValues() {
        assertThat(DurationFormatter.formatSignedDelta(0L)).isEqualTo("0m")
        assertThat(DurationFormatter.formatSignedDelta(72 * 60_000L)).isEqualTo("+1h 12m")
        assertThat(DurationFormatter.formatSignedDelta(-24 * 60_000L)).isEqualTo("-24m")
    }
}
