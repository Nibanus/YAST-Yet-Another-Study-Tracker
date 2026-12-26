package com.nibanus.studytracker

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.database.rollup.RollupCalculator
import com.nibanus.studytracker.core.database.session.SessionEditCalculator
import com.nibanus.studytracker.core.designsystem.theme.Braun1968DarkPalette
import com.nibanus.studytracker.core.designsystem.theme.NordicFrostLightPalette
import com.nibanus.studytracker.core.designsystem.theme.SUBJECT_COLOR_SLOT_COUNT
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.SessionWithDetails
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimelineGridCalculator
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.TimerStatus
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.analytics.AnalyticsCalculator
import com.nibanus.studytracker.core.model.analytics.AnalyticsPeriod
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeCodec
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeDecodeResult
import com.nibanus.studytracker.core.model.theme.ThemeDensity
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing
import com.nibanus.studytracker.core.timer.LiveTimerState
import com.nibanus.studytracker.feature.studio.toStudyTrackerPalette as studioPreviewPalette
import com.nibanus.studytracker.feature.studio.toSubjectColorSlots as studioPreviewSubjectSlots
import com.nibanus.studytracker.ui.StarterThemeIds
import com.nibanus.studytracker.ui.resolveAppTheme
import com.nibanus.studytracker.widget.WidgetSnapshotBuilder
import com.nibanus.studytracker.widget.WidgetTimerPhase
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

/**
 * Phase 4 Cross-Feature End-to-End Regression Suite (`:app:testDebugUnitTest`).
 *
 * Verifies zero drift across all app subsystems:
 * - `ThemeSpecV1` -> `ThemeCodec` (`MOT1:` share code & `.mottheme.json`) ->
 *   `OklchContrastSolver` -> `ThemeResolver` & `StudioThemeBridge` palette/subject-slot mapping
 * - `SessionEditCalculator` (manual/edit/trim/split) -> `RollupCalculator` ->
 *   `TimelineGridCalculator` (24×6 grid + continuous timeline) -> `WidgetSnapshotBuilder`
 *   (2×1 Pill + 4×2 Command Center) -> `AnalyticsCalculator`
 */
class EndToEndWorkflowRegressionTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    private fun ms(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zone: ZoneId = utc,
    ): Long = ZonedDateTime.of(year, month, day, hour, minute, second, 0, zone)
        .toInstant()
        .toEpochMilli()

    // -------------------------------------------------------------------------
    // 1. All 6 Starter Themes: WCAG Audit -> Codec Round-Trip -> ThemeResolver & StudioBridge
    // -------------------------------------------------------------------------

    @Test
    fun allSixStarterThemes_passWcagAudit_roundTripCodec_andStayConsistentAcrossResolverAndStudioBridge() {
        assertThat(StarterThemes.all).hasSize(6)

        for (starter in StarterThemes.all) {
            // 1. WCAG 2.1 AA contrast audit passes cleanly
            val audit = OklchContrastSolver.auditTheme(starter)
            assertThat(audit.passesAll).isTrue()
            assertThat(audit.issues).isEmpty()

            // 2. .mottheme.json round-trip
            val encodedJson = ThemeCodec.encodeJson(starter, pretty = true)
            val decodedJson = ThemeCodec.decodeJson(encodedJson)
            assertThat(decodedJson).isInstanceOf(ThemeDecodeResult.Success::class.java)
            val fromJson = (decodedJson as ThemeDecodeResult.Success).theme
            assertThat(fromJson.surfaceCanvasHex).isEqualTo(starter.surfaceCanvasHex)
            assertThat(fromJson.accentHex).isEqualTo(starter.accentHex)
            assertThat(fromJson.subjectSlotsHex).isEqualTo(starter.subjectSlotsHex)

            // 3. Compact MOT1: share code round-trip (with simulated chat line-wrapping)
            val shareCode = ThemeCodec.encodeShareCode(starter)
            assertThat(shareCode).startsWith(ThemeCodec.SHARE_CODE_PREFIX)
            val wrappedCode = shareCode.chunked(64).joinToString("\n  ")
            val decodedShare = ThemeCodec.decodeShareCode(wrappedCode)
            assertThat(decodedShare).isInstanceOf(ThemeDecodeResult.Success::class.java)
            val fromShare = (decodedShare as ThemeDecodeResult.Success).theme
            assertThat(fromShare.id).isEqualTo(starter.id)
            assertThat(fromShare.subjectSlotsHex).isEqualTo(starter.subjectSlotsHex)
            assertThat(fromShare.blurRadiusDp).isAtMost(ThemeSpecV1.MAX_BLUR_RADIUS_DP)

            // 4. Live App ThemeResolver & Studio Live Preview Bridge match exactly in native polarity
            val prefs = UserPreferences(
                activeThemeId = starter.id,
                appearanceMode = if (starter.isDark) ThemeAppearanceMode.DARK else ThemeAppearanceMode.LIGHT,
                oledTrueBlack = false,
            )
            val resolved = resolveAppTheme(prefs, isSystemDark = starter.isDark)
            val studioPalette = starter.studioPreviewPalette()
            val studioSlots = starter.studioPreviewSubjectSlots()

            assertThat(resolved.darkTheme).isEqualTo(starter.isDark)
            assertThat(resolved.palette.ground).isEqualTo(studioPalette.ground)
            assertThat(resolved.palette.raised).isEqualTo(studioPalette.raised)
            assertThat(resolved.palette.elevated).isEqualTo(studioPalette.elevated)
            assertThat(resolved.palette.inkPrimary).isEqualTo(studioPalette.inkPrimary)
            assertThat(resolved.palette.accent).isEqualTo(studioPalette.accent)
            assertThat(resolved.palette.onAccent).isEqualTo(studioPalette.onAccent)
            assertThat(resolved.blurRadiusDp).isAtMost(20f)

            assertThat(resolved.customSubjectPalette).hasSize(SUBJECT_COLOR_SLOT_COUNT)
            assertThat(studioSlots).hasSize(SUBJECT_COLOR_SLOT_COUNT)
            for (slotIdx in 0 until SUBJECT_COLOR_SLOT_COUNT) {
                assertThat(resolved.customSubjectPalette[slotIdx].accent)
                    .isEqualTo(studioSlots[slotIdx].accent)
                assertThat(resolved.customSubjectPalette[slotIdx].onContainer)
                    .isEqualTo(studioSlots[slotIdx].onContainer)
            }
        }

        // Verify dual-mode adaptive flips + Pure OLED override
        val braunDark = resolveAppTheme(
            preferences = UserPreferences(
                activeThemeId = StarterThemeIds.BRAUN_1968,
                appearanceMode = ThemeAppearanceMode.DARK,
                oledTrueBlack = true,
            ),
            isSystemDark = true,
        )
        assertThat(braunDark.darkTheme).isTrue()
        assertThat(braunDark.oledTrueBlack).isTrue()
        assertThat(braunDark.palette.ground).isEqualTo(Color(0xFF000000))
        assertThat(braunDark.palette.accent).isEqualTo(Braun1968DarkPalette.accent)

        val nordicLight = resolveAppTheme(
            preferences = UserPreferences(
                activeThemeId = StarterThemeIds.NORDIC_FROST,
                appearanceMode = ThemeAppearanceMode.LIGHT,
            ),
            isSystemDark = false,
        )
        assertThat(nordicLight.darkTheme).isFalse()
        assertThat(nordicLight.palette).isEqualTo(NordicFrostLightPalette)
    }

    // -------------------------------------------------------------------------
    // 2. Hostile / Low-Contrast Custom Theme -> Auto-Fix -> MOT1: -> Live App Palette
    // -------------------------------------------------------------------------

    @Test
    fun customLowContrastTheme_autoFixContrast_shareCodeRoundTrip_andAppResolution_zeroDrift() {
        val hostileTheme = StarterThemes.ObsidianStudio.copy(
            id = "custom_hostile_neon",
            name = "Low Contrast Draft",
            oledTrueBlack = true,
            inkPrimaryHex = "#1A1C22",      // Terrible contrast on #000000!
            inkSecondaryHex = "#14161A",    // Terrible contrast!
            accentHex = "#0D1528",          // Almost invisible on #000000!
            onAccentHex = "#101828",        // Terrible on accent!
            blurRadiusDp = 48f,             // Violates <= 20dp hard cap!
            cornerStyle = ThemeCornerStyle.CRISP,
            density = ThemeDensity.COMPACT,
            typographyPairing = ThemeTypographyPairing.MONO_CHRONO,
            subjectSlotsHex = List(12) { "#181A20" }, // All 12 slots unreadable on dark canvas!
            isBuiltIn = false,
        )

        // 1. Audit flags failures cleanly
        val badAudit = OklchContrastSolver.auditTheme(hostileTheme)
        assertThat(badAudit.passesAll).isFalse()
        assertThat(badAudit.issues.size).isAtLeast(15)

        // 2. 1-tap Auto-Fix repairs every token to WCAG 2.1 AA + clamps blur <= 20dp
        val fixed = OklchContrastSolver.autoFixContrast(hostileTheme)
        val fixedAudit = OklchContrastSolver.auditTheme(fixed)
        assertThat(fixedAudit.passesAll).isTrue()
        assertThat(fixedAudit.primaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
        assertThat(fixedAudit.accentOnRaisedRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
        assertThat(fixedAudit.onAccentRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
        assertThat(fixedAudit.worstSubjectFillRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
        assertThat(fixed.effectiveBlurRadiusDp).isEqualTo(20f)

        // 3. Round-trip through MOT1: share code and JSON
        val motCode = ThemeCodec.encodeShareCode(fixed)
        val decodedShare = ThemeCodec.decodeShareCode(motCode) as ThemeDecodeResult.Success
        val decodedJson = ThemeCodec.decodeJson(ThemeCodec.encodeJson(fixed)) as ThemeDecodeResult.Success
        assertThat(decodedShare.theme).isEqualTo(decodedJson.theme)
        assertThat(OklchContrastSolver.auditTheme(decodedShare.theme).passesAll).isTrue()

        // 4. Resolve through ThemeResolver (persisted custom theme) & compare with StudioThemeBridge
        val resolved = resolveAppTheme(
            preferences = UserPreferences(
                activeThemeId = decodedShare.theme.id,
                appearanceMode = ThemeAppearanceMode.DARK,
            ),
            isSystemDark = true,
            customThemes = listOf(decodedShare.theme),
        )
        val studioPalette = decodedShare.theme.studioPreviewPalette()
        val studioSlots = decodedShare.theme.studioPreviewSubjectSlots()

        assertThat(resolved.oledTrueBlack).isTrue()
        assertThat(resolved.palette.ground).isEqualTo(Color(0xFF000000))
        assertThat(resolved.palette.ground).isEqualTo(studioPalette.ground)
        assertThat(resolved.palette.inkPrimary).isEqualTo(studioPalette.inkPrimary)
        assertThat(resolved.palette.accent).isEqualTo(studioPalette.accent)
        assertThat(resolved.blurRadiusDp).isEqualTo(20f)
        assertThat(resolved.customSubjectPalette.map { it.accent }).isEqualTo(studioSlots.map { it.accent })

        // 5. Corrupted MOT1: checksum fails cleanly without throwing
        val tampered = motCode.dropLast(1) + if (motCode.last() == 'A') 'B' else 'A'
        assertThat(ThemeCodec.decodeShareCode(tampered)).isInstanceOf(ThemeDecodeResult.Failure::class.java)
    }

    // -------------------------------------------------------------------------
    // 3. Full Study Workflow: Edit/Split -> Rollup -> Timeline -> Widget -> Analytics
    // -------------------------------------------------------------------------

    @Test
    fun sessionEditSplit_rollup_timelineGrid_widgetSnapshot_andAnalytics_conserveExactMilliseconds() {
        val dayKey = StudyDayKey(20261226)
        val math = Subject(
            id = "subj_math",
            name = "Mathematics",
            colorSlotIndex = 0,
            colorHex = StarterThemes.DEFAULT_DARK_SUBJECT_SLOTS[0],
            dailyGoalSec = 7_200,
            sortOrder = 0,
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )
        val chem = Subject(
            id = "subj_chem",
            name = "Organic Chemistry",
            colorSlotIndex = 1,
            colorHex = StarterThemes.DEFAULT_DARK_SUBJECT_SLOTS[1],
            dailyGoalSec = 3_600,
            sortOrder = 1,
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )
        val lit = Subject(
            id = "subj_lit",
            name = "Literature",
            colorSlotIndex = 2,
            colorHex = StarterThemes.DEFAULT_DARK_SUBJECT_SLOTS[2],
            dailyGoalSec = 3_600,
            sortOrder = 2,
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )
        val subjects = listOf(math, chem, lit)
        val subjectsById = subjects.associateBy { it.id }

        // Step A: Original morning Math session 08:00..10:00 with a 10s grace pause (08:30:00..08:30:10)
        // and a 10m interrupting pause (09:00..09:10) -> active = 109m 50s, paused = 10m 10s.
        val rawMorning = StudySessionEntity(
            id = "sess_morning",
            subjectId = math.id,
            timerMode = TimerMode.STOPWATCH.name,
            startUtcMs = ms(2026, 12, 26, 8, 0),
            endUtcMs = ms(2026, 12, 26, 10, 0),
            activeDurationMs = 109 * 60_000L + 50_000L,
            pausedDurationMs = 10 * 60_000L + 10_000L,
            pauseCount = 1,
            longestUninterruptedMs = 59 * 60_000L + 50_000L,
            studyDayKey = dayKey.value,
            timezoneId = utc.id,
            utcOffsetMin = 0,
            dayResetMinutes = 0,
            createdAtMs = ms(2026, 12, 26, 8, 0),
            updatedAtMs = ms(2026, 12, 26, 10, 0),
        )
        val rawMorningPauses = listOf(
            SessionPauseEntity(
                id = "p_grace",
                sessionId = rawMorning.id,
                pauseStartUtcMs = ms(2026, 12, 26, 8, 30, 0),
                pauseEndUtcMs = ms(2026, 12, 26, 8, 30, 10),
                durationMs = 10_000L,
                reason = PauseReason.USER_MANUAL.name,
            ),
            SessionPauseEntity(
                id = "p_break",
                sessionId = rawMorning.id,
                pauseStartUtcMs = ms(2026, 12, 26, 9, 0, 0),
                pauseEndUtcMs = ms(2026, 12, 26, 9, 10, 0),
                durationMs = 10 * 60_000L,
                reason = PauseReason.PHONE_CALL.name,
            ),
        )

        // Step B: Edit/trim end from 10:00 -> 09:50 (trims 10m from tail -> active = 99m 50s)
        val editPlan = SessionEditCalculator.planEditSession(
            existing = rawMorning,
            existingPauses = rawMorningPauses,
            newSubjectId = math.id,
            newTagIds = listOf("tag_exam"),
            newStartUtcMs = ms(2026, 12, 26, 8, 0),
            newEndUtcMs = ms(2026, 12, 26, 9, 50),
            newNote = "Trimmed morning block",
            zoneId = utc,
            nowUtcMs = ms(2026, 12, 26, 10, 5),
        )
        assertThat(editPlan.affectedDayKeys).containsExactly(dayKey.value)
        assertThat(editPlan.primarySession.activeDurationMs).isEqualTo(99 * 60_000L + 50_000L)

        // Step C: Split edited session at 09:05 (mid-pause!) -> first half Math, second half Chem!
        val splitPlan = SessionEditCalculator.planSplitSession(
            existing = editPlan.primarySession,
            existingPauses = editPlan.pausesBySessionId[editPlan.primarySession.id].orEmpty(),
            existingTagIds = listOf("tag_exam"),
            splitUtcMs = ms(2026, 12, 26, 9, 5),
            secondHalfSubjectId = chem.id,
            zoneId = utc,
            nowUtcMs = ms(2026, 12, 26, 10, 10),
        )
        // Exact conservation across split (including pause straddling 09:05!)
        assertThat(splitPlan.firstSession.activeDurationMs + splitPlan.secondSession.activeDurationMs)
            .isEqualTo(editPlan.primarySession.activeDurationMs)
        assertThat(splitPlan.firstSession.pausedDurationMs + splitPlan.secondSession.pausedDurationMs)
            .isEqualTo(editPlan.primarySession.pausedDurationMs)

        // Step D: Log an afternoon manual Literature session (14:15..15:00 = 45m)
        val manualPlan = SessionEditCalculator.planManualSession(
            subjectId = lit.id,
            startUtcMs = ms(2026, 12, 26, 14, 15),
            endUtcMs = ms(2026, 12, 26, 15, 0),
            note = "Manual seminar reading",
            zoneId = utc,
            nowUtcMs = ms(2026, 12, 26, 15, 5),
        )
        assertThat(manualPlan.sessions).hasSize(1)
        assertThat(manualPlan.sessions.single().activeDurationMs).isEqualTo(45 * 60_000L)

        // Step E: Compute rollups from all committed sessions + pauses
        val allEntities = listOf(splitPlan.firstSession, splitPlan.secondSession) + manualPlan.sessions
        val allPausesMap = mapOf(
            splitPlan.firstSession.id to splitPlan.firstPauses,
            splitPlan.secondSession.id to splitPlan.secondPauses,
        )
        val expectedCommittedMs = allEntities.sumOf { it.activeDurationMs }
        assertThat(expectedCommittedMs).isEqualTo((99 + 45) * 60_000L + 50_000L)

        val computed = RollupCalculator.computeForDays(
            targetDayKeys = setOf(dayKey.value),
            sessions = allEntities,
            pausesBySessionId = allPausesMap,
            dayResetMinutes = 0,
            nowUtcMs = ms(2026, 12, 26, 15, 10),
        )
        val dailyRollups = computed.dailySubjectRollups.map { it.toModel() }
        val hourlyRollups = computed.hourlyActivityRollups.map { it.toModel() }
        val activeSegments = computed.activeSegments.map { it.toModel() }

        assertThat(dailyRollups.sumOf { it.totalActiveMs }).isEqualTo(expectedCommittedMs)
        assertThat(hourlyRollups.sumOf { it.totalActiveMs }).isEqualTo(expectedCommittedMs)
        assertThat(activeSegments.sumOf { it.durationMs }).isEqualTo(expectedCommittedMs)

        // Step F: TimelineGridCalculator (24x6 10-min grid + Continuous layout with pause cutouts)
        val sessionDetails = allEntities.map { entity ->
            SessionWithDetails(
                session = entity.toModel(),
                pauses = allPausesMap[entity.id].orEmpty().map { it.toModel() },
                tagIds = emptyList(),
            )
        }
        val tenMinGrid = TimelineGridCalculator.computeTenMinuteGridFromSessions(
            studyDayKey = dayKey,
            sessions = sessionDetails,
            zoneId = utc,
            dayResetMinutes = 0,
        )
        val timelineLayout = TimelineGridCalculator.computeTimelineLayout(
            studyDayKey = dayKey,
            sessions = sessionDetails,
            zoneId = utc,
            dayResetMinutes = 0,
        )

        assertThat(tenMinGrid.rows).hasSize(24)
        assertThat(tenMinGrid.totalActiveMs).isEqualTo(expectedCommittedMs)
        tenMinGrid.rows.forEach { row ->
            assertThat(row.cells).hasSize(6)
            row.cells.forEach { cell ->
                assertThat(cell.totalFraction).isAtMost(1.0001f)
            }
        }
        assertThat(timelineLayout.dayDurationMinutes).isEqualTo(1_440)
        assertThat(timelineLayout.blocks).hasSize(3)
        assertThat(timelineLayout.blocks.sumOf { it.activeDurationMs }).isEqualTo(expectedCommittedMs)
        timelineLayout.blocks.forEach { block ->
            block.pauseCutouts.forEach { cutout ->
                assertThat(cutout.startMinuteOfLogicalDay).isAtLeast(block.startMinuteOfLogicalDay)
                assertThat(cutout.endMinuteOfLogicalDay).isAtMost(block.endMinuteOfLogicalDay)
            }
        }

        // Step G: WidgetSnapshotBuilder (IDLE + Live RUNNING + Pomodoro BREAK) + D-Day Goal
        val pinnedGoal = DDayGoal(
            id = "goal_finals",
            title = "Finals",
            startDayKey = dayKey.minusDays(20),
            targetDayKey = dayKey.plusDays(30),
            targetTotalHours = 100.0,
            linkedSubjectIds = setOf(math.id, chem.id),
            isPinned = true,
            createdAtUtcMs = 1_000L,
            updatedAtUtcMs = 1_000L,
        )
        val prefs = UserPreferences(dailyTotalGoalSec = 4 * 3_600)

        val idleCmd = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = subjects,
            todayRollups = dailyRollups,
            pinnedDDayGoal = pinnedGoal,
            preferences = prefs,
            todayKey = dayKey,
            nowElapsedMs = 100_000L,
        )
        assertThat(idleCmd.todayTotalMs).isEqualTo(expectedCommittedMs)
        assertThat(idleCmd.pinnedDDayLabel).isEqualTo("D-30 · Finals")
        assertThat(idleCmd.barSlots).hasSize(WidgetSnapshotBuilder.PROGRESS_BAR_SLOT_COUNT)
        assertThat(idleCmd.segments.sumOf { it.fraction.toDouble() }).isWithin(0.0001).of(1.0)
        // Verify widget OKLCH color slot matches StudyTrackerTheme's subjectColorForSlot
        assertThat(idleCmd.topSubjects[0].darkColorArgb)
            .isEqualTo(subjectColorForSlot(0, isDark = true).accent.toArgb())

        // Now add a live 15m running session on Chem -> widget reflects committed + 15m live!
        val liveChem = LiveTimerState(
            status = TimerStatus.RUNNING,
            mode = TimerMode.STOPWATCH,
            sessionId = "sess_live",
            subjectId = chem.id,
            subjectName = chem.name,
            subjectColorSlot = chem.colorSlotIndex,
            anchorElapsedMs = 50_000L,
            studyDayKey = dayKey,
        )
        val livePill = WidgetSnapshotBuilder.buildCompactPillState(
            liveTimerState = liveChem,
            subjects = subjects,
            todayRollups = dailyRollups,
            pinnedDDayGoal = pinnedGoal,
            preferences = prefs,
            todayKey = dayKey,
            nowElapsedMs = 50_000L + 15 * 60_000L,
        )
        assertThat(livePill.phase).isEqualTo(WidgetTimerPhase.RUNNING)
        assertThat(livePill.todayTotalMs).isEqualTo(expectedCommittedMs + 15 * 60_000L)
        assertThat(livePill.subjectDarkColorArgb)
            .isEqualTo(subjectColorForSlot(chem.colorSlotIndex, isDark = true).accent.toArgb())

        // Step H: AnalyticsCalculator Day Breakdown & Focus Quality match exact committed ms!
        val dayRange = AnalyticsCalculator.dateRangeForPeriod(dayKey, AnalyticsPeriod.DAY)
        val breakdown = AnalyticsCalculator.computePeriodBreakdown(
            range = dayRange,
            rollups = dailyRollups,
            subjectsById = subjectsById,
            hourlyRollupsForDay = hourlyRollups,
        )
        val quality = AnalyticsCalculator.computeFocusQuality(dailyRollups, activeSegments)

        assertThat(breakdown.totalActiveMs).isEqualTo(expectedCommittedMs)
        assertThat(breakdown.series.sumOf { it.totalActiveMs }).isEqualTo(expectedCommittedMs)
        assertThat(breakdown.subjectBreakdown.sumOf { it.sharePercent }).isEqualTo(100)
        assertThat(breakdown.subjectBreakdown.sumOf { it.shareTenthsPercent }).isEqualTo(1_000)
        assertThat(quality.totalActiveMs).isEqualTo(expectedCommittedMs)
    }

    // -------------------------------------------------------------------------
    // 4. Custom 04:00 AM Day-Reset & DST Fall-Back Cross-Subsystem Parity
    // -------------------------------------------------------------------------

    @Test
    fun custom0400DayResetAndDstFallBack_stayConsistentAcrossSessionEditRollupTimelineAndWidget() {
        val math = Subject(
            id = "subj_math",
            name = "Mathematics",
            colorSlotIndex = 0,
            colorHex = StarterThemes.DEFAULT_DARK_SUBJECT_SLOTS[0],
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )

        // Late-night study 03:30..04:45 UTC under 04:00 AM reset (dayResetMinutes = 240)
        // Splits cleanly into Day 20261225 [03:30, 04:00) = 30m and Day 20261226 [04:00, 04:45) = 45m!
        val crossResetPlan = SessionEditCalculator.planManualSession(
            subjectId = math.id,
            startUtcMs = ms(2026, 12, 26, 3, 30),
            endUtcMs = ms(2026, 12, 26, 4, 45),
            zoneId = utc,
            dayResetMinutes = 240,
            nowUtcMs = ms(2026, 12, 26, 5, 0),
        )
        assertThat(crossResetPlan.sessions).hasSize(2)
        assertThat(crossResetPlan.affectedDayKeys).containsExactly(20261225, 20261226)
        assertThat(crossResetPlan.sessions[0].splitGroupId).isNotNull()
        assertThat(crossResetPlan.sessions[0].splitGroupId).isEqualTo(crossResetPlan.sessions[1].splitGroupId)

        val rollups = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261225, 20261226),
            sessions = crossResetPlan.sessions,
            pausesBySessionId = emptyMap(),
            dayResetMinutes = 240,
            nowUtcMs = ms(2026, 12, 26, 5, 0),
        )
        val day1Rollup = rollups.dailySubjectRollups.first { it.studyDayKey == 20261225 }.toModel()
        val day2Rollup = rollups.dailySubjectRollups.first { it.studyDayKey == 20261226 }.toModel()
        // Shared splitGroupId preserves full 75m uninterrupted deep-work span on both days!
        assertThat(day1Rollup.totalActiveMs).isEqualTo(30 * 60_000L)
        assertThat(day1Rollup.longestUninterruptedMs).isEqualTo(75 * 60_000L)
        assertThat(day2Rollup.totalActiveMs).isEqualTo(45 * 60_000L)
        assertThat(day2Rollup.longestUninterruptedMs).isEqualTo(75 * 60_000L)

        // 24x6 Grid anchored at 04:00 places 03:30..04:00 in final row (index 23) of Day 1
        // and 04:00..04:45 in first row (index 0) of Day 2!
        val day1Grid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = StudyDayKey(20261225),
            activeSegments = rollups.activeSegments.filter { it.studyDayKey == 20261225 }.map { it.toModel() },
            zoneId = utc,
            dayResetMinutes = 240,
        )
        val day2Grid = TimelineGridCalculator.computeTenMinuteGrid(
            studyDayKey = StudyDayKey(20261226),
            activeSegments = rollups.activeSegments.filter { it.studyDayKey == 20261226 }.map { it.toModel() },
            zoneId = utc,
            dayResetMinutes = 240,
        )
        assertThat(day1Grid.rows[0].displayHourLabel).isEqualTo("04")
        assertThat(day1Grid.rows[23].totalActiveMs).isEqualTo(30 * 60_000L)
        assertThat(day2Grid.rows[0].totalActiveMs).isEqualTo(45 * 60_000L)

        // Widget on logical Day 2 shows exact 45m (not 75m!)
        val day2Widget = WidgetSnapshotBuilder.buildCommandCenterState(
            liveTimerState = LiveTimerState.IDLE,
            subjects = listOf(math),
            todayRollups = listOf(day2Rollup),
            pinnedDDayGoal = null,
            preferences = UserPreferences(dayResetMinutes = 240),
            todayKey = StudyDayKey(20261226),
            nowElapsedMs = 0L,
        )
        assertThat(day2Widget.todayTotalMs).isEqualTo(45 * 60_000L)

        // DST fall-back (25h day: 2026-11-01 America/New_York): 00:30 EDT -> 02:30 EST = 180m real time
        val dstPlan = SessionEditCalculator.planManualSession(
            subjectId = math.id,
            startUtcMs = ms(2026, 11, 1, 0, 30, zone = nyZone),
            endUtcMs = ms(2026, 11, 1, 2, 30, zone = nyZone),
            zoneId = nyZone,
            dayResetMinutes = 0,
            nowUtcMs = ms(2026, 11, 1, 3, 0, zone = nyZone),
        )
        assertThat(dstPlan.sessions.single().activeDurationMs).isEqualTo(180 * 60_000L)

        val dstRollups = RollupCalculator.computeForDays(
            targetDayKeys = setOf(20261101),
            sessions = dstPlan.sessions,
            pausesBySessionId = emptyMap(),
            dayResetMinutes = 0,
        )
        assertThat(dstRollups.dailySubjectRollups.single().totalActiveMs).isEqualTo(180 * 60_000L)

        val dstLayout = TimelineGridCalculator.computeTimelineLayout(
            studyDayKey = StudyDayKey(20261101),
            sessions = listOf(SessionWithDetails(dstPlan.sessions.single().toModel())),
            zoneId = nyZone,
            dayResetMinutes = 0,
        )
        assertThat(dstLayout.dayDurationMinutes).isEqualTo(1_500) // 25h day!
        assertThat(dstLayout.dstRepeatedStartMinute).isNotNull()
        assertThat(dstLayout.blocks.single().activeDurationMs).isEqualTo(180 * 60_000L)
    }
}
