package com.nibanus.studytracker.backup

import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.ZoneId
import org.junit.Test

class BackupRotationPlannerTest {

    private fun entry(
        id: String,
        name: String,
        lastModifiedMs: Long,
    ): BackupDocumentEntry = BackupDocumentEntry(
        documentId = id,
        displayName = name,
        lastModifiedMs = lastModifiedMs,
    )

    @Test
    fun planRotation_keepsNewestSevenAndMarksOlderAutoBackupsForDeletion() {
        val entries = (1..10).map { day ->
            val dd = day.toString().padStart(2, '0')
            entry(
                id = "doc-$day",
                name = "yast-auto-202612$dd-0200.motbackup",
                lastModifiedMs = day * 1_000_000L,
            )
        }.shuffled()

        val plan = BackupRotationPlanner.planRotation(entries)

        assertThat(plan.kept).hasSize(7)
        assertThat(plan.toDelete).hasSize(3)
        assertThat(plan.kept.map { it.documentId })
            .containsExactly("doc-10", "doc-9", "doc-8", "doc-7", "doc-6", "doc-5", "doc-4")
            .inOrder()
        assertThat(plan.toDelete.map { it.documentId })
            .containsExactly("doc-3", "doc-2", "doc-1")
            .inOrder()
    }

    @Test
    fun planRotation_ignoresNonAutoBackupUserFilesCompletely() {
        val userFiles = listOf(
            entry("u1", "manual-export-2026.motbackup", 100L),
            entry("u2", "yast-manual-20261201.motbackup", 200L),
            entry("u3", "studytracker.sqlite", 300L),
            entry("u4", "notes.txt", 400L),
            entry("u5", "yast-auto-20261201-0100.zip", 500L),
            entry("u6", "yast-auto-.motbackup", 600L),
            entry("u7", "YAST-AUTO-20261201-0100.motbackup", 700L),
        )
        val autoFiles = (1..8).map { idx ->
            val dd = idx.toString().padStart(2, '0')
            entry(
                id = "auto-$idx",
                name = "yast-auto-202612$dd-0300.motbackup",
                lastModifiedMs = idx * 10_000L,
            )
        }

        val plan = BackupRotationPlanner.planRotation(userFiles + autoFiles)

        assertThat(plan.kept).hasSize(7)
        assertThat(plan.toDelete.map { it.documentId }).containsExactly("auto-1")
        val allTouchedIds = (plan.kept + plan.toDelete).map { it.documentId }
        assertThat(allTouchedIds).containsNoneOf("u1", "u2", "u3", "u4", "u5", "u6", "u7")
    }

    @Test
    fun planRotation_handlesZeroAndUpToSevenManagedFilesGracefully() {
        val emptyPlan = BackupRotationPlanner.planRotation(emptyList())
        assertThat(emptyPlan.kept).isEmpty()
        assertThat(emptyPlan.toDelete).isEmpty()

        val threeFiles = (1..3).map { idx ->
            entry("a$idx", "yast-auto-2026120$idx-1000.motbackup", idx * 1_000L)
        }
        val threePlan = BackupRotationPlanner.planRotation(threeFiles)
        assertThat(threePlan.kept).hasSize(3)
        assertThat(threePlan.toDelete).isEmpty()

        val exactSeven = (1..7).map { idx ->
            entry("b$idx", "yast-auto-2026120$idx-1000.motbackup", idx * 1_000L)
        }
        val sevenPlan = BackupRotationPlanner.planRotation(exactSeven)
        assertThat(sevenPlan.kept).hasSize(7)
        assertThat(sevenPlan.toDelete).isEmpty()
    }

    @Test
    fun planRotation_breaksEqualTimestampTiesByDisplayNameDescending() {
        // Some SAF providers report 0L or identical lastModified timestamps; YYYYMMDD-HHMM ordering must win.
        val entries = (1..9).map { idx ->
            val dd = idx.toString().padStart(2, '0')
            entry(
                id = "same-ts-$idx",
                name = "yast-auto-202612$dd-2315.motbackup",
                lastModifiedMs = 0L,
            )
        }

        val plan = BackupRotationPlanner.planRotation(entries)

        assertThat(plan.kept.map { it.documentId })
            .containsExactly(
                "same-ts-9",
                "same-ts-8",
                "same-ts-7",
                "same-ts-6",
                "same-ts-5",
                "same-ts-4",
                "same-ts-3",
            )
            .inOrder()
        assertThat(plan.toDelete.map { it.documentId })
            .containsExactly("same-ts-2", "same-ts-1")
            .inOrder()
    }

    @Test
    fun isManagedAutoBackupName_toleratesSafAppendedZipSuffixWhileRejectingPlainZip() {
        assertThat(BackupRotationPlanner.isManagedAutoBackupName("yast-auto-20261226-1832.motbackup")).isTrue()
        assertThat(BackupRotationPlanner.isManagedAutoBackupName("yast-auto-20261226-1832.motbackup.zip")).isTrue()
        assertThat(BackupRotationPlanner.isManagedAutoBackupName("yast-auto-20261226-1832.zip")).isFalse()
        assertThat(BackupRotationPlanner.isManagedAutoBackupName("yast-auto-.motbackup.zip")).isFalse()
    }

    @Test
    fun formatAutoBackupFilename_formatsCanonicalTimestamp() {
        val instantMs = Instant.parse("2026-12-26T09:05:30Z").toEpochMilli()
        val formatted = BackupRotationPlanner.formatAutoBackupFilename(
            utcMs = instantMs,
            zoneId = ZoneId.of("UTC"),
        )
        assertThat(formatted).isEqualTo("yast-auto-20261226-0905.motbackup")
        assertThat(BackupRotationPlanner.isManagedAutoBackupName(formatted)).isTrue()
    }

    @Test
    fun schedulerResolveIntervalDays_validatesEnabledAndDisabledStates() {
        assertThat(AutoBackupScheduler.resolveIntervalDays(null, 1)).isNull()
        assertThat(AutoBackupScheduler.resolveIntervalDays("   ", 7)).isNull()
        assertThat(AutoBackupScheduler.resolveIntervalDays("content://tree/1", 0)).isNull()
        assertThat(AutoBackupScheduler.resolveIntervalDays("content://tree/1", -1)).isNull()
        assertThat(AutoBackupScheduler.resolveIntervalDays("content://tree/1", 1)).isEqualTo(1L)
        assertThat(AutoBackupScheduler.resolveIntervalDays("content://tree/1", 7)).isEqualTo(7L)
    }
}
