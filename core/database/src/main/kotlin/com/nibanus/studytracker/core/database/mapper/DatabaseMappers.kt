package com.nibanus.studytracker.core.database.mapper

import com.nibanus.studytracker.core.database.entity.ActiveSegmentEntity
import com.nibanus.studytracker.core.database.entity.ActiveTimerStateEntity
import com.nibanus.studytracker.core.database.entity.DailyDurationBucketEntity
import com.nibanus.studytracker.core.database.entity.DailySubjectRollupEntity
import com.nibanus.studytracker.core.database.entity.HourlyActivityRollupEntity
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.database.entity.SubTopicEntity
import com.nibanus.studytracker.core.database.entity.SubjectEntity
import com.nibanus.studytracker.core.database.entity.TagEntity
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.DailyDurationBucket
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val tagListJson = Json { ignoreUnknownKeys = true }

private const val STATUS_BREAK_RUNNING = "BREAK_RUNNING"
private const val STATUS_BREAK_PAUSED = "BREAK_PAUSED"

fun SubjectEntity.toModel(): Subject = Subject(
    id = id,
    name = name,
    colorSlotIndex = colorSlotIndex,
    colorHex = colorHex,
    iconKey = iconKey,
    dailyGoalSec = dailyGoalSec,
    weeklyGoalSec = weeklyGoalSec,
    sortOrder = sortOrder,
    isArchived = isArchived,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun Subject.toEntity(): SubjectEntity = SubjectEntity(
    id = id,
    name = name,
    colorSlotIndex = colorSlotIndex,
    colorHex = colorHex,
    iconKey = iconKey,
    dailyGoalSec = dailyGoalSec,
    weeklyGoalSec = weeklyGoalSec,
    sortOrder = sortOrder,
    isArchived = isArchived,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun SubTopicEntity.toModel(): SubTopic = SubTopic(
    id = id,
    subjectId = subjectId,
    name = name,
    sortOrder = sortOrder,
    isArchived = isArchived,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun SubTopic.toEntity(): SubTopicEntity = SubTopicEntity(
    id = id,
    subjectId = subjectId,
    name = name,
    sortOrder = sortOrder,
    isArchived = isArchived,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun TagEntity.toModel(): Tag = Tag(
    id = id,
    name = name,
    colorHex = colorHex,
    sortOrder = sortOrder,
    isArchived = isArchived,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun Tag.toEntity(): TagEntity = TagEntity(
    id = id,
    name = name,
    colorHex = colorHex,
    sortOrder = sortOrder,
    isArchived = isArchived,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun StudySessionEntity.toModel(): StudySession = StudySession(
    id = id,
    subjectId = subjectId,
    subTopicId = subTopicId,
    todoId = todoId,
    timerMode = runCatching { TimerMode.valueOf(timerMode) }.getOrDefault(TimerMode.STOPWATCH),
    startUtcMs = startUtcMs,
    endUtcMs = endUtcMs,
    activeDurationMs = activeDurationMs,
    overtimeMs = overtimeMs,
    pausedDurationMs = pausedDurationMs,
    pauseCount = pauseCount,
    longestUninterruptedMs = longestUninterruptedMs,
    studyDayKey = StudyDayKey(studyDayKey),
    timezoneId = timezoneId,
    utcOffsetMin = utcOffsetMin,
    dayResetMinutes = dayResetMinutes,
    splitGroupId = splitGroupId,
    isManualEntry = isManualEntry,
    note = note,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun StudySession.toEntity(): StudySessionEntity = StudySessionEntity(
    id = id,
    subjectId = subjectId,
    subTopicId = subTopicId,
    todoId = todoId,
    timerMode = timerMode.name,
    startUtcMs = startUtcMs,
    endUtcMs = endUtcMs,
    activeDurationMs = activeDurationMs,
    overtimeMs = overtimeMs,
    pausedDurationMs = pausedDurationMs,
    pauseCount = pauseCount,
    longestUninterruptedMs = longestUninterruptedMs,
    studyDayKey = studyDayKey.value,
    timezoneId = timezoneId,
    utcOffsetMin = utcOffsetMin,
    dayResetMinutes = dayResetMinutes,
    splitGroupId = splitGroupId,
    isManualEntry = isManualEntry,
    note = note,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun SessionPauseEntity.toModel(): SessionPause = SessionPause(
    id = id,
    sessionId = sessionId,
    pauseStartUtcMs = pauseStartUtcMs,
    pauseEndUtcMs = pauseEndUtcMs,
    durationMs = durationMs,
    reason = runCatching { PauseReason.valueOf(reason) }.getOrDefault(PauseReason.USER_MANUAL),
)

fun SessionPause.toEntity(): SessionPauseEntity = SessionPauseEntity(
    id = id,
    sessionId = sessionId,
    pauseStartUtcMs = pauseStartUtcMs,
    pauseEndUtcMs = pauseEndUtcMs,
    durationMs = durationMs,
    reason = reason.name,
)

fun ActiveTimerStateEntity.toModel(): ActiveTimerState {
    val isBreak = status == STATUS_BREAK_RUNNING || status == STATUS_BREAK_PAUSED
    val resolvedStatus = when (status) {
        STATUS_BREAK_RUNNING -> TimerStatus.RUNNING
        STATUS_BREAK_PAUSED -> TimerStatus.PAUSED
        else -> runCatching { TimerStatus.valueOf(status) }.getOrDefault(TimerStatus.IDLE)
    }.let { parsed ->
        if (!isBreak && isOvertime && parsed == TimerStatus.RUNNING) TimerStatus.OVERTIME else parsed
    }

    val decodedTagIds = runCatching {
        tagListJson.decodeFromString<List<String>>(tagIdsJson)
    }.getOrDefault(emptyList())

    return ActiveTimerState(
        sessionId = sessionId,
        splitGroupId = splitGroupId,
        subjectId = subjectId,
        subTopicId = subTopicId,
        todoId = todoId,
        tagIds = decodedTagIds,
        timerMode = runCatching { TimerMode.valueOf(timerMode) }.getOrDefault(TimerMode.STOPWATCH),
        status = resolvedStatus,
        isBreak = isBreak,
        isOvertime = isOvertime || resolvedStatus == TimerStatus.OVERTIME,
        sessionStartUtcMs = sessionStartUtcMs,
        segmentStartUtcMs = segmentStartUtcMs,
        segmentStartElapsedMs = segmentStartElapsedMs,
        accumulatedActiveMs = accumulatedActiveMs,
        accumulatedPausedMs = accumulatedPausedMs,
        pauseCount = pauseCount,
        currentBlockMs = currentBlockMs,
        longestBlockMs = longestBlockMs,
        targetDurationMs = targetDurationMs,
        pomodoroCycleIndex = pomodoroCycleIndex,
        bootCount = bootCount,
        lastCheckpointUtcMs = lastCheckpointUtcMs,
        lastCheckpointElapsedMs = lastCheckpointElapsedMs,
        shutdownDetectedUtcMs = shutdownDetectedUtcMs,
        timezoneId = timezoneId,
        dayResetMinutes = dayResetMinutes,
    )
}

fun ActiveTimerState.toEntity(): ActiveTimerStateEntity {
    val persistedStatus = when {
        isBreak && status == TimerStatus.PAUSED -> STATUS_BREAK_PAUSED
        isBreak && (status == TimerStatus.RUNNING || status == TimerStatus.OVERTIME) -> STATUS_BREAK_RUNNING
        else -> status.name
    }
    return ActiveTimerStateEntity(
        id = ActiveTimerStateEntity.SINGLETON_ID,
        sessionId = sessionId,
        splitGroupId = splitGroupId,
        subjectId = subjectId,
        subTopicId = subTopicId,
        todoId = todoId,
        tagIdsJson = tagListJson.encodeToString(tagIds),
        timerMode = timerMode.name,
        status = persistedStatus,
        isOvertime = isOvertime || status == TimerStatus.OVERTIME,
        sessionStartUtcMs = sessionStartUtcMs,
        segmentStartUtcMs = segmentStartUtcMs,
        segmentStartElapsedMs = segmentStartElapsedMs,
        accumulatedActiveMs = accumulatedActiveMs,
        accumulatedPausedMs = accumulatedPausedMs,
        pauseCount = pauseCount,
        currentBlockMs = currentBlockMs,
        longestBlockMs = longestBlockMs,
        targetDurationMs = targetDurationMs,
        pomodoroCycleIndex = pomodoroCycleIndex,
        bootCount = bootCount,
        lastCheckpointUtcMs = lastCheckpointUtcMs,
        lastCheckpointElapsedMs = lastCheckpointElapsedMs,
        shutdownDetectedUtcMs = shutdownDetectedUtcMs,
        timezoneId = timezoneId,
        dayResetMinutes = dayResetMinutes,
    )
}

fun DailySubjectRollupEntity.toModel(): DailySubjectRollup = DailySubjectRollup(
    studyDayKey = StudyDayKey(studyDayKey),
    subjectId = subjectId,
    totalActiveMs = totalActiveMs,
    totalPausedMs = totalPausedMs,
    sessionCount = sessionCount,
    pauseCount = pauseCount,
    segmentCount = segmentCount,
    longestUninterruptedMs = longestUninterruptedMs,
    deepWorkMs25m = deepWorkMs25m,
    deepWorkMs45m = deepWorkMs45m,
    microUnder10Ms = microUnder10Ms,
    firstStartUtcMs = firstStartUtcMs,
    lastEndUtcMs = lastEndUtcMs,
    updatedAtMs = updatedAtMs,
)

fun ActiveSegmentEntity.toModel(): ActiveSegment = ActiveSegment(
    id = id,
    sessionId = sessionId,
    subjectId = subjectId,
    studyDayKey = StudyDayKey(studyDayKey),
    startUtcMs = startUtcMs,
    endUtcMs = endUtcMs,
    durationMs = durationMs,
    startMinuteOfDay = startMinuteOfDay,
    endMinuteOfDay = endMinuteOfDay,
    isDeep25 = isDeep25,
    isDeep45 = isDeep45,
)

fun HourlyActivityRollupEntity.toModel(): HourlyActivityRollup = HourlyActivityRollup(
    studyDayKey = StudyDayKey(studyDayKey),
    hourOfDay = hourOfDay,
    isoWeekday = isoWeekday,
    subjectId = subjectId,
    totalActiveMs = totalActiveMs,
    deepWorkMs25m = deepWorkMs25m,
    sessionCount = sessionCount,
)

fun DailyDurationBucketEntity.toModel(): DailyDurationBucket = DailyDurationBucket(
    studyDayKey = StudyDayKey(studyDayKey),
    subjectId = subjectId,
    bucketIdx = bucketIdx,
    blockCount = blockCount,
    totalMs = totalMs,
)
