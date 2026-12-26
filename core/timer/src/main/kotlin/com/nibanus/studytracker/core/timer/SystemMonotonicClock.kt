package com.nibanus.studytracker.core.timer

import android.os.SystemClock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SystemMonotonicClock @Inject constructor() : MonotonicClock {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override fun currentWallUtcMs(): Long = System.currentTimeMillis()

    override fun systemZoneId(): ZoneId = ZoneId.systemDefault()
}
