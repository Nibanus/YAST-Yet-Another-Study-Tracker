package com.nibanus.studytracker.core.timer

import java.time.ZoneId

/**
 * Deterministic clock abstraction separating strictly monotonic elapsed time
 * (immune to NTP/DST/manual clock jumps) from wall-clock timeline anchors.
 */
interface MonotonicClock {
    /** Monotonic milliseconds since device boot, including CPU deep sleep / Doze. */
    fun elapsedRealtimeMs(): Long

    /** Current UTC wall-clock epoch milliseconds for timeline & day-reset placement. */
    fun currentWallUtcMs(): Long

    /** Current device timezone ID. */
    fun systemZoneId(): ZoneId
}
