package com.nibanus.studytracker.feature.insights

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.model.ActiveSegment
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.HourlyActivityRollup
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.analytics.AnalyticsCalculator
import com.nibanus.studytracker.core.model.analytics.AnalyticsDateRange
import com.nibanus.studytracker.core.model.analytics.AnalyticsPeriod
import com.nibanus.studytracker.core.model.analytics.ChronicleMetricMode
import com.nibanus.studytracker.core.model.analytics.ContextCorrelationCalculator
import com.nibanus.studytracker.core.model.analytics.ContextCorrelationSummary
import com.nibanus.studytracker.core.model.analytics.ContributionHeatmap
import com.nibanus.studytracker.core.model.analytics.DDayPaceReadout
import com.nibanus.studytracker.core.model.analytics.FocusQualityMetrics
import com.nibanus.studytracker.core.model.analytics.HeatmapMode
import com.nibanus.studytracker.core.model.analytics.MomentumMetrics
import com.nibanus.studytracker.core.model.analytics.MonthlyChronicleCalculator
import com.nibanus.studytracker.core.model.analytics.MonthlyChronicleReport
import com.nibanus.studytracker.core.model.analytics.PeriodBreakdown
import com.nibanus.studytracker.core.model.analytics.SessionMosaicCalculator
import com.nibanus.studytracker.core.model.analytics.SessionMosaicTile
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val HEATMAP_WINDOW_DAYS: Long = 112L // 16 weeks * 7 days
private const val MOMENTUM_MIN_HISTORY_DAYS: Long = 120L

private val DAY_SAME_YEAR_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
private val DAY_DIFF_YEAR_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
private val RANGE_SHORT_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
private val MONTH_YEAR_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

/**
 * Top-level view mode inside the Insights tab (`Overview` analytics hub vs `Chronicle` 1..31 ledger).
 */
enum class InsightsViewMode {
    OVERVIEW,
    CHRONICLE,
}

/**
 * Lightweight chip descriptor for the horizontal Subject Filter strip in Insights.
 */
@Immutable
data class InsightsFilterSubject(
    val id: String,
    val name: String,
    val colorSlotIndex: Int,
    val hasStudyInPeriod: Boolean,
)

/**
 * Complete reactive UI state for the Phase 3 Deterministic Analytics Hub (`Insights` tab).
 * 100% deterministic math — zero AI fluff, zero recomposition-heavy mutable state.
 */
@Immutable
data class InsightsUiState(
    val todayKey: StudyDayKey,
    val anchorDayKey: StudyDayKey = todayKey,
    val viewMode: InsightsViewMode = InsightsViewMode.OVERVIEW,
    val selectedPeriod: AnalyticsPeriod = AnalyticsPeriod.WEEK,
    val rangeLabel: String = "",
    val canNavigateNext: Boolean = false,
    val selectedSubjectId: String? = null,
    val selectedSubjectName: String? = null,
    val selectedSubjectColorSlot: Int? = null,
    val heatmapMode: HeatmapMode = HeatmapMode.GOAL_RELATIVE,
    val filterSubjects: List<InsightsFilterSubject> = emptyList(),
    val dailyGoalMs: Long = TimerDefaults.DEFAULT_DAILY_GOAL_SEC * 1_000L,
    val periodGoalMs: Long = TimerDefaults.DEFAULT_DAILY_GOAL_SEC * 1_000L,
    val goalProgress: Float = 0f,
    val periodBreakdown: PeriodBreakdown? = null,
    /** Per-bucket `SMA_7` rolling average in ms aligned 1:1 with `periodBreakdown.series` on WEEK/MONTH. */
    val seriesSma7Ms: List<Long> = emptyList(),
    val heatmap: ContributionHeatmap? = null,
    val focusQuality: FocusQualityMetrics? = null,
    val momentum: MomentumMetrics? = null,
    val forgivingGraceDaysPerWeek: Int = TimerDefaults.DEFAULT_FORGIVING_GRACE_DAYS_PER_WEEK,
    val contextCorrelation: ContextCorrelationSummary? = null,
    val mosaicTiles: List<SessionMosaicTile> = emptyList(),
    val dDayPaceReadouts: List<DDayPaceReadout> = emptyList(),
    val subjectNameById: Map<String, String> = emptyMap(),
    val subjectColorSlotById: Map<String, Int> = emptyMap(),
    val chronicleMode: ChronicleMetricMode = ChronicleMetricMode.STUDY,
    val chronicleYearMonth: YearMonth = YearMonth.of(todayKey.year, todayKey.month),
    val chronicleMonthLabel: String = "",
    val canNavigateNextChronicleMonth: Boolean = false,
    val chronicleReport: MonthlyChronicleReport? = null,
    val chronicleCheckInsByDay: Map<StudyDayKey, DailyCheckIn> = emptyMap(),
    val isLoaded: Boolean = false,
) {
    val isViewingCurrentPeriod: Boolean
        get() = !canNavigateNext

    val hasAnyStudyInPeriod: Boolean
        get() = (periodBreakdown?.totalActiveMs ?: 0L) > 0L

    val hasAnyHistoricalStudy: Boolean
        get() = (heatmap?.activeDaysCount ?: 0) > 0 || hasAnyStudyInPeriod
}

private data class OverviewControls(
    val selectedPeriod: AnalyticsPeriod,
    val anchorOverride: StudyDayKey?,
    val selectedSubjectId: String?,
    val heatmapMode: HeatmapMode,
)

private data class ChronicleControls(
    val viewMode: InsightsViewMode,
    val chronicleMode: ChronicleMetricMode,
    val chronicleMonthOverride: YearMonth?,
)

private data class InsightsControls(
    val viewMode: InsightsViewMode,
    val selectedPeriod: AnalyticsPeriod,
    val anchorOverride: StudyDayKey?,
    val selectedSubjectId: String?,
    val heatmapMode: HeatmapMode,
    val chronicleMode: ChronicleMetricMode,
    val chronicleMonthOverride: YearMonth?,
)

private data class InsightsQueryWindow(
    val todayKey: StudyDayKey,
    val effectiveAnchorKey: StudyDayKey,
    val activeRange: AnalyticsDateRange,
    val priorRange: AnalyticsDateRange,
    val heatmapStartKey: StudyDayKey,
    val historyStartKey: StudyDayKey,
    val historyEndKey: StudyDayKey,
    val segmentStartKey: StudyDayKey,
    val segmentEndKey: StudyDayKey,
    val effectiveChronicleYearMonth: YearMonth,
    val chronicleStartKey: StudyDayKey,
    val chronicleEndKey: StudyDayKey,
    val controls: InsightsControls,
    val preferences: UserPreferences,
    val activeGoals: List<DDayGoal>,
)

private data class InsightsCoreData(
    val rollups: List<DailySubjectRollup>,
    val activeSegments: List<ActiveSegment>,
    val hourlyRollupsForDay: List<HourlyActivityRollup>,
    val restDays: List<RestDay>,
    val subjects: List<Subject>,
)

private data class InsightsContextData(
    val dailyCheckIns: List<DailyCheckIn>,
    val sessionsInRange: List<StudySession>,
    val recentSessions: List<StudySession>,
    val activeHabits: List<Habit>,
    val chronicleHabitLogs: List<HabitLog>,
)

private data class InsightsObservedData(
    val window: InsightsQueryWindow,
    val rollups: List<DailySubjectRollup>,
    val activeSegments: List<ActiveSegment>,
    val hourlyRollupsForDay: List<HourlyActivityRollup>,
    val restDays: List<RestDay>,
    val subjects: List<Subject>,
    val dailyCheckIns: List<DailyCheckIn>,
    val sessionsInRange: List<StudySession>,
    val recentSessions: List<StudySession>,
    val activeHabits: List<Habit>,
    val chronicleHabitLogs: List<HabitLog>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel(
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

    private val viewModeState = MutableStateFlow(InsightsViewMode.OVERVIEW)
    private val selectedPeriodState = MutableStateFlow(AnalyticsPeriod.WEEK)
    private val anchorOverrideState = MutableStateFlow<StudyDayKey?>(null)
    private val selectedSubjectIdState = MutableStateFlow<String?>(null)
    private val heatmapModeState = MutableStateFlow(HeatmapMode.GOAL_RELATIVE)
    private val chronicleModeState = MutableStateFlow(ChronicleMetricMode.STUDY)
    private val chronicleMonthOverrideState = MutableStateFlow<YearMonth?>(null)

    private val todayKeyFlow = observeCurrentStudyDayKey(repository.preferences, clock)

    private val overviewControlsFlow = combine(
        selectedPeriodState,
        anchorOverrideState,
        selectedSubjectIdState,
        heatmapModeState,
    ) { period, anchorOverride, subjectId, heatmapMode ->
        OverviewControls(
            selectedPeriod = period,
            anchorOverride = anchorOverride,
            selectedSubjectId = subjectId,
            heatmapMode = heatmapMode,
        )
    }

    private val chronicleControlsFlow = combine(
        viewModeState,
        chronicleModeState,
        chronicleMonthOverrideState,
    ) { viewMode, chronicleMode, chronicleMonthOverride ->
        ChronicleControls(
            viewMode = viewMode,
            chronicleMode = chronicleMode,
            chronicleMonthOverride = chronicleMonthOverride,
        )
    }

    private val controlsFlow = combine(
        overviewControlsFlow,
        chronicleControlsFlow,
    ) { overview, chronicle ->
        InsightsControls(
            viewMode = chronicle.viewMode,
            selectedPeriod = overview.selectedPeriod,
            anchorOverride = overview.anchorOverride,
            selectedSubjectId = overview.selectedSubjectId,
            heatmapMode = overview.heatmapMode,
            chronicleMode = chronicle.chronicleMode,
            chronicleMonthOverride = chronicle.chronicleMonthOverride,
        )
    }

    private val queryWindowFlow = combine(
        todayKeyFlow,
        controlsFlow,
        repository.preferences,
        repository.observeActiveDDayGoals(),
    ) { todayKey, controls, prefs, activeGoals ->
        val effectiveAnchor = controls.anchorOverride
            ?.let { if (it > todayKey) todayKey else it }
            ?: todayKey
        val activeRange = AnalyticsCalculator.dateRangeForPeriod(effectiveAnchor, controls.selectedPeriod)
        val priorRange = AnalyticsCalculator.priorDateRange(activeRange)
        val heatmapStartKey = todayKey.minusDays(HEATMAP_WINDOW_DAYS - 1L)
        val momentumFloorKey = todayKey.minusDays(MOMENTUM_MIN_HISTORY_DAYS)
        val periodSmaLookbackKey = activeRange.startDayKey.minusDays(35L)

        val currentChronicleYm = YearMonth.of(todayKey.year, todayKey.month)
        val effectiveChronicleYm = controls.chronicleMonthOverride
            ?.let { if (it > currentChronicleYm) currentChronicleYm else it }
            ?: currentChronicleYm
        val chronicleStartKey = StudyDayKey.fromLocalDate(effectiveChronicleYm.atDay(1))
        val chronicleEndKey = StudyDayKey.fromLocalDate(effectiveChronicleYm.atEndOfMonth())

        var historyStartKey = minOf(
            priorRange.startDayKey,
            heatmapStartKey,
            momentumFloorKey,
            periodSmaLookbackKey,
            chronicleStartKey,
        )
        for (goal in activeGoals) {
            val targetHours = goal.targetTotalHours
            if (targetHours != null && targetHours > 0.0 && goal.startDayKey < historyStartKey) {
                historyStartKey = goal.startDayKey
            }
        }
        val historyEndKey = maxOf(todayKey, chronicleEndKey)

        val segmentStartKey: StudyDayKey
        val segmentEndKey: StudyDayKey
        if (controls.viewMode == InsightsViewMode.CHRONICLE) {
            segmentStartKey = chronicleStartKey
            segmentEndKey = minOf(chronicleEndKey, todayKey)
        } else {
            segmentStartKey = activeRange.startDayKey
            segmentEndKey = minOf(activeRange.endDayKey, todayKey)
        }

        InsightsQueryWindow(
            todayKey = todayKey,
            effectiveAnchorKey = effectiveAnchor,
            activeRange = activeRange,
            priorRange = priorRange,
            heatmapStartKey = heatmapStartKey,
            historyStartKey = historyStartKey,
            historyEndKey = historyEndKey,
            segmentStartKey = segmentStartKey,
            segmentEndKey = segmentEndKey,
            effectiveChronicleYearMonth = effectiveChronicleYm,
            chronicleStartKey = chronicleStartKey,
            chronicleEndKey = chronicleEndKey,
            controls = controls,
            preferences = prefs,
            activeGoals = activeGoals,
        )
    }.distinctUntilChanged()

    private val observedDataFlow = queryWindowFlow.flatMapLatest { window ->
        val rollupsFlow = repository.observeDailyRollupsInRange(
            startKey = window.historyStartKey,
            endKey = window.historyEndKey,
        )
        val segmentsFlow = if (window.segmentStartKey <= window.segmentEndKey) {
            repository.observeActiveSegmentsInRange(
                startKey = window.segmentStartKey,
                endKey = window.segmentEndKey,
            )
        } else {
            flowOf(emptyList())
        }
        val hourlyFlow = if (window.controls.selectedPeriod == AnalyticsPeriod.DAY) {
            repository.observeHourlyRollupsInRange(
                startKey = window.activeRange.startDayKey,
                endKey = window.activeRange.endDayKey,
            )
        } else {
            flowOf(emptyList())
        }
        val restDaysFlow = repository.observeRestDaysInRange(
            startKey = window.historyStartKey,
            endKey = window.historyEndKey,
        )
        val subjectsFlow = repository.observeAllSubjects()
        val dailyCheckInsFlow = repository.observeDailyCheckInsInRange(
            startKey = window.historyStartKey,
            endKey = window.historyEndKey,
        )
        val sessionsInRangeFlow = repository.observeSessionsInRange(
            startKey = window.historyStartKey,
            endKey = window.todayKey,
        )
        val recentSessionsFlow = repository.observeRecentSessions(
            limit = SessionMosaicCalculator.DEFAULT_MAX_TILES,
        )
        val activeHabitsFlow = repository.observeActiveHabits()
        val chronicleHabitLogsFlow = repository.observeHabitLogsInRange(
            startKey = window.chronicleStartKey,
            endKey = window.chronicleEndKey,
        )

        val coreFlow = combine(
            rollupsFlow,
            segmentsFlow,
            hourlyFlow,
            restDaysFlow,
            subjectsFlow,
        ) { rollups, segments, hourly, restDays, subjects ->
            InsightsCoreData(
                rollups = rollups,
                activeSegments = segments,
                hourlyRollupsForDay = hourly,
                restDays = restDays,
                subjects = subjects,
            )
        }

        val contextFlow = combine(
            dailyCheckInsFlow,
            sessionsInRangeFlow,
            recentSessionsFlow,
            activeHabitsFlow,
            chronicleHabitLogsFlow,
        ) { checkIns, sessionsInRange, recentSessions, activeHabits, habitLogs ->
            InsightsContextData(
                dailyCheckIns = checkIns,
                sessionsInRange = sessionsInRange,
                recentSessions = recentSessions,
                activeHabits = activeHabits,
                chronicleHabitLogs = habitLogs,
            )
        }

        combine(coreFlow, contextFlow) { core, ctx ->
            InsightsObservedData(
                window = window,
                rollups = core.rollups,
                activeSegments = core.activeSegments,
                hourlyRollupsForDay = core.hourlyRollupsForDay,
                restDays = core.restDays,
                subjects = core.subjects,
                dailyCheckIns = ctx.dailyCheckIns,
                sessionsInRange = ctx.sessionsInRange,
                recentSessions = ctx.recentSessions,
                activeHabits = ctx.activeHabits,
                chronicleHabitLogs = ctx.chronicleHabitLogs,
            )
        }
    }

    val uiState: StateFlow<InsightsUiState> = observedDataFlow
        .combine(flowOf(Unit)) { data, _ -> computeUiState(data) }
        .flowOn(computationDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = initialUiState(),
        )

    fun selectViewMode(mode: InsightsViewMode) {
        viewModeState.value = mode
    }

    fun selectChronicleMode(mode: ChronicleMetricMode) {
        chronicleModeState.value = mode
    }

    fun previousChronicleMonth() {
        val todayYm = currentTodayYearMonth()
        chronicleMonthOverrideState.update { currentOverride ->
            val baseYm = currentOverride?.let { if (it > todayYm) todayYm else it } ?: todayYm
            baseYm.minusMonths(1)
        }
    }

    fun nextChronicleMonth() {
        val todayYm = currentTodayYearMonth()
        chronicleMonthOverrideState.update { currentOverride ->
            val baseYm = currentOverride?.let { if (it > todayYm) todayYm else it } ?: todayYm
            val nextYm = baseYm.plusMonths(1)
            if (nextYm >= todayYm) null else nextYm
        }
    }

    private fun currentTodayYearMonth(): YearMonth {
        val today = uiState.value.todayKey
        return YearMonth.of(today.year, today.month)
    }

    fun jumpToCurrentChronicleMonth() {
        chronicleMonthOverrideState.value = null
    }

    fun saveChronicleDayCheckIn(
        dayKey: StudyDayKey,
        energyLevel: Int?,
        sleepHoursTenths: Int?,
        bedtimeMinutes: Int?,
        wakeTimeMinutes: Int?,
        note: String?,
    ) {
        viewModelScope.launch {
            val cleanedEnergy = energyLevel?.coerceIn(
                DailyCheckIn.MIN_ENERGY_LEVEL,
                DailyCheckIn.MAX_ENERGY_LEVEL,
            )
            val cleanedSleep = sleepHoursTenths?.coerceIn(
                DailyCheckIn.MIN_SLEEP_TENTHS,
                DailyCheckIn.MAX_SLEEP_TENTHS,
            )
            val cleanedBedtime = bedtimeMinutes?.coerceIn(
                DailyCheckIn.MIN_CLOCK_MINUTE,
                DailyCheckIn.MAX_CLOCK_MINUTE,
            )
            val cleanedWakeTime = wakeTimeMinutes?.coerceIn(
                DailyCheckIn.MIN_CLOCK_MINUTE,
                DailyCheckIn.MAX_CLOCK_MINUTE,
            )
            val cleanedNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(160)

            if (cleanedEnergy == null &&
                cleanedSleep == null &&
                cleanedBedtime == null &&
                cleanedWakeTime == null &&
                cleanedNote == null
            ) {
                repository.deleteDailyCheckIn(dayKey)
            } else {
                repository.upsertDailyCheckIn(
                    DailyCheckIn(
                        studyDayKey = dayKey,
                        energyLevel = cleanedEnergy,
                        sleepHoursTenths = cleanedSleep,
                        note = cleanedNote,
                        updatedAtUtcMs = clock.currentWallUtcMs(),
                        bedtimeMinutes = cleanedBedtime,
                        wakeTimeMinutes = cleanedWakeTime,
                    ),
                )
            }
        }
    }

    fun deleteChronicleDayCheckIn(dayKey: StudyDayKey) {
        viewModelScope.launch {
            repository.deleteDailyCheckIn(dayKey)
        }
    }

    fun selectPeriod(period: AnalyticsPeriod) {
        selectedPeriodState.value = period
    }

    fun previousPeriod() {
        val currentState = uiState.value
        val currentAnchor = currentState.anchorDayKey
        val stepped = shiftAnchor(currentAnchor, selectedPeriodState.value, delta = -1)
        anchorOverrideState.value = stepped
    }

    fun nextPeriod() {
        val currentState = uiState.value
        val todayKey = currentState.todayKey
        val period = selectedPeriodState.value
        val currentAnchor = currentState.anchorDayKey
        val currentRange = AnalyticsCalculator.dateRangeForPeriod(currentAnchor, period)
        if (currentRange.endDayKey >= todayKey) {
            anchorOverrideState.value = null
            return
        }
        val stepped = shiftAnchor(currentAnchor, period, delta = +1)
        val nextRange = AnalyticsCalculator.dateRangeForPeriod(stepped, period)
        anchorOverrideState.value = if (stepped >= todayKey || nextRange.endDayKey >= todayKey) {
            null
        } else {
            stepped
        }
    }

    fun jumpToToday() {
        anchorOverrideState.value = null
    }

    fun selectSubject(subjectId: String?) {
        selectedSubjectIdState.value = subjectId
    }

    fun toggleSubjectFilter(subjectId: String) {
        selectedSubjectIdState.update { current ->
            if (current == subjectId) null else subjectId
        }
    }

    fun setHeatmapMode(mode: HeatmapMode) {
        heatmapModeState.value = mode
    }

    private fun initialUiState(): InsightsUiState {
        val today = StudyDayKey.fromInstant(
            instantUtcMs = clock.currentWallUtcMs(),
            zoneId = clock.systemZoneId(),
            dayResetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
        )
        val initialRange = AnalyticsCalculator.dateRangeForPeriod(today, AnalyticsPeriod.WEEK)
        val initialChronicleYm = YearMonth.of(today.year, today.month)
        return InsightsUiState(
            todayKey = today,
            anchorDayKey = today,
            viewMode = InsightsViewMode.OVERVIEW,
            selectedPeriod = AnalyticsPeriod.WEEK,
            rangeLabel = formatRangeLabel(initialRange, today),
            canNavigateNext = false,
            chronicleMode = ChronicleMetricMode.STUDY,
            chronicleYearMonth = initialChronicleYm,
            chronicleMonthLabel = initialChronicleYm.atDay(1).format(MONTH_YEAR_FORMAT),
            canNavigateNextChronicleMonth = false,
            isLoaded = false,
        )
    }

    private fun computeUiState(data: InsightsObservedData): InsightsUiState {
        val window = data.window
        val controls = window.controls
        val todayKey = window.todayKey
        val activeRange = window.activeRange
        val priorRange = window.priorRange
        val prefs = window.preferences

        val subjectsById = data.subjects.associateBy { it.id }
        val subjectNameById = data.subjects.associate { it.id to it.name }
        val subjectColorSlotById = data.subjects.associate { it.id to it.colorSlotIndex }
        val activeSubjectFilterId = controls.selectedSubjectId?.takeIf { it in subjectsById }
        val filteredSubject = activeSubjectFilterId?.let { subjectsById[it] }

        val restDayKeys = data.restDays.mapTo(HashSet(data.restDays.size)) { it.studyDayKey }

        // Partition rollups into activeRange and priorRange in a single linear pass.
        val activeStartVal = activeRange.startDayKey.value
        val activeEndVal = activeRange.endDayKey.value
        val priorStartVal = priorRange.startDayKey.value
        val priorEndVal = priorRange.endDayKey.value

        val activeRollups = ArrayList<DailySubjectRollup>()
        val priorRollups = ArrayList<DailySubjectRollup>()
        val studiedSubjectIdsInPeriod = HashSet<String>()
        val studiedSubjectIdsInHistory = HashSet<String>()

        for (r in data.rollups) {
            val d = r.studyDayKey.value
            if (r.totalActiveMs > 0L) {
                studiedSubjectIdsInHistory.add(r.subjectId)
            }
            if (d in activeStartVal..activeEndVal) {
                activeRollups.add(r)
                if (r.totalActiveMs > 0L) {
                    studiedSubjectIdsInPeriod.add(r.subjectId)
                }
            }
            if (d in priorStartVal..priorEndVal) {
                priorRollups.add(r)
            }
        }

        // Graceful DAY hourly fallback if hourly rollups haven't been seeded independently in tests
        val effectiveHourlyRollups = if (
            controls.selectedPeriod == AnalyticsPeriod.DAY &&
            data.hourlyRollupsForDay.isEmpty() &&
            data.activeSegments.isNotEmpty()
        ) {
            synthesizeHourlyFromSegments(
                segments = data.activeSegments,
                dayResetMinutes = prefs.dayResetMinutes,
            )
        } else {
            data.hourlyRollupsForDay
        }

        val periodBreakdown = AnalyticsCalculator.computePeriodBreakdown(
            range = activeRange,
            rollups = activeRollups,
            subjectsById = subjectsById,
            priorRollups = priorRollups,
            hourlyRollupsForDay = effectiveHourlyRollups,
            restDayKeys = restDayKeys,
            dayResetMinutes = prefs.dayResetMinutes,
            subjectFilterId = activeSubjectFilterId,
        )

        val baseDailyGoalMs = prefs.dailyTotalGoalSec.coerceAtLeast(60).toLong() * 1_000L
        val effectiveDailyGoalMs = if (filteredSubject != null && filteredSubject.dailyGoalSec > 0) {
            filteredSubject.dailyGoalSec.toLong() * 1_000L
        } else {
            baseDailyGoalMs
        }

        val restDaysInActiveRange = countRestDaysInRange(activeRange, restDayKeys)
        val nonRestDaysInPeriod = (activeRange.totalDays - restDaysInActiveRange).coerceAtLeast(1)
        val periodGoalMs = when {
            controls.selectedPeriod == AnalyticsPeriod.WEEK &&
                filteredSubject != null &&
                filteredSubject.weeklyGoalSec > 0 -> {
                filteredSubject.weeklyGoalSec.toLong() * 1_000L
            }

            else -> effectiveDailyGoalMs * nonRestDaysInPeriod.toLong()
        }.coerceAtLeast(1L)

        val goalProgress = (periodBreakdown.totalActiveMs.toDouble() / periodGoalMs.toDouble())
            .toFloat()
            .coerceAtLeast(0f)

        // Focus quality over selected period's rollups + segments
        val focusQuality = AnalyticsCalculator.computeFocusQuality(
            rollups = activeRollups,
            segments = data.activeSegments,
            subjectFilterId = activeSubjectFilterId,
        )

        // 16-week (112-day) contribution calendar heatmap anchored at today
        val heatmap = AnalyticsCalculator.computeContributionHeatmap(
            startDayKey = window.heatmapStartKey,
            endDayKey = todayKey,
            rollups = data.rollups,
            mode = controls.heatmapMode,
            dailyGoalMs = effectiveDailyGoalMs,
            subjectFilterId = activeSubjectFilterId,
            restDayKeys = restDayKeys,
        )

        // Rolling 7d/30d Momentum, Forgiving Streak & Weekly Consistency anchored at today
        val momentum = AnalyticsCalculator.computeMomentum(
            anchorDayKey = todayKey,
            rollups = data.rollups,
            restDayKeys = restDayKeys,
            dailyGoalMs = effectiveDailyGoalMs,
            trendWindowDays = 30,
            subjectFilterId = activeSubjectFilterId,
            graceDaysPerWeek = prefs.forgivingGraceDaysPerWeek,
            weeklyTargetDays = prefs.weeklyTargetDays,
        )

        // Zero-AI deterministic Sleep / Energy & Focus Feel correlations
        val contextCorrelation = ContextCorrelationCalculator.compute(
            rollups = data.rollups,
            checkIns = data.dailyCheckIns,
            sessions = data.sessionsInRange,
            subjectFilterId = activeSubjectFilterId,
        )

        // FocusPomo-inspired Living Session Mosaic (up to 60 recent sessions)
        val mosaicTiles = SessionMosaicCalculator.buildTiles(
            sessions = data.recentSessions,
            maxTiles = SessionMosaicCalculator.DEFAULT_MAX_TILES,
            subjectFilterId = activeSubjectFilterId,
            newestFirst = true,
        )

        // Per-bucket SMA_7 overlay aligned 1:1 with Week/Month chart buckets
        val seriesSma7Ms: List<Long> = when (controls.selectedPeriod) {
            AnalyticsPeriod.WEEK, AnalyticsPeriod.MONTH -> {
                val periodMomentumAnchor = minOf(activeRange.endDayKey, todayKey)
                val periodMomentum = AnalyticsCalculator.computeMomentum(
                    anchorDayKey = periodMomentumAnchor,
                    rollups = data.rollups,
                    restDayKeys = restDayKeys,
                    dailyGoalMs = effectiveDailyGoalMs,
                    trendWindowDays = activeRange.totalDays,
                    subjectFilterId = activeSubjectFilterId,
                )
                val smaByDay = periodMomentum.trendPoints.associate { it.dayKey to it.sma7Ms }
                periodBreakdown.series.map { bucket ->
                    if (bucket.startDayKey > todayKey) 0L else (smaByDay[bucket.startDayKey] ?: 0L)
                }
            }

            else -> emptyList()
        }

        // D-Day pace readouts for active goals with targetTotalHours > 0
        val dDayPaceReadouts = AnalyticsCalculator.computeDDayPaceReadouts(
            goals = window.activeGoals,
            todayKey = todayKey,
            rollups = data.rollups,
            restDayKeys = restDayKeys,
        )

        // Subject filter chips: all active subjects + any archived subject with study in history
        val filterSubjects = data.subjects
            .filter { subject ->
                subject.deletedAtMs == null && (!subject.isArchived || subject.id in studiedSubjectIdsInHistory)
            }
            .sortedWith(
                compareByDescending<Subject> { it.id in studiedSubjectIdsInPeriod }
                    .thenBy { it.sortOrder }
                    .thenBy { it.name },
            )
            .map { subject ->
                InsightsFilterSubject(
                    id = subject.id,
                    name = subject.name,
                    colorSlotIndex = subject.colorSlotIndex,
                    hasStudyInPeriod = subject.id in studiedSubjectIdsInPeriod,
                )
            }

        // Hobonichi-style 1..31 Monthly Chronicle projection
        val currentChronicleYm = YearMonth.of(todayKey.year, todayKey.month)
        val chronicleSubjectFilterId = if (controls.chronicleMode == ChronicleMetricMode.STUDY) {
            activeSubjectFilterId
        } else {
            null
        }
        val chronicleReport = MonthlyChronicleCalculator.compute(
            yearMonth = window.effectiveChronicleYearMonth,
            todayKey = todayKey,
            mode = controls.chronicleMode,
            rollups = data.rollups,
            activeSegments = data.activeSegments,
            subjectsById = subjectsById,
            checkIns = data.dailyCheckIns,
            habits = data.activeHabits,
            habitLogs = data.chronicleHabitLogs,
            restDayKeys = restDayKeys,
            activeGoals = window.activeGoals,
            dailyGoalMs = effectiveDailyGoalMs,
            dayResetMinutes = prefs.dayResetMinutes,
            zoneId = clock.systemZoneId(),
            subjectFilterId = chronicleSubjectFilterId,
        )
        val chronicleCheckInsByDay = buildMap<StudyDayKey, DailyCheckIn> {
            for (checkIn in data.dailyCheckIns) {
                if (checkIn.studyDayKey >= window.chronicleStartKey &&
                    checkIn.studyDayKey <= window.chronicleEndKey
                ) {
                    val existing = this[checkIn.studyDayKey]
                    if (existing == null || checkIn.updatedAtUtcMs >= existing.updatedAtUtcMs) {
                        put(checkIn.studyDayKey, checkIn)
                    }
                }
            }
        }

        return InsightsUiState(
            todayKey = todayKey,
            anchorDayKey = window.effectiveAnchorKey,
            viewMode = controls.viewMode,
            selectedPeriod = controls.selectedPeriod,
            rangeLabel = formatRangeLabel(activeRange, todayKey),
            canNavigateNext = activeRange.endDayKey < todayKey,
            selectedSubjectId = activeSubjectFilterId,
            selectedSubjectName = filteredSubject?.name,
            selectedSubjectColorSlot = filteredSubject?.colorSlotIndex,
            heatmapMode = controls.heatmapMode,
            filterSubjects = filterSubjects,
            dailyGoalMs = effectiveDailyGoalMs,
            periodGoalMs = periodGoalMs,
            goalProgress = goalProgress,
            periodBreakdown = periodBreakdown,
            seriesSma7Ms = seriesSma7Ms,
            heatmap = heatmap,
            focusQuality = focusQuality,
            momentum = momentum,
            forgivingGraceDaysPerWeek = prefs.forgivingGraceDaysPerWeek,
            contextCorrelation = contextCorrelation,
            mosaicTiles = mosaicTiles,
            dDayPaceReadouts = dDayPaceReadouts,
            subjectNameById = subjectNameById,
            subjectColorSlotById = subjectColorSlotById,
            chronicleMode = controls.chronicleMode,
            chronicleYearMonth = window.effectiveChronicleYearMonth,
            chronicleMonthLabel = window.effectiveChronicleYearMonth.atDay(1).format(MONTH_YEAR_FORMAT),
            canNavigateNextChronicleMonth = window.effectiveChronicleYearMonth < currentChronicleYm,
            chronicleReport = chronicleReport,
            chronicleCheckInsByDay = chronicleCheckInsByDay,
            isLoaded = true,
        )
    }

    private fun shiftAnchor(
        anchor: StudyDayKey,
        period: AnalyticsPeriod,
        delta: Int,
    ): StudyDayKey {
        val date = anchor.toLocalDate()
        val shifted: LocalDate = when (period) {
            AnalyticsPeriod.DAY -> date.plusDays(delta.toLong())
            AnalyticsPeriod.WEEK -> date.plusWeeks(delta.toLong())
            AnalyticsPeriod.MONTH -> {
                val targetYm = YearMonth.from(date).plusMonths(delta.toLong())
                targetYm.atDay(date.dayOfMonth.coerceAtMost(targetYm.lengthOfMonth()))
            }

            AnalyticsPeriod.YEAR -> {
                val targetYear = date.year + delta
                val targetYm = YearMonth.of(targetYear, date.monthValue)
                targetYm.atDay(date.dayOfMonth.coerceAtMost(targetYm.lengthOfMonth()))
            }
        }
        return StudyDayKey.fromLocalDate(shifted)
    }

    private fun countRestDaysInRange(
        range: AnalyticsDateRange,
        restDayKeys: Set<StudyDayKey>,
    ): Int {
        if (restDayKeys.isEmpty()) return 0
        val startVal = range.startDayKey.value
        val endVal = range.endDayKey.value
        var count = 0
        for (rk in restDayKeys) {
            if (rk.value in startVal..endVal) count += 1
        }
        return count
    }

    private fun synthesizeHourlyFromSegments(
        segments: List<ActiveSegment>,
        dayResetMinutes: Int,
    ): List<HourlyActivityRollup> {
        val resetHour = (dayResetMinutes.coerceIn(0, 360) / 60) % 24
        val grouped = LinkedHashMap<Triple<StudyDayKey, Int, String>, Long>()
        for (seg in segments) {
            if (seg.durationMs <= 0L) continue
            val studyHour = (seg.startMinuteOfDay / 60).coerceIn(0, 23)
            val clockHour = (resetHour + studyHour) % 24
            val key = Triple(seg.studyDayKey, clockHour, seg.subjectId)
            grouped[key] = (grouped[key] ?: 0L) + seg.durationMs
        }
        return grouped.map { (key, ms) ->
            HourlyActivityRollup(
                studyDayKey = key.first,
                hourOfDay = key.second,
                isoWeekday = key.first.isoWeekday,
                subjectId = key.third,
                totalActiveMs = ms,
                deepWorkMs25m = 0L,
                sessionCount = 1,
            )
        }
    }

    companion object {
        internal fun formatRangeLabel(
            range: AnalyticsDateRange,
            todayKey: StudyDayKey,
        ): String {
            val startDate = range.startDayKey.toLocalDate()
            val endDate = range.endDayKey.toLocalDate()
            return when (range.period) {
                AnalyticsPeriod.DAY -> {
                    if (range.startDayKey == todayKey) {
                        "Today · ${startDate.format(RANGE_SHORT_FORMAT)}"
                    } else if (startDate.year == todayKey.year) {
                        startDate.format(DAY_SAME_YEAR_FORMAT)
                    } else {
                        startDate.format(DAY_DIFF_YEAR_FORMAT)
                    }
                }

                AnalyticsPeriod.WEEK -> {
                    val startStr = startDate.format(RANGE_SHORT_FORMAT)
                    val endStr = if (startDate.month == endDate.month) {
                        endDate.dayOfMonth.toString()
                    } else {
                        endDate.format(RANGE_SHORT_FORMAT)
                    }
                    if (startDate.year != todayKey.year || endDate.year != todayKey.year) {
                        "$startStr – $endStr, ${endDate.year}"
                    } else {
                        "$startStr – $endStr"
                    }
                }

                AnalyticsPeriod.MONTH -> startDate.format(MONTH_YEAR_FORMAT)

                AnalyticsPeriod.YEAR -> startDate.year.toString()
            }
        }
    }
}
