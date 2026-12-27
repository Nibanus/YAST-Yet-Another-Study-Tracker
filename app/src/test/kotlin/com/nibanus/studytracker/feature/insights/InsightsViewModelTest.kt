package com.nibanus.studytracker.feature.insights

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
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.analytics.AnalyticsPeriod
import com.nibanus.studytracker.core.model.analytics.ChronicleMetricMode
import com.nibanus.studytracker.core.model.analytics.HeatmapMode
import com.nibanus.studytracker.core.model.analytics.PlannedChapterItem
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.timer.MonotonicClock
import com.nibanus.studytracker.data.StudyTrackerRepository
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth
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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val utcZone = ZoneId.of("UTC")

    // Saturday, Dec 26, 2026 10:00 UTC (Week is Mon Dec 21 .. Sun Dec 27)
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
    private val dec16Key = StudyDayKey(20261216) // Previous week (Dec 14..Dec 20)
    private val nov10Key = StudyDayKey(20261110) // Previous month

    private val mathSubject = Subject(
        id = UuidV7.generate(),
        name = "Mathematics",
        colorSlotIndex = 0,
        colorHex = "#6BA3FF",
        sortOrder = 0,
        createdAtMs = 1_000L,
        updatedAtMs = 1_000L,
    )

    private val chemSubject = Subject(
        id = UuidV7.generate(),
        name = "Organic Chemistry",
        colorSlotIndex = 1,
        colorHex = "#4FD1A5",
        sortOrder = 1,
        createdAtMs = 2_000L,
        updatedAtMs = 2_000L,
    )

    private data class Fixture(
        val clock: FakeInsightsClock,
        val repo: FakeInsightsRepository,
        val viewModel: InsightsViewModel,
    )

    private fun TestScope.createFixture(
        wallUtcMs: Long = dec26TenAmUtcMs,
        preferences: UserPreferences = UserPreferences(dailyTotalGoalSec = 4 * 3_600),
    ): Fixture {
        val clock = FakeInsightsClock(
            scheduler = testScheduler,
            initialWallUtcMs = wallUtcMs,
            zoneId = utcZone,
        )
        val repo = FakeInsightsRepository(
            initialPreferences = preferences,
            initialSubjects = listOf(mathSubject, chemSubject),
        )
        val vm = InsightsViewModel(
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
    fun periodSwitching_dayWeekMonthYear_computesExpectedBucketsAndTotals() = runTest(testDispatcher) {
        val f = createFixture()
        // Current day (Dec 26): 2h Math
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 2 * 3_600_000L))
        f.repo.seedHourlyRollup(
            HourlyActivityRollup(
                studyDayKey = dec26Key,
                hourOfDay = 9,
                isoWeekday = dec26Key.isoWeekday,
                subjectId = mathSubject.id,
                totalActiveMs = 2 * 3_600_000L,
                deepWorkMs25m = 2 * 3_600_000L,
                sessionCount = 1,
            ),
        )
        // Earlier in same week (Dec 23): 3h Chem
        f.repo.seedRollup(makeRollup(dec23Key, chemSubject.id, activeMs = 3 * 3_600_000L))
        // Earlier in same month (Dec 16): 4h Math
        f.repo.seedRollup(makeRollup(dec16Key, mathSubject.id, activeMs = 4 * 3_600_000L))
        // Earlier in same year (Nov 10): 5h Chem
        f.repo.seedRollup(makeRollup(nov10Key, chemSubject.id, activeMs = 5 * 3_600_000L))

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()

            // Default period is WEEK (Dec 21..27): 2h + 3h = 5h, 7 daily buckets
            assertThat(state.selectedPeriod).isEqualTo(AnalyticsPeriod.WEEK)
            assertThat(state.periodBreakdown!!.series).hasSize(7)
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(5 * 3_600_000L)
            assertThat(state.seriesSma7Ms).hasSize(7)

            // Switch to DAY: 24 hourly buckets, 2h total
            f.viewModel.selectPeriod(AnalyticsPeriod.DAY)
            state = awaitUntil { it.selectedPeriod == AnalyticsPeriod.DAY && it.periodBreakdown?.series?.size == 24 }
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(2 * 3_600_000L)
            assertThat(state.periodBreakdown!!.series[9].totalActiveMs).isEqualTo(2 * 3_600_000L)

            // Switch to MONTH (Dec 2026 = 31 days): 2h + 3h + 4h = 9h
            f.viewModel.selectPeriod(AnalyticsPeriod.MONTH)
            state = awaitUntil { it.selectedPeriod == AnalyticsPeriod.MONTH && it.periodBreakdown?.series?.size == 31 }
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(9 * 3_600_000L)
            assertThat(state.seriesSma7Ms).hasSize(31)

            // Switch to YEAR (2026 = 12 months): 2h + 3h + 4h + 5h = 14h
            f.viewModel.selectPeriod(AnalyticsPeriod.YEAR)
            state = awaitUntil { it.selectedPeriod == AnalyticsPeriod.YEAR && it.periodBreakdown?.series?.size == 12 }
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(14 * 3_600_000L)
            assertThat(state.periodBreakdown!!.series[10].totalActiveMs).isEqualTo(5 * 3_600_000L) // Nov
            assertThat(state.periodBreakdown!!.series[11].totalActiveMs).isEqualTo(9 * 3_600_000L) // Dec

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun rangeStepping_previousNextTodayAndFutureClamp() = runTest(testDispatcher) {
        val f = createFixture()
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 2 * 3_600_000L))
        f.repo.seedRollup(makeRollup(dec16Key, chemSubject.id, activeMs = 3 * 3_600_000L))

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()

            // Initially on current week: cannot step into the future
            assertThat(state.canNavigateNext).isFalse()
            assertThat(state.isViewingCurrentPeriod).isTrue()
            f.viewModel.nextPeriod() // no-op clamp

            // Step back 1 week (Dec 14..Dec 20)
            f.viewModel.previousPeriod()
            state = awaitUntil { it.canNavigateNext && it.periodBreakdown?.range?.startDayKey == StudyDayKey(20261214) }
            assertThat(state.isViewingCurrentPeriod).isFalse()
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(3 * 3_600_000L)

            // Step back one more week (Dec 7..Dec 13)
            f.viewModel.previousPeriod()
            state = awaitUntil { it.periodBreakdown?.range?.startDayKey == StudyDayKey(20261207) }
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(0L)

            // Step forward 1 week (Dec 14..Dec 20)
            f.viewModel.nextPeriod()
            state = awaitUntil { it.periodBreakdown?.range?.startDayKey == StudyDayKey(20261214) }
            assertThat(state.canNavigateNext).isTrue()

            // Jump to Today snaps cleanly back to current week & disables next
            f.viewModel.jumpToToday()
            state = awaitUntil { !it.canNavigateNext && it.anchorDayKey == dec26Key }
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(2 * 3_600_000L)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun subjectFiltering_updatesBreakdownFocusQualityAndHeatmap() = runTest(testDispatcher) {
        val f = createFixture()
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(makeRollup(dec25Key, chemSubject.id, activeMs = 90 * 60_000L))
        f.repo.seedSegment(makeSegment(dec26Key, mathSubject.id, durationMs = 60 * 60_000L))
        f.repo.seedSegment(makeSegment(dec25Key, chemSubject.id, durationMs = 30 * 60_000L))

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()

            // Combined: 150m total, 2 active days in 16-week (112-day) heatmap
            assertThat(state.selectedSubjectId).isNull()
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(150 * 60_000L)
            assertThat(state.heatmap!!.cells).hasSize(112)
            assertThat(state.heatmap!!.activeDaysCount).isEqualTo(2)
            assertThat(state.heatmap!!.subjectFilterId).isNull()

            // Filter to Mathematics
            f.viewModel.selectSubject(mathSubject.id)
            state = awaitUntil { it.selectedSubjectId == mathSubject.id }
            assertThat(state.selectedSubjectName).isEqualTo("Mathematics")
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(60 * 60_000L)
            assertThat(state.periodBreakdown!!.subjectBreakdown.single().sharePercent).isEqualTo(100)
            assertThat(state.focusQuality!!.medianBlockMs).isEqualTo(60 * 60_000L)
            assertThat(state.heatmap!!.subjectFilterId).isEqualTo(mathSubject.id)
            assertThat(state.heatmap!!.activeDaysCount).isEqualTo(1)

            // Toggle same subject clears filter back to All
            f.viewModel.toggleSubjectFilter(mathSubject.id)
            state = awaitUntil { it.selectedSubjectId == null }
            assertThat(state.periodBreakdown!!.totalActiveMs).isEqualTo(150 * 60_000L)
            assertThat(state.heatmap!!.activeDaysCount).isEqualTo(2)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun heatmapModeToggle_switchesBetweenGoalRelativeAndAdaptiveQuartile() = runTest(testDispatcher) {
        val f = createFixture()
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(makeRollup(dec25Key, mathSubject.id, activeMs = 120 * 60_000L))
        f.repo.seedRollup(makeRollup(dec24Key, mathSubject.id, activeMs = 180 * 60_000L))
        f.repo.seedRollup(makeRollup(dec23Key, mathSubject.id, activeMs = 240 * 60_000L))

        f.viewModel.uiState.test {
            var state = awaitItem()
            while (!state.isLoaded) state = awaitItem()

            assertThat(state.heatmapMode).isEqualTo(HeatmapMode.GOAL_RELATIVE)
            assertThat(state.heatmap!!.mode).isEqualTo(HeatmapMode.GOAL_RELATIVE)
            assertThat(state.heatmap!!.quartileThresholdsMs).isEmpty()

            f.viewModel.setHeatmapMode(HeatmapMode.ADAPTIVE_QUARTILE)
            state = awaitUntil { it.heatmapMode == HeatmapMode.ADAPTIVE_QUARTILE }
            assertThat(state.heatmap!!.mode).isEqualTo(HeatmapMode.ADAPTIVE_QUARTILE)
            assertThat(state.heatmap!!.quartileThresholdsMs).hasSize(3)
            assertThat(state.heatmap!!.cells.last().intensityLevel).isIn(1..4)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun focusQualityMomentumAndRestDayBridgedStreaks_surfaceAccurately() = runTest(testDispatcher) {
        val f = createFixture()
        // Study on Dec 22, Dec 23, REST on Dec 24 (0 study!), study on Dec 25, Dec 26 -> 4-day bridged streak!
        f.repo.seedRollup(makeRollup(dec22Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(makeRollup(dec23Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRestDay(RestDay(studyDayKey = dec24Key, note = "Recovery", createdAtUtcMs = dec26TenAmUtcMs))
        f.repo.seedRollup(makeRollup(dec25Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(
            DailySubjectRollup(
                studyDayKey = dec26Key,
                subjectId = mathSubject.id,
                totalActiveMs = 90 * 60_000L, // 10m + 30m + 50m = 90m (1.5h)
                totalPausedMs = 6 * 60_000L,
                sessionCount = 2,
                pauseCount = 3, // 3 / 1.5h = 2.0 pauses/hr across Dec 26, combined with other days below
                segmentCount = 3,
                longestUninterruptedMs = 50 * 60_000L,
                deepWorkMs25m = 80 * 60_000L,
                deepWorkMs45m = 50 * 60_000L,
                microUnder10Ms = 10 * 60_000L,
                firstStartUtcMs = dec26TenAmUtcMs,
                lastEndUtcMs = dec26TenAmUtcMs + 96 * 60_000L,
                updatedAtMs = dec26TenAmUtcMs,
            ),
        )
        // Segments on Dec 26: 8m (micro <10m), 32m (>=25m), 50m (>=45m) -> median = 32m
        f.repo.seedSegment(makeSegment(dec26Key, mathSubject.id, durationMs = 8 * 60_000L))
        f.repo.seedSegment(makeSegment(dec26Key, mathSubject.id, durationMs = 32 * 60_000L))
        f.repo.seedSegment(makeSegment(dec26Key, mathSubject.id, durationMs = 50 * 60_000L))

        f.viewModel.selectPeriod(AnalyticsPeriod.DAY)

        f.viewModel.uiState.test {
            val state = awaitUntil { it.isLoaded && it.selectedPeriod == AnalyticsPeriod.DAY }

            // Focus Quality on Dec 26
            val fq = state.focusQuality!!
            assertThat(fq.medianBlockMs).isEqualTo(32 * 60_000L)
            assertThat(fq.longestUninterruptedMs).isEqualTo(50 * 60_000L)
            assertThat(fq.pausesPerHour).isWithin(0.05f).of(2.0f)
            assertThat(fq.deepWorkRatio25m).isWithin(0.01f).of(80f / 90f)
            assertThat(fq.deepWorkRatio45m).isWithin(0.01f).of(50f / 90f)
            assertThat(fq.microFragmentationRatio).isWithin(0.01f).of(10f / 90f)

            // Momentum & Rest-Day-bridged streak (Dec 22, 23, [Rest 24], 25, 26 -> 4 days!)
            val mom = state.momentum!!
            assertThat(mom.currentStreakDays).isEqualTo(4)
            assertThat(mom.longestStreakDays).isEqualTo(4)
            assertThat(mom.sma7Ms).isGreaterThan(0L)
            assertThat(mom.sma30Ms).isGreaterThan(0L)
            assertThat(mom.consistencyRate30).isGreaterThan(0f)

            // Heatmap marks Dec 24 as Rest Day
            val dec24Cell = state.heatmap!!.cells.first { it.dayKey == dec24Key }
            assertThat(dec24Cell.isRestDay).isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun dDayPaceProjection_computesAheadAndBehindReadoutsAndSkipsGoalsWithoutHours() = runTest(testDispatcher) {
        val f = createFixture()
        // Seed 7 completed days (Dec 19..Dec 25) with 4h/day Math -> rolling 7d pace = 4.0h/d, completed = 28h
        for (offset in 1L..7L) {
            f.repo.seedRollup(makeRollup(dec26Key.minusDays(offset), mathSubject.id, activeMs = 4 * 3_600_000L))
        }

        // Goal 1 (Ahead): target 58h, 10 days left (Dec 26..Jan 5 = 10 study days), remaining 30h -> need 3.0h/d, pace 4.0h/d (+1.0h/d ahead)
        val aheadGoal = DDayGoal(
            id = "goal-ahead",
            title = "Linear Algebra Final",
            startDayKey = dec26Key.minusDays(10),
            targetDayKey = dec26Key.plusDays(10),
            targetTotalHours = 58.0,
            linkedSubjectIds = setOf(mathSubject.id),
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 1_000L,
        )
        // Goal 2 (Behind): target 88h, 10 days left, remaining 60h -> need 6.0h/d, pace 4.0h/d (-2.0h/d behind)
        val behindGoal = DDayGoal(
            id = "goal-behind",
            title = "Bar Exam",
            startDayKey = dec26Key.minusDays(10),
            targetDayKey = dec26Key.plusDays(10),
            targetTotalHours = 88.0,
            linkedSubjectIds = emptySet(),
            createdAtUtcMs = 2_000L,
            updatedAtUtcMs = 2_000L,
        )
        // Goal 3 (Countdown only, no target hours -> excluded from pace readouts)
        val countdownOnlyGoal = DDayGoal(
            id = "goal-countdown",
            title = "Graduation",
            startDayKey = dec26Key.minusDays(10),
            targetDayKey = dec26Key.plusDays(30),
            targetTotalHours = null,
            createdAtUtcMs = 3_000L,
            updatedAtUtcMs = 3_000L,
        )
        f.repo.seedDDayGoals(listOf(aheadGoal, behindGoal, countdownOnlyGoal))

        f.viewModel.uiState.test {
            val state = awaitUntil { it.isLoaded && it.dDayPaceReadouts.size == 2 }

            val ahead = state.dDayPaceReadouts.first { it.goalId == "goal-ahead" }
            assertThat(ahead.completedHours).isWithin(0.01).of(28.0)
            assertThat(ahead.remainingHours).isWithin(0.01).of(30.0)
            assertThat(ahead.requiredDailyHours).isWithin(0.01).of(3.0)
            assertThat(ahead.rolling7dDailyHours).isWithin(0.01).of(4.0)
            assertThat(ahead.isOnTrack).isTrue()
            assertThat(ahead.formattedPaceDelta).isEqualTo("+1.0h/d ahead")

            val behind = state.dDayPaceReadouts.first { it.goalId == "goal-behind" }
            assertThat(behind.requiredDailyHours).isWithin(0.01).of(6.0)
            assertThat(behind.rolling7dDailyHours).isWithin(0.01).of(4.0)
            assertThat(behind.isOnTrack).isFalse()
            assertThat(behind.formattedPaceDelta).isEqualTo("-2.0h/d behind")

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun goalProgressOverflow_exceedsOneHundredPercentWhenAboveDailyGoal() = runTest(testDispatcher) {
        // Daily goal = 2h; study 3h on Dec 26 -> DAY goalProgress = 1.5f (triggers ConicalActivityRing overlap)
        val f = createFixture(preferences = UserPreferences(dailyTotalGoalSec = 2 * 3_600))
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 3 * 3_600_000L))
        f.viewModel.selectPeriod(AnalyticsPeriod.DAY)

        f.viewModel.uiState.test {
            val state = awaitUntil { it.isLoaded && it.selectedPeriod == AnalyticsPeriod.DAY }
            assertThat(state.periodGoalMs).isEqualTo(2 * 3_600_000L)
            assertThat(state.goalProgress).isWithin(0.01f).of(1.5f)
            assertThat(state.rangeLabel).contains("Today")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun midnightRollover_advancesTodayKeyAndAnchorAutomatically() = runTest(testDispatcher) {
        // Start at 23:59:30 UTC on Dec 26, 2026
        val dec26LateMs = LocalDate.of(2026, 12, 26)
            .atTime(23, 59, 30)
            .atZone(utcZone)
            .toInstant()
            .toEpochMilli()
        val f = createFixture(wallUtcMs = dec26LateMs)

        f.viewModel.uiState.test {
            var state = awaitUntil { it.isLoaded }
            assertThat(state.todayKey).isEqualTo(dec26Key)
            assertThat(state.anchorDayKey).isEqualTo(dec26Key)

            // Cross midnight into Dec 27, 2026
            advanceTimeBy(31_000L)
            state = awaitUntil { it.todayKey == StudyDayKey(20261227) }
            assertThat(state.anchorDayKey).isEqualTo(StudyDayKey(20261227))
            assertThat(state.isViewingCurrentPeriod).isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun forgivingStreakAndWeeklyConsistency_respectsGraceDaysAndWeeklyTarget() = runTest(testDispatcher) {
        val f = createFixture(
            preferences = UserPreferences(
                dailyTotalGoalSec = 2 * 3_600,
                forgivingGraceDaysPerWeek = 1,
                weeklyTargetDays = 5,
            ),
        )
        // Mon Dec 21, Tue Dec 22, [Wed Dec 23 missed -> 1 grace day!], Thu Dec 24, Fri Dec 25, Sat Dec 26
        // That gives 5 active days in the Mon..Sat ISO week (5/5 = 100%) and 5d forgiving streak!
        f.repo.seedRollup(makeRollup(StudyDayKey(20261221), mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(makeRollup(dec22Key, mathSubject.id, activeMs = 60 * 60_000L))
        // dec23Key intentionally omitted (missed non-rest day -> bridged by 1 forgiving grace day)
        f.repo.seedRollup(makeRollup(dec24Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(makeRollup(dec25Key, mathSubject.id, activeMs = 60 * 60_000L))
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 60 * 60_000L))

        f.viewModel.uiState.test {
            val state = awaitUntil { it.isLoaded }
            val mom = state.momentum!!
            assertThat(state.forgivingGraceDaysPerWeek).isEqualTo(1)
            assertThat(mom.currentStreakDays).isEqualTo(3) // strict streak stops at Dec 24..26
            assertThat(mom.forgivingStreakDays).isEqualTo(5) // bridges Dec 23 via 1 grace day!
            assertThat(mom.graceDaysUsedThisWeek).isEqualTo(1)
            assertThat(mom.weeklyActiveDays).isEqualTo(5)
            assertThat(mom.weeklyTargetDays).isEqualTo(5)
            assertThat(mom.weeklyConsistencyRatio).isWithin(0.01f).of(1.0f)

            assertThat(formatWeeklyConsistencyLabel(mom)).isEqualTo("5/5 days · 100% this week")
            assertThat(formatForgivingStreakLabel(mom)).isEqualTo("5d forgiving streak")
            assertThat(formatGraceRemainingLabel(1, mom.graceDaysUsedThisWeek))
                .isEqualTo("Grace day used this week")
            assertThat(formatGraceRemainingLabel(2, 1)).isEqualTo("1 grace day left this week")
            assertThat(formatGraceRemainingLabel(0, 0)).isNull()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun sessionMosaicTiles_surfacesRecentSessionsWeightedAndSubjectFiltered() = runTest(testDispatcher) {
        val f = createFixture()
        val s1 = makeSession(
            id = "sess-1",
            dayKey = dec24Key,
            subjectId = mathSubject.id,
            startUtcMs = dec26TenAmUtcMs - 48 * 3_600_000L,
            activeMs = 20 * 60_000L,
            focusFeel = FocusFeel.SCATTERED,
        )
        val s2 = makeSession(
            id = "sess-2",
            dayKey = dec25Key,
            subjectId = chemSubject.id,
            startUtcMs = dec26TenAmUtcMs - 24 * 3_600_000L,
            activeMs = 45 * 60_000L,
            focusFeel = FocusFeel.STEADY,
        )
        val s3 = makeSession(
            id = "sess-3",
            dayKey = dec26Key,
            subjectId = mathSubject.id,
            startUtcMs = dec26TenAmUtcMs,
            activeMs = 90 * 60_000L,
            focusFeel = FocusFeel.DEEP,
        )
        f.repo.seedSession(s1)
        f.repo.seedSession(s2)
        f.repo.seedSession(s3)

        f.viewModel.uiState.test {
            var state = awaitUntil { it.isLoaded && it.mosaicTiles.size == 3 }

            // Newest-first ordering: s3 (90m, DEEP, weight 3), s2 (45m, STEADY, weight 2), s1 (20m, SCATTERED, weight 1)
            assertThat(state.mosaicTiles.map { it.sessionId }).containsExactly("sess-3", "sess-2", "sess-1").inOrder()
            assertThat(state.mosaicTiles[0].visualWeight).isEqualTo(3)
            assertThat(state.mosaicTiles[0].focusFeel).isEqualTo(FocusFeel.DEEP)
            assertThat(state.mosaicTiles[2].visualWeight).isEqualTo(1)
            assertThat(state.subjectNameById[mathSubject.id]).isEqualTo("Mathematics")

            // Deterministic mosaic geometry & hit-testing verification
            val geometry = computeSessionMosaicGeometry(
                tiles = state.mosaicTiles,
                canvasWidthPx = 360f,
                rowHeightPx = 22f,
                gapPx = 4f,
            )
            assertThat(geometry).hasSize(3)
            assertThat(geometry[0].width).isGreaterThan(geometry[2].width)
            assertThat(hitTestMosaicTile(geometry[1].left + 2f, geometry[1].top + 2f, geometry)).isEqualTo(1)
            assertThat(hitTestMosaicTile(500f, 500f, geometry)).isEqualTo(-1)
            assertThat(formatMosaicCollectedFooter(3)).isEqualTo("3 sessions collected · tap a tile to inspect")
            assertThat(formatMosaicCollectedFooter(1)).isEqualTo("1 session collected · tap a tile to inspect")

            // Filtering by Mathematics keeps only Math tiles (s3, s1)
            f.viewModel.selectSubject(mathSubject.id)
            state = awaitUntil { it.selectedSubjectId == mathSubject.id && it.mosaicTiles.size == 2 }
            assertThat(state.mosaicTiles.map { it.sessionId }).containsExactly("sess-3", "sess-1").inOrder()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun contextCorrelation_enforcesMinSamplesAndSurfacesSleepEnergyAndFocusFeel() = runTest(testDispatcher) {
        val f = createFixture()
        // 2 good-sleep + high-energy days (3h & 4h -> avg 3h 30m)
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 4 * 3_600_000L))
        f.repo.seedRollup(makeRollup(dec25Key, mathSubject.id, activeMs = 3 * 3_600_000L))
        // 2 short-sleep + low-energy days (1h & 2h -> avg 1h 30m)
        f.repo.seedRollup(makeRollup(dec24Key, mathSubject.id, activeMs = 2 * 3_600_000L))
        f.repo.seedRollup(makeRollup(dec23Key, mathSubject.id, activeMs = 1 * 3_600_000L))

        // Start with only 1 day per side -> must NOT surface noisy averages!
        f.repo.seedCheckIn(
            DailyCheckIn(
                studyDayKey = dec26Key,
                energyLevel = 5,
                sleepHoursTenths = 80,
                updatedAtUtcMs = dec26TenAmUtcMs,
            ),
        )
        f.repo.seedCheckIn(
            DailyCheckIn(
                studyDayKey = dec24Key,
                energyLevel = 2,
                sleepHoursTenths = 50,
                updatedAtUtcMs = dec26TenAmUtcMs,
            ),
        )

        // Also tag 2 sessions (1 DEEP 60m, 1 STEADY 30m)
        f.repo.seedSession(
            makeSession(
                id = "feel-1",
                dayKey = dec26Key,
                subjectId = mathSubject.id,
                startUtcMs = dec26TenAmUtcMs,
                activeMs = 60 * 60_000L,
                focusFeel = FocusFeel.DEEP,
            ),
        )
        f.repo.seedSession(
            makeSession(
                id = "feel-2",
                dayKey = dec25Key,
                subjectId = chemSubject.id,
                startUtcMs = dec26TenAmUtcMs - 24 * 3_600_000L,
                activeMs = 30 * 60_000L,
                focusFeel = FocusFeel.STEADY,
            ),
        )

        f.viewModel.uiState.test {
            var state = awaitUntil { it.isLoaded && it.contextCorrelation != null }
            val initialCorr = state.contextCorrelation!!
            assertThat(initialCorr.hasSleepInsight).isFalse()
            assertThat(initialCorr.hasEnergyInsight).isFalse()
            assertThat(needsMoreCheckInsForPatterns(initialCorr)).isTrue()
            assertThat(initialCorr.totalTaggedSessions).isEqualTo(2)

            // Add second day on each side -> meets >= 2 days/side threshold!
            f.repo.seedCheckIn(
                DailyCheckIn(
                    studyDayKey = dec25Key,
                    energyLevel = 4,
                    sleepHoursTenths = 75,
                    updatedAtUtcMs = dec26TenAmUtcMs,
                ),
            )
            f.repo.seedCheckIn(
                DailyCheckIn(
                    studyDayKey = dec23Key,
                    energyLevel = 1,
                    sleepHoursTenths = 55,
                    updatedAtUtcMs = dec26TenAmUtcMs,
                ),
            )

            state = awaitUntil { it.contextCorrelation?.hasSleepInsight == true }
            val corr = state.contextCorrelation!!
            assertThat(corr.hasSleepInsight).isTrue()
            assertThat(corr.hasEnergyInsight).isTrue()
            assertThat(needsMoreCheckInsForPatterns(corr)).isFalse()
            assertThat(corr.goodSleepAvgMs).isEqualTo(210 * 60_000L) // 3h 30m
            assertThat(corr.shortSleepAvgMs).isEqualTo(90 * 60_000L) // 1h 30m
            assertThat(formatCorrelationDiff(corr.goodSleepAvgMs!! - corr.shortSleepAvgMs!!)).isEqualTo("+2h")
            assertThat(corr.highEnergyAvgMs).isEqualTo(210 * 60_000L)
            assertThat(corr.lowEnergyAvgMs).isEqualTo(90 * 60_000L)

            val deepStat = corr.feelBreakdown.first { it.feel == FocusFeel.DEEP }
            assertThat(deepStat.sessionCount).isEqualTo(1)
            assertThat(deepStat.averageDurationMs).isEqualTo(60 * 60_000L)

            // Subject filter narrows Focus Feel breakdown to Mathematics only (1 DEEP session)
            f.viewModel.selectSubject(mathSubject.id)
            state = awaitUntil { it.selectedSubjectId == mathSubject.id && it.contextCorrelation?.totalTaggedSessions == 1 }
            assertThat(state.contextCorrelation!!.feelBreakdown.first { it.feel == FocusFeel.DEEP }.sessionCount)
                .isEqualTo(1)
            assertThat(state.contextCorrelation!!.feelBreakdown.first { it.feel == FocusFeel.STEADY }.sessionCount)
                .isEqualTo(0)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun chronicleViewModeAndMetricMode_switchingOverviewChronicleAndStudySleep() = runTest(testDispatcher) {
        val f = createFixture()
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 3 * 3_600_000L))
        f.repo.seedSegment(makeSegment(dec26Key, mathSubject.id, durationMs = 3 * 3_600_000L, startMinute = 540)) // 09:00 local
        f.repo.seedHabit(
            Habit(
                id = "habit-1",
                title = "Anki Review",
                colorSlotIndex = 3,
                dailyTargetCount = 1,
                sortOrder = 0,
                createdAtUtcMs = 1_000L,
                updatedAtUtcMs = 1_000L,
            ),
        )
        f.repo.seedHabitLog(
            HabitLog(
                habitId = "habit-1",
                studyDayKey = dec26Key,
                completedCount = 1,
                updatedAtUtcMs = dec26TenAmUtcMs,
            ),
        )

        f.viewModel.uiState.test {
            var state = awaitUntil { it.isLoaded }
            assertThat(state.viewMode).isEqualTo(InsightsViewMode.OVERVIEW)
            assertThat(state.chronicleMode).isEqualTo(ChronicleMetricMode.STUDY)
            assertThat(state.chronicleYearMonth).isEqualTo(YearMonth.of(2026, 12))

            // Switch Overview -> Chronicle (Study mode)
            f.viewModel.selectViewMode(InsightsViewMode.CHRONICLE)
            state = awaitUntil { it.viewMode == InsightsViewMode.CHRONICLE }
            val studyReport = state.chronicleReport!!
            assertThat(studyReport.mode).isEqualTo(ChronicleMetricMode.STUDY)
            assertThat(studyReport.year).isEqualTo(2026)
            assertThat(studyReport.month).isEqualTo(12)
            assertThat(studyReport.days).hasSize(31)
            assertThat(studyReport.loggedDaysCount).isEqualTo(1)
            assertThat(studyReport.primaryAverageLabel).isEqualTo("Avg start")
            assertThat(studyReport.primaryAverageValue).isEqualTo("09:00")
            val dec26Row = studyReport.days[25]
            assertThat(dec26Row.dayKey).isEqualTo(dec26Key)
            assertThat(dec26Row.studyDurationMs).isEqualTo(3 * 3_600_000L)
            assertThat(dec26Row.completedHabitsCount).isEqualTo(1)
            assertThat(dec26Row.habitCompletedColorSlots).containsExactly(3)
            assertThat(formatChronicleDayContextSummary(dec26Row)).isEqualTo("Studied 3h · 1/1 habits")

            // Switch Study -> Sleep mode
            f.viewModel.selectChronicleMode(ChronicleMetricMode.SLEEP)
            state = awaitUntil { it.chronicleMode == ChronicleMetricMode.SLEEP }
            val sleepReport = state.chronicleReport!!
            assertThat(sleepReport.mode).isEqualTo(ChronicleMetricMode.SLEEP)
            assertThat(sleepReport.primaryAverageLabel).isEqualTo("Avg bedtime")
            assertThat(sleepReport.secondaryAverageLabel).isEqualTo("Avg wake")
            assertThat(sleepReport.loggedDaysCount).isEqualTo(0)

            // Switch back Chronicle -> Overview
            f.viewModel.selectViewMode(InsightsViewMode.OVERVIEW)
            state = awaitUntil { it.viewMode == InsightsViewMode.OVERVIEW }
            assertThat(state.viewMode).isEqualTo(InsightsViewMode.OVERVIEW)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun chronicleMonthNavigation_previousNextJumpToCurrentAndFutureClamp() = runTest(testDispatcher) {
        val f = createFixture()
        f.repo.seedRollup(makeRollup(dec26Key, mathSubject.id, activeMs = 2 * 3_600_000L))
        f.repo.seedRollup(makeRollup(nov10Key, chemSubject.id, activeMs = 5 * 3_600_000L))
        f.viewModel.selectViewMode(InsightsViewMode.CHRONICLE)

        f.viewModel.uiState.test {
            var state = awaitUntil { it.isLoaded && it.viewMode == InsightsViewMode.CHRONICLE }
            assertThat(state.chronicleYearMonth).isEqualTo(YearMonth.of(2026, 12))
            assertThat(state.canNavigateNextChronicleMonth).isFalse()

            // Stepping forward on current month clamps cleanly
            f.viewModel.nextChronicleMonth()

            // Step back to November 2026 (30 days)
            f.viewModel.previousChronicleMonth()
            state = awaitUntil { it.chronicleYearMonth == YearMonth.of(2026, 11) }
            assertThat(state.canNavigateNextChronicleMonth).isTrue()
            val novReport = checkNotNull(state.chronicleReport)
            assertThat(novReport.days).hasSize(30)
            assertThat(novReport.loggedDaysCount).isEqualTo(1)
            assertThat(novReport.days[9].studyDurationMs).isEqualTo(5 * 3_600_000L)

            // Step back again to October 2026 (31 days, 0 logged)
            f.viewModel.previousChronicleMonth()
            state = awaitUntil { it.chronicleYearMonth == YearMonth.of(2026, 10) }
            val octReport = checkNotNull(state.chronicleReport)
            assertThat(octReport.days).hasSize(31)
            assertThat(octReport.loggedDaysCount).isEqualTo(0)

            // Step forward to November 2026
            f.viewModel.nextChronicleMonth()
            state = awaitUntil { it.chronicleYearMonth == YearMonth.of(2026, 11) }
            assertThat(state.canNavigateNextChronicleMonth).isTrue()

            // Jump back to current month (December 2026)
            f.viewModel.jumpToCurrentChronicleMonth()
            state = awaitUntil { it.chronicleYearMonth == YearMonth.of(2026, 12) }
            assertThat(state.canNavigateNextChronicleMonth).isFalse()
            assertThat(checkNotNull(state.chronicleReport).days[25].studyDurationMs).isEqualTo(2 * 3_600_000L)

            // Rapid consecutive taps without awaiting intermediate uiState emissions must not drop steps
            f.viewModel.previousChronicleMonth()
            f.viewModel.previousChronicleMonth()
            f.viewModel.previousChronicleMonth()
            state = awaitUntil { it.chronicleYearMonth == YearMonth.of(2026, 9) }
            assertThat(state.canNavigateNextChronicleMonth).isTrue()
            f.viewModel.nextChronicleMonth()
            f.viewModel.nextChronicleMonth()
            state = awaitUntil { it.chronicleYearMonth == YearMonth.of(2026, 11) }
            assertThat(state.canNavigateNextChronicleMonth).isTrue()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun chronicleSaveAndDeleteDayCheckIn_updatesReportBedtimeAverageAndNoteReactively() = runTest(testDispatcher) {
        val f = createFixture()
        f.viewModel.selectViewMode(InsightsViewMode.CHRONICLE)
        f.viewModel.selectChronicleMode(ChronicleMetricMode.SLEEP)

        f.viewModel.uiState.test {
            var state = awaitUntil {
                it.isLoaded &&
                    it.viewMode == InsightsViewMode.CHRONICLE &&
                    it.chronicleMode == ChronicleMetricMode.SLEEP
            }
            val initialReport = checkNotNull(state.chronicleReport)
            assertThat(initialReport.loggedDaysCount).isEqualTo(0)
            assertThat(initialReport.primaryAverageValue).isEqualTo("—")

            // Save Dec 25: bedtime 23:30 (1410), wake 07:30 (450), 8.0h sleep, note
            f.viewModel.saveChronicleDayCheckIn(
                dayKey = dec25Key,
                energyLevel = 4,
                sleepHoursTenths = 80,
                bedtimeMinutes = 23 * 60 + 30,
                wakeTimeMinutes = 7 * 60 + 30,
                note = "Deep rest before exam",
            )
            state = awaitUntil { it.chronicleCheckInsByDay[dec25Key] != null }
            val afterDec25 = checkNotNull(state.chronicleReport)
            assertThat(afterDec25.loggedDaysCount).isEqualTo(1)
            assertThat(afterDec25.primaryAverageValue).isEqualTo("23:30")
            assertThat(afterDec25.secondaryAverageValue).isEqualTo("07:30")
            val dec25Row = afterDec25.days[24]
            assertThat(dec25Row.bedtimeMinutes).isEqualTo(1410)
            assertThat(dec25Row.wakeTimeMinutes).isEqualTo(450)
            assertThat(dec25Row.sleepHoursTenths).isEqualTo(80)
            assertThat(dec25Row.note).isEqualTo("Deep rest before exam")

            // Save Dec 26: bedtime 00:30 (30), wake 08:30 (510) -> circular avg bedtime = 00:00, avg wake = 08:00!
            f.viewModel.saveChronicleDayCheckIn(
                dayKey = dec26Key,
                energyLevel = 5,
                sleepHoursTenths = 80,
                bedtimeMinutes = 30,
                wakeTimeMinutes = 8 * 60 + 30,
                note = "Finished chapter 9",
            )
            state = awaitUntil { it.chronicleCheckInsByDay[dec26Key] != null }
            val afterDec26 = checkNotNull(state.chronicleReport)
            assertThat(afterDec26.loggedDaysCount).isEqualTo(2)
            assertThat(afterDec26.primaryAverageValue).isEqualTo("00:00")
            assertThat(afterDec26.secondaryAverageValue).isEqualTo("08:00")
            assertThat(afterDec26.days[25].note).isEqualTo("Finished chapter 9")

            // Deleting Dec 25 check-in updates report reactively
            f.viewModel.deleteChronicleDayCheckIn(dec25Key)
            state = awaitUntil { it.chronicleCheckInsByDay[dec25Key] == null }
            val afterDelete = checkNotNull(state.chronicleReport)
            assertThat(afterDelete.loggedDaysCount).isEqualTo(1)
            assertThat(afterDelete.primaryAverageValue).isEqualTo("00:30")
            assertThat(afterDelete.days[24].note).isNull()

            // Hit-testing helper sanity check
            assertThat(hitTestChronicleRowIndex(tapY = 10f, headerPx = 22f, rowPx = 23f, rowCount = 31)).isEqualTo(-1)
            assertThat(hitTestChronicleRowIndex(tapY = 25f, headerPx = 22f, rowPx = 23f, rowCount = 31)).isEqualTo(0)
            assertThat(hitTestChronicleRowIndex(tapY = 22f + 25f * 23f + 5f, headerPx = 22f, rowPx = 23f, rowCount = 31)).isEqualTo(25)
            assertThat(hitTestChronicleRowIndex(tapY = 22f + 31f * 23f + 1f, headerPx = 22f, rowPx = 23f, rowCount = 31)).isEqualTo(-1)

            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<InsightsUiState>.awaitUntil(
        predicate: (InsightsUiState) -> Boolean,
    ): InsightsUiState {
        while (true) {
            val item = awaitItem()
            if (predicate(item)) return item
        }
    }

    private fun makeRollup(
        dayKey: StudyDayKey,
        subjectId: String,
        activeMs: Long,
        sessionCount: Int = 1,
    ): DailySubjectRollup = DailySubjectRollup(
        studyDayKey = dayKey,
        subjectId = subjectId,
        totalActiveMs = activeMs,
        totalPausedMs = 0L,
        sessionCount = sessionCount,
        pauseCount = 0,
        segmentCount = sessionCount,
        longestUninterruptedMs = activeMs,
        deepWorkMs25m = if (activeMs >= 25 * 60_000L) activeMs else 0L,
        deepWorkMs45m = if (activeMs >= 45 * 60_000L) activeMs else 0L,
        microUnder10Ms = if (activeMs < 10 * 60_000L) activeMs else 0L,
        firstStartUtcMs = dec26TenAmUtcMs,
        lastEndUtcMs = dec26TenAmUtcMs + activeMs,
        updatedAtMs = dec26TenAmUtcMs,
    )

    private fun makeSegment(
        dayKey: StudyDayKey,
        subjectId: String,
        durationMs: Long,
        startMinute: Int = 540,
    ): ActiveSegment = ActiveSegment(
        id = 0L,
        sessionId = UuidV7.generate(),
        subjectId = subjectId,
        studyDayKey = dayKey,
        startUtcMs = dec26TenAmUtcMs,
        endUtcMs = dec26TenAmUtcMs + durationMs,
        durationMs = durationMs,
        startMinuteOfDay = startMinute,
        endMinuteOfDay = (startMinute + (durationMs / 60_000L).toInt()).coerceAtMost(1_440),
        isDeep25 = durationMs >= 25 * 60_000L,
        isDeep45 = durationMs >= 45 * 60_000L,
    )

    private fun makeSession(
        id: String,
        dayKey: StudyDayKey,
        subjectId: String,
        startUtcMs: Long,
        activeMs: Long,
        focusFeel: FocusFeel? = null,
    ): StudySession = StudySession(
        id = id,
        subjectId = subjectId,
        timerMode = TimerMode.FLOWMODORO,
        startUtcMs = startUtcMs,
        endUtcMs = startUtcMs + activeMs,
        activeDurationMs = activeMs,
        longestUninterruptedMs = activeMs,
        studyDayKey = dayKey,
        timezoneId = utcZone.id,
        utcOffsetMin = 0,
        createdAtMs = startUtcMs,
        updatedAtMs = startUtcMs + activeMs,
        focusFeel = focusFeel,
    )

    private class FakeInsightsClock(
        private val scheduler: TestCoroutineScheduler,
        private val initialWallUtcMs: Long,
        private val zoneId: ZoneId,
    ) : MonotonicClock {
        override fun elapsedRealtimeMs(): Long = scheduler.currentTime
        override fun currentWallUtcMs(): Long = initialWallUtcMs + scheduler.currentTime
        override fun systemZoneId(): ZoneId = zoneId
    }

    private class FakeInsightsRepository(
        initialPreferences: UserPreferences,
        initialSubjects: List<Subject>,
    ) : StudyTrackerRepository {

        private val prefsFlow = MutableStateFlow(initialPreferences)
        private val subjectsFlow = MutableStateFlow(initialSubjects)
        private val rollupsFlow = MutableStateFlow<List<DailySubjectRollup>>(emptyList())
        private val segmentsFlow = MutableStateFlow<List<ActiveSegment>>(emptyList())
        private val hourlyFlow = MutableStateFlow<List<HourlyActivityRollup>>(emptyList())
        private val restDaysFlow = MutableStateFlow<List<RestDay>>(emptyList())
        private val dDayGoalsFlow = MutableStateFlow<List<DDayGoal>>(emptyList())
        private val checkInsFlow = MutableStateFlow<List<DailyCheckIn>>(emptyList())
        private val sessionsFlow = MutableStateFlow<List<StudySession>>(emptyList())
        private val habitsFlow = MutableStateFlow<List<Habit>>(emptyList())
        private val habitLogsFlow = MutableStateFlow<List<HabitLog>>(emptyList())

        fun seedHabit(habit: Habit) {
            habitsFlow.update { it + habit }
        }

        fun seedHabitLog(log: HabitLog) {
            habitLogsFlow.update { it + log }
        }

        fun seedRollup(rollup: DailySubjectRollup) {
            rollupsFlow.update { it + rollup }
        }

        fun seedSegment(segment: ActiveSegment) {
            segmentsFlow.update { it + segment }
        }

        fun seedHourlyRollup(hourly: HourlyActivityRollup) {
            hourlyFlow.update { it + hourly }
        }

        fun seedRestDay(restDay: RestDay) {
            restDaysFlow.update { it + restDay }
        }

        fun seedDDayGoals(goals: List<DDayGoal>) {
            dDayGoalsFlow.value = goals
        }

        fun seedCheckIn(checkIn: DailyCheckIn) {
            checkInsFlow.update { list ->
                list.filterNot { it.studyDayKey == checkIn.studyDayKey } + checkIn
            }
        }

        fun seedSession(session: StudySession) {
            sessionsFlow.update { it + session }
        }

        override val preferences: Flow<UserPreferences> = prefsFlow

        override fun observeActiveSubjects(): Flow<List<Subject>> =
            subjectsFlow.map { list -> list.filter { !it.isArchived && it.deletedAtMs == null } }

        override fun observeAllSubjects(): Flow<List<Subject>> = subjectsFlow

        override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> =
            rollupsFlow.map { list -> list.filter { it.studyDayKey == dayKey } }

        override fun observeDailyRollupsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<DailySubjectRollup>> = rollupsFlow.map { list ->
            list.filter { it.studyDayKey.value in startKey.value..endKey.value }
        }

        override suspend fun getDailyRollupsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): List<DailySubjectRollup> =
            rollupsFlow.value.filter { it.studyDayKey.value in startKey.value..endKey.value }

        override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> =
            segmentsFlow.map { list -> list.filter { it.studyDayKey == dayKey } }

        override fun observeActiveSegmentsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<ActiveSegment>> = segmentsFlow.map { list ->
            list.filter { it.studyDayKey.value in startKey.value..endKey.value }
        }

        override suspend fun getActiveSegmentsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): List<ActiveSegment> =
            segmentsFlow.value.filter { it.studyDayKey.value in startKey.value..endKey.value }

        override suspend fun getActiveSegmentDurationsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
            subjectId: String?,
        ): List<Long> = segmentsFlow.value
            .filter {
                it.studyDayKey.value in startKey.value..endKey.value &&
                    (subjectId == null || it.subjectId == subjectId)
            }
            .map { it.durationMs }
            .sorted()

        override fun observeHourlyRollupsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<HourlyActivityRollup>> = hourlyFlow.map { list ->
            list.filter { it.studyDayKey.value in startKey.value..endKey.value }
        }

        override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> =
            restDaysFlow.map { list -> list.firstOrNull { it.studyDayKey == dayKey } }

        override fun observeRestDaysInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<RestDay>> = restDaysFlow.map { list ->
            list.filter { it.studyDayKey.value in startKey.value..endKey.value }
        }

        override fun observeActiveDDayGoals(): Flow<List<DDayGoal>> = dDayGoalsFlow
        override fun observePinnedDDayGoal(): Flow<DDayGoal?> =
            dDayGoalsFlow.map { list -> list.firstOrNull { it.isPinned } }

        // Unused interface methods for InsightsViewModel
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
        override suspend fun upsertDDayGoal(goal: DDayGoal) = Unit
        override suspend fun setPinnedDDayGoal(goalId: String, pinned: Boolean) = Unit
        override suspend fun deleteDDayGoal(goalId: String) = Unit
        override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean = false
        override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
        override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> =
            flowOf(emptyList())
        override fun observeDurationBucketsInRange(
            startKey: StudyDayKey,
            endKey: StudyDayKey,
        ): Flow<List<DailyDurationBucket>> = flowOf(emptyList())
        override suspend fun getEarliestStudyDayKey(): StudyDayKey? =
            rollupsFlow.value.minOfOrNull { it.studyDayKey }
        override suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails? = null
        override fun observeCustomThemes(): Flow<List<ThemeSpecV1>> = flowOf(emptyList())
        override suspend fun getCustomTheme(themeId: String): ThemeSpecV1? = null
        override suspend fun saveCustomTheme(theme: ThemeSpecV1) = Unit
        override suspend fun deleteCustomTheme(themeId: String) = Unit
        override suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportJson(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportMotBackup(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
        override suspend fun restoreBackup(inputStream: InputStream): RestoreResult =
            RestoreResult.Failure("Not implemented in test fake", RestoreErrorCode.INVALID_FORMAT)
        override suspend fun addManualSession(
            subjectId: String,
            subTopicId: String?,
            tagIds: List<String>,
            startUtcMs: Long,
            endUtcMs: Long,
            note: String?,
            zoneId: ZoneId,
        ): List<String> = emptyList()
        override suspend fun editSession(
            sessionId: String,
            newSubjectId: String,
            newSubTopicId: String?,
            newTagIds: List<String>,
            newStartUtcMs: Long,
            newEndUtcMs: Long,
            newNote: String?,
            zoneId: ZoneId,
        ): List<String> = emptyList()
        override suspend fun splitSession(
            sessionId: String,
            splitUtcMs: Long,
            secondHalfSubjectId: String?,
            zoneId: ZoneId,
        ): Pair<String, String> = "" to ""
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
        override fun observeDailyCheckIn(dayKey: StudyDayKey): Flow<DailyCheckIn?> =
            checkInsFlow.map { list -> list.firstOrNull { it.studyDayKey == dayKey } }
        override fun observeDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyCheckIn>> =
            checkInsFlow.map { list -> list.filter { it.studyDayKey.value in startKey.value..endKey.value } }
        override suspend fun getDailyCheckInsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailyCheckIn> =
            checkInsFlow.value.filter { it.studyDayKey.value in startKey.value..endKey.value }
        override suspend fun upsertDailyCheckIn(checkIn: DailyCheckIn) = seedCheckIn(checkIn)
        override suspend fun deleteDailyCheckIn(dayKey: StudyDayKey) {
            checkInsFlow.update { list -> list.filterNot { it.studyDayKey == dayKey } }
        }
        override fun observeCustomSounds(): Flow<List<CustomSound>> = flowOf(emptyList())
        override suspend fun getCustomSound(soundId: String): CustomSound? = null
        override suspend fun upsertCustomSound(sound: CustomSound) = Unit
        override suspend fun deleteCustomSound(soundId: String) = Unit
        override suspend fun scheduleChapterTodos(subjectId: String, plannedItems: List<PlannedChapterItem>): List<Todo> = emptyList()
        override fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>> =
            sessionsFlow.map { list ->
                list.filter { it.deletedAtMs == null && it.studyDayKey.value in startKey.value..endKey.value }
            }
        override suspend fun getSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<StudySession> =
            sessionsFlow.value.filter { it.deletedAtMs == null && it.studyDayKey.value in startKey.value..endKey.value }
        override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> =
            sessionsFlow.map { list ->
                list.filter { it.deletedAtMs == null }
                    .sortedWith(compareByDescending<StudySession> { it.startUtcMs }.thenByDescending { it.id })
                    .take(limit)
            }
        override suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean = false
        override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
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
        override fun observeActiveHabits(): Flow<List<Habit>> =
            habitsFlow.map { list -> list.filter { !it.isArchived && it.deletedAtUtcMs == null } }
        override fun observeArchivedHabits(): Flow<List<Habit>> =
            habitsFlow.map { list -> list.filter { it.isArchived && it.deletedAtUtcMs == null } }
        override fun observeHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HabitLog>> =
            habitLogsFlow.map { list -> list.filter { it.studyDayKey.value in startKey.value..endKey.value } }
        override suspend fun getHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<HabitLog> =
            habitLogsFlow.value.filter { it.studyDayKey.value in startKey.value..endKey.value }
        override suspend fun upsertHabit(habit: Habit) = Unit
        override suspend fun setHabitArchived(habitId: String, archived: Boolean) = Unit
        override suspend fun deleteHabit(habitId: String) = Unit
        override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int = 0
        override suspend fun setHabitLogCount(habitId: String, dayKey: StudyDayKey, count: Int, note: String?) = Unit
        override fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>> =
            rollupsFlow.map { list ->
                list.filter { it.studyDayKey.value in startKey.value..endKey.value }
                    .groupBy { it.studyDayKey }
                    .mapValues { (_, items) -> items.sumOf { it.totalActiveMs } }
            }
        override suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long> =
            rollupsFlow.value.filter { it.studyDayKey.value in startKey.value..endKey.value }
                .groupBy { it.studyDayKey }
                .mapValues { (_, items) -> items.sumOf { it.totalActiveMs } }
    }
}
