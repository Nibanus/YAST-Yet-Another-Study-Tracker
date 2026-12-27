package com.nibanus.studytracker.feature.habits

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.export.ExportStats
import com.nibanus.studytracker.core.database.export.RestoreErrorCode
import com.nibanus.studytracker.core.database.export.RestoreResult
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
import com.nibanus.studytracker.core.model.habit.HabitCalculator
import com.nibanus.studytracker.core.model.habit.HabitIcon
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HabitsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val utcZone = ZoneId.of("UTC")

    // Saturday, Dec 26, 2026 10:00 UTC (ISO Week: Mon Dec 21 .. Sun Dec 27)
    private val dec26TenAmUtcMs = LocalDate.of(2026, 12, 26)
        .atTime(10, 0)
        .atZone(utcZone)
        .toInstant()
        .toEpochMilli()

    private val dec26Key = StudyDayKey(20261226)
    private val dec25Key = StudyDayKey(20261225)
    private val dec24Key = StudyDayKey(20261224)
    private val dec23Key = StudyDayKey(20261223)
    private val dec22Key = StudyDayKey(20261222)
    private val dec21Key = StudyDayKey(20261221)

    private val readingHabit = Habit(
        id = "habit_read",
        title = "Read 20 min",
        colorSlotIndex = 0,
        icon = HabitIcon.BOOK,
        targetDaysPerWeek = 5,
        dailyTargetCount = 1,
        sortOrder = 0,
        createdAtUtcMs = 1_000L,
        updatedAtUtcMs = 1_000L,
    )

    private val waterHabit = Habit(
        id = "habit_water",
        title = "Drink Water",
        colorSlotIndex = 5,
        icon = HabitIcon.WATER,
        targetDaysPerWeek = 7,
        dailyTargetCount = 2,
        sortOrder = 1,
        createdAtUtcMs = 2_000L,
        updatedAtUtcMs = 2_000L,
    )

    private val archivedHabit = Habit(
        id = "habit_archived",
        title = "Old Stretch",
        colorSlotIndex = 3,
        icon = HabitIcon.FITNESS,
        targetDaysPerWeek = 3,
        dailyTargetCount = 1,
        isArchived = true,
        sortOrder = 2,
        createdAtUtcMs = 3_000L,
        updatedAtUtcMs = 3_000L,
    )

    private data class Fixture(
        val clock: FakeHabitsClock,
        val repo: FakeHabitsRepository,
        val viewModel: HabitsViewModel,
    )

    private fun TestScope.createFixture(
        wallUtcMs: Long = dec26TenAmUtcMs,
        preferences: UserPreferences = UserPreferences(forgivingGraceDaysPerWeek = 0),
        habits: List<Habit> = listOf(readingHabit, waterHabit, archivedHabit),
        logs: List<HabitLog> = emptyList(),
        restDays: List<RestDay> = emptyList(),
    ): Fixture {
        val clock = FakeHabitsClock(
            scheduler = testScheduler,
            initialWallUtcMs = wallUtcMs,
            zoneId = utcZone,
        )
        val repo = FakeHabitsRepository(
            initialPreferences = preferences,
            initialHabits = habits,
            initialLogs = logs,
            initialRestDays = restDays,
        )
        val vm = HabitsViewModel(
            repository = repo,
            clock = clock,
            computationDispatcher = testDispatcher,
        )
        return Fixture(clock, repo, vm)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun projectsActiveAndArchivedHabitsWithSevenDayStripAnd84DayHeatmap() = runTest(testDispatcher) {
        val f = createFixture(
            logs = listOf(
                HabitLog(readingHabit.id, dec26Key, completedCount = 1, updatedAtUtcMs = 10_000L),
                HabitLog(readingHabit.id, dec25Key, completedCount = 1, updatedAtUtcMs = 9_000L),
                HabitLog(waterHabit.id, dec25Key, completedCount = 2, updatedAtUtcMs = 9_000L),
            ),
            restDays = listOf(
                RestDay(studyDayKey = dec24Key, note = "Recovery", createdAtUtcMs = 8_000L),
            ),
        )

        f.viewModel.uiState.test {
            val state = awaitLoaded()

            assertThat(state.todayKey).isEqualTo(dec26Key)
            assertThat(state.selectedDayKey).isEqualTo(dec26Key)
            assertThat(state.isViewingToday).isTrue()
            assertThat(state.activeHabits).hasSize(2)
            assertThat(state.archivedHabits).hasSize(1)
            assertThat(state.archivedHabits.first().id).isEqualTo(archivedHabit.id)
            assertThat(state.completedOnSelectedDayCount).isEqualTo(1)
            assertThat(state.totalActiveCount).isEqualTo(2)

            // 7-day strip ends on Dec 26 and marks Dec 25 as 2/2 completed and Dec 24 as Rest Day
            assertThat(state.stripDays).hasSize(7)
            assertThat(state.stripDays.first().dayKey).isEqualTo(StudyDayKey(20261220))
            assertThat(state.stripDays.last().dayKey).isEqualTo(dec26Key)
            assertThat(state.stripDays.last().isToday).isTrue()
            assertThat(state.stripDays.last().isSelected).isTrue()
            val dec25Strip = state.stripDays.first { it.dayKey == dec25Key }
            assertThat(dec25Strip.completedCount).isEqualTo(2)
            assertThat(dec25Strip.allCompleted).isTrue()
            val dec24Strip = state.stripDays.first { it.dayKey == dec24Key }
            assertThat(dec24Strip.isRestDay).isTrue()

            // 84-day heatmap cells carry completion and rest-day metadata
            val readCard = state.activeHabits.first { it.habit.id == readingHabit.id }
            assertThat(readCard.heatmapCells).hasSize(84)
            assertThat(readCard.heatmapCells.last().dayKey).isEqualTo(dec26Key)
            assertThat(readCard.heatmapCells.last().isCompleted).isTrue()
            assertThat(readCard.heatmapCells.last().intensityLevel).isEqualTo(4)
            assertThat(readCard.heatmapCells.first { it.dayKey == dec24Key }.isRestDay).isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun sevenDaySelection_updatesSelectedDayAndClampsOutOfRangeDates() = runTest(testDispatcher) {
        val f = createFixture(
            logs = listOf(
                HabitLog(readingHabit.id, dec25Key, completedCount = 1, updatedAtUtcMs = 9_000L),
            ),
        )

        f.viewModel.uiState.test {
            val initial = awaitLoaded()
            assertThat(initial.completedOnSelectedDayCount).isEqualTo(0)

            // Select yesterday (Dec 25)
            f.viewModel.selectDay(dec25Key)
            val yesterdayState = awaitUntil { it.selectedDayKey == dec25Key }
            assertThat(yesterdayState.isViewingToday).isFalse()
            assertThat(yesterdayState.completedOnSelectedDayCount).isEqualTo(1)
            assertThat(formatViewingPastDayLabel(dec25Key, dec26Key))
                .isEqualTo("Viewing yesterday · Back to Today")

            // Selecting far past date clamps to earliest strip day (Dec 20)
            f.viewModel.selectDay(StudyDayKey(20261101))
            val clampedPast = awaitUntil { it.selectedDayKey == StudyDayKey(20261220) }
            assertThat(clampedPast.selectedDayKey).isEqualTo(StudyDayKey(20261220))

            // Back to today resets cleanly
            f.viewModel.selectToday()
            val backToday = awaitUntil { it.selectedDayKey == dec26Key }
            assertThat(backToday.isViewingToday).isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun oneTapToggleBooleanAndMultiCountCyclesZeroOneTwoZeroOnSelectedDay() = runTest(testDispatcher) {
        val f = createFixture()

        f.viewModel.uiState.test {
            awaitLoaded()

            // Boolean habit (dailyTarget = 1): 0 -> 1 -> 0 on today
            f.viewModel.toggleOrIncrementHabit(readingHabit.id)
            val readDone = awaitUntil { state ->
                state.activeHabits.first { it.habit.id == readingHabit.id }.stats.countOnSelectedDay == 1
            }
            assertThat(readDone.activeHabits.first { it.habit.id == readingHabit.id }.stats.isCompletedOnSelectedDay)
                .isTrue()

            f.viewModel.toggleOrIncrementHabit(readingHabit.id)
            val readUnchecked = awaitUntil { state ->
                state.activeHabits.first { it.habit.id == readingHabit.id }.stats.countOnSelectedDay == 0
            }
            assertThat(readUnchecked.activeHabits.first { it.habit.id == readingHabit.id }.stats.isCompletedOnSelectedDay)
                .isFalse()

            // Multi-count habit (dailyTarget = 2) logged on yesterday: 0 -> 1 -> 2 -> 0
            f.viewModel.selectDay(dec25Key)
            awaitUntil { it.selectedDayKey == dec25Key }

            f.viewModel.toggleOrIncrementHabit(waterHabit.id)
            val count1 = awaitUntil { state ->
                state.activeHabits.first { it.habit.id == waterHabit.id }.stats.countOnSelectedDay == 1
            }
            assertThat(count1.activeHabits.first { it.habit.id == waterHabit.id }.stats.isCompletedOnSelectedDay)
                .isFalse()

            f.viewModel.toggleOrIncrementHabit(waterHabit.id)
            val count2 = awaitUntil { state ->
                state.activeHabits.first { it.habit.id == waterHabit.id }.stats.countOnSelectedDay == 2
            }
            assertThat(count2.activeHabits.first { it.habit.id == waterHabit.id }.stats.isCompletedOnSelectedDay)
                .isTrue()

            f.viewModel.toggleOrIncrementHabit(waterHabit.id)
            val wrapped0 = awaitUntil { state ->
                state.activeHabits.first { it.habit.id == waterHabit.id }.stats.countOnSelectedDay == 0
            }
            assertThat(wrapped0.activeHabits.first { it.habit.id == waterHabit.id }.stats.isCompletedOnSelectedDay)
                .isFalse()

            // Direct count setter works cleanly
            f.viewModel.setHabitCount(waterHabit.id, 2)
            val directSet = awaitUntil { state ->
                state.activeHabits.first { it.habit.id == waterHabit.id }.stats.countOnSelectedDay == 2
            }
            assertThat(directSet.activeHabits.first { it.habit.id == waterHabit.id }.stats.isCompletedOnSelectedDay)
                .isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun createEditArchiveRestoreDeleteAndQuickAddStarterWorkEndToEnd() = runTest(testDispatcher) {
        val f = createFixture(habits = emptyList())

        f.viewModel.uiState.test {
            val emptyState = awaitLoaded()
            assertThat(emptyState.activeHabits).isEmpty()

            // Quick-add starter habit
            f.viewModel.quickAddStarterHabit(
                title = "Daily Walk",
                icon = HabitIcon.WALK,
                colorSlotIndex = 1,
                targetDaysPerWeek = 5,
                dailyTargetCount = 1,
            )
            val afterStarter = awaitUntil { it.activeHabits.size == 1 }
            val created = afterStarter.activeHabits.first().habit
            assertThat(created.title).isEqualTo("Daily Walk")
            assertThat(created.icon).isEqualTo(HabitIcon.WALK)
            assertThat(created.targetDaysPerWeek).isEqualTo(5)

            // Edit existing habit
            f.viewModel.saveHabit(
                existingId = created.id,
                title = "Evening Walk",
                icon = HabitIcon.FITNESS,
                colorSlotIndex = 4,
                targetDaysPerWeek = 6,
                dailyTargetCount = 2,
            )
            val afterEdit = awaitUntil { state ->
                state.activeHabits.firstOrNull()?.habit?.title == "Evening Walk"
            }
            val edited = afterEdit.activeHabits.first().habit
            assertThat(edited.id).isEqualTo(created.id)
            assertThat(edited.icon).isEqualTo(HabitIcon.FITNESS)
            assertThat(edited.colorSlotIndex).isEqualTo(4)
            assertThat(edited.targetDaysPerWeek).isEqualTo(6)
            assertThat(edited.dailyTargetCount).isEqualTo(2)

            // Archive moves habit out of activeHabits into archivedHabits
            f.viewModel.setHabitArchived(edited.id, archived = true)
            val afterArchive = awaitUntil { it.activeHabits.isEmpty() && it.archivedHabits.size == 1 }
            assertThat(afterArchive.archivedHabits.first().id).isEqualTo(edited.id)

            // Restore moves it back
            f.viewModel.setHabitArchived(edited.id, archived = false)
            val afterRestore = awaitUntil { it.activeHabits.size == 1 && it.archivedHabits.isEmpty() }
            assertThat(afterRestore.activeHabits.first().habit.id).isEqualTo(edited.id)

            // Delete removes it completely
            f.viewModel.deleteHabit(edited.id)
            val afterDelete = awaitUntil { it.activeHabits.isEmpty() && it.archivedHabits.isEmpty() }
            assertThat(afterDelete.totalActiveCount).isEqualTo(0)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun forgivingWeeklyStatsAndSubtitleWireRestDaysAndFlexibleTarget() = runTest(testDispatcher) {
        // 5x/week target: completed Mon (21), Tue (22), Thu (24), Fri (25), with Wed (23) as Rest Day.
        // Today is Sat (26, still in progress) -> forgiving streak should be 4d and 4 / 5 this week!
        val f = createFixture(
            habits = listOf(readingHabit),
            logs = listOf(
                HabitLog(readingHabit.id, dec21Key, completedCount = 1, updatedAtUtcMs = 1_000L),
                HabitLog(readingHabit.id, dec22Key, completedCount = 1, updatedAtUtcMs = 2_000L),
                HabitLog(readingHabit.id, dec24Key, completedCount = 1, updatedAtUtcMs = 4_000L),
                HabitLog(readingHabit.id, dec25Key, completedCount = 1, updatedAtUtcMs = 5_000L),
            ),
            restDays = listOf(
                RestDay(studyDayKey = dec23Key, note = "Rest", createdAtUtcMs = 3_000L),
            ),
        )

        f.viewModel.uiState.test {
            val state = awaitLoaded()
            val stats = state.activeHabits.single().stats

            assertThat(stats.completedDaysThisWeek).isEqualTo(4)
            assertThat(stats.targetDaysPerWeek).isEqualTo(5)
            assertThat(stats.forgivingStreakDays).isEqualTo(4)
            assertThat(stats.weeklyRatio).isWithin(0.001f).of(0.8f)

            val subtitle = formatHabitCardSubtitle(stats)
            assertThat(subtitle).startsWith("4 / 5 this week · ")
            assertThat(subtitle).endsWith(" · 4d")

            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<HabitsUiState>.awaitLoaded(): HabitsUiState {
        var state = awaitItem()
        while (!state.isLoaded) {
            state = awaitItem()
        }
        return state
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<HabitsUiState>.awaitUntil(
        predicate: (HabitsUiState) -> Boolean,
    ): HabitsUiState {
        var state = awaitItem()
        while (!predicate(state)) {
            state = awaitItem()
        }
        return state
    }

    private class FakeHabitsClock(
        private val scheduler: TestCoroutineScheduler,
        private val initialWallUtcMs: Long,
        private val zoneId: ZoneId,
    ) : MonotonicClock {
        override fun elapsedRealtimeMs(): Long = scheduler.currentTime
        override fun currentWallUtcMs(): Long = initialWallUtcMs + scheduler.currentTime
        override fun systemZoneId(): ZoneId = zoneId
    }

    private class FakeHabitsRepository(
        initialPreferences: UserPreferences,
        initialHabits: List<Habit>,
        initialLogs: List<HabitLog>,
        initialRestDays: List<RestDay>,
    ) : StudyTrackerRepository {

        private val prefsFlow = MutableStateFlow(initialPreferences)
        private val habitsFlow = MutableStateFlow(initialHabits)
        private val logsFlow = MutableStateFlow(initialLogs)
        private val restDaysFlow = MutableStateFlow(initialRestDays)

        override val preferences: Flow<UserPreferences> = prefsFlow

        override fun observeActiveHabits(): Flow<List<Habit>> = habitsFlow.map { list ->
            list.filter { !it.isArchived && it.deletedAtUtcMs == null }
                .sortedWith(compareBy<Habit> { it.sortOrder }.thenBy { it.createdAtUtcMs })
        }

        override fun observeArchivedHabits(): Flow<List<Habit>> = habitsFlow.map { list ->
            list.filter { it.isArchived && it.deletedAtUtcMs == null }
                .sortedWith(compareBy<Habit> { it.sortOrder }.thenBy { it.createdAtUtcMs })
        }

        override fun observeHabitLogsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<HabitLog>> = logsFlow.map { list ->
            list.filter { it.studyDayKey >= startKey && it.studyDayKey <= endKey }
        }

        override suspend fun getHabitLogsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): List<HabitLog> = logsFlow.value.filter { it.studyDayKey >= startKey && it.studyDayKey <= endKey }

        override suspend fun upsertHabit(habit: Habit) {
            habitsFlow.update { current ->
                current.filterNot { it.id == habit.id } + habit
            }
        }

        override suspend fun setHabitArchived(habitId: String, archived: Boolean) {
            habitsFlow.update { current ->
                current.map { if (it.id == habitId) it.copy(isArchived = archived) else it }
            }
        }

        override suspend fun deleteHabit(habitId: String) {
            habitsFlow.update { current ->
                current.map { if (it.id == habitId) it.copy(deletedAtUtcMs = 99_999L) else it }
            }
        }

        override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int {
            val habit = habitsFlow.value.firstOrNull { it.id == habitId } ?: return 0
            val existing = logsFlow.value.firstOrNull {
                it.habitId == habitId && it.studyDayKey == dayKey
            }?.completedCount ?: 0
            val next = HabitCalculator.nextCountOnTap(existing, habit.dailyTargetCount)
            setHabitLogCount(habitId, dayKey, next)
            return next
        }

        override suspend fun setHabitLogCount(
            habitId: String,
            dayKey: StudyDayKey,
            count: Int,
            note: String?,
        ) {
            logsFlow.update { current ->
                val without = current.filterNot { it.habitId == habitId && it.studyDayKey == dayKey }
                if (count <= 0) {
                    without
                } else {
                    without + HabitLog(
                        habitId = habitId,
                        studyDayKey = dayKey,
                        completedCount = count,
                        note = note,
                        updatedAtUtcMs = System.currentTimeMillis(),
                    )
                }
            }
        }

        override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> =
            restDaysFlow.map { list -> list.firstOrNull { it.studyDayKey == dayKey } }

        override fun observeRestDaysInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<RestDay>> = restDaysFlow.map { list ->
            list.filter { it.studyDayKey >= startKey && it.studyDayKey <= endKey }
        }

        override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean = false

        // Unused StudyTrackerRepository stubs
        override fun observeActiveSubjects(): Flow<List<Subject>> = flowOf(emptyList())
        override fun observeAllSubjects(): Flow<List<Subject>> = flowOf(emptyList())
        override suspend fun upsertSubject(subject: Subject) = Unit
        override suspend fun archiveSubject(subjectId: String, archived: Boolean) = Unit
        override suspend fun reorderSubjects(orderedIds: List<String>) = Unit
        override suspend fun nextSubjectSortOrder(): Int = 0
        override fun observeSubTopicsForSubject(subjectId: String): Flow<List<SubTopic>> = flowOf(emptyList())
        override fun observeAllActiveSubTopics(): Flow<List<SubTopic>> = flowOf(emptyList())
        override suspend fun upsertSubTopic(subTopic: SubTopic) = Unit
        override suspend fun archiveSubTopic(subTopicId: String, archived: Boolean) = Unit
        override fun observeActiveTags(): Flow<List<Tag>> = flowOf(emptyList())
        override suspend fun upsertTag(tag: Tag) = Unit
        override suspend fun deleteTag(tagId: String) = Unit
        override fun observeTagsForSession(sessionId: String): Flow<List<Tag>> = flowOf(emptyList())
        override suspend fun replaceSessionTags(sessionId: String, tagIds: List<String>) = Unit
        override fun observeTodosForDay(dayKey: StudyDayKey): Flow<List<Todo>> = flowOf(emptyList())
        override fun observeYesterdayUnfinishedTodos(yesterdayKey: StudyDayKey): Flow<List<Todo>> = flowOf(emptyList())
        override fun observeBacklogTodos(): Flow<List<Todo>> = flowOf(emptyList())
        override suspend fun getAllActiveTodos(): List<Todo> = emptyList()
        override suspend fun upsertTodo(todo: Todo) = Unit
        override suspend fun setTodoCompleted(todoId: String, completed: Boolean, forDayKey: StudyDayKey) = Unit
        override suspend fun moveTodosToDay(todoIds: List<String>, targetDayKey: StudyDayKey) = Unit
        override suspend fun dismissTodos(todoIds: List<String>) = Unit
        override suspend fun deleteTodo(todoId: String) = Unit
        override fun observeActiveDDayGoals(): Flow<List<DDayGoal>> = flowOf(emptyList())
        override fun observePinnedDDayGoal(): Flow<DDayGoal?> = flowOf(null)
        override suspend fun upsertDDayGoal(goal: DDayGoal) = Unit
        override suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean) = Unit
        override suspend fun deleteDDayGoal(goalId: String) = Unit
        override fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?> = flowOf(null)
        override fun observeDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyCheckIn>> = flowOf(emptyList())
        override suspend fun getDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailyCheckIn> = emptyList()
        override suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn) = Unit
        override suspend fun deleteDailyCheckIn(dayKey: StudyDayKey) = Unit
        override fun observeCustomSounds(): Flow<List<CustomSound>> = flowOf(emptyList())
        override suspend fun getCustomSound(soundId: String): CustomSound? = null
        override suspend fun upsertCustomSound(sound: CustomSound) = Unit
        override suspend fun deleteCustomSound(soundId: String) = Unit
        override suspend fun scheduleChapterTodos(subjectId: String, plannedItems: List<PlannedChapterItem>): List<Todo> = emptyList()
        override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> = flowOf(emptyList())
        override fun observeDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailySubjectRollup>> = flowOf(emptyList())
        override suspend fun getDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailySubjectRollup> = emptyList()
        override fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>> = flowOf(emptyMap())
        override suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long> = emptyMap()
        override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
        override fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
        override suspend fun getSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<StudySession> = emptyList()
        override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> = flowOf(emptyList())
        override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> = flowOf(emptyList())
        override suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean = false
        override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> = flowOf(emptyList())
        override fun observeActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<ActiveSegment>> = flowOf(emptyList())
        override suspend fun getActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<ActiveSegment> = emptyList()
        override suspend fun getActiveSegmentDurationsInRange(startKey: StudyDayKey, endKey: StudyDayKey, subjectId: String?): List<Long> = emptyList()
        override fun observeDurationBucketsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyDurationBucket>> = flowOf(emptyList())
        override fun observeHourlyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HourlyActivityRollup>> = flowOf(emptyList())
        override suspend fun getEarliestStudyDayKey(): StudyDayKey? = null
        override suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails? = null
        override fun observeCustomThemes(): Flow<List<ThemeSpecV1>> = flowOf(emptyList())
        override suspend fun getCustomTheme(themeId: String): ThemeSpecV1? = null
        override suspend fun saveCustomTheme(theme: ThemeSpecV1) = Unit
        override suspend fun deleteCustomTheme(themeId: String) = Unit
        override suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportJson(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportMotBackup(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun restoreBackup(inputStream: InputStream): RestoreResult =
            RestoreResult.Failure("Not implemented in test fake", RestoreErrorCode.INVALID_FORMAT)
        override suspend fun addManualSession(subjectId: String, subTopicId: String?, tagIds: List<String>, startUtcMs: Long, endUtcMs: Long, note: String?, zoneId: ZoneId): List<String> = emptyList()
        override suspend fun editSession(sessionId: String, newSubjectId: String, newSubTopicId: String?, newTagIds: List<String>, newStartUtcMs: Long, newEndUtcMs: Long, newNote: String?, zoneId: ZoneId): List<String> = emptyList()
        override suspend fun splitSession(sessionId: String, splitUtcMs: Long, secondHalfSubjectId: String?, zoneId: ZoneId): Pair<String, String> = "" to ""
        override suspend fun softDeleteSession(sessionId: String): Boolean = false
        override suspend fun restoreDeletedSession(sessionId: String): Boolean = false
        override suspend fun setDayResetMinutes(minutes: Int) = Unit
        override suspend fun setActiveThemeId(themeId: String) = Unit
        override suspend fun setOledTrueBlack(enabled: Boolean) = Unit
        override suspend fun setOledDimEnabled(enabled: Boolean) = Unit
        override suspend fun setOledDimTimeoutSec(seconds: Int) = Unit
        override suspend fun setOledDimLuminance(luminance: Float) = Unit
        override suspend fun setOledDimNightAmber(enabled: Boolean) = Unit
        override suspend fun setOledDimHideSeconds(hide: Boolean) = Unit
        override suspend fun setActiveTimerFace(faceId: TimerFaceId) = Unit
        override suspend fun setPomodoroFocusMin(minutes: Int) = Unit
        override suspend fun setPomodoroBreakMin(minutes: Int) = Unit
        override suspend fun setPomodoroAutoOvertime(enabled: Boolean) = Unit
        override suspend fun setCountdownDefaultMin(minutes: Int) = Unit
        override suspend fun setDailyTotalGoalSec(seconds: Int) = Unit
        override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
        override suspend fun setKeepScreenOnInFocus(enabled: Boolean) = Unit
        override suspend fun setReduceTransparency(enabled: Boolean) = Unit
        override suspend fun setDynamicColorMode(mode: DynamicColorMode) = Unit
        override suspend fun setAppearanceMode(mode: ThemeAppearanceMode) = Unit
        override suspend fun setFlowtimeBreakDivisor(divisor: Int) = Unit
        override suspend fun setForgivingGraceDaysPerWeek(days: Int) = Unit
        override suspend fun setWeeklyTargetDays(days: Int) = Unit
        override suspend fun setAudioCuesEnabled(enabled: Boolean) = Unit
        override suspend fun setWarningCueBeforeEndSec(seconds: Int) = Unit
        override suspend fun setSelectedAmbientSoundId(soundId: String?) = Unit
        override suspend fun setAmbientVolume(volume: Float) = Unit
        override suspend fun setWallpaperPath(path: String?) = Unit
        override suspend fun setWallpaperScrimAlpha(alpha: Float) = Unit
        override suspend fun setAutoBackupTreeUri(treeUri: String?) = Unit
        override suspend fun setAutoBackupFrequencyDays(days: Int) = Unit
        override suspend fun setLastAutoBackupUtcMs(utcMs: Long) = Unit
        override suspend fun setLastStudiedSubjectId(subjectId: String?) = Unit
        override suspend fun setCalendarIcalFeedUrl(url: String?) = Unit
    }
}
