package com.nibanus.studytracker.core.database.mapper

import com.nibanus.studytracker.core.database.dao.DDayGoalWithSubjects
import com.nibanus.studytracker.core.database.dao.StudySessionWithPausesAndTags
import com.nibanus.studytracker.core.database.entity.ActiveSegmentEntity
import com.nibanus.studytracker.core.database.entity.ActiveTimerStateEntity
import com.nibanus.studytracker.core.database.entity.CustomSoundEntity
import com.nibanus.studytracker.core.database.entity.DDayGoalEntity
import com.nibanus.studytracker.core.database.entity.DailyCheckInEntity
import com.nibanus.studytracker.core.database.entity.DailyDurationBucketEntity
import com.nibanus.studytracker.core.database.entity.DailySubjectRollupEntity
import com.nibanus.studytracker.core.database.entity.HabitEntity
import com.nibanus.studytracker.core.database.entity.HabitLogEntity
import com.nibanus.studytracker.core.database.entity.HourlyActivityRollupEntity
import com.nibanus.studytracker.core.database.entity.RestDayEntity
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.database.entity.SubTopicEntity
import com.nibanus.studytracker.core.database.entity.SubjectEntity
import com.nibanus.studytracker.core.database.entity.TagEntity
import com.nibanus.studytracker.core.database.entity.ThemeEntity
import com.nibanus.studytracker.core.database.entity.TodoEntity
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.ActiveTimerState
import com.nibanus.studytracker.core.model.CustomSound
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailyDurationBucket
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.RecurrenceMask
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitIcon
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeCodec
import com.nibanus.studytracker.core.model.theme.ThemeDecodeResult
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import kotlin.math.roundToInt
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
    focusFeel = FocusFeel.fromCode(focusFeel),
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
    focusFeel = focusFeel?.code,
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

fun TodoEntity.toModel(): Todo = Todo(
    id = id,
    subjectId = subjectId,
    subTopicId = subTopicId,
    title = title,
    targetDayKey = studyDayKey?.let(::StudyDayKey),
    isCompleted = isCompleted,
    completedAtUtcMs = completedAtMs,
    recurrenceMask = RecurrenceMask.normalize(recurrenceMask),
    sortOrder = sortOrder,
    createdAtUtcMs = createdAtMs,
    updatedAtUtcMs = updatedAtMs,
    notes = notes,
    priority = priority,
    estimatedMin = estimatedMin,
    deletedAtUtcMs = deletedAtMs,
)

fun Todo.toEntity(): TodoEntity = TodoEntity(
    id = id,
    subjectId = subjectId,
    subTopicId = subTopicId,
    title = title,
    notes = notes,
    studyDayKey = targetDayKey?.value,
    recurrenceMask = RecurrenceMask.normalize(recurrenceMask),
    isCompleted = isCompleted,
    completedAtMs = completedAtUtcMs,
    priority = priority,
    estimatedMin = estimatedMin,
    sortOrder = sortOrder,
    createdAtMs = createdAtUtcMs,
    updatedAtMs = updatedAtUtcMs,
    deletedAtMs = deletedAtUtcMs,
)

/**
 * Maps a joined `dday_goals` + `dday_goal_subjects` Room relation to [DDayGoal].
 * Note: Room v1 `dday_goals` does not persist an `is_completed` column, so `isCompleted` defaults
 * to `false` (callers may derive completion from progress or `daysRemainingFrom(todayKey) < 0`).
 */
fun DDayGoalWithSubjects.toModel(): DDayGoal = DDayGoal(
    id = goal.id,
    title = goal.title,
    targetDayKey = StudyDayKey(goal.targetDateKey),
    startDayKey = StudyDayKey(goal.startDateKey),
    targetTotalHours = goal.targetTotalSec?.let { it.toDouble() / 3_600.0 },
    linkedSubjectIds = subjectIds.toSet(),
    isPinned = goal.isPinned,
    isCompleted = false,
    plannedRestWeekdaysMask = RecurrenceMask.normalize(goal.plannedRestWeekdaysMask),
    paceWindowDays = goal.paceWindowDays,
    createdAtUtcMs = goal.createdAtMs,
    updatedAtUtcMs = goal.updatedAtMs,
    colorHex = goal.colorHex,
    sortOrder = goal.sortOrder,
    deletedAtUtcMs = goal.deletedAtMs,
)

fun DDayGoal.toEntity(): DDayGoalEntity = DDayGoalEntity(
    id = id,
    title = title,
    startDateKey = startDayKey.value,
    targetDateKey = targetDayKey.value,
    targetTotalSec = targetTotalHours?.let { hours ->
        (hours * 3_600.0).roundToInt().coerceAtLeast(0)
    },
    plannedRestWeekdaysMask = RecurrenceMask.normalize(plannedRestWeekdaysMask),
    paceWindowDays = paceWindowDays.coerceAtLeast(1),
    colorHex = colorHex,
    isPinned = isPinned,
    sortOrder = sortOrder,
    createdAtMs = createdAtUtcMs,
    updatedAtMs = updatedAtUtcMs,
    deletedAtMs = deletedAtUtcMs,
)

fun RestDayEntity.toModel(): RestDay = RestDay(
    studyDayKey = StudyDayKey(studyDayKey),
    note = note,
    createdAtUtcMs = createdAtMs,
)

fun RestDay.toEntity(): RestDayEntity = RestDayEntity(
    studyDayKey = studyDayKey.value,
    note = note,
    createdAtMs = createdAtUtcMs,
)

fun DailyCheckInEntity.toModel(): DailyCheckIn = DailyCheckIn(
    studyDayKey = StudyDayKey(studyDayKey),
    energyLevel = energyLevel,
    sleepHoursTenths = sleepHoursTenths,
    note = note,
    updatedAtUtcMs = updatedAtMs,
    bedtimeMinutes = bedtimeMinutes?.coerceIn(
        DailyCheckIn.MIN_CLOCK_MINUTE,
        DailyCheckIn.MAX_CLOCK_MINUTE,
    ),
    wakeTimeMinutes = wakeTimeMinutes?.coerceIn(
        DailyCheckIn.MIN_CLOCK_MINUTE,
        DailyCheckIn.MAX_CLOCK_MINUTE,
    ),
)

fun DailyCheckIn.toEntity(): DailyCheckInEntity = DailyCheckInEntity(
    studyDayKey = studyDayKey.value,
    energyLevel = energyLevel?.coerceIn(DailyCheckIn.MIN_ENERGY_LEVEL, DailyCheckIn.MAX_ENERGY_LEVEL),
    sleepHoursTenths = sleepHoursTenths?.coerceIn(DailyCheckIn.MIN_SLEEP_TENTHS, DailyCheckIn.MAX_SLEEP_TENTHS),
    note = note?.trim()?.takeIf { it.isNotEmpty() },
    updatedAtMs = updatedAtUtcMs,
    bedtimeMinutes = bedtimeMinutes?.coerceIn(
        DailyCheckIn.MIN_CLOCK_MINUTE,
        DailyCheckIn.MAX_CLOCK_MINUTE,
    ),
    wakeTimeMinutes = wakeTimeMinutes?.coerceIn(
        DailyCheckIn.MIN_CLOCK_MINUTE,
        DailyCheckIn.MAX_CLOCK_MINUTE,
    ),
)

fun CustomSoundEntity.toModel(): CustomSound = CustomSound(
    id = id,
    title = title,
    filePath = filePath,
    durationMs = durationMs,
    createdAtUtcMs = createdAtMs,
)

fun CustomSound.toEntity(): CustomSoundEntity = CustomSoundEntity(
    id = id,
    title = title.trim(),
    filePath = filePath,
    durationMs = durationMs.coerceAtLeast(0L),
    createdAtMs = createdAtUtcMs,
)

fun HabitEntity.toModel(): Habit = Habit(
    id = id,
    title = title,
    colorSlotIndex = colorSlotIndex,
    icon = HabitIcon.fromKey(iconKey),
    targetDaysPerWeek = targetDaysPerWeek.coerceIn(
        Habit.MIN_TARGET_DAYS_PER_WEEK,
        Habit.MAX_TARGET_DAYS_PER_WEEK,
    ),
    scheduleMask = RecurrenceMask.normalize(scheduleMask),
    dailyTargetCount = dailyTargetCount.coerceIn(
        Habit.MIN_DAILY_TARGET_COUNT,
        Habit.MAX_DAILY_TARGET_COUNT,
    ),
    isArchived = isArchived,
    sortOrder = sortOrder,
    createdAtUtcMs = createdAtMs,
    updatedAtUtcMs = updatedAtMs,
    deletedAtUtcMs = deletedAtMs,
)

fun Habit.toEntity(): HabitEntity = HabitEntity(
    id = id,
    title = title.trim(),
    colorSlotIndex = colorSlotIndex.coerceAtLeast(0),
    iconKey = icon.name,
    targetDaysPerWeek = targetDaysPerWeek.coerceIn(
        Habit.MIN_TARGET_DAYS_PER_WEEK,
        Habit.MAX_TARGET_DAYS_PER_WEEK,
    ),
    scheduleMask = RecurrenceMask.normalize(scheduleMask),
    dailyTargetCount = dailyTargetCount.coerceIn(
        Habit.MIN_DAILY_TARGET_COUNT,
        Habit.MAX_DAILY_TARGET_COUNT,
    ),
    isArchived = isArchived,
    sortOrder = sortOrder,
    createdAtMs = createdAtUtcMs,
    updatedAtMs = updatedAtUtcMs,
    deletedAtMs = deletedAtUtcMs,
)

fun HabitLogEntity.toModel(): HabitLog = HabitLog(
    habitId = habitId,
    studyDayKey = StudyDayKey(studyDayKey),
    completedCount = completedCount.coerceAtLeast(0),
    note = note,
    updatedAtUtcMs = updatedAtMs,
)

fun HabitLog.toEntity(): HabitLogEntity = HabitLogEntity(
    habitId = habitId,
    studyDayKey = studyDayKey.value,
    completedCount = completedCount.coerceAtLeast(0),
    note = note?.trim()?.takeIf { it.isNotEmpty() },
    updatedAtMs = updatedAtUtcMs,
)

fun StudySessionWithPausesAndTags.toModel(): SessionWithDetails = SessionWithDetails(
    session = session.toModel(),
    pauses = pauses
        .sortedBy { it.pauseStartUtcMs }
        .map { it.toModel() },
    tagIds = tagIds.distinct(),
)

/**
 * Decodes a persisted [ThemeEntity]'s `config_json` into a sanitized [ThemeSpecV1], returning
 * `null` if the stored payload cannot be decoded cleanly.
 */
fun ThemeEntity.toThemeSpecOrNull(): ThemeSpecV1? =
    when (val decoded = ThemeCodec.decodeJson(configJson)) {
        is ThemeDecodeResult.Success -> decoded.theme.copy(
            id = id,
            name = name,
            isBuiltIn = isBuiltin,
        )

        is ThemeDecodeResult.Failure -> null
    }

/**
 * Serializes a sanitized [ThemeSpecV1] into a Room [ThemeEntity].
 */
fun ThemeSpecV1.toEntity(
    isBuiltin: Boolean = this.isBuiltIn,
    isActive: Boolean = false,
    createdAtMs: Long = System.currentTimeMillis(),
    updatedAtMs: Long = createdAtMs,
): ThemeEntity {
    val clean = ThemeCodec.sanitize(this).copy(isBuiltIn = isBuiltin)
    return ThemeEntity(
        id = clean.id,
        name = clean.name,
        isBuiltin = isBuiltin,
        isActive = isActive,
        schemaVersion = clean.schemaVersion,
        configJson = ThemeCodec.encodeJson(clean, pretty = false),
        wallpaperPath = null,
        wallpaperHash = null,
        previewAccentHex = clean.accentHex,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        deletedAtMs = null,
    )
}
