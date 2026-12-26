package com.nibanus.studytracker.data

import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.MonotonicClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Zero-polling reactive [StudyDayKey] stream.
 *
 * Emits immediately whenever `UserPreferences.dayResetMinutes` changes, then suspends until the
 * exact `StudyDayKey.nextDayResetUtcMs(...)` boundary before emitting the rolled-over logical day.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun observeCurrentStudyDayKey(
    preferencesFlow: Flow<UserPreferences>,
    clock: MonotonicClock,
): Flow<StudyDayKey> = preferencesFlow
    .map { it.dayResetMinutes }
    .distinctUntilChanged()
    .flatMapLatest { dayResetMinutes ->
        flow {
            while (true) {
                val nowUtcMs = clock.currentWallUtcMs()
                val zoneId = clock.systemZoneId()
                val currentDay = StudyDayKey.fromInstant(
                    instantUtcMs = nowUtcMs,
                    zoneId = zoneId,
                    dayResetMinutes = dayResetMinutes,
                )
                emit(currentDay)

                val nextResetUtcMs = StudyDayKey.nextDayResetUtcMs(
                    nowUtcMs = nowUtcMs,
                    zoneId = zoneId,
                    dayResetMinutes = dayResetMinutes,
                )
                val waitMs = (nextResetUtcMs - nowUtcMs).coerceAtLeast(1L)
                delay(waitMs)
            }
        }
    }
    .distinctUntilChanged()
