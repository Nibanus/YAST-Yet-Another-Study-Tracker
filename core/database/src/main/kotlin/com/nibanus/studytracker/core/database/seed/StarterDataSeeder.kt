package com.nibanus.studytracker.core.database.seed

import androidx.room.withTransaction
import com.nibanus.studytracker.core.database.StudyTrackerDatabase
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.entity.SubjectEntity
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import com.nibanus.studytracker.core.model.UuidV7
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Idempotent first-launch seeder populating 3 clean editable starter subjects
 * (*Mathematics*, *Computer Science*, *Literature* on OKLCH color slots 0, 4, 7)
 * ONLY when `subjects` is completely empty and `!hasSeededStarterSubjects`.
 */
@Singleton
class StarterDataSeeder @Inject constructor(
    private val database: StudyTrackerDatabase,
    private val subjectDao: SubjectDao,
    private val userPreferencesRepository: UserPreferencesRepository,
) {
    private val seedMutex = Mutex()

    /**
     * Runs the idempotent seed check.
     *
     * @return `true` if starter subjects were inserted on this call, `false` if already seeded
     * or subjects already exist.
     */
    suspend fun seedIfNeeded(nowUtcMs: Long = System.currentTimeMillis()): Boolean =
        seedMutex.withLock {
            if (userPreferencesRepository.preferences.first().hasSeededStarterSubjects) {
                return@withLock false
            }

            var inserted = false
            database.withTransaction {
                if (subjectDao.countAll() == 0) {
                    subjectDao.upsertAll(buildStarterSubjects(nowUtcMs))
                    inserted = true
                }
            }
            userPreferencesRepository.markStarterSubjectsSeeded()
            inserted
        }

    companion object {
        internal fun buildStarterSubjects(nowUtcMs: Long): List<SubjectEntity> = listOf(
            SubjectEntity(
                id = UuidV7.generate(),
                name = "Mathematics",
                colorSlotIndex = 0,
                colorHex = "#5E8BFF",
                iconKey = "functions",
                sortOrder = 0,
                createdAtMs = nowUtcMs,
                updatedAtMs = nowUtcMs,
            ),
            SubjectEntity(
                id = UuidV7.generate(),
                name = "Computer Science",
                colorSlotIndex = 4,
                colorHex = "#84CC16",
                iconKey = "code",
                sortOrder = 1,
                createdAtMs = nowUtcMs,
                updatedAtMs = nowUtcMs,
            ),
            SubjectEntity(
                id = UuidV7.generate(),
                name = "Literature",
                colorSlotIndex = 7,
                colorHex = "#FB7185",
                iconKey = "menu_book",
                sortOrder = 2,
                createdAtMs = nowUtcMs,
                updatedAtMs = nowUtcMs,
            ),
        )
    }
}
