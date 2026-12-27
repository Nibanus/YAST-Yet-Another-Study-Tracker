package com.nibanus.studytracker.feature.habits

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitCalculator
import com.nibanus.studytracker.core.model.habit.HabitHeatmapCell
import com.nibanus.studytracker.core.model.habit.HabitIcon
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.habit.HabitStats
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val HABIT_HEATMAP_DAYS: Int = HabitCalculator.DEFAULT_HEATMAP_DAYS // 84 days / 12 weeks
private const val DATE_STRIP_DAYS: Int = 7

/**
 * UI projection for a single active habit card containing its precomputed stats and 12-week heatmap.
 */
@Immutable
data class HabitCardItem(
    val habit: Habit,
    val stats: HabitStats,
    val heatmapCells: List<HabitHeatmapCell>,
)

/**
 * UI projection for one day cell in the interactive 7-day date strip.
 */
@Immutable
data class HabitStripDay(
    val dayKey: StudyDayKey,
    val shortWeekday: String,
    val dayOfMonth: Int,
    val isToday: Boolean,
    val isSelected: Boolean,
    val completedCount: Int,
    val totalActiveHabits: Int,
    val isRestDay: Boolean,
) {
    val allCompleted: Boolean
        get() = totalActiveHabits > 0 && completedCount >= totalActiveHabits

    val hasAnyCompleted: Boolean
        get() = completedCount > 0
}

/**
 * Complete reactive UI state for the Apple-Calm Habits tab.
 */
@Immutable
data class HabitsUiState(
    val todayKey: StudyDayKey,
    val selectedDayKey: StudyDayKey = todayKey,
    val stripDays: List<HabitStripDay> = emptyList(),
    val activeHabits: List<HabitCardItem> = emptyList(),
    val archivedHabits: List<Habit> = emptyList(),
    val completedOnSelectedDayCount: Int = 0,
    val totalActiveCount: Int = 0,
    val isLoaded: Boolean = false,
) {
    val isViewingToday: Boolean
        get() = selectedDayKey == todayKey

    val nextSuggestedColorSlot: Int
        get() = Math.floorMod(activeHabits.size + archivedHabits.size, SUBJECT_COLOR_SLOT_COUNT)
}

private data class HabitsQueryWindow(
    val todayKey: StudyDayKey,
    val selectedDayKey: StudyDayKey,
    val heatmapStartKey: StudyDayKey,
    val preferences: UserPreferences,
)

private data class HabitsObservedData(
    val window: HabitsQueryWindow,
    val activeHabits: List<Habit>,
    val archivedHabits: List<Habit>,
    val logs: List<HabitLog>,
    val restDays: List<RestDay>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HabitsViewModel(
    private val repository: StudyTrackerRepository,
    private val clock: MonotonicClock,
    private val computationDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @Inject
    constructor(
        repository: StudyTrackerRepository,
        clock: MonotonicClock,
    ) : this(
        repository = repository,
        clock = clock,
        computationDispatcher = Dispatchers.Default,
    )

    // Null means "follow today automatically across midnight / day-reset rollover".
    private val selectedDayOverrideState = MutableStateFlow<StudyDayKey?>(null)

    private val todayKeyFlow = observeCurrentStudyDayKey(repository.preferences, clock)

    private val queryWindowFlow = combine(
        todayKeyFlow,
        selectedDayOverrideState,
        repository.preferences,
    ) { todayKey, selectedOverride, prefs ->
        val effectiveSelected = if (selectedOverride == null) {
            todayKey
        } else {
            clampToSevenDayStrip(dayKey = selectedOverride, todayKey = todayKey)
        }
        HabitsQueryWindow(
            todayKey = todayKey,
            selectedDayKey = effectiveSelected,
            heatmapStartKey = todayKey.minusDays((HABIT_HEATMAP_DAYS - 1).toLong()),
            preferences = prefs,
        )
    }.distinctUntilChanged()

    private val observedDataFlow = queryWindowFlow.flatMapLatest { window ->
        combine(
            repository.observeActiveHabits(),
            repository.observeArchivedHabits(),
            repository.observeHabitLogsInRange(
                startKey = window.heatmapStartKey,
                endKey = window.todayKey,
            ),
            repository.observeRestDaysInRange(
                startKey = window.heatmapStartKey,
                endKey = window.todayKey,
            ),
        ) { activeHabits, archivedHabits, logs, restDays ->
            HabitsObservedData(
                window = window,
                activeHabits = activeHabits,
                archivedHabits = archivedHabits,
                logs = logs,
                restDays = restDays,
            )
        }
    }

    val uiState: StateFlow<HabitsUiState> = observedDataFlow
        .map { data -> projectUiState(data) }
        .flowOn(computationDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HabitsUiState(todayKey = currentClockTodayKey()),
        )

    fun selectDay(dayKey: StudyDayKey) {
        val todayKey = uiState.value.todayKey
        val clamped = clampToSevenDayStrip(dayKey = dayKey, todayKey = todayKey)
        selectedDayOverrideState.value = if (clamped == todayKey) null else clamped
    }

    fun selectToday() {
        selectedDayOverrideState.value = null
    }

    fun toggleOrIncrementHabit(habitId: String) {
        val targetDayKey = resolveActiveSelectedDayKey()
        viewModelScope.launch {
            repository.toggleOrIncrementHabit(habitId = habitId, dayKey = targetDayKey)
        }
    }

    fun setHabitCount(habitId: String, count: Int) {
        val targetDayKey = resolveActiveSelectedDayKey()
        val sanitized = count.coerceIn(0, Habit.MAX_DAILY_TARGET_COUNT)
        viewModelScope.launch {
            repository.setHabitLogCount(
                habitId = habitId,
                dayKey = targetDayKey,
                count = sanitized,
            )
        }
    }

    fun saveHabit(
        existingId: String?,
        title: String,
        icon: HabitIcon,
        colorSlotIndex: Int,
        targetDaysPerWeek: Int,
        dailyTargetCount: Int,
    ) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return

        val clampedWeekly = targetDaysPerWeek.coerceIn(
            Habit.MIN_TARGET_DAYS_PER_WEEK,
            Habit.MAX_TARGET_DAYS_PER_WEEK,
        )
        val clampedDaily = dailyTargetCount.coerceIn(
            Habit.MIN_DAILY_TARGET_COUNT,
            Habit.MAX_DAILY_TARGET_COUNT,
        )
        val normalizedSlot = Math.floorMod(colorSlotIndex, SUBJECT_COLOR_SLOT_COUNT)
        val nowMs = clock.currentWallUtcMs()
        val currentState = uiState.value

        val existing = if (existingId != null) {
            currentState.activeHabits.firstOrNull { it.habit.id == existingId }?.habit
                ?: currentState.archivedHabits.firstOrNull { it.id == existingId }
        } else {
            null
        }

        val habitToSave = if (existing != null) {
            existing.copy(
                title = trimmedTitle,
                icon = icon,
                colorSlotIndex = normalizedSlot,
                targetDaysPerWeek = clampedWeekly,
                dailyTargetCount = clampedDaily,
                updatedAtUtcMs = nowMs,
            )
        } else {
            val nextSortOrder = (currentState.activeHabits.maxOfOrNull { it.habit.sortOrder } ?: -1) + 1
            Habit(
                id = UuidV7.generate(),
                title = trimmedTitle,
                colorSlotIndex = normalizedSlot,
                icon = icon,
                targetDaysPerWeek = clampedWeekly,
                dailyTargetCount = clampedDaily,
                isArchived = false,
                sortOrder = nextSortOrder,
                createdAtUtcMs = nowMs,
                updatedAtUtcMs = nowMs,
            )
        }

        viewModelScope.launch {
            repository.upsertHabit(habitToSave)
        }
    }

    fun quickAddStarterHabit(
        title: String,
        icon: HabitIcon,
        colorSlotIndex: Int,
        targetDaysPerWeek: Int,
        dailyTargetCount: Int,
    ) {
        saveHabit(
            existingId = null,
            title = title,
            icon = icon,
            colorSlotIndex = colorSlotIndex,
            targetDaysPerWeek = targetDaysPerWeek,
            dailyTargetCount = dailyTargetCount,
        )
    }

    fun setHabitArchived(habitId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setHabitArchived(habitId = habitId, archived = archived)
        }
    }

    fun deleteHabit(habitId: String) {
        viewModelScope.launch {
            repository.deleteHabit(habitId = habitId)
        }
    }

    private fun resolveActiveSelectedDayKey(): StudyDayKey {
        val state = uiState.value
        if (state.isLoaded) return state.selectedDayKey
        val today = state.todayKey
        val override = selectedDayOverrideState.value ?: return today
        return clampToSevenDayStrip(dayKey = override, todayKey = today)
    }

    private fun currentClockTodayKey(): StudyDayKey = StudyDayKey.fromInstant(
        instantUtcMs = clock.currentWallUtcMs(),
        zoneId = clock.systemZoneId(),
    )

    private fun clampToSevenDayStrip(dayKey: StudyDayKey, todayKey: StudyDayKey): StudyDayKey {
        val earliest = todayKey.minusDays((DATE_STRIP_DAYS - 1).toLong())
        return when {
            dayKey > todayKey -> todayKey
            dayKey < earliest -> earliest
            else -> dayKey
        }
    }

    private fun projectUiState(data: HabitsObservedData): HabitsUiState {
        val todayKey = data.window.todayKey
        val selectedDayKey = data.window.selectedDayKey
        val restDayKeys = data.restDays.mapTo(HashSet(data.restDays.size)) { it.studyDayKey }
        val extraGraceDays = data.window.preferences.forgivingGraceDaysPerWeek.coerceAtLeast(0)

        val logsByHabitId = data.logs.groupBy { it.habitId }

        val cardItems = data.activeHabits.map { habit ->
            val habitLogs = logsByHabitId[habit.id].orEmpty()
            val stats = HabitCalculator.computeStats(
                habit = habit,
                logs = habitLogs,
                selectedDayKey = selectedDayKey,
                restDayKeys = restDayKeys,
                extraGraceDaysPerWeek = extraGraceDays,
            )
            val heatmapCells = HabitCalculator.buildHeatmap(
                habit = habit,
                logs = habitLogs,
                endDayKey = todayKey,
                days = HABIT_HEATMAP_DAYS,
                restDayKeys = restDayKeys,
            )
            HabitCardItem(
                habit = habit,
                stats = stats,
                heatmapCells = heatmapCells,
            )
        }

        // Pre-index max count per (habitId, dayKey) for the 7-day date strip summary dots.
        val stripDays = buildSevenDayStrip(
            todayKey = todayKey,
            selectedDayKey = selectedDayKey,
            activeHabits = data.activeHabits,
            logsByHabitId = logsByHabitId,
            restDayKeys = restDayKeys,
        )

        val completedOnSelectedDayCount = cardItems.count { it.stats.isCompletedOnSelectedDay }

        return HabitsUiState(
            todayKey = todayKey,
            selectedDayKey = selectedDayKey,
            stripDays = stripDays,
            activeHabits = cardItems,
            archivedHabits = data.archivedHabits,
            completedOnSelectedDayCount = completedOnSelectedDayCount,
            totalActiveCount = cardItems.size,
            isLoaded = true,
        )
    }

    private fun buildSevenDayStrip(
        todayKey: StudyDayKey,
        selectedDayKey: StudyDayKey,
        activeHabits: List<Habit>,
        logsByHabitId: Map<String, List<HabitLog>>,
        restDayKeys: Set<StudyDayKey>,
    ): List<HabitStripDay> {
        val locale = Locale.getDefault()
        val totalActive = activeHabits.size
        val days = ArrayList<HabitStripDay>(DATE_STRIP_DAYS)
        for (offset in (DATE_STRIP_DAYS - 1) downTo 0) {
            val dayKey = todayKey.minusDays(offset.toLong())
            val localDate = dayKey.toLocalDate()
            var completedOnDay = 0
            for (habit in activeHabits) {
                val dailyTarget = habit.dailyTargetCount.coerceAtLeast(Habit.MIN_DAILY_TARGET_COUNT)
                val habitLogs = logsByHabitId[habit.id].orEmpty()
                val dayCount = habitLogs.maxOfOrNull { log ->
                    if (log.studyDayKey == dayKey) log.completedCount else 0
                } ?: 0
                if (dayCount >= dailyTarget) {
                    completedOnDay += 1
                }
            }
            days.add(
                HabitStripDay(
                    dayKey = dayKey,
                    shortWeekday = localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                    dayOfMonth = dayKey.dayOfMonth,
                    isToday = dayKey == todayKey,
                    isSelected = dayKey == selectedDayKey,
                    completedCount = completedOnDay,
                    totalActiveHabits = totalActive,
                    isRestDay = dayKey in restDayKeys,
                ),
            )
        }
        return days
    }
}
