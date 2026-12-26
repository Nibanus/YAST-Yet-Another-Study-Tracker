package com.nibanus.studytracker.data

import com.nibanus.studytracker.core.database.dao.RollupDao
import com.nibanus.studytracker.core.database.dao.StudySessionDao
import com.nibanus.studytracker.core.database.dao.SubjectDao
import com.nibanus.studytracker.core.database.mapper.toEntity
import com.nibanus.studytracker.core.database.mapper.toModel
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Clean application-layer repository unifying reactive Room DAOs and typed DataStore preferences.
 * Allows ViewModels to stay 100% pure-JVM testable while reading directly from Room in production.
 */
interface StudyTrackerRepository {
    val preferences: Flow<UserPreferences>

    fun observeActiveSubjects(): Flow<List<Subject>>
    fun observeAllSubjects(): Flow<List<Subject>>
    fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>>
    fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>>

    suspend fun upsertSubject(subject: Subject)
    suspend fun nextSubjectSortOrder(): Int

    suspend fun setDayResetMinutes(minutes: Int)
    suspend fun setActiveThemeId(themeId: String)
    suspend fun setOledTrueBlack(enabled: Boolean)
    suspend fun setOledDimEnabled(enabled: Boolean)
    suspend fun setOledDimTimeoutSec(seconds: Int)
    suspend fun setOledDimLuminance(luminance: Float)
    suspend fun setOledDimNightAmber(enabled: Boolean)
    suspend fun setOledDimHideSeconds(hide: Boolean)
    suspend fun setActiveTimerFace(faceId: TimerFaceId)
    suspend fun setPomodoroFocusMin(minutes: Int)
    suspend fun setPomodoroBreakMin(minutes: Int)
    suspend fun setPomodoroAutoOvertime(enabled: Boolean)
    suspend fun setCountdownDefaultMin(minutes: Int)
    suspend fun setDailyTotalGoalSec(seconds: Int)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setKeepScreenOnInFocus(enabled: Boolean)
    suspend fun setReduceTransparency(enabled: Boolean)
    suspend fun setDynamicColorMode(mode: DynamicColorMode)
    suspend fun setAppearanceMode(mode: ThemeAppearanceMode)
}

@Singleton
class RoomStudyTrackerRepository @Inject constructor(
    private val subjectDao: SubjectDao,
    private val rollupDao: RollupDao,
    private val studySessionDao: StudySessionDao,
    private val userPreferencesRepository: UserPreferencesRepository,
) : StudyTrackerRepository {

    override val preferences: Flow<UserPreferences>
        get() = userPreferencesRepository.preferences

    override fun observeActiveSubjects(): Flow<List<Subject>> =
        subjectDao.observeActiveSubjects().map { list -> list.map { it.toModel() } }

    override fun observeAllSubjects(): Flow<List<Subject>> =
        subjectDao.observeAllSubjects().map { list -> list.map { it.toModel() } }

    override fun observeDailyRollupsForDay(dayKey: StudyDayKey): Flow<List<DailySubjectRollup>> =
        rollupDao.observeDailyRollupsForDay(dayKey.value).map { list -> list.map { it.toModel() } }

    override fun observeSessionsForDay(dayKey: StudyDayKey): Flow<List<StudySession>> =
        studySessionDao.observeSessionsForDay(dayKey.value).map { list -> list.map { it.toModel() } }

    override suspend fun upsertSubject(subject: Subject) {
        subjectDao.upsert(subject.toEntity())
    }

    override suspend fun nextSubjectSortOrder(): Int {
        val current = subjectDao.getActiveSubjects()
        return (current.maxOfOrNull { it.sortOrder } ?: -1) + 1
    }

    override suspend fun setDayResetMinutes(minutes: Int) =
        userPreferencesRepository.setDayResetMinutes(minutes)

    override suspend fun setActiveThemeId(themeId: String) =
        userPreferencesRepository.setActiveThemeId(themeId)

    override suspend fun setOledTrueBlack(enabled: Boolean) =
        userPreferencesRepository.setOledTrueBlack(enabled)

    override suspend fun setOledDimEnabled(enabled: Boolean) =
        userPreferencesRepository.setOledDimEnabled(enabled)

    override suspend fun setOledDimTimeoutSec(seconds: Int) =
        userPreferencesRepository.setOledDimTimeoutSec(seconds)

    override suspend fun setOledDimLuminance(luminance: Float) =
        userPreferencesRepository.setOledDimLuminance(luminance)

    override suspend fun setOledDimNightAmber(enabled: Boolean) =
        userPreferencesRepository.setOledDimNightAmber(enabled)

    override suspend fun setOledDimHideSeconds(hide: Boolean) =
        userPreferencesRepository.setOledDimHideSeconds(hide)

    override suspend fun setActiveTimerFace(faceId: TimerFaceId) =
        userPreferencesRepository.setActiveTimerFace(faceId)

    override suspend fun setPomodoroFocusMin(minutes: Int) =
        userPreferencesRepository.setPomodoroFocusMin(minutes)

    override suspend fun setPomodoroBreakMin(minutes: Int) =
        userPreferencesRepository.setPomodoroBreakMin(minutes)

    override suspend fun setPomodoroAutoOvertime(enabled: Boolean) =
        userPreferencesRepository.setPomodoroAutoOvertime(enabled)

    override suspend fun setCountdownDefaultMin(minutes: Int) =
        userPreferencesRepository.setCountdownDefaultMin(minutes)

    override suspend fun setDailyTotalGoalSec(seconds: Int) =
        userPreferencesRepository.setDailyTotalGoalSec(seconds)

    override suspend fun setHapticsEnabled(enabled: Boolean) =
        userPreferencesRepository.setHapticsEnabled(enabled)

    override suspend fun setKeepScreenOnInFocus(enabled: Boolean) =
        userPreferencesRepository.setKeepScreenOnInFocus(enabled)

    override suspend fun setReduceTransparency(enabled: Boolean) =
        userPreferencesRepository.setReduceTransparency(enabled)

    override suspend fun setDynamicColorMode(mode: DynamicColorMode) =
        userPreferencesRepository.setDynamicColorMode(mode)

    override suspend fun setAppearanceMode(mode: ThemeAppearanceMode) =
        userPreferencesRepository.setAppearanceMode(mode)
}
