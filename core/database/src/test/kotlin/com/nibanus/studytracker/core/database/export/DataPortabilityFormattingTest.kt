package com.nibanus.studytracker.core.database.export

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.FocusFeel
import com.nibanus.studytracker.core.model.PauseReason
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.TimerMode
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitIcon
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.StarterThemes
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataPortabilityFormattingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun escapeCsvField_handlesCommasQuotesAndNewlinesPerRfc4180() {
        assertThat(DataPortabilityCodec.escapeCsvField("Mathematics")).isEqualTo("Mathematics")
        assertThat(DataPortabilityCodec.escapeCsvField("Algebra, Linear")).isEqualTo("\"Algebra, Linear\"")
        assertThat(DataPortabilityCodec.escapeCsvField("Read \"Chapter 4\"")).isEqualTo("\"Read \"\"Chapter 4\"\"\"")
        assertThat(DataPortabilityCodec.escapeCsvField("Line 1\nLine 2")).isEqualTo("\"Line 1\nLine 2\"")
        assertThat(DataPortabilityCodec.escapeCsvField("Line 1\r\nLine 2")).isEqualTo("\"Line 1\r\nLine 2\"")
        assertThat(DataPortabilityCodec.escapeCsvField(null)).isEqualTo("")
    }

    @Test
    fun writeSessionsAndDailySummaryCsv_areBomFreeAndProperlyFormatted() {
        val subject = Subject(
            id = "subj_1",
            name = "Chemistry, \"Organic\"",
            colorSlotIndex = 1,
            colorHex = "#4FD1A5",
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )
        val subTopic = SubTopic(
            id = "sub_1",
            subjectId = subject.id,
            name = "Stereochemistry",
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )
        val tag = Tag(
            id = "tag_1",
            name = "Midterm",
            createdAtMs = 1_000L,
            updatedAtMs = 1_000L,
        )
        val session = StudySession(
            id = "019403c4-1122-7c01-a910-5501f9e00003",
            subjectId = subject.id,
            subTopicId = subTopic.id,
            timerMode = TimerMode.POMODORO,
            startUtcMs = 1_798_279_200_000L, // 2026-12-26T10:00:00Z
            endUtcMs = 1_798_282_800_000L,   // 2026-12-26T11:00:00Z
            activeDurationMs = 3_300_000L,
            overtimeMs = 300_000L,
            pausedDurationMs = 300_000L,
            pauseCount = 1,
            longestUninterruptedMs = 2_400_000L,
            studyDayKey = StudyDayKey(20261226),
            timezoneId = "UTC",
            utcOffsetMin = 0,
            note = "Solved \"hard\" set,\nreviewed notes",
            createdAtMs = 1_798_282_800_000L,
            updatedAtMs = 1_798_282_800_000L,
            focusFeel = FocusFeel.DEEP,
        )

        val sessionsOut = ByteArrayOutputStream()
        val stats = DataPortabilityCodec.writeSessionsCsv(
            sessions = listOf(session),
            subjectsById = mapOf(subject.id to subject),
            subTopicsById = mapOf(subTopic.id to subTopic),
            tagsById = mapOf(tag.id to tag),
            tagIdsBySessionId = mapOf(session.id to listOf(tag.id)),
            outputStream = sessionsOut,
        )

        val csvBytes = sessionsOut.toByteArray()
        // Strictly UTF-8 BOM-free (must not start with EF BB BF)
        assertThat(csvBytes[0]).isNotEqualTo(0xEF.toByte())
        val csvText = String(csvBytes, StandardCharsets.UTF_8)

        assertThat(stats.rowCount).isEqualTo(1)
        assertThat(stats.bytesWritten).isEqualTo(csvBytes.size.toLong())
        assertThat(csvText).startsWith(DataPortabilityCodec.SESSIONS_CSV_HEADER + "\r\n")
        assertThat(csvText).contains("\"Chemistry, \"\"Organic\"\"\"")
        assertThat(csvText).contains("Stereochemistry,Midterm,POMODORO,3300,300,300,1,2400,false")
        assertThat(csvText).contains("\"Solved \"\"hard\"\" set,\nreviewed notes\",DEEP")

        // Daily summary CSV (including daily check-in energy + sleep hours)
        val checkIn = DailyCheckIn(
            studyDayKey = StudyDayKey(20261226),
            energyLevel = 4,
            sleepHoursTenths = 75,
            note = "Well rested, ready",
            updatedAtUtcMs = 1_798_282_800_000L,
            bedtimeMinutes = 23 * 60 + 30, // 23:30
            wakeTimeMinutes = 7 * 60,      // 07:00
        )
        val checkInWithoutClockTimes = DailyCheckIn(
            studyDayKey = StudyDayKey(20261227),
            energyLevel = 3,
            sleepHoursTenths = 65,
            note = null,
            updatedAtUtcMs = 1_798_369_200_000L,
        )
        val rollup = DailySubjectRollup(
            studyDayKey = StudyDayKey(20261226),
            subjectId = subject.id,
            totalActiveMs = 3_300_000L,
            totalPausedMs = 300_000L,
            sessionCount = 1,
            pauseCount = 1,
            segmentCount = 2,
            longestUninterruptedMs = 2_400_000L,
            deepWorkMs25m = 2_400_000L,
            deepWorkMs45m = 0L,
            microUnder10Ms = 0L,
            firstStartUtcMs = 1_798_279_200_000L,
            lastEndUtcMs = 1_798_282_800_000L,
            updatedAtMs = 1_798_282_800_000L,
        )
        val dailyOut = ByteArrayOutputStream()
        val dailyStats = DataPortabilityCodec.writeDailySummaryCsv(
            rollups = listOf(rollup),
            subjectsById = mapOf(subject.id to subject),
            outputStream = dailyOut,
            checkInsByDay = mapOf(checkIn.studyDayKey to checkIn),
        )
        val dailyText = String(dailyOut.toByteArray(), StandardCharsets.UTF_8)
        assertThat(dailyStats.rowCount).isEqualTo(1)
        assertThat(dailyText).startsWith(DataPortabilityCodec.DAILY_SUMMARY_CSV_HEADER + "\r\n")
        assertThat(dailyText).contains("20261226,2026-12-26,Saturday,\"Chemistry, \"\"Organic\"\"\",3300,300,1,1,2400,0,2400,4,7.5")

        // Dedicated Daily Check-Ins CSV (including bedtime_hhmm & wake_time_hhmm columns)
        val checkInsOut = ByteArrayOutputStream()
        val checkInsStats = DataPortabilityCodec.writeDailyCheckInsCsv(
            listOf(checkIn, checkInWithoutClockTimes),
            checkInsOut,
        )
        val checkInsText = String(checkInsOut.toByteArray(), StandardCharsets.UTF_8)
        assertThat(checkInsStats.rowCount).isEqualTo(2)
        assertThat(checkInsText).startsWith(DataPortabilityCodec.DAILY_CHECKINS_CSV_HEADER + "\r\n")
        assertThat(checkInsText).contains("20261226,2026-12-26,4,7.5,\"Well rested, ready\",23:30,07:00\r\n")
        assertThat(checkInsText).contains("20261227,2026-12-27,3,6.5,,,\r\n")
    }

    @Test
    fun fullJsonExport_roundTripsLosslessly() {
        val customTheme = StarterThemes.ObsidianStudio.copy(
            id = "custom_midnight_ink",
            name = "My Ink",
            isBuiltIn = false,
        )
        val payload = StudyTrackerExportV1(
            exportedAtUtcMs = 1_798_282_800_000L,
            exportedAtIsoUtc = "2026-12-26T11:00:00Z",
            dayResetMinutes = 0,
            dailyTotalGoalSec = 14_400,
            pauseMergeGraceSec = 15,
            subjects = listOf(
                Subject(
                    id = "s1",
                    name = "Calculus",
                    colorSlotIndex = 0,
                    colorHex = "#6BA3FF",
                    createdAtMs = 1_000L,
                    updatedAtMs = 1_000L,
                ),
            ),
            subTopics = listOf(
                SubTopic(
                    id = "st1",
                    subjectId = "s1",
                    name = "Integrals",
                    createdAtMs = 1_000L,
                    updatedAtMs = 1_000L,
                ),
            ),
            tags = listOf(
                Tag(id = "t1", name = "Exam", createdAtMs = 1_000L, updatedAtMs = 1_000L),
            ),
            sessions = listOf(
                ExportSessionV1(
                    session = StudySession(
                        id = "sess1",
                        subjectId = "s1",
                        subTopicId = "st1",
                        timerMode = TimerMode.STOPWATCH,
                        startUtcMs = 10_000L,
                        endUtcMs = 70_000L,
                        activeDurationMs = 50_000L,
                        pausedDurationMs = 10_000L,
                        pauseCount = 1,
                        longestUninterruptedMs = 30_000L,
                        studyDayKey = StudyDayKey(20261226),
                        timezoneId = "UTC",
                        utcOffsetMin = 0,
                        createdAtMs = 70_000L,
                        updatedAtMs = 70_000L,
                        focusFeel = FocusFeel.STEADY,
                    ),
                    pauses = listOf(
                        SessionPause(
                            id = "p1",
                            sessionId = "sess1",
                            pauseStartUtcMs = 30_000L,
                            pauseEndUtcMs = 40_000L,
                            durationMs = 10_000L,
                            reason = PauseReason.USER_MANUAL,
                        ),
                    ),
                    tagIds = listOf("t1"),
                ),
            ),
            todos = listOf(
                Todo(
                    id = "todo1",
                    subjectId = "s1",
                    title = "Practice sheet 4",
                    targetDayKey = StudyDayKey(20261226),
                    createdAtUtcMs = 1_000L,
                    updatedAtUtcMs = 1_000L,
                ),
            ),
            dDayGoals = listOf(
                DDayGoal(
                    id = "g1",
                    title = "Finals",
                    targetDayKey = StudyDayKey(20270120),
                    startDayKey = StudyDayKey(20261201),
                    targetTotalHours = 120.0,
                    linkedSubjectIds = setOf("s1"),
                    createdAtUtcMs = 1_000L,
                    updatedAtUtcMs = 1_000L,
                ),
            ),
            restDays = listOf(
                RestDay(studyDayKey = StudyDayKey(20261225), note = "Holiday", createdAtUtcMs = 1_000L),
            ),
            customThemes = listOf(customTheme),
            dailyCheckIns = listOf(
                DailyCheckIn(
                    studyDayKey = StudyDayKey(20261226),
                    energyLevel = 5,
                    sleepHoursTenths = 80,
                    note = "Sharp morning",
                    updatedAtUtcMs = 1_798_282_800_000L,
                    bedtimeMinutes = 23 * 60 + 45,
                    wakeTimeMinutes = 7 * 60 + 45,
                ),
            ),
            habits = listOf(
                Habit(
                    id = "hab1",
                    title = "Hydrate",
                    colorSlotIndex = 1,
                    icon = HabitIcon.WATER,
                    targetDaysPerWeek = 5,
                    dailyTargetCount = 8,
                    createdAtUtcMs = 1_000L,
                    updatedAtUtcMs = 1_000L,
                ),
            ),
            habitLogs = listOf(
                HabitLog(
                    habitId = "hab1",
                    studyDayKey = StudyDayKey(20261226),
                    completedCount = 8,
                    updatedAtUtcMs = 1_798_282_800_000L,
                ),
            ),
        )

        val out = ByteArrayOutputStream()
        val stats = DataPortabilityCodec.writeFullJson(payload, out)
        assertThat(stats.rowCount).isEqualTo(1)
        assertThat(stats.bytesWritten).isGreaterThan(0L)

        val decoded = DataPortabilityCodec.readFullJson(ByteArrayInputStream(out.toByteArray()))
        assertThat(decoded).isEqualTo(payload)
        assertThat(decoded.schemaVersion).isEqualTo(4)
        assertThat(decoded.appName).isEqualTo("Yet Another Study Tracker (YAST)")
        assertThat(decoded.sessions.single().session.focusFeel).isEqualTo(FocusFeel.STEADY)
        assertThat(decoded.dailyCheckIns).hasSize(1)
        assertThat(decoded.habits).hasSize(1)
        assertThat(decoded.habitLogs).hasSize(1)
    }

    @Test
    fun motBackupZip_manifestSha256VerificationAndCorruptFileRejection() {
        // Synthetic SQLite-header payload
        val fakeSqlite = tempFolder.newFile("snapshot.sqlite")
        val dbBytes = DataPortabilityCodec.SQLITE_MAGIC_HEADER + "dummy-sqlite-pages-v1".toByteArray()
        fakeSqlite.writeBytes(dbBytes)

        val sha256 = DataPortabilityCodec.computeSha256Hex(fakeSqlite)
        val manifest = BackupManifestV1(
            sha256 = sha256,
            sessionCount = 42,
            subjectCount = 5,
            customThemeCount = 2,
            exportedAtUtcMs = 1_798_282_800_000L,
        )

        // 1. Valid v4 .motbackup ZIP round-trip (default schemaVersion = 4)
        assertThat(manifest.schemaVersion).isEqualTo(4)
        val zipFile = tempFolder.newFile("valid_v4.motbackup")
        FileOutputStream(zipFile).use { out ->
            val stats = DataPortabilityCodec.writeMotBackupZip(fakeSqlite, manifest, out)
            assertThat(stats.rowCount).isEqualTo(42)
            assertThat(stats.bytesWritten).isGreaterThan(0L)
        }

        val stageOk = tempFolder.newFolder("stage_ok")
        val extracted = DataPortabilityCodec.extractAndVerifyBackup(zipFile, stageOk)
        assertThat(extracted).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Ready::class.java)
        val ready = extracted as DataPortabilityCodec.StagedBackupExtraction.Ready
        assertThat(ready.sourceFormat).isEqualTo(BackupSourceFormat.MOTBACKUP_ZIP)
        assertThat(ready.manifest).isEqualTo(manifest)
        assertThat(ready.stagedSqliteFile.readBytes()).isEqualTo(dbBytes)

        // 1b. Backward-compatible v1, v2 & v3 .motbackup ZIPs are ALSO accepted cleanly!
        for (legacyVer in listOf(1, 2, 3)) {
            val legacyManifest = manifest.copy(schemaVersion = legacyVer)
            val legacyZipFile = tempFolder.newFile("legacy_v$legacyVer.motbackup")
            FileOutputStream(legacyZipFile).use { out ->
                DataPortabilityCodec.writeMotBackupZip(fakeSqlite, legacyManifest, out)
            }
            val stageLegacy = tempFolder.newFolder("stage_v$legacyVer")
            val extractedLegacy = DataPortabilityCodec.extractAndVerifyBackup(legacyZipFile, stageLegacy)
            assertThat(extractedLegacy).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Ready::class.java)
            assertThat((extractedLegacy as DataPortabilityCodec.StagedBackupExtraction.Ready).manifest?.schemaVersion)
                .isEqualTo(legacyVer)
        }

        // 2. Raw .sqlite detection
        val stageRaw = tempFolder.newFolder("stage_raw")
        val rawResult = DataPortabilityCodec.extractAndVerifyBackup(fakeSqlite, stageRaw)
        assertThat(rawResult).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Ready::class.java)
        assertThat((rawResult as DataPortabilityCodec.StagedBackupExtraction.Ready).sourceFormat)
            .isEqualTo(BackupSourceFormat.RAW_SQLITE)

        // 3. Tampered checksum -> CHECKSUM_MISMATCH
        val badChecksumZip = tempFolder.newFile("tampered.motbackup")
        FileOutputStream(badChecksumZip).use { out ->
            DataPortabilityCodec.writeMotBackupZip(
                sqliteSnapshotFile = fakeSqlite,
                manifest = manifest.copy(sha256 = "0".repeat(64)),
                outputStream = out,
            )
        }
        val stageBadHash = tempFolder.newFolder("stage_bad_hash")
        val badHashRes = DataPortabilityCodec.extractAndVerifyBackup(badChecksumZip, stageBadHash)
        assertThat(badHashRes).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((badHashRes as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.CHECKSUM_MISMATCH)

        // 4. Unsupported future schemaVersion -> UNSUPPORTED_SCHEMA_VERSION
        val futureZip = tempFolder.newFile("future.motbackup")
        FileOutputStream(futureZip).use { out ->
            DataPortabilityCodec.writeMotBackupZip(
                sqliteSnapshotFile = fakeSqlite,
                manifest = manifest.copy(schemaVersion = 99),
                outputStream = out,
            )
        }
        val stageFuture = tempFolder.newFolder("stage_future")
        val futureRes = DataPortabilityCodec.extractAndVerifyBackup(futureZip, stageFuture)
        assertThat(futureRes).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((futureRes as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.UNSUPPORTED_SCHEMA_VERSION)

        // 5. Foreign non-backup file -> INVALID_FORMAT
        val garbageFile = tempFolder.newFile("notes.txt")
        garbageFile.writeText("Hello world, not a database!")
        val stageGarbage = tempFolder.newFolder("stage_garbage")
        val garbageRes = DataPortabilityCodec.extractAndVerifyBackup(garbageFile, stageGarbage)
        assertThat(garbageRes).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((garbageRes as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.INVALID_FORMAT)

        // 6. ZIP-slip path traversal rejection -> INVALID_FORMAT
        val zipSlipFile = tempFolder.newFile("slip.motbackup")
        ZipOutputStream(FileOutputStream(zipSlipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.sqlite"))
            zos.write(dbBytes)
            zos.closeEntry()
        }
        val stageSlip = tempFolder.newFolder("stage_slip")
        val slipRes = DataPortabilityCodec.extractAndVerifyBackup(zipSlipFile, stageSlip)
        assertThat(slipRes).isInstanceOf(DataPortabilityCodec.StagedBackupExtraction.Invalid::class.java)
        assertThat((slipRes as DataPortabilityCodec.StagedBackupExtraction.Invalid).code)
            .isEqualTo(RestoreErrorCode.INVALID_FORMAT)
    }

    @Test
    fun copyBoundedToFile_rejectsOversizedStreamsAndDeletesPartialFile() {
        val dest = File(tempFolder.root, "bounded.bin")
        val oversized = ByteArray(1025) { 0x41 }

        val ok = DataPortabilityCodec.copyBoundedToFile(
            input = ByteArrayInputStream(oversized),
            dest = dest,
            maxBytes = 1024L,
        )
        assertThat(ok).isFalse()
        assertThat(dest.exists()).isFalse()

        val exact = ByteArray(1024) { 0x42 }
        val okExact = DataPortabilityCodec.copyBoundedToFile(
            input = ByteArrayInputStream(exact),
            dest = dest,
            maxBytes = 1024L,
        )
        assertThat(okExact).isTrue()
        assertThat(dest.length()).isEqualTo(1024L)
    }

    @Test
    fun buildInPlaceRestoreStatements_skipsSystemTablesAndCopiesMatchingColumns() {
        val mainSchema = linkedMapOf(
            "android_metadata" to listOf("locale"),
            "room_master_table" to listOf("id", "identity_hash"),
            "sqlite_sequence" to listOf("name", "seq"),
            "subjects" to listOf("id", "name", "color_hex"),
            "study_sessions" to listOf("id", "subject_id", "active_duration_ms", "focus_feel"),
            "daily_checkins" to listOf("study_day_key", "energy_level", "sleep_hours_tenths", "note", "updated_at_ms"),
            "custom_sounds" to listOf("id", "title", "file_path", "duration_ms", "created_at_ms"),
            "rest_days" to listOf("study_day_key", "note"),
        )
        // Legacy v1 backup source (missing focus_feel column, daily_checkins, custom_sounds, rest_days)
        val sourceSchema = linkedMapOf(
            "subjects" to listOf("id", "name", "legacy_col"),
            "study_sessions" to listOf("id", "subject_id", "active_duration_ms"),
        )

        val statements = DataPortabilityCodec.buildInPlaceRestoreStatements(
            mainTableColumns = mainSchema,
            sourceTableColumns = sourceSchema,
            attachAlias = "restore_src",
        )

        assertThat(statements).containsExactly(
            "DELETE FROM main.\"subjects\";",
            "INSERT INTO main.\"subjects\" (\"id\", \"name\") SELECT \"id\", \"name\" FROM \"restore_src\".\"subjects\";",
            "DELETE FROM main.\"study_sessions\";",
            "INSERT INTO main.\"study_sessions\" (\"id\", \"subject_id\", \"active_duration_ms\") SELECT \"id\", \"subject_id\", \"active_duration_ms\" FROM \"restore_src\".\"study_sessions\";",
            "DELETE FROM main.\"daily_checkins\";",
            "DELETE FROM main.\"custom_sounds\";",
            "DELETE FROM main.\"rest_days\";",
        ).inOrder()
    }
}
