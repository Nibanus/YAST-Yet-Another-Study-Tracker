package com.nibanus.studytracker.core.timer

import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.UserPreferences
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler

/**
 * Deterministic test clock synchronized with [TestCoroutineScheduler.currentTime] so coroutine
 * `delay(...)` wakes and monotonic elapsed checks stay in lockstep, while allowing independent
 * wall-clock jumps, timezone changes, and simulated device reboots.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeMonotonicClock(
    private val scheduler: TestCoroutineScheduler,
    initialElapsedMs: Long = 10_000L,
    initialWallUtcMs: Long = 1_766_743_200_000L, // 2025-12-26T10:00:00Z
    var zoneId: ZoneId = ZoneId.of("UTC"),
) : MonotonicClock {
    private var elapsedBaseMs: Long = initialElapsedMs
    private var wallBaseUtcMs: Long = initialWallUtcMs
    private var schedulerAnchorMs: Long = scheduler.currentTime

    override fun elapsedRealtimeMs(): Long =
        elapsedBaseMs + (scheduler.currentTime - schedulerAnchorMs)

    override fun currentWallUtcMs(): Long =
        wallBaseUtcMs + (scheduler.currentTime - schedulerAnchorMs)

    override fun systemZoneId(): ZoneId = zoneId

    /**
     * Simulates an NTP sync or manual user wall-clock change WITHOUT altering monotonic elapsed time.
     */
    fun jumpWallClock(deltaMs: Long) {
        wallBaseUtcMs += deltaMs
    }

    /**
     * Simulates a device reboot after [downtimeWallMs] powered off, resetting `elapsedRealtime`
     * to [postBootElapsedMs].
     */
    fun simulateReboot(
        downtimeWallMs: Long,
        postBootElapsedMs: Long = 5_000L,
    ) {
        val currentWall = currentWallUtcMs()
        schedulerAnchorMs = scheduler.currentTime
        elapsedBaseMs = postBootElapsedMs
        wallBaseUtcMs = currentWall + downtimeWallMs
    }
}

class FakeBootCountProvider(
    var bootCount: Int = 1,
) : BootCountProvider {
    override fun currentBootCount(): Int = bootCount
}

class RecordingTimerServiceController : TimerServiceController {
    val syncedStates: MutableList<LiveTimerState> = mutableListOf()
    val recoveryNotifications: MutableList<BootRecoveryResult> = mutableListOf()

    override fun syncService(state: LiveTimerState) {
        syncedStates += state
    }

    override fun postRecoveryNotification(result: BootRecoveryResult) {
        recoveryNotifications += result
    }
}

/**
 * Pure in-memory fake implementing [TimerPersistencePort] for fast deterministic JVM tests.
 */
class InMemoryTimerPersistencePort(
    var preferences: UserPreferences = UserPreferences(),
    initialSubjects: List<Subject> = defaultTestSubjects(),
) : TimerPersistencePort {

    val subjects: LinkedHashMap<String, Subject> = linkedMapOf<String, Subject>().apply {
        initialSubjects.forEach { put(it.id, it) }
    }

    var activeSnapshot: ActiveTimerSnapshot? = null
    val savedSessions: MutableList<StudySession> = mutableListOf()
    val savedPauses: MutableList<SessionPause> = mutableListOf()
    val savedTagsBySessionId: MutableMap<String, List<String>> = linkedMapOf()
    val rebuiltDayKeyBatches: MutableList<Set<Int>> = mutableListOf()
    var checkpointWriteCount: Int = 0

    fun activeNonDeletedSessions(): List<StudySession> =
        savedSessions.filter { it.deletedAtMs == null }

    override suspend fun getUserPreferences(): UserPreferences = preferences

    override suspend fun setLastStudiedSubjectId(subjectId: String?) {
        preferences = preferences.copy(lastStudiedSubjectId = subjectId)
    }

    override suspend fun getSubject(subjectId: String): Subject? = subjects[subjectId]

    override suspend fun loadActiveTimer(): ActiveTimerSnapshot? = activeSnapshot

    override suspend fun saveActiveTimer(
        state: ActiveTimerState,
        pauses: List<ActivePauseRecord>,
    ) {
        activeSnapshot = ActiveTimerSnapshot(state = state, pauses = pauses.toList())
    }

    override suspend fun updateActiveCheckpoint(
        lastCheckpointUtcMs: Long,
        lastCheckpointElapsedMs: Long,
        currentBlockMs: Long,
        longestBlockMs: Long,
    ) {
        checkpointWriteCount += 1
        val current = activeSnapshot ?: return
        activeSnapshot = current.copy(
            state = current.state.copy(
                lastCheckpointUtcMs = lastCheckpointUtcMs,
                lastCheckpointElapsedMs = lastCheckpointElapsedMs,
                currentBlockMs = currentBlockMs,
                longestBlockMs = longestBlockMs,
            ),
        )
    }

    override suspend fun markShutdownDetected(shutdownUtcMs: Long) {
        val current = activeSnapshot ?: return
        activeSnapshot = current.copy(
            state = current.state.copy(shutdownDetectedUtcMs = shutdownUtcMs),
        )
    }

    override suspend fun clearActiveTimer() {
        activeSnapshot = null
    }

    override suspend fun commitFinalizedSessions(
        sessions: List<StudySession>,
        pauses: List<SessionPause>,
        tagIdsBySessionId: Map<String, List<String>>,
        affectedDayKeys: Set<Int>,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
        clearActiveTimer: Boolean,
        nextActiveTimer: ActiveTimerSnapshot?,
    ) {
        for (session in sessions) {
            savedSessions.removeAll { it.id == session.id }
            savedSessions += session
        }
        savedPauses += pauses
        savedTagsBySessionId.putAll(tagIdsBySessionId)

        when {
            nextActiveTimer != null -> activeSnapshot = nextActiveTimer
            clearActiveTimer -> activeSnapshot = null
        }

        if (affectedDayKeys.isNotEmpty()) {
            rebuiltDayKeyBatches += affectedDayKeys.toSet()
        }
    }

    override suspend fun rollbackSessionsAndRestoreActive(
        sessionIdsToRollback: List<String>,
        affectedDayKeys: Set<Int>,
        restoredActiveTimer: ActiveTimerSnapshot,
        dayResetMinutes: Int,
        pauseGraceMs: Long,
        nowUtcMs: Long,
    ) {
        val rollbackSet = sessionIdsToRollback.toSet()
        for (i in savedSessions.indices) {
            val s = savedSessions[i]
            if (s.id in rollbackSet) {
                savedSessions[i] = s.copy(deletedAtMs = nowUtcMs, updatedAtMs = nowUtcMs)
            }
        }
        savedPauses.removeAll { it.sessionId in rollbackSet }
        rollbackSet.forEach { savedTagsBySessionId.remove(it) }

        activeSnapshot = restoredActiveTimer

        if (affectedDayKeys.isNotEmpty()) {
            rebuiltDayKeyBatches += affectedDayKeys.toSet()
        }
    }

    companion object {
        const val MATH_ID = "01950000-0000-7000-8000-000000000001"
        const val CS_ID = "01950000-0000-7000-8000-000000000002"
        const val LIT_ID = "01950000-0000-7000-8000-000000000003"

        fun defaultTestSubjects(): List<Subject> = listOf(
            Subject(
                id = MATH_ID,
                name = "Mathematics",
                colorSlotIndex = 0,
                colorHex = "#6366F1",
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
            Subject(
                id = CS_ID,
                name = "Computer Science",
                colorSlotIndex = 4,
                colorHex = "#10B981",
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
            Subject(
                id = LIT_ID,
                name = "Literature",
                colorSlotIndex = 7,
                colorHex = "#F59E0B",
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
        )
    }
}
