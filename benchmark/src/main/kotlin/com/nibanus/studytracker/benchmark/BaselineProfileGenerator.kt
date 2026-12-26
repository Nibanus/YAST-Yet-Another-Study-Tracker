package com.nibanus.studytracker.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.Direction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device ART Baseline Profile & Startup Profile generator for **Yet Another Study Tracker (YAST)**.
 *
 * The app ships a curated baseline profile in `app/src/main/baseline-prof.txt` so release APKs
 * always bundle `assets/dexopt/baseline.prof`. When a physical Android 13+ device (or rooted /
 * userdebug Android 12+ device) is connected, run this test to capture a fresh hardware-tuned
 * profile covering cold startup, Today, Timeline (Continuous + 10-Min Grid), Insights, and Studio:
 *
 * ```
 * ./gradlew :benchmark:connectedBenchmarkAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.BaselineProfileGenerator
 * ```
 *
 * Then copy the pulled `*-baseline-prof.txt` artifact from
 * `benchmark/build/outputs/connected_android_test_additional_output/` into
 * `app/src/main/baseline-prof.txt`.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generateBaselineProfile() {
        baselineProfileRule.collect(
            packageName = TARGET_PACKAGE,
            includeInStartupProfile = true,
        ) {
            // 1. Cold start into MainActivity -> StudyTrackerTheme -> MainAppShell -> TodayScreen
            pressHome()
            startActivityAndWait()
            waitForAppShell()

            // 2. Warm TodayScreen scrolling and TimerMode segmented pill transitions
            flingVerticalRoundTrip()
            tapClickableContentText("Pomodoro")
            tapClickableContentText("Countdown")
            tapClickableContentText("Stopwatch")

            // 3. Warm TimelineScreen: Continuous 24h Canvas + 24×6 TenMinuteGridView
            tapBottomTab("Timeline")
            scrollVerticalRoundTrip()
            tapClickableContentText("10-Min Grid")
            scrollVerticalRoundTrip(percent = 0.5f)
            tapClickableContentText("Timeline")

            // 4. Warm InsightsScreen: Period switches + Ring / Trend / Heatmap scroll
            tapBottomTab("Insights")
            tapClickableContentText("Month")
            tapClickableContentText("Year")
            tapClickableContentText("Week")
            flingVerticalRoundTrip()

            // 5. Warm StudioScreen: Live Preview + horizontally scrollable Editor tabs
            tapBottomTab("Studio")
            tapStudioEditorTab("Surfaces", Direction.RIGHT)
            tapStudioEditorTab("Colors", Direction.RIGHT)
            tapStudioEditorTab("Type", Direction.RIGHT)
            tapStudioEditorTab("Clock", Direction.RIGHT)
            tapStudioEditorTab("Presets", Direction.LEFT)

            // 6. Return cleanly to Today
            tapBottomTab("Today")
        }
    }
}
