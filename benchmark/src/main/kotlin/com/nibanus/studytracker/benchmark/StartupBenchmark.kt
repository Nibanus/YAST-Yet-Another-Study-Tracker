package com.nibanus.studytracker.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold and warm startup macrobenchmarks verifying the `<300ms` cold-start TTID budget for
 * **Yet Another Study Tracker (YAST)** (`com.nibanus.studytracker`).
 *
 * Run on a connected physical Android 12+ device:
 * ```
 * ./gradlew :benchmark:connectedBenchmarkAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=com.nibanus.studytracker.benchmark.StartupBenchmark
 * ```
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    /**
     * Cold-start TTID with the bundled Baseline Profile (`CompilationMode.Partial()`), representing
     * real-world Play Store / ART cloud-profile performance.
     */
    @Test
    fun startupCold() = measureStartup(
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.Partial(),
    )

    /**
     * Uncompiled cold-start baseline (`CompilationMode.None()`) to quantify Baseline Profile gain.
     */
    @Test
    fun startupColdNoCompilation() = measureStartup(
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.None(),
    )

    /**
     * Warm-start TTID with Baseline Profile AOT compilation active.
     */
    @Test
    fun startupWarm() = measureStartup(
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
    )

    private fun measureStartup(
        startupMode: StartupMode,
        compilationMode: CompilationMode,
    ) = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = startupMode,
        compilationMode = compilationMode,
    ) {
        pressHome()
        startActivityAndWait()
        waitForAppShell()
    }
}
