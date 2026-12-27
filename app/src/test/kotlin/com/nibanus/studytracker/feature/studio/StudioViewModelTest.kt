package com.nibanus.studytracker.feature.studio

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.database.export.BackupSourceFormat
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
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeCodec
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeDensity
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.ui.WallpaperImageStore
import com.nibanus.studytracker.ui.WallpaperStorage
import com.nibanus.studytracker.ui.computeWallpaperInSampleSize
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun undoRedo_capsHistoryAt30Steps_andRestoresExactDraftStates() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo)
        runCurrent()

        // Apply 35 distinct edits (varying blur & accent hex across valid hex values)
        for (step in 1..35) {
            val hex = String.format("#%02X8BFF", (step * 5).coerceIn(0, 255))
            vm.updateDraft { it.copy(accentHex = hex) }
        }

        val afterEdits = vm.uiState.value
        assertThat(afterEdits.canUndo).isTrue()
        assertThat(afterEdits.canRedo).isFalse()
        assertThat(afterEdits.undoDepth).isEqualTo(StudioViewModel.MAX_HISTORY_STEPS)
        assertThat(afterEdits.draftSpec.accentHex).isEqualTo(String.format("#%02X8BFF", 35 * 5))

        // Undo all 30 retained steps
        repeat(30) { vm.undo() }
        val afterFullUndo = vm.uiState.value
        assertThat(afterFullUndo.canUndo).isFalse()
        assertThat(afterFullUndo.undoDepth).isEqualTo(0)
        assertThat(afterFullUndo.canRedo).isTrue()
        assertThat(afterFullUndo.redoDepth).isEqualTo(30)
        // Oldest 5 edits were evicted -> we stop at step 5's state
        assertThat(afterFullUndo.draftSpec.accentHex).isEqualTo(String.format("#%02X8BFF", 5 * 5))

        // Redo 3 steps -> lands at step 8
        repeat(3) { vm.redo() }
        assertThat(vm.uiState.value.draftSpec.accentHex).isEqualTo(String.format("#%02X8BFF", 8 * 5))
        assertThat(vm.uiState.value.redoDepth).isEqualTo(27)

        // New edit clears redo stack
        vm.updateDraft { it.copy(cornerStyle = ThemeCornerStyle.CRISP) }
        assertThat(vm.uiState.value.canRedo).isFalse()
        assertThat(vm.uiState.value.redoDepth).isEqualTo(0)
    }

    @Test
    fun starterPresetSwitching_previewsInDraft_andAppliesUnmodifiedWithoutDuplicateCustomRow() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo)
        runCurrent()

        assertThat(vm.uiState.value.committedSpec.id).isEqualTo(StarterThemes.ObsidianStudio.id)
        assertThat(vm.uiState.value.hasUnsavedChanges).isFalse()

        // Selecting starter updates draft immediately without mutating persisted activeThemeId yet
        vm.selectStarterTheme(StarterThemes.KyotoWashi)
        assertThat(vm.uiState.value.draftSpec.id).isEqualTo(StarterThemes.KyotoWashi.id)
        assertThat(vm.uiState.value.hasUnsavedChanges).isTrue()
        assertThat(repo.prefsFlow.value.activeThemeId).isEqualTo(StarterThemes.ObsidianStudio.id)

        // Reset restores committed spec and can be undone
        vm.resetDraft()
        assertThat(vm.uiState.value.draftSpec.id).isEqualTo(StarterThemes.ObsidianStudio.id)
        assertThat(vm.uiState.value.hasUnsavedChanges).isFalse()

        vm.undo()
        assertThat(vm.uiState.value.draftSpec.id).isEqualTo(StarterThemes.KyotoWashi.id)

        // Apply unmodified starter -> sets preferences without adding a custom theme row
        vm.applyDraftAsActive()
        runCurrent()

        assertThat(repo.prefsFlow.value.activeThemeId).isEqualTo(StarterThemes.KyotoWashi.id)
        assertThat(repo.prefsFlow.value.appearanceMode).isEqualTo(ThemeAppearanceMode.LIGHT)
        assertThat(repo.customThemesFlow.value).isEmpty()
        assertThat(vm.uiState.value.hasUnsavedChanges).isFalse()
    }

    @Test
    fun liveContrastAudit_detectsLowContrast_andAutoFixRestoresWcagAA() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo)
        runCurrent()

        // Introduce severe low-contrast ink, accent, and subject slot on dark ground
        vm.updateDraft { spec ->
            spec.copy(
                inkPrimaryHex = "#15171D",
                accentHex = "#12151C",
                onAccentHex = "#1A1D24",
                subjectSlotsHex = spec.subjectSlotsHex.toMutableList().apply { set(0, "#101218") },
            )
        }

        val failingAudit = vm.uiState.value.contrastAudit
        assertThat(failingAudit.passesAll).isFalse()
        assertThat(failingAudit.issues).isNotEmpty()

        // 1-tap autoFixContrast fixes every failing token deterministically
        vm.autoFixContrast()
        val fixedAudit = vm.uiState.value.contrastAudit
        assertThat(fixedAudit.passesAll).isTrue()
        assertThat(fixedAudit.primaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
        assertThat(fixedAudit.accentOnRaisedRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
        assertThat(fixedAudit.onAccentRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
        assertThat(fixedAudit.worstSubjectFillRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
        assertThat(vm.uiState.value.canUndo).isTrue()
    }

    @Test
    fun shareCodeAndJsonImport_roundTripsCleanly_andRejectsMalformedPayloads() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo)
        runCurrent()

        // Customize draft tokens
        vm.selectStarterTheme(StarterThemes.NordicFrost)
        vm.updateAccentHex("#4FD1A5")
        vm.updateDraft {
            it.copy(
                name = "Glacier Mint",
                blurRadiusDp = 16f,
                cornerStyle = ThemeCornerStyle.CRISP,
                density = ThemeDensity.COMPACT,
                typographyPairing = ThemeTypographyPairing.MONO_CHRONO,
            )
        }
        vm.updateSubjectSlotColor(slotIndex = 3, rawHex = "#FB7185")

        val shareCode = vm.exportShareCode()
        val jsonPayload = vm.exportThemeJson()
        assertThat(shareCode).startsWith(ThemeCodec.SHARE_CODE_PREFIX)
        assertThat(jsonPayload).contains("\"Glacier Mint\"")

        // Switch away to a completely different preset
        vm.selectStarterTheme(StarterThemes.AlabasterPaper)
        assertThat(vm.uiState.value.draftSpec.name).isEqualTo(StarterThemes.AlabasterPaper.name)

        // Import MOT1: share code -> restores custom tokens into draft
        val codeResult = vm.importShareCodeOrJson("  $shareCode \n ")
        assertThat(codeResult).isInstanceOf(ThemeImportResult.Success::class.java)
        val imported = vm.uiState.value.draftSpec
        assertThat(imported.name).isEqualTo("Glacier Mint")
        assertThat(imported.accentHex).isEqualTo("#4FD1A5")
        assertThat(imported.blurRadiusDp).isEqualTo(16f)
        assertThat(imported.cornerStyle).isEqualTo(ThemeCornerStyle.CRISP)
        assertThat(imported.density).isEqualTo(ThemeDensity.COMPACT)
        assertThat(imported.typographyPairing).isEqualTo(ThemeTypographyPairing.MONO_CHRONO)
        assertThat(imported.subjectSlotsHex[3]).isEqualTo("#FB7185")

        // Import JSON payload also succeeds
        vm.selectStarterTheme(StarterThemes.Braun1968)
        val jsonResult = vm.importShareCodeOrJson(jsonPayload)
        assertThat(jsonResult).isInstanceOf(ThemeImportResult.Success::class.java)
        assertThat(vm.uiState.value.draftSpec.name).isEqualTo("Glacier Mint")

        // Malformed codes produce clear errors without clobbering current draft
        val beforeMalformed = vm.uiState.value.draftSpec
        val corrupted = shareCode.dropLast(4) + "ZZZZ"
        assertThat(vm.importShareCodeOrJson(corrupted)).isInstanceOf(ThemeImportResult.Error::class.java)
        assertThat(vm.importShareCodeOrJson("")).isInstanceOf(ThemeImportResult.Error::class.java)
        assertThat(vm.importShareCodeOrJson("{ not valid json")).isInstanceOf(ThemeImportResult.Error::class.java)
        assertThat(vm.uiState.value.draftSpec).isEqualTo(beforeMalformed)
    }

    @Test
    fun customThemeSaveAndDelete_persistsAndFallsBackSafelyWhenActiveThemeDeleted() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo)
        runCurrent()

        // Modify starter and apply with custom name -> forks and saves to Room
        vm.updateAccentHex("#38BDF8")
        vm.updateDraft { it.copy(oledTrueBlack = true, blurRadiusDp = 12f) }
        vm.applyDraftAsActive(customName = "Arctic OLED")
        runCurrent()

        val savedThemes = repo.customThemesFlow.value
        assertThat(savedThemes).hasSize(1)
        val saved = savedThemes.single()
        assertThat(saved.name).isEqualTo("Arctic OLED")
        assertThat(saved.isBuiltIn).isFalse()
        assertThat(saved.accentHex).isEqualTo("#38BDF8")
        assertThat(saved.oledTrueBlack).isTrue()
        assertThat(repo.prefsFlow.value.activeThemeId).isEqualTo(saved.id)
        assertThat(repo.prefsFlow.value.oledTrueBlack).isTrue()
        assertThat(vm.uiState.value.hasUnsavedChanges).isFalse()

        // Delete active custom theme -> cleanly falls back to Obsidian Studio
        vm.deleteCustomTheme(saved.id)
        runCurrent()

        assertThat(repo.customThemesFlow.value).isEmpty()
        assertThat(repo.prefsFlow.value.activeThemeId).isEqualTo(StarterThemes.ObsidianStudio.id)
        assertThat(repo.prefsFlow.value.oledTrueBlack).isFalse()
        assertThat(vm.uiState.value.committedSpec.id).isEqualTo(StarterThemes.ObsidianStudio.id)
        assertThat(vm.uiState.value.draftSpec.id).isEqualTo(StarterThemes.ObsidianStudio.id)
    }

    @Test
    fun blurClampingAndPreferenceToggles_enforceBoundsAndPersist() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo)
        runCurrent()

        // Hard blur cap <= 20dp
        vm.updateDraft { it.copy(blurRadiusDp = 42f) }
        assertThat(vm.uiState.value.draftSpec.blurRadiusDp).isEqualTo(20f)

        vm.updateDraft { it.copy(blurRadiusDp = -5f) }
        assertThat(vm.uiState.value.draftSpec.blurRadiusDp).isEqualTo(0f)

        // OLED dim luminance clamps to [0.15f, 0.45f]
        vm.setOledDimLuminance(0.95f)
        runCurrent()
        assertThat(repo.prefsFlow.value.oledDimLuminance).isWithin(0.001f).of(0.45f)

        vm.setOledDimLuminance(0.02f)
        runCurrent()
        assertThat(repo.prefsFlow.value.oledDimLuminance).isWithin(0.001f).of(0.15f)

        vm.setOledDimNightAmber(true)
        vm.setOledDimHideSeconds(true)
        vm.setDynamicColorMode(DynamicColorMode.FULL_TONAL)
        vm.setActiveTimerFace(TimerFaceId.CHRONOMETER_RING)
        vm.setReduceTransparency(true)
        vm.setHapticsEnabled(false)
        runCurrent()

        val prefs = repo.prefsFlow.value
        assertThat(prefs.oledDimNightAmber).isTrue()
        assertThat(prefs.oledDimHideSeconds).isTrue()
        assertThat(prefs.dynamicColorMode).isEqualTo(DynamicColorMode.FULL_TONAL)
        assertThat(prefs.activeTimerFace).isEqualTo(TimerFaceId.CHRONOMETER_RING)
        assertThat(prefs.reduceTransparency).isTrue()
        assertThat(prefs.hapticsEnabled).isFalse()
    }

    @Test
    fun dataPortabilityActions_reportSuccessAndErrorStatesCleanly() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo, testDispatcher)
        runCurrent()

        // 1. Export Sessions CSV success
        vm.exportSessionsCsv(ByteArrayOutputStream())
        runCurrent()
        val csvStatus = vm.uiState.value.portabilityStatus as PortabilityStatus.Success
        assertThat(csvStatus.summary).contains("42 sessions")
        assertThat(csvStatus.summary).contains("4.0 KB")

        // 2. Export Daily Summary CSV success
        vm.exportDailySummaryCsv(ByteArrayOutputStream())
        runCurrent()
        assertThat((vm.uiState.value.portabilityStatus as PortabilityStatus.Success).summary)
            .contains("18 daily rows")

        // 3. Export JSON success
        vm.exportJson(ByteArrayOutputStream())
        runCurrent()
        assertThat((vm.uiState.value.portabilityStatus as PortabilityStatus.Success).summary)
            .contains("42 sessions")

        // 4. Export .motbackup success
        vm.exportMotBackup(ByteArrayOutputStream())
        runCurrent()
        assertThat((vm.uiState.value.portabilityStatus as PortabilityStatus.Success).summary)
            .contains("42 sessions")

        // 5. Export raw SQLite failure -> Error status
        repo.shouldFailRawSqlite = true
        vm.exportRawSqlite(ByteArrayOutputStream())
        runCurrent()
        val errStatus = vm.uiState.value.portabilityStatus as PortabilityStatus.Error
        assertThat(errStatus.message).contains("Disk full")

        // 6. Restore success -> exact session & subject counts
        repo.nextRestoreResult = RestoreResult.Success(
            sessionCount = 128,
            subjectCount = 6,
            sourceFormat = BackupSourceFormat.MOTBACKUP_ZIP,
        )
        vm.restoreBackup(ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        runCurrent()
        val restoreOk = vm.uiState.value.portabilityStatus as PortabilityStatus.Success
        assertThat(restoreOk.summary).contains("128 sessions")
        assertThat(restoreOk.summary).contains("6 subjects")
        assertThat(restoreOk.summary).contains(".motbackup")

        // 7. Restore failure -> clear checksum mismatch message
        repo.nextRestoreResult = RestoreResult.Failure(
            reason = "SHA-256 checksum mismatch.",
            code = RestoreErrorCode.CHECKSUM_MISMATCH,
        )
        vm.restoreBackup(ByteArrayInputStream(byteArrayOf(9, 9, 9)))
        runCurrent()
        val restoreErr = vm.uiState.value.portabilityStatus as PortabilityStatus.Error
        assertThat(restoreErr.message).contains("SHA-256 checksum mismatch")

        vm.clearPortabilityStatus()
        assertThat(vm.uiState.value.portabilityStatus).isEqualTo(PortabilityStatus.Idle)

        // 8. Null SAF opener fails gracefully without crashing
        vm.exportSessionsCsv { null }
        runCurrent()
        assertThat(vm.uiState.value.portabilityStatus).isInstanceOf(PortabilityStatus.Error::class.java)

        vm.restoreBackup { null }
        runCurrent()
        assertThat(vm.uiState.value.portabilityStatus).isInstanceOf(PortabilityStatus.Error::class.java)
    }

    @Test
    fun safThemeJsonStream_exportsOffMain_andBoundsOversizedImportsTo32Kb() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo, testDispatcher)
        runCurrent()

        vm.selectStarterTheme(StarterThemes.KyotoWashi)
        vm.updateDraft { it.copy(name = "Streamed Kyoto") }

        var outputClosed = false
        val exportedBytes = object : ByteArrayOutputStream() {
            override fun close() {
                outputClosed = true
                super.close()
            }
        }
        vm.exportThemeJsonToStream { exportedBytes }
        runCurrent()

        assertThat(outputClosed).isTrue()
        val jsonText = exportedBytes.toString("UTF-8")
        assertThat(jsonText).contains("\"Streamed Kyoto\"")

        // Switch away and import from stream -> succeeds & closes stream
        vm.selectStarterTheme(StarterThemes.ObsidianStudio)
        var inputClosed = false
        val validInput = object : ByteArrayInputStream(jsonText.toByteArray(Charsets.UTF_8)) {
            override fun close() {
                inputClosed = true
                super.close()
            }
        }
        vm.importThemeJsonFromStream { validInput }
        runCurrent()

        assertThat(inputClosed).isTrue()
        assertThat(vm.uiState.value.lastImportResult).isInstanceOf(ThemeImportResult.Success::class.java)
        assertThat(vm.uiState.value.draftSpec.name).isEqualTo("Streamed Kyoto")

        // Oversized stream (1 MB) stops reading immediately past 32 KB limit and returns Error
        var bytesReadFromHugeStream = 0
        var hugeClosed = false
        val hugeStream = object : InputStream() {
            override fun read(): Int {
                bytesReadFromHugeStream++
                return 'a'.code
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = minOf(len, 1_048_576 - bytesReadFromHugeStream)
                if (n <= 0) return -1
                b.fill('a'.code.toByte(), off, off + n)
                bytesReadFromHugeStream += n
                return n
            }

            override fun close() {
                hugeClosed = true
                super.close()
            }
        }
        vm.importThemeJsonFromStream { hugeStream }
        runCurrent()

        assertThat(hugeClosed).isTrue()
        assertThat(bytesReadFromHugeStream).isAtMost(ThemeCodec.MAX_JSON_BYTES + 1)
        val oversizedErr = vm.uiState.value.lastImportResult as ThemeImportResult.Error
        assertThat(oversizedErr.message).contains("32 KB")
        // Draft was not corrupted by oversized import
        assertThat(vm.uiState.value.draftSpec.name).isEqualTo("Streamed Kyoto")
    }

    @Test
    fun wallpaperScrimClamping_andImportClearFlow_enforcesBoundsAndCleansStorage() = runTest {
        val repo = FakeStudioRepository()
        val fakeWallpaperStore = FakeWallpaperStorage(
            nextImportResult = Result.success("/app/files/wallpapers/active_wallpaper_1001.jpg"),
        )
        val vm = StudioViewModel(repo, fakeWallpaperStore, testDispatcher)
        runCurrent()

        // 1. Import photo persists saved path cleanly
        vm.importWallpaper { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }
        runCurrent()
        assertThat(repo.prefsFlow.value.wallpaperPath)
            .isEqualTo("/app/files/wallpapers/active_wallpaper_1001.jpg")
        assertThat(vm.uiState.value.isImportingWallpaper).isFalse()
        assertThat(vm.uiState.value.wallpaperError).isNull()

        // 2. Scrim alpha clamps strictly to [0.35f, 0.90f] (and NaN falls back safely)
        vm.setWallpaperScrimAlpha(0.99f)
        runCurrent()
        assertThat(repo.prefsFlow.value.wallpaperScrimAlpha)
            .isWithin(0.001f).of(StudioViewModel.MAX_WALLPAPER_SCRIM_ALPHA)

        vm.setWallpaperScrimAlpha(0.10f)
        runCurrent()
        assertThat(repo.prefsFlow.value.wallpaperScrimAlpha)
            .isWithin(0.001f).of(StudioViewModel.MIN_WALLPAPER_SCRIM_ALPHA)

        vm.setWallpaperScrimAlpha(0.62f)
        runCurrent()
        assertThat(repo.prefsFlow.value.wallpaperScrimAlpha).isWithin(0.001f).of(0.62f)

        vm.setWallpaperScrimAlpha(Float.NaN)
        runCurrent()
        assertThat(repo.prefsFlow.value.wallpaperScrimAlpha).isWithin(0.001f).of(0.65f)

        // 3. Import error reports inline message without wiping active wallpaper
        fakeWallpaperStore.nextImportResult = Result.failure(IllegalArgumentException("Not a valid image"))
        vm.importWallpaper { ByteArrayInputStream(byteArrayOf(0)) }
        runCurrent()
        assertThat(vm.uiState.value.wallpaperError).contains("Not a valid image")
        assertThat(repo.prefsFlow.value.wallpaperPath)
            .isEqualTo("/app/files/wallpapers/active_wallpaper_1001.jpg")

        vm.clearWallpaperError()
        assertThat(vm.uiState.value.wallpaperError).isNull()

        // 4. Clear removes preference and cleans local file via storage
        vm.clearWallpaper()
        runCurrent()
        assertThat(repo.prefsFlow.value.wallpaperPath).isNull()
        assertThat(fakeWallpaperStore.clearedPaths)
            .containsExactly("/app/files/wallpapers/active_wallpaper_1001.jpg")
    }

    @Test
    fun wallpaperSampleSizeAndPathConfinedCleanup_stayWithinDisplayBudget() = runTest {
        assertThat(computeWallpaperInSampleSize(1080, 2400)).isEqualTo(1)
        assertThat(computeWallpaperInSampleSize(2160, 4800)).isEqualTo(2)
        assertThat(computeWallpaperInSampleSize(3024, 4032)).isEqualTo(4)
        assertThat(computeWallpaperInSampleSize(2161, 2400)).isEqualTo(4)
        assertThat(computeWallpaperInSampleSize(0, 0)).isEqualTo(1)

        // Verify clearWallpaper deletes active_wallpaper_*.jpg inside wallpapersDir ONLY
        val tempRoot = Files.createTempDirectory("yast_wallpaper_test").toFile()
        try {
            val wallpapersDir = File(tempRoot, "wallpapers").apply { mkdirs() }
            val activeFile = File(wallpapersDir, "active_wallpaper_12345.jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3))
            }
            val outsideFile = File(tempRoot, "do_not_delete.jpg").apply {
                writeBytes(byteArrayOf(4, 5, 6))
            }

            val store = WallpaperImageStore(wallpapersDir = wallpapersDir, ioDispatcher = testDispatcher)
            store.clearWallpaper(outsideFile.absolutePath)

            assertThat(outsideFile.exists()).isTrue()
            assertThat(activeFile.exists()).isFalse()
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun mechanicalSplitFlapFace_selectionUpdatesDraftAndPersistsToRepository() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo, testDispatcher)
        runCurrent()

        vm.setActiveTimerFace(TimerFaceId.MECHANICAL_SPLIT_FLAP)
        runCurrent()

        assertThat(vm.uiState.value.draftSpec.defaultTimerFace)
            .isEqualTo(TimerFaceId.MECHANICAL_SPLIT_FLAP)
        assertThat(repo.prefsFlow.value.activeTimerFace)
            .isEqualTo(TimerFaceId.MECHANICAL_SPLIT_FLAP)

        // Applying draft preserves MECHANICAL_SPLIT_FLAP cleanly
        vm.applyDraftAsActive()
        runCurrent()
        assertThat(repo.prefsFlow.value.activeTimerFace)
            .isEqualTo(TimerFaceId.MECHANICAL_SPLIT_FLAP)
        assertThat(vm.uiState.value.committedSpec.defaultTimerFace)
            .isEqualTo(TimerFaceId.MECHANICAL_SPLIT_FLAP)
    }

    @Test
    fun autoBackupFolderAndFrequency_persistsNormalizesClearsAndFormatsLabels() = runTest {
        val repo = FakeStudioRepository()
        val vm = StudioViewModel(repo, testDispatcher)
        runCurrent()

        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FYAST%20Backups"
        vm.setAutoBackupFolder("  $treeUri  ")
        vm.setAutoBackupFrequency(StudioViewModel.AUTO_BACKUP_DAILY_DAYS)
        runCurrent()

        assertThat(repo.prefsFlow.value.autoBackupTreeUri).isEqualTo(treeUri)
        assertThat(repo.prefsFlow.value.autoBackupFrequencyDays).isEqualTo(1)

        vm.setAutoBackupFrequency(StudioViewModel.AUTO_BACKUP_WEEKLY_DAYS)
        runCurrent()
        assertThat(repo.prefsFlow.value.autoBackupFrequencyDays).isEqualTo(7)

        // Negative values normalize to Off (0); non-daily positive values normalize to Weekly (7)
        vm.setAutoBackupFrequency(-2)
        runCurrent()
        assertThat(repo.prefsFlow.value.autoBackupFrequencyDays).isEqualTo(0)

        vm.setAutoBackupFrequency(3)
        runCurrent()
        assertThat(repo.prefsFlow.value.autoBackupFrequencyDays).isEqualTo(7)

        // Clearing folder clears URI and disables schedule cleanly
        vm.clearAutoBackupFolder()
        runCurrent()
        assertThat(repo.prefsFlow.value.autoBackupTreeUri).isNull()
        assertThat(repo.prefsFlow.value.autoBackupFrequencyDays).isEqualTo(0)

        // Pure-JVM label formatters
        assertThat(formatBackupTreeUriLabel(null)).isEqualTo("No folder selected")
        assertThat(formatBackupTreeUriLabel(treeUri)).isEqualTo("Documents / YAST Backups")
        assertThat(
            formatBackupTreeUriLabel("content://com.android.externalstorage.documents/tree/primary%3A"),
        ).isEqualTo("Internal storage")
        assertThat(
            formatBackupTreeUriLabel("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3ABackups"),
        ).isEqualTo("1A2B-3C4D / Backups")

        assertThat(formatLastAutoBackupLabel(0L, ZoneOffset.UTC)).isEqualTo("Last backup: Not run yet")
        val sampleUtcMs = Instant.parse("2026-12-26T18:32:00Z").toEpochMilli()
        assertThat(formatLastAutoBackupLabel(sampleUtcMs, ZoneOffset.UTC))
            .isEqualTo("Last backup: Dec 26, 2026 · 18:32")
    }
}

private class FakeWallpaperStorage(
    var nextImportResult: Result<String> = Result.success("/tmp/active_wallpaper_1.jpg"),
) : WallpaperStorage {
    val clearedPaths = mutableListOf<String?>()

    override suspend fun importWallpaper(openStream: () -> InputStream?): Result<String> {
        openStream()?.use { /* drain or close */ }
        return nextImportResult
    }

    override suspend fun clearWallpaper(path: String?) {
        clearedPaths += path
    }
}

private class FakeStudioRepository(
    initialPrefs: UserPreferences = UserPreferences(),
) : StudyTrackerRepository {

    val prefsFlow = MutableStateFlow(initialPrefs)
    val customThemesFlow = MutableStateFlow<List<ThemeSpecV1>>(emptyList())

    var shouldFailRawSqlite: Boolean = false
    var nextRestoreResult: RestoreResult = RestoreResult.Success(
        sessionCount = 10,
        subjectCount = 3,
        sourceFormat = BackupSourceFormat.MOTBACKUP_ZIP,
    )

    override val preferences: Flow<UserPreferences> get() = prefsFlow

    // Custom Themes
    override fun observeCustomThemes(): Flow<List<ThemeSpecV1>> = customThemesFlow

    override suspend fun getCustomTheme(themeId: String): ThemeSpecV1? =
        customThemesFlow.value.firstOrNull { it.id == themeId }

    override suspend fun saveCustomTheme(theme: ThemeSpecV1) {
        customThemesFlow.update { current ->
            val filtered = current.filterNot { it.id == theme.id }
            listOf(theme) + filtered
        }
    }

    override suspend fun deleteCustomTheme(themeId: String) {
        customThemesFlow.update { current -> current.filterNot { it.id == themeId } }
    }

    // Open Data Portability
    override suspend fun exportSessionsCsv(outputStream: OutputStream): ExportStats {
        outputStream.write("id,subject\n".toByteArray())
        return ExportStats(rowCount = 42, bytesWritten = 4_096L)
    }

    override suspend fun exportDailySummaryCsv(outputStream: OutputStream): ExportStats =
        ExportStats(rowCount = 18, bytesWritten = 2_048L)

    override suspend fun exportJson(outputStream: OutputStream): ExportStats =
        ExportStats(rowCount = 42, bytesWritten = 16_384L)

    override suspend fun exportMotBackup(outputStream: OutputStream): ExportStats =
        ExportStats(rowCount = 42, bytesWritten = 65_536L)

    override suspend fun exportRawSqlite(outputStream: OutputStream): ExportStats {
        if (shouldFailRawSqlite) throw IOException("Disk full while writing SQLite snapshot")
        return ExportStats(rowCount = 42, bytesWritten = 98_304L)
    }

    override suspend fun restoreBackup(inputStream: InputStream): RestoreResult = nextRestoreResult

    // Preferences
    override suspend fun setDayResetMinutes(minutes: Int) {
        prefsFlow.update { it.copy(dayResetMinutes = minutes) }
    }

    override suspend fun setActiveThemeId(themeId: String) {
        prefsFlow.update { it.copy(activeThemeId = themeId) }
    }

    override suspend fun setOledTrueBlack(enabled: Boolean) {
        prefsFlow.update { it.copy(oledTrueBlack = enabled) }
    }

    override suspend fun setOledDimEnabled(enabled: Boolean) {
        prefsFlow.update { it.copy(oledDimEnabled = enabled) }
    }

    override suspend fun setOledDimTimeoutSec(seconds: Int) {
        prefsFlow.update { it.copy(oledDimTimeoutSec = seconds) }
    }

    override suspend fun setOledDimLuminance(luminance: Float) {
        prefsFlow.update { it.copy(oledDimLuminance = luminance) }
    }

    override suspend fun setOledDimNightAmber(enabled: Boolean) {
        prefsFlow.update { it.copy(oledDimNightAmber = enabled) }
    }

    override suspend fun setOledDimHideSeconds(hide: Boolean) {
        prefsFlow.update { it.copy(oledDimHideSeconds = hide) }
    }

    override suspend fun setActiveTimerFace(faceId: TimerFaceId) {
        prefsFlow.update { it.copy(activeTimerFace = faceId) }
    }

    override suspend fun setPomodoroFocusMin(minutes: Int) {
        prefsFlow.update { it.copy(pomodoroFocusMin = minutes) }
    }

    override suspend fun setPomodoroBreakMin(minutes: Int) {
        prefsFlow.update { it.copy(pomodoroBreakMin = minutes) }
    }

    override suspend fun setPomodoroAutoOvertime(enabled: Boolean) {
        prefsFlow.update { it.copy(pomodoroAutoOvertime = enabled) }
    }

    override suspend fun setCountdownDefaultMin(minutes: Int) {
        prefsFlow.update { it.copy(countdownDefaultMin = minutes) }
    }

    override suspend fun setDailyTotalGoalSec(seconds: Int) {
        prefsFlow.update { it.copy(dailyTotalGoalSec = seconds) }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        prefsFlow.update { it.copy(hapticsEnabled = enabled) }
    }

    override suspend fun setKeepScreenOnInFocus(enabled: Boolean) {
        prefsFlow.update { it.copy(keepScreenOnInFocus = enabled) }
    }

    override suspend fun setReduceTransparency(enabled: Boolean) {
        prefsFlow.update { it.copy(reduceTransparency = enabled) }
    }

    override suspend fun setDynamicColorMode(mode: DynamicColorMode) {
        prefsFlow.update { it.copy(dynamicColorMode = mode) }
    }

    override suspend fun setAppearanceMode(mode: ThemeAppearanceMode) {
        prefsFlow.update { it.copy(appearanceMode = mode) }
    }

    // Unused domain methods for Studio tests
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
    override fun observeRestDay(dayKey: StudyDayKey): Flow<RestDay?> = flowOf(null)
    override fun observeRestDaysInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<RestDay>> = flowOf(emptyList())
    override suspend fun toggleRestDay(dayKey: StudyDayKey, note: String?): Boolean = false
    override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> = flowOf(emptyList())
    override fun observeDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailySubjectRollup>> = flowOf(emptyList())
    override suspend fun getDailyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<DailySubjectRollup> = emptyList()
    override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
    override fun observeSessionsWithDetailsForDay(dayKey: StudyDayKey): Flow<List<SessionWithDetails>> = flowOf(emptyList())
    override fun observeActiveSegmentsForDay(dayKey: StudyDayKey): Flow<List<ActiveSegment>> = flowOf(emptyList())
    override fun observeActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<ActiveSegment>> = flowOf(emptyList())
    override suspend fun getActiveSegmentsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<ActiveSegment> = emptyList()
    override suspend fun getActiveSegmentDurationsInRange(startKey: StudyDayKey, endKey: StudyDayKey, subjectId: String?): List<Long> = emptyList()
    override fun observeDurationBucketsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<DailyDurationBucket>> = flowOf(emptyList())
    override fun observeHourlyRollupsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HourlyActivityRollup>> = flowOf(emptyList())
    override suspend fun getEarliestStudyDayKey(): StudyDayKey? = null
    override suspend fun getSessionWithDetails(sessionId: String): SessionWithDetails? = null
    override suspend fun addManualSession(subjectId: String, subTopicId: String?, tagIds: List<String>, startUtcMs: Long, endUtcMs: Long, note: String?, zoneId: ZoneId): List<String> = emptyList()
    override suspend fun editSession(sessionId: String, newSubjectId: String, newSubTopicId: String?, newTagIds: List<String>, newStartUtcMs: Long, newEndUtcMs: Long, newNote: String?, zoneId: ZoneId): List<String> = emptyList()
    override suspend fun splitSession(sessionId: String, splitUtcMs: Long, secondHalfSubjectId: String?, zoneId: ZoneId): Pair<String, String> = "" to ""
    override suspend fun softDeleteSession(sessionId: String): Boolean = false
    override suspend fun restoreDeletedSession(sessionId: String): Boolean = false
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
    override fun observeSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<StudySession>> = flowOf(emptyList())
    override suspend fun getSessionsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<StudySession> = emptyList()
    override fun observeRecentSessions(limit: Int): Flow<List<StudySession>> = flowOf(emptyList())
    override suspend fun updateSessionFocusFeel(sessionId: String, focusFeel: FocusFeel?): Boolean = false
    override suspend fun exportDailyCheckInsCsv(outputStream: OutputStream): ExportStats = ExportStats(0, 0L)
    override suspend fun setFlowtimeBreakDivisor(divisor: Int) { prefsFlow.update { it.copy(flowtimeBreakDivisor = divisor) } }
    override suspend fun setForgivingGraceDaysPerWeek(days: Int) { prefsFlow.update { it.copy(forgivingGraceDaysPerWeek = days) } }
    override suspend fun setWeeklyTargetDays(days: Int) { prefsFlow.update { it.copy(weeklyTargetDays = days) } }
    override suspend fun setAudioCuesEnabled(enabled: Boolean) { prefsFlow.update { it.copy(audioCuesEnabled = enabled) } }
    override suspend fun setWarningCueBeforeEndSec(seconds: Int) { prefsFlow.update { it.copy(warningCueBeforeEndSec = seconds) } }
    override suspend fun setSelectedAmbientSoundId(soundId: String?) { prefsFlow.update { it.copy(selectedAmbientSoundId = soundId) } }
    override suspend fun setAmbientVolume(volume: Float) { prefsFlow.update { it.copy(ambientVolume = volume) } }
    override suspend fun setWallpaperPath(path: String?) { prefsFlow.update { it.copy(wallpaperPath = path) } }
    override suspend fun setWallpaperScrimAlpha(alpha: Float) { prefsFlow.update { it.copy(wallpaperScrimAlpha = alpha) } }
    override suspend fun setAutoBackupTreeUri(treeUri: String?) { prefsFlow.update { it.copy(autoBackupTreeUri = treeUri) } }
    override suspend fun setAutoBackupFrequencyDays(days: Int) { prefsFlow.update { it.copy(autoBackupFrequencyDays = days) } }
    override suspend fun setLastAutoBackupUtcMs(utcMs: Long) { prefsFlow.update { it.copy(lastAutoBackupUtcMs = utcMs) } }
    override suspend fun setLastStudiedSubjectId(subjectId: String?) { prefsFlow.update { it.copy(lastStudiedSubjectId = subjectId) } }
    override suspend fun setCalendarIcalFeedUrl(url: String?) { prefsFlow.update { it.copy(calendarIcalFeedUrl = url) } }
    override fun observeActiveHabits(): Flow<List<Habit>> = flowOf(emptyList())
    override fun observeArchivedHabits(): Flow<List<Habit>> = flowOf(emptyList())
    override fun observeHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<List<HabitLog>> = flowOf(emptyList())
    override suspend fun getHabitLogsInRange(startKey: StudyDayKey, endKey: StudyDayKey): List<HabitLog> = emptyList()
    override suspend fun upsertHabit(habit: Habit) = Unit
    override suspend fun setHabitArchived(habitId: String, archived: Boolean) = Unit
    override suspend fun deleteHabit(habitId: String) = Unit
    override suspend fun toggleOrIncrementHabit(habitId: String, dayKey: StudyDayKey): Int = 0
    override suspend fun setHabitLogCount(habitId: String, dayKey: StudyDayKey, count: Int, note: String?) = Unit
    override fun observeDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Flow<Map<StudyDayKey, Long>> = flowOf(emptyMap())
    override suspend fun getDailyTotalsInRange(startKey: StudyDayKey, endKey: StudyDayKey): Map<StudyDayKey, Long> = emptyMap()
}
