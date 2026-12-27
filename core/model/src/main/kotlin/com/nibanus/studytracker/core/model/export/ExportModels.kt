package com.nibanus.studytracker.core.model.export

import com.nibanus.studytracker.core.model.DDayGoal
import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.RestDay
import com.nibanus.studytracker.core.model.SessionPause
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.Todo
import com.nibanus.studytracker.core.model.habit.Habit
import com.nibanus.studytracker.core.model.habit.HabitLog
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import kotlinx.serialization.Serializable

/**
 * Full open-data JSON export envelope (`schemaVersion = 1`) aligned with
 * `docs/plan/04-analytics-themes.md` §1.7.2.
 */
@Serializable
data class StudyTrackerExportV1(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appName: String = APP_NAME,
    val exportedAtUtcMs: Long,
    val exportedAtIsoUtc: String,
    val dayResetMinutes: Int,
    val dailyTotalGoalSec: Int,
    val pauseMergeGraceSec: Int,
    val subjects: List<Subject>,
    val subTopics: List<SubTopic>,
    val tags: List<Tag>,
    val sessions: List<ExportSessionV1>,
    val todos: List<Todo>,
    val dDayGoals: List<DDayGoal>,
    val restDays: List<RestDay>,
    val customThemes: List<ThemeSpecV1>,
    val dailyCheckIns: List<DailyCheckIn> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val habitLogs: List<HabitLog> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 3
        const val APP_NAME: String = "Yet Another Study Tracker (YAST)"
    }
}

/**
 * Finalized session bundled with its pause intervals and attached tag IDs inside [StudyTrackerExportV1].
 */
@Serializable
data class ExportSessionV1(
    val session: StudySession,
    val pauses: List<SessionPause> = emptyList(),
    val tagIds: List<String> = emptyList(),
)

/**
 * Integrity & provenance manifest stored inside `.motbackup` ZIP archives alongside `studytracker.sqlite`.
 */
@Serializable
data class BackupManifestV1(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val appId: String = APP_ID,
    val appName: String = StudyTrackerExportV1.APP_NAME,
    val schemaVersion: Int = CURRENT_DB_SCHEMA_VERSION,
    val databaseFileName: String = DATABASE_ENTRY_NAME,
    val sha256: String,
    val sessionCount: Int,
    val subjectCount: Int,
    val customThemeCount: Int = 0,
    val exportedAtUtcMs: Long,
) {
    companion object {
        const val CURRENT_FORMAT_VERSION: Int = 1
        const val CURRENT_DB_SCHEMA_VERSION: Int = 3
        const val APP_ID: String = "com.nibanus.studytracker"
        const val DATABASE_ENTRY_NAME: String = "studytracker.sqlite"
        const val LEGACY_DATABASE_ENTRY_NAME: String = "database.sqlite"
        const val MANIFEST_ENTRY_NAME: String = "manifest.json"
    }
}
