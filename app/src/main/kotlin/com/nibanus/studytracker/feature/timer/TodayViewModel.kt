package com.nibanus.studytracker.feature.timer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.SubjectTodayProgress
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.core.timer.StopSessionResult
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.core.timer.UndoSwitchToken
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.data.observeCurrentStudyDayKey
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Immutable UI projection for [TodayScreen].
 * Contains ONLY discrete database/preference state — NEVER 1Hz elapsed tick values.
 */
@Immutable
data class TodayUiState(
    val todayKey: StudyDayKey,
    val preferences: UserPreferences = UserPreferences(),
    val selectedMode: TimerMode = TimerMode.STOPWATCH,
    val subjectProgressList: List<SubjectTodayProgress> = emptyList(),
    val todayCommittedTotalMs: Long = 0L,
    val isLoaded: Boolean = false,
)

/**
 * Discrete one-shot user-facing events emitted by [TodayViewModel] for Undo snackbars & feedback.
 */
sealed interface TodayUiEvent {
    data class SubjectSwitched(
        val previousSubjectName: String,
        val newSubjectName: String,
        val undoToken: UndoSwitchToken,
    ) : TodayUiEvent

    data class SwitchUndone(
        val restoredSubjectName: String,
    ) : TodayUiEvent

    data class SessionSaved(
        val subjectName: String,
        val totalActiveMs: Long,
    ) : TodayUiEvent

    data class SessionDiscarded(
        val minDiscardSec: Int,
    ) : TodayUiEvent

    data class SubjectAdded(
        val subjectName: String,
    ) : TodayUiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: StudyTrackerRepository,
    private val timerEngine: TimerEngine,
    val clock: MonotonicClock,
) : ViewModel() {

    /** Discrete active timer transitions ONLY — never 1Hz ticks. */
    val liveTimerState: StateFlow<LiveTimerState> = timerEngine.liveState

    private val _selectedMode = MutableStateFlow(TimerMode.STOPWATCH)

    private val _events = MutableSharedFlow<TodayUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TodayUiEvent> = _events.asSharedFlow()

    private val currentStudyDayKeyFlow = combine(
        observeCurrentStudyDayKey(repository.preferences, clock),
        timerEngine.liveState,
    ) { wallDayKey, live ->
        live.studyDayKey ?: wallDayKey
    }.distinctUntilChanged()

    private val todayDayAndRollupsFlow = currentStudyDayKeyFlow.flatMapLatest { dayKey ->
        repository.observeDailyRollupsForDay(dayKey).map { rollups -> dayKey to rollups }
    }

    val uiState: StateFlow<TodayUiState> = combine(
        todayDayAndRollupsFlow,
        repository.preferences,
        repository.observeActiveSubjects(),
        _selectedMode,
    ) { (todayKey, rollups), prefs, subjects, selectedMode ->
        val rollupBySubject = rollups.associateBy { it.subjectId }
        val progressList = subjects.map { subject ->
            val rollup = rollupBySubject[subject.id]
            SubjectTodayProgress(
                subject = subject,
                studyDayKey = todayKey,
                todayActiveMs = rollup?.totalActiveMs ?: 0L,
                todaySessionCount = rollup?.sessionCount ?: 0,
                longestUninterruptedMs = rollup?.longestUninterruptedMs ?: 0L,
                isActiveNow = false, // Active highlighting binds directly to liveTimerState in UI
            )
        }
        val committedTotalMs = rollups.sumOf { it.totalActiveMs }
        TodayUiState(
            todayKey = todayKey,
            preferences = prefs,
            selectedMode = selectedMode,
            subjectProgressList = progressList,
            todayCommittedTotalMs = committedTotalMs,
            isLoaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TodayUiState(
            todayKey = StudyDayKey.fromInstant(
                instantUtcMs = clock.currentWallUtcMs(),
                zoneId = clock.systemZoneId(),
                dayResetMinutes = TimerDefaults.DEFAULT_DAY_RESET_MINUTES,
            ),
        ),
    )

    fun selectMode(mode: TimerMode) {
        if (mode == TimerMode.FLOWMODORO) return // v1.5
        _selectedMode.value = mode
    }

    /**
     * 1-tap play/pause/switch for a subject row:
     * - Same active subject running -> pause
     * - Same active subject paused -> resume
     * - Different active study subject -> atomic [TimerEngine.switchSubject] + emit Undo Snackbar event
     * - Idle or on Pomodoro break -> start fresh session in the currently selected [TimerMode]
     */
    fun onSubjectPlayPause(subjectId: String) {
        viewModelScope.launch {
            val current = timerEngine.liveState.value
            val mode = _selectedMode.value

            when {
                current.isActive && !current.isBreak && current.subjectId == subjectId -> {
                    if (current.isRunning) {
                        timerEngine.pause()
                    } else {
                        timerEngine.resume()
                    }
                }
                current.isActive && !current.isBreak && current.subjectId != subjectId -> {
                    val result = timerEngine.switchSubject(
                        newSubjectId = subjectId,
                        mode = mode,
                    )
                    val token = result.undoToken
                    if (token != null) {
                        _events.emit(
                            TodayUiEvent.SubjectSwitched(
                                previousSubjectName = token.previousSubjectName,
                                newSubjectName = result.newState.subjectName,
                                undoToken = token,
                            ),
                        )
                    }
                }
                else -> {
                    timerEngine.start(
                        subjectId = subjectId,
                        mode = mode,
                    )
                }
            }
        }
    }

    fun toggleActivePauseResume() {
        viewModelScope.launch {
            val current = timerEngine.liveState.value
            when {
                current.isRunning -> timerEngine.pause()
                current.isPaused -> timerEngine.resume()
            }
        }
    }

    fun stopActiveTimer(discardOverride: Boolean = false) {
        viewModelScope.launch {
            val activeSubjectName = timerEngine.liveState.value.subjectName
            val minDiscard = uiState.value.preferences.minSessionDiscardSec
            when (val result = timerEngine.stop(discardOverride = discardOverride)) {
                is StopSessionResult.Saved -> {
                    _events.emit(
                        TodayUiEvent.SessionSaved(
                            subjectName = activeSubjectName,
                            totalActiveMs = result.totalActiveMs,
                        ),
                    )
                }
                is StopSessionResult.Discarded -> {
                    _events.emit(TodayUiEvent.SessionDiscarded(minDiscardSec = minDiscard))
                }
                is StopSessionResult.BreakEnded,
                StopSessionResult.AlreadyIdle,
                -> Unit
            }
        }
    }

    fun startPomodoroBreak() {
        viewModelScope.launch {
            timerEngine.startBreak()
        }
    }

    fun finishPomodoroBreak(startNextFocus: Boolean) {
        viewModelScope.launch {
            timerEngine.finishBreak(startNextFocus = startNextFocus)
        }
    }

    fun undoSubjectSwitch(token: UndoSwitchToken) {
        viewModelScope.launch {
            val restored = timerEngine.undoSwitch(token)
            if (restored) {
                _events.emit(TodayUiEvent.SwitchUndone(restoredSubjectName = token.previousSubjectName))
            }
        }
    }

    fun addSubject(
        name: String,
        colorSlotIndex: Int,
        dailyGoalMinutes: Int = 0,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val normalizedSlot = Math.floorMod(colorSlotIndex, TimerDefaults.SUBJECT_COLOR_SLOT_COUNT)
            val nowUtcMs = clock.currentWallUtcMs()
            val nextSort = repository.nextSubjectSortOrder()
            val newSubject = Subject(
                id = UuidV7.generate(),
                name = trimmed,
                colorSlotIndex = normalizedSlot,
                colorHex = SUBJECT_SLOT_HEX_CODES[normalizedSlot],
                iconKey = "book",
                dailyGoalSec = dailyGoalMinutes.coerceAtLeast(0) * 60,
                weeklyGoalSec = 0,
                sortOrder = nextSort,
                isArchived = false,
                createdAtMs = nowUtcMs,
                updatedAtMs = nowUtcMs,
            )
            repository.upsertSubject(newSubject)
            _events.emit(TodayUiEvent.SubjectAdded(subjectName = trimmed))
        }
    }

    // Timer & Display settings mutators (TimerSettingsSheet)

    fun setDayResetMinutes(minutes: Int) {
        viewModelScope.launch {
            val snapped = minutes.coerceIn(
                TimerDefaults.MIN_DAY_RESET_MINUTES,
                TimerDefaults.MAX_DAY_RESET_MINUTES,
            )
            repository.setDayResetMinutes(snapped)
            timerEngine.onSystemTimeOrTimezoneChanged()
        }
    }

    fun setPomodoroFocusMin(minutes: Int) {
        viewModelScope.launch { repository.setPomodoroFocusMin(minutes) }
    }

    fun setPomodoroBreakMin(minutes: Int) {
        viewModelScope.launch { repository.setPomodoroBreakMin(minutes) }
    }

    fun setPomodoroAutoOvertime(enabled: Boolean) {
        viewModelScope.launch { repository.setPomodoroAutoOvertime(enabled) }
    }

    fun setCountdownDefaultMin(minutes: Int) {
        viewModelScope.launch { repository.setCountdownDefaultMin(minutes) }
    }

    fun setOledDimTimeoutOption(timeoutSec: Int?) {
        viewModelScope.launch {
            if (timeoutSec == null) {
                repository.setOledDimEnabled(false)
            } else {
                repository.setOledDimEnabled(true)
                repository.setOledDimTimeoutSec(timeoutSec)
            }
        }
    }

    fun setOledDimLuminance(luminance: Float) {
        viewModelScope.launch {
            repository.setOledDimLuminance(luminance.coerceIn(0.15f, 0.45f))
        }
    }

    fun setOledDimNightAmber(enabled: Boolean) {
        viewModelScope.launch { repository.setOledDimNightAmber(enabled) }
    }

    fun setOledDimHideSeconds(hide: Boolean) {
        viewModelScope.launch { repository.setOledDimHideSeconds(hide) }
    }

    fun setKeepScreenOnInFocus(enabled: Boolean) {
        viewModelScope.launch { repository.setKeepScreenOnInFocus(enabled) }
    }

    companion object {
        /** Curated 12-slot OKLCH hex codes matching `DarkSubjectPalette` for pure-JVM safety. */
        val SUBJECT_SLOT_HEX_CODES: List<String> = listOf(
            "#6BA3FF", // 0 Cobalt
            "#4FD1A5", // 1 Emerald
            "#F4B860", // 2 Amber
            "#F28482", // 3 Coral
            "#A992FA", // 4 Violet
            "#56C2D6", // 5 Teal
            "#E88BB5", // 6 Rose
            "#92C97D", // 7 Sage
            "#E69B75", // 8 Terracotta
            "#8393F5", // 9 Indigo
            "#D9C066", // 10 Ochre
            "#94A3B8", // 11 Slate
        )
    }
}
