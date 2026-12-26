package com.nibanus.studytracker.core.designsystem.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TabularTimerFormatTest {

    @Test
    fun formatElapsedMillis_handlesEdgeCasesAndDisplayOptions() {
        assertThat(formatElapsedMillis(-5_000L)).isEqualTo("00:00:00")
        assertThat(formatElapsedMillis(0L)).isEqualTo("00:00:00")
        assertThat(formatElapsedMillis(999L)).isEqualTo("00:00:00")
        assertThat(formatElapsedMillis(1_000L)).isEqualTo("00:00:01")
        assertThat(formatElapsedMillis(5_049_000L)).isEqualTo("01:24:09")
        assertThat(formatElapsedMillis(360_000_000L)).isEqualTo("100:00:00")

        assertThat(formatElapsedMillis(150_000L, showSeconds = true, alwaysShowHours = false))
            .isEqualTo("02:30")
        assertThat(formatElapsedMillis(3_661_000L, showSeconds = true, alwaysShowHours = false))
            .isEqualTo("01:01:01")
        assertThat(formatElapsedMillis(5_049_000L, showSeconds = false))
            .isEqualTo("01:24")
    }
}
