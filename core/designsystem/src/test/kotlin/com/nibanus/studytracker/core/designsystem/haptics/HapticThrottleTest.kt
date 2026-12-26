package com.nibanus.studytracker.core.designsystem.haptics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HapticThrottleTest {

    @Test
    fun scrubThrottle_enforcesMinimum24MsIntervalBetweenTicks() {
        val throttle = HapticThrottle(minIntervalMs = SCRUB_HAPTIC_MIN_INTERVAL_MS)

        assertThat(SCRUB_HAPTIC_MIN_INTERVAL_MS).isEqualTo(24L)
        assertThat(throttle.tryAcquire(1000L)).isTrue()
        assertThat(throttle.tryAcquire(1000L)).isFalse()
        assertThat(throttle.tryAcquire(1012L)).isFalse()
        assertThat(throttle.tryAcquire(1023L)).isFalse()
        assertThat(throttle.tryAcquire(1024L)).isTrue()
        assertThat(throttle.tryAcquire(1047L)).isFalse()
        assertThat(throttle.tryAcquire(1048L)).isTrue()

        throttle.reset()
        assertThat(throttle.tryAcquire(1050L)).isTrue()
    }
}
