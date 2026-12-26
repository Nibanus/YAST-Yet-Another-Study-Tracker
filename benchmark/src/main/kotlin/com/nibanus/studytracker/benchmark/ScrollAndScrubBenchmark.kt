package com.nibanus.studytracker.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 120Hz frame-timing macrobenchmarks validating jank-free scrolling, canvas rendering, and
 * frosted-dock tab switching across the primary surfaces of **Yet Another Study Tracker (YAST)**.
 *
 * Run on a connected physical Android 12+ device:
 * ```
 * ./gradlew :benchmark:connectedBenchmarkAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.ScrollAndScrubBenchmark
 * ```
 */
@RunWith(AndroidJUnit4::class)
class ScrollAndScrubBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    /**
     * Measures `TodayScreen` vertical fling jank over the inset G2 squircle Subject & Task rows
     * beneath the bounded Haze frosted bottom dock.
     */
    @Test
    fun todayFling() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            waitForAppShell()
            tapBottomTab("Today")
        },
    ) {
        flingVerticalRoundTrip()
        tapClickableContentText("Pomodoro")
        tapClickableContentText("Countdown")
        tapClickableContentText("Stopwatch")
    }

    /**
     * Measures 24-hour `ContinuousTimelineCanvas` vertical scroll and crossfade switch to the
     * 24×6 `TenMinuteGridView` and back, plus day-stepper transitions.
     */
    @Test
    fun timelineScrollAndGridSwitch() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            waitForAppShell()
            tapBottomTab("Timeline")
        },
    ) {
        scrollVerticalRoundTrip()
        tapClickableContentText("10-Min Grid")
        scrollVerticalRoundTrip(percent = 0.5f)
        tapClickableContentText("Timeline")
        tapDescIfPresent("Previous day")
        tapDescIfPresent("Next day")
    }

    /**
     * Measures `InsightsScreen` tab entry, `AnalyticsPeriod` switches (`Week -> Month -> Year ->
     * Day -> Week`), and scroll across `ConicalActivityRing`, `StudyTrendChartCanvas`, and
     * `ContributionHeatmapCanvas`.
     */
    @Test
    fun insightsTabSwitchAndScroll() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            waitForAppShell()
            tapBottomTab("Today")
        },
    ) {
        tapBottomTab("Insights")
        tapClickableContentText("Month")
        tapClickableContentText("Year")
        tapClickableContentText("Day")
        tapClickableContentText("Week")
        flingVerticalRoundTrip()
        tapBottomTab("Today")
    }

    /**
     * Measures full 4-tab `FloatingBottomNavBar` draw-phase `SpringDetent` indicator transitions
     * across `Today -> Timeline -> Insights -> Studio -> Today`.
     */
    @Test
    fun bottomNavTabSwitchRoundTrip() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            waitForAppShell()
            tapBottomTab("Today")
        },
    ) {
        tapBottomTab("Timeline")
        tapBottomTab("Insights")
        tapBottomTab("Studio")
        tapBottomTab("Today")
    }
}
