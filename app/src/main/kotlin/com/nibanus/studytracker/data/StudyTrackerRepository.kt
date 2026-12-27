package com.nibanus.studytracker.data

import com.nibanus.studytracker.core.database.dao.CustomSoundDao
import com.nibanus.studytracker.core.database.dao.DDayGoalDao
import com.nibanus.studytracker.core.database.dao.DailyCheckInDao
import com.nibanus.studytracker.core.database.dao.HabitDao
import com.nibanus.studytracker.core.database.dao.RestDayDao
import com.nibanus.studytracker.core.database.dao.RollupDao
import com.nibanus.studytracker.core.database.dao.StudySessionDao
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.dao.ThemeDao
import com.nibanus.studytracker.core.database.dao.TodoDao
import com.nibanus.studytracker.core.database.entity.HabitLogEntity
import com.nibanus.studytracker.core.database.export.DataPortabilityService
import com.nibanus.studytracker.core.database.export.ExportStats
import com.nibanus.studytracker.core.database.export.RestoreResult
import com.nibanus.studytracker.core.database.mapper.toEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.database.mapper.toThemeSpecOrNull
import com.nibanus.studytracker.core.database.planner.ChapterScheduleService
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import com.nibanus.studytracker.core.database.session.SessionEditorService
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.CustomSound
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailyDurationBucket
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import java.io.InputStream
import java.io.OutputStream
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Clean application-layer repository unifying reactive Room DAOs, transactional session editing,
 * and typed DataStore preferences.
 * Allows ViewModels to stay 100% pure-JVM testable while reading directly from Room in production.
 */
interface StudyTrackerRepository {
    val preferences: Flow<UserPreferences>

    // Subjects, Sub-Topics & Tags
    fun observeActiveSubjects(): Flow<List<Subject>>
    fun observeAllSubjects(): Flow<List<Subject>>
    suspend fun upsertSubject(subject: Subject)
    suspend fun archiveSubject(subjectId: String, archived: Boolean)
    suspend fun reorderSubjects(orderedIds: List<String>)
    suspend fun nextSubjectSortOrder(): Int

    fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopic>>
    fun observeAllActiveSubTopics(): Flow<List<SubTopic>>
    suspend fun upsertSubTopic(subTopic: SubTopic)
    suspend fun archiveSubTopic(subTopicId: String, archived: Boolean = true)

    fun observeActiveTags(): Flow<List<Tag>>
    suspend fun upsertTag(tag: Tag)
    suspend fun deleteTag(tagId: String)
    fun observeTagsForSession(sessionId: String): Flow<List<Tag>>
    suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>)

    // Todos & Explicit Rollover
    fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<Todo>>
    fun observeYesterdayUnfinishedTodos(yesterdayKey: StudyDayKey): Flow<List<Todo>>
    fun observeBacklogTodos(): Flow<List<Todo>>
    suspend fun getAllActiveTodos(): List<Todo>
    suspend fun upsertTodo(todo: Todo)
    suspend fun setTodoCompleted(todoId: String, completed: Boolean, forDayKey: StudyDayKey)
    suspend fun moveTodosToDay(todoIds: List<String>, targetDayKey: StudyDayKey)
    suspend fun dismissTodos(todoIds: List<String>)
    suspend fun deleteTodo(todoId: String)

    // D-Day Goals
    fun observeActiveDDayGoals(): Flow<List<DDayGoal>>
    fun observePinnedDDayGoal(): Flow<DDayGoal?>
    suspend fun upsertDDayGoal(goal: DDayGoal)
    suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean)
    suspend fun deleteDDayGoal(goalId: String)

    // Rest Days
    fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?>
    fun observeRestDaysInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<RestDay>>
    suspend fun toggleRestDay(dayKey: StudyDayKey, note: String? = null): Boolean

    // Daily Sleep / Energy Check-Ins
    fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?>
    fun observeDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyCheckIn>>
    suspend fun getDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailyCheckIn>
    suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn)
    suspend fun deleteDailyCheckIn(dayKey: StudyDayKey)

    // Custom Ambient Sounds
    fun observeCustomSounds(): Flow<List<CustomSound>>
    suspend fun getCustomSound(soundId: String): CustomSound?
    suspend fun upsertCustomSound(sound: CustomSound)
    suspend fun deleteCustomSound(soundId: String)

    // Habits & Habit Logs
    fun observeActiveHabits(): Flow<List<Habit>>
    fun observeArchivedHabits(): Flow<List<Habit>>
    fun observeHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HabitLog>>
    suspend fun getHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<HabitLog>
    suspend fun upsertHabit(habit: Habit)
    suspend fun setHabitArchived(habitId: String, archived: Boolean)
    suspend fun deleteHabit(habitId: String)
    suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int
    suspend fun setHabitLogCount(habitId: String, dayKey: StudyDayKey, count: Int, note: String? = null)

    // Deterministic Chapter / Unit Schedule Planner
    suspend fun scheduleChapterTodos(
        subjectId: String,
        plannedItems: List<PlannedChapterItem>,
    ): List<Todo>

    // Rollups, Timeline & Transactional Session Editing
    fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>>
    fun observeDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailySubjectRollup>>
    suspend fun getDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailySubjectRollup>
    fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>>
    suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long>
    fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>>
    fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>>
    suspend fun getSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<StudySession>
    fun observeRecentSessions(limit: Int = 60): Flow<List<StudySession>>
    fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>>
    suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean
    fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>>
    fun observeActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<ActiveSegment>>
    suspend fun getActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<ActiveSegment>
    suspend fun getActiveSegmentDurationsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
        subjectId: String? = null,
    ): List<Long>
    fun observeDurationBucketsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyDurationBucket>>
    fun observeHourlyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HourlyActivityRollup>>
    suspend fun getEarliestStudyDayKey(): StudyDayKey?
    suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails?

    // Custom Themes (Studio)
    fun observeCustomThemes(): Flow<List<ThemeSpecV1>>
    suspend fun getCustomTheme(themeId: String): ThemeSpecV1?
    suspend fun saveCustomTheme(theme: ThemeSpecV1)
    suspend fun deleteCustomTheme(themeId: String)

    // Open Data Portability (CSV, JSON, .motbackup ZIP, Raw SQLite & Staged Restore)
    suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats
    suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats
    suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats
    suspend fun exportJson(outputStream: OutputStream): ExportStats
    suspend fun exportMotBackup(outputStream: OutputStream): ExportStats
    suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats
    suspend fun restoreBackup(inputStream: InputStream): RestoreResult

    suspend fun addManualSession(
        subjectId: String,
        subTopicId: String? = null,
        tagIds: List<String> = emptyList(),
        startUtcMs: Long,
        endUtcMs: Long,
        note: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<String>

    suspend fun editSession(
        sessionId: String,
        newSubjectId: String,
        newSubTopicId: String? = null,
        newTagIds: List<String> = emptyList(),
        newStartUtcMs: Long,
        newEndUtcMs: Long,
        newNote: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<String>

    suspend fun splitSession(
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<String, String>

    suspend fun softDeleteSession(sessionId: String): Boolean
    suspend fun restoreDeletedSession(sessionId: String): Boolean

    // User Preferences
    suspend fun setDayResetMinutes(minutes: Int)
    suspend fun setActiveThemeId(themeId: String)
    suspend fun setOledTrueBlack(enabled: Boolean)
    suspend fun setOledDimEnabled(enabled: Boolean)
    suspend fun setOledDimTimeoutSec(seconds: Int)
    suspend fun setOledDimLuminance(luminance: Float)
    suspend fun setOledDimNightAmber(enabled: Boolean)
    suspend fun setOledDimHideSeconds(hide: Boolean)
    suspend fun setActiveTimerFace(faceId: TimerFaceId)
    suspend fun setPomodoroFocusMin(minutes: Int)
    suspend fun setPomodoroBreakMin(minutes: Int)
    suspend fun setPomodoroAutoOvertime(enabled: Boolean)
    suspend fun setCountdownDefaultMin(minutes: Int)
    suspend fun setDailyTotalGoalSec(seconds: Int)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setKeepScreenOnInFocus(enabled: Boolean)
    suspend fun setReduceTransparency(enabled: Boolean)
    suspend fun setDynamicColorMode(mode: DynamicColorMode)
    suspend fun setAppearanceMode(mode: ThemeAppearanceMode)
    suspend fun setFlowtimeBreakDivisor(divisor: Int)
    suspend fun setForgivingGraceDaysPerWeek(days: Int)
    suspend fun setWeeklyTargetDays(days: Int)
    suspend fun setAudioCuesEnabled(enabled: Boolean)
    suspend fun setWarningCueBeforeEndSec(seconds: Int)
    suspend fun setSelectedAmbientSoundId(soundId: String?)
    suspend fun setAmbientVolume(volume: Float)
    suspend fun setWallpaperPath(path: String?)
    suspend fun setWallpaperScrimAlpha(alpha: Float)
    suspend fun setAutoBackupTreeUri(treeUri: String?)
    suspend fun setAutoBackupFrequencyDays(days: Int)
    suspend fun setLastAutoBackupUtcMs(utcMs: Long)
    suspend fun setLastStudiedSubjectId(subjectId: String?)
    suspend fun setCalendarIcalFeedUrl(url: String?)
}

@Singleton
class RoomStudyTrackerRepository @Inject constructor(
    private val subjectDao: SubjectDao,
    private val rollupDao: RollupDao,
    private val studySessionDao: StudySessionDao,
    private val todoDao: TodoDao,
    private val dDayGoalDao: DDayGoalDao,
    private val restDayDao: RestDayDao,
    private val dailyCheckInDao: DailyCheckInDao,
    private val customSoundDao: CustomSoundDao,
    private val habitDao: HabitDao,
    private val themeDao: ThemeDao,
    private val sessionEditorService: SessionEditorService,
    private val chapterScheduleService: ChapterScheduleService,
    private val dataPortabilityService: DataPortabilityService,
    private val userPreferencesRepository: UserPreferencesRepository,
) : StudyTrackerRepository {

    override val preferences: Flow<UserPreferences>
        get() = userPreferencesRepository.preferences

    // Subjects, Sub-Topics & Tags

    override fun observeActiveSubjects(): Flow<List<Subject>> =
        subjectDao.observeActiveSubjects().map { list -> list.map { it.toModel() } }

    override fun observeAllSubjects(): Flow<List<Subject>> =
        subjectDao.observeAllSubjects().map { list -> list.map { it.toModel() } }

    override suspend fun upsertSubject(subject: Subject) {
        subjectDao.upsert(subject.toEntity())
    }

    override suspend fun archiveSubject(subjectId: String, archived: Boolean) {
        subjectDao.setArchived(
            id = subjectId,
            isArchived = archived,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun reorderSubjects(orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        subjectDao.reorderSubjects(
            orderedIds = orderedIds,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun nextSubjectSortOrder(): Int {
        val current = subjectDao.getActiveSubjects()
        return (current.maxOfOrNull { it.sortOrder } ?: -1) + 1
    }

    override fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopic>> =
        subjectDao.observeSubTopicsForSubject(subjectId).map { list -> list.map { it.toModel() } }

    override fun observeAllActiveSubTopics(): Flow<List<SubTopic>> =
        subjectDao.observeAllActiveSubTopics().map { list -> list.map { it.toModel() } }

    override suspend fun upsertSubTopic(subTopic: SubTopic) {
        subjectDao.upsertSubTopic(subTopic.toEntity())
    }

    override suspend fun archiveSubTopic(subTopicId: String, archived: Boolean) {
        subjectDao.setSubTopicArchived(
            id = subTopicId,
            isArchived = archived,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override fun observeActiveTags(): Flow<List<Tag>> =
        subjectDao.observeActiveTags().map { list -> list.map { it.toModel() } }

    override suspend fun upsertTag(tag: Tag) {
        subjectDao.upsertTag(tag.toEntity())
    }

    override suspend fun deleteTag(tagId: String) {
        subjectDao.deleteTag(id = tagId, deletedAtMs = System.currentTimeMillis())
    }

    override fun observeTagsForSession(sessionId: String): Flow<List<Tag>> =
        subjectDao.observeTagsForSession(sessionId).map { list -> list.map { it.toModel() } }

    override suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>) {
        subjectDao.replaceSessionTags(sessionId = sessionId, tagIds = tagIds)
    }

    // Todos & Explicit Rollover

    override fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<Todo>> = combine(
        todoDao.observeTodosForDay(dayKey),
        preferences.map { it.dayResetMinutes }.distinctUntilChanged(),
    ) { entities, dayResetMinutes ->
        val zoneId = ZoneId.systemDefault()
        entities
            .map { it.toModel().projectedForDay(dayKey, zoneId, dayResetMinutes) }
            .sortedWith(
                compareBy<Todo> { it.isCompleted }
                    .thenBy { it.sortOrder }
                    .thenBy { it.createdAtUtcMs },
            )
    }

    override fun observeYesterdayUnfinishedTodos(yesterdayKey: StudyDayKey): Flow<List<Todo>> =
        todoDao.observeYesterdayUnfinishedTodos(yesterdayKey.value)
            .map { list -> list.map { it.toModel() } }

    override fun observeBacklogTodos(): Flow<List<Todo>> =
        todoDao.observeBacklogTodos().map { list -> list.map { it.toModel() } }

    override suspend fun getAllActiveTodos(): List<Todo> =
        todoDao.getAllActiveTodos().map { it.toModel() }

    override suspend fun upsertTodo(todo: Todo) {
        todoDao.upsertTodo(todo.toEntity())
    }

    override suspend fun setTodoCompleted(
        todoId: String,
        completed: Boolean,
        forDayKey: StudyDayKey,
    ) {
        val prefs = userPreferencesRepository.preferences.first()
        val nowUtcMs = System.currentTimeMillis()
        val completedAtUtcMs = Todo.resolveCompletedAtUtcMsForDay(
            isCompleted = completed,
            forDayKey = forDayKey,
            nowUtcMs = nowUtcMs,
            zoneId = ZoneId.systemDefault(),
            dayResetMinutes = prefs.dayResetMinutes,
        )
        todoDao.setTodoCompleted(
            id = todoId,
            isCompleted = completed,
            completedAtMs = completedAtUtcMs,
            updatedAtMs = nowUtcMs,
        )
    }

    override suspend fun moveTodosToDay(todoIds: List<String>, targetDayKey: StudyDayKey) {
        todoDao.moveTodosToDay(
            ids = todoIds,
            targetDayKey = targetDayKey.value,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun dismissTodos(todoIds: List<String>) {
        todoDao.dismissTodos(
            ids = todoIds,
            deletedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun deleteTodo(todoId: String) {
        todoDao.deleteTodo(id = todoId, deletedAtMs = System.currentTimeMillis())
    }

    // D-Day Goals

    override fun observeActiveDDayGoals(): Flow<List<DDayGoal>> =
        dDayGoalDao.observeActiveGoalsWithSubjects().map { list -> list.map { it.toModel() } }

    override fun observePinnedDDayGoal(): Flow<DDayGoal?> =
        dDayGoalDao.observePinnedGoalWithSubjects().map { it?.toModel() }

    override suspend fun upsertDDayGoal(goal: DDayGoal) {
        dDayGoalDao.upsertGoalWithSubjects(
            goal = goal.toEntity(),
            subjectIds = goal.linkedSubjectIds,
        )
    }

    override suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean) {
        dDayGoalDao.setPinnedGoal(
            goalId = goalId,
            pinned = pinned,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun deleteDDayGoal(goalId: String) {
        dDayGoalDao.softDeleteGoal(
            goalId = goalId,
            deletedAtMs = System.currentTimeMillis(),
        )
    }

    // Rest Days

    override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> =
        restDayDao.observeRestDay(dayKey.value).map { it?.toModel() }

    override fun observeRestDaysInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<RestDay>> =
        restDayDao.observeRestDaysInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean =
        restDayDao.toggleRestDay(
            studyDayKey = dayKey.value,
            note = note,
            nowUtcMs = System.currentTimeMillis(),
        )

    // Daily Sleep / Energy Check-Ins

    override fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?> =
        dailyCheckInDao.observeCheckIn(dayKey.value).map { it?.toModel() }

    override fun observeDailyCheckInsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailyCheckIn>> =
        dailyCheckInDao.observeCheckInsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun getDailyCheckInsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<DailyCheckIn> =
        dailyCheckInDao.getCheckInsInRange(startKey.value, endKey.value).map { it.toModel() }

    override suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn) {
        dailyCheckInDao.upsert(checkIn.toEntity())
    }

    override suspend fun deleteDailyCheckIn(dayKey: StudyDayKey) {
        dailyCheckInDao.delete(dayKey.value)
    }

    // Custom Ambient Sounds

    override fun observeCustomSounds(): Flow<List<CustomSound>> =
        customSoundDao.observeAllCustomSounds().map { list -> list.map { it.toModel() } }

    override suspend fun getCustomSound(soundId: String): CustomSound? =
        customSoundDao.getById(soundId)?.toModel()

    override suspend fun upsertCustomSound(sound: CustomSound) {
        customSoundDao.upsert(sound.toEntity())
    }

    override suspend fun deleteCustomSound(soundId: String) {
        customSoundDao.delete(soundId)
    }

    // Habits & Habit Logs

    override fun observeActiveHabits(): Flow<List<Habit>> =
        habitDao.observeActiveHabits().map { list -> list.map { it.toModel() } }

    override fun observeArchivedHabits(): Flow<List<Habit>> =
        habitDao.observeArchivedHabits().map { list -> list.map { it.toModel() } }

    override fun observeHabitLogsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<HabitLog>> =
        habitDao.observeLogsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun getHabitLogsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<HabitLog> =
        habitDao.getLogsInRange(startKey.value, endKey.value).map { it.toModel() }

    override suspend fun upsertHabit(habit: Habit) {
        habitDao.upsertHabit(habit.toEntity())
    }

    override suspend fun setHabitArchived(habitId: String, archived: Boolean) {
        habitDao.setArchived(
            id = habitId,
            isArchived = archived,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun deleteHabit(habitId: String) {
        habitDao.softDeleteHabit(
            id = habitId,
            deletedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int {
        val habit = habitDao.getHabitById(habitId) ?: return 0
        return habitDao.toggleOrIncrementHabitLog(
            habitId = habitId,
            dayKey = dayKey.value,
            dailyTargetCount = habit.dailyTargetCount,
            nowMs = System.currentTimeMillis(),
        )
    }

    override suspend fun setHabitLogCount(
        habitId: String,
        dayKey: StudyDayKey,
        count: Int,
        note: String?,
    ) {
        if (count <= 0) {
            habitDao.deleteLog(habitId = habitId, studyDayKey = dayKey.value)
        } else {
            val resolvedNote = note ?: habitDao.getLog(habitId = habitId, studyDayKey = dayKey.value)?.note
            habitDao.upsertLog(
                HabitLogEntity(
                    habitId = habitId,
                    studyDayKey = dayKey.value,
                    completedCount = count.coerceAtMost(Habit.MAX_DAILY_TARGET_COUNT),
                    note = resolvedNote?.trim()?.takeIf { it.isNotEmpty() },
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    // Deterministic Chapter / Unit Schedule Planner

    override suspend fun scheduleChapterTodos(
        subjectId: String,
        plannedItems: List<PlannedChapterItem>,
    ): List<Todo> = chapterScheduleService.scheduleChapterTodos(
        subjectId = subjectId,
        plannedItems = plannedItems,
    )

    // Rollups, Timeline & Transactional Session Editing

    override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> =
        rollupDao.observeDailyRollupsForDay(dayKey.value).map { list -> list.map { it.toModel() } }

    override fun observeDailyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailySubjectRollup>> =
        rollupDao.observeDailyRollupsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun getDailyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<DailySubjectRollup> =
        rollupDao.getDailyRollupsInRange(startKey.value, endKey.value).map { it.toModel() }

    override fun observeDailyTotalsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<Map<StudyDayKey, Long>> =
        rollupDao.observeDailyTotalsInRange(startKey.value, endKey.value).map { rows ->
            buildMap(rows.size) {
                for (row in rows) {
                    put(StudyDayKey(row.studyDayKey), row.totalActiveMs)
                }
            }
        }

    override suspend fun getDailyTotalsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Map<StudyDayKey, Long> {
        val rows = rollupDao.getDailyTotalsInRange(startKey.value, endKey.value)
        return buildMap(rows.size) {
            for (row in rows) {
                put(StudyDayKey(row.studyDayKey), row.totalActiveMs)
            }
        }
    }

    override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> =
        studySessionDao.observeSessionsForDay(dayKey.value).map { list -> list.map { it.toModel() } }

    override fun observeSessionsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<StudySession>> =
        studySessionDao.observeSessionsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun getSessionsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<StudySession> =
        studySessionDao.getSessionsInRange(startKey.value, endKey.value).map { it.toModel() }

    override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> =
        studySessionDao.observeRecentSessions(limit.coerceAtLeast(1))
            .map { list -> list.map { it.toModel() } }

    override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> =
        studySessionDao.observeSessionsWithPausesAndTagsForDay(dayKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun updateSessionFocusFeel(
        sessionId: String,
        focusFeel: FocusFeel?,
    ): Boolean = sessionEditorService.updateSessionFocusFeel(
        sessionId = sessionId,
        focusFeel = focusFeel,
    )

    override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> =
        rollupDao.observeActiveSegmentsForDay(dayKey.value)
            .map { list -> list.map { it.toModel() } }

    override fun observeActiveSegmentsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<ActiveSegment>> =
        rollupDao.observeActiveSegmentsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun getActiveSegmentsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): List<ActiveSegment> =
        rollupDao.getActiveSegmentsInRange(startKey.value, endKey.value).map { it.toModel() }

    override suspend fun getActiveSegmentDurationsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
        subjectId: String?,
    ): List<Long> =
        rollupDao.getActiveSegmentDurationsInRange(
            startDayKey = startKey.value,
            endDayKey = endKey.value,
            subjectId = subjectId,
        )

    override fun observeDurationBucketsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<DailyDurationBucket>> =
        rollupDao.observeDurationBucketsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override fun observeHourlyRollupsInRange(
        startKey: StudyDayKey,
        endKey: StudyDayKey,
    ): Flow<List<HourlyActivityRollup>> =
        rollupDao.observeHourlyRollupsInRange(startKey.value, endKey.value)
            .map { list -> list.map { it.toModel() } }

    override suspend fun getEarliestStudyDayKey(): StudyDayKey? =
        rollupDao.getEarliestStudyDayKey()?.let(::StudyDayKey)

    override suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails? =
        studySessionDao.getSessionWithPausesAndTags(sessionId)?.toModel()

    // Custom Themes (Studio)

    override fun observeCustomThemes(): Flow<List<ThemeSpecV1>> =
        themeDao.observeAllThemes().map { entities ->
            entities.filter { !it.isBuiltin }.mapNotNull { it.toThemeSpecOrNull() }
        }

    override suspend fun getCustomTheme(themeId: String): ThemeSpecV1? =
        themeDao.getThemeById(themeId)?.toThemeSpecOrNull()

    override suspend fun saveCustomTheme(theme: ThemeSpecV1) {
        val now = System.currentTimeMillis()
        val existing = themeDao.getThemeById(theme.id)
        themeDao.upsertTheme(
            theme.toEntity(
                isBuiltin = false,
                isActive = existing?.isActive ?: false,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now,
            ),
        )
    }

    override suspend fun deleteCustomTheme(themeId: String) {
        themeDao.softDeleteTheme(
            id = themeId,
            deletedAtMs = System.currentTimeMillis(),
        )
    }

    // Open Data Portability

    override suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats =
        dataPortabilityService.exportSessionsCsv(outputStream)

    override suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats =
        dataPortabilityService.exportDailySummaryCsv(outputStream)

    override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats =
        dataPortabilityService.exportDailyCheckInsCsv(outputStream)

    override suspend fun exportJson(outputStream: OutputStream): ExportStats =
        dataPortabilityService.exportFullJson(outputStream)

    override suspend fun exportMotBackup(outputStream: OutputStream): ExportStats =
        dataPortabilityService.exportMotBackupZip(outputStream)

    override suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats =
        dataPortabilityService.exportSqliteBackup(outputStream)

    override suspend fun restoreBackup(inputStream: InputStream): RestoreResult =
        dataPortabilityService.restoreFromBackupStream(inputStream)

    override suspend fun addManualSession(
        subjectId: String,
        subTopicId: String?,
        tagIds: List<String>,
        startUtcMs: Long,
        endUtcMs: Long,
        note: String?,
        zoneId: ZoneId,
    ): List<String> {
        val prefs = userPreferencesRepository.preferences.first()
        return sessionEditorService.addManualSession(
            subjectId = subjectId,
            subTopicId = subTopicId,
            tagIds = tagIds,
            startUtcMs = startUtcMs,
            endUtcMs = endUtcMs,
            note = note,
            zoneId = zoneId,
            dayResetMinutes = prefs.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
        )
    }

    override suspend fun editSession(
        sessionId: String,
        newSubjectId: String,
        newSubTopicId: String?,
        newTagIds: List<String>,
        newStartUtcMs: Long,
        newEndUtcMs: Long,
        newNote: String?,
        zoneId: ZoneId,
    ): List<String> {
        val prefs = userPreferencesRepository.preferences.first()
        return sessionEditorService.editSession(
            sessionId = sessionId,
            newSubjectId = newSubjectId,
            newSubTopicId = newSubTopicId,
            newTagIds = newTagIds,
            newStartUtcMs = newStartUtcMs,
            newEndUtcMs = newEndUtcMs,
            newNote = newNote,
            zoneId = zoneId,
            dayResetMinutes = prefs.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
        )
    }

    override suspend fun splitSession(
        sessionId: String,
        splitUtcMs: Long,
        secondHalfSubjectId: String?,
        zoneId: ZoneId,
    ): Pair<String, String> {
        val prefs = userPreferencesRepository.preferences.first()
        return sessionEditorService.splitSession(
            sessionId = sessionId,
            splitUtcMs = splitUtcMs,
            secondHalfSubjectId = secondHalfSubjectId,
            zoneId = zoneId,
            dayResetMinutes = prefs.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
        )
    }

    override suspend fun softDeleteSession(sessionId: String): Boolean {
        val prefs = userPreferencesRepository.preferences.first()
        return sessionEditorService.softDeleteSession(
            sessionId = sessionId,
            dayResetMinutes = prefs.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
        )
    }

    override suspend fun restoreDeletedSession(sessionId: String): Boolean {
        val prefs = userPreferencesRepository.preferences.first()
        return sessionEditorService.restoreDeletedSession(
            sessionId = sessionId,
            dayResetMinutes = prefs.dayResetMinutes,
            pauseGraceMs = prefs.pauseMergeGraceMs,
        )
    }

    // User Preferences

    override suspend fun setDayResetMinutes(minutes: Int) =
        userPreferencesRepository.setDayResetMinutes(minutes)

    override suspend fun setActiveThemeId(themeId: String) =
        userPreferencesRepository.setActiveThemeId(themeId)

    override suspend fun setOledTrueBlack(enabled: Boolean) =
        userPreferencesRepository.setOledTrueBlack(enabled)

    override suspend fun setOledDimEnabled(enabled: Boolean) =
        userPreferencesRepository.setOledDimEnabled(enabled)

    override suspend fun setOledDimTimeoutSec(seconds: Int) =
        userPreferencesRepository.setOledDimTimeoutSec(seconds)

    override suspend fun setOledDimLuminance(luminance: Float) =
        userPreferencesRepository.setOledDimLuminance(luminance)

    override suspend fun setOledDimNightAmber(enabled: Boolean) =
        userPreferencesRepository.setOledDimNightAmber(enabled)

    override suspend fun setOledDimHideSeconds(hide: Boolean) =
        userPreferencesRepository.setOledDimHideSeconds(hide)

    override suspend fun setActiveTimerFace(faceId: TimerFaceId) =
        userPreferencesRepository.setActiveTimerFace(faceId)

    override suspend fun setPomodoroFocusMin(minutes: Int) =
        userPreferencesRepository.setPomodoroFocusMin(minutes)

    override suspend fun setPomodoroBreakMin(minutes: Int) =
        userPreferencesRepository.setPomodoroBreakMin(minutes)

    override suspend fun setPomodoroAutoOvertime(enabled: Boolean) =
        userPreferencesRepository.setPomodoroAutoOvertime(enabled)

    override suspend fun setCountdownDefaultMin(minutes: Int) =
        userPreferencesRepository.setCountdownDefaultMin(minutes)

    override suspend fun setDailyTotalGoalSec(seconds: Int) =
        userPreferencesRepository.setDailyTotalGoalSec(seconds)

    override suspend fun setHapticsEnabled(enabled: Boolean) =
        userPreferencesRepository.setHapticsEnabled(enabled)

    override suspend fun setKeepScreenOnInFocus(enabled: Boolean) =
        userPreferencesRepository.setKeepScreenOnInFocus(enabled)

    override suspend fun setReduceTransparency(enabled: Boolean) =
        userPreferencesRepository.setReduceTransparency(enabled)

    override suspend fun setDynamicColorMode(mode: DynamicColorMode) =
        userPreferencesRepository.setDynamicColorMode(mode)

    override suspend fun setAppearanceMode(mode: ThemeAppearanceMode) =
        userPreferencesRepository.setAppearanceMode(mode)

    override suspend fun setFlowtimeBreakDivisor(divisor: Int) =
        userPreferencesRepository.setFlowtimeBreakDivisor(divisor)

    override suspend fun setForgivingGraceDaysPerWeek(days: Int) =
        userPreferencesRepository.setForgivingGraceDaysPerWeek(days)

    override suspend fun setWeeklyTargetDays(days: Int) =
        userPreferencesRepository.setWeeklyTargetDays(days)

    override suspend fun setAudioCuesEnabled(enabled: Boolean) =
        userPreferencesRepository.setAudioCuesEnabled(enabled)

    override suspend fun setWarningCueBeforeEndSec(seconds: Int) =
        userPreferencesRepository.setWarningCueBeforeEndSec(seconds)

    override suspend fun setSelectedAmbientSoundId(soundId: String?) =
        userPreferencesRepository.setSelectedAmbientSoundId(soundId)

    override suspend fun setAmbientVolume(volume: Float) =
        userPreferencesRepository.setAmbientVolume(volume)

    override suspend fun setWallpaperPath(path: String?) =
        userPreferencesRepository.setWallpaperPath(path)

    override suspend fun setWallpaperScrimAlpha(alpha: Float) =
        userPreferencesRepository.setWallpaperScrimAlpha(alpha)

    override suspend fun setAutoBackupTreeUri(treeUri: String?) =
        userPreferencesRepository.setAutoBackupTreeUri(treeUri)

    override suspend fun setAutoBackupFrequencyDays(days: Int) =
        userPreferencesRepository.setAutoBackupFrequencyDays(days)

    override suspend fun setLastAutoBackupUtcMs(utcMs: Long) =
        userPreferencesRepository.setLastAutoBackupUtcMs(utcMs)

    override suspend fun setLastStudiedSubjectId(subjectId: String?) =
        userPreferencesRepository.setLastStudiedSubjectId(subjectId)

    override suspend fun setCalendarIcalFeedUrl(url: String?) =
        userPreferencesRepository.setCalendarIcalFeedUrl(url)
}
