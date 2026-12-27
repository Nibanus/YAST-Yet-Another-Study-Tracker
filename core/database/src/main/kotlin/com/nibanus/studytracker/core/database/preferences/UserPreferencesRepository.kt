package com.nibanus.studytracker.core.database.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Type-safe DataStore Preferences repository exposing reactive [UserPreferences]
 * and atomic typed setters.
 */
@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toUserPreferences() }

    suspend fun setDayResetMinutes(minutes: Int) {
        StudyDayKey.requireValidDayResetMinutes(minutes)
        dataStore.edit { it[Keys.DAY_RESET_MINUTES] = minutes }
    }

    suspend fun setActiveThemeId(themeId: String) {
        require(themeId.isNotBlank()) { "activeThemeId must not be blank" }
        dataStore.edit { it[Keys.ACTIVE_THEME_ID] = themeId }
    }

    suspend fun setOledTrueBlack(enabled: Boolean) {
        dataStore.edit { it[Keys.OLED_TRUE_BLACK] = enabled }
    }

    suspend fun setOledDimEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.OLED_DIM_ENABLED] = enabled }
    }

    suspend fun setOledDimTimeoutSec(seconds: Int) {
        dataStore.edit { it[Keys.OLED_DIM_TIMEOUT_SEC] = seconds.coerceIn(15, 600) }
    }

    suspend fun setOledDimLuminance(luminance: Float) {
        dataStore.edit { it[Keys.OLED_DIM_LUMINANCE] = luminance.coerceIn(0.15f, 0.60f) }
    }

    suspend fun setOledDimNightAmber(enabled: Boolean) {
        dataStore.edit { it[Keys.OLED_DIM_NIGHT_AMBER] = enabled }
    }

    suspend fun setOledDimHideSeconds(hide: Boolean) {
        dataStore.edit { it[Keys.OLED_DIM_HIDE_SECONDS] = hide }
    }

    suspend fun setActiveTimerFace(faceId: TimerFaceId) {
        dataStore.edit { it[Keys.ACTIVE_TIMER_FACE] = faceId.name }
    }

    suspend fun setMinSessionDiscardSec(seconds: Int) {
        dataStore.edit { it[Keys.MIN_SESSION_DISCARD_SEC] = seconds.coerceIn(0, 300) }
    }

    suspend fun setPauseMergeGraceSec(seconds: Int) {
        dataStore.edit { it[Keys.PAUSE_MERGE_GRACE_SEC] = seconds.coerceIn(0, 120) }
    }

    suspend fun setDailyTotalGoalSec(seconds: Int) {
        dataStore.edit { it[Keys.DAILY_TOTAL_GOAL_SEC] = seconds.coerceAtLeast(0) }
    }

    suspend fun setPomodoroFocusMin(minutes: Int) {
        dataStore.edit { it[Keys.POMODORO_FOCUS_MIN] = minutes.coerceIn(1, 180) }
    }

    suspend fun setPomodoroBreakMin(minutes: Int) {
        dataStore.edit { it[Keys.POMODORO_BREAK_MIN] = minutes.coerceIn(1, 60) }
    }

    suspend fun setPomodoroAutoOvertime(enabled: Boolean) {
        dataStore.edit { it[Keys.POMODORO_AUTO_OVERTIME] = enabled }
    }

    suspend fun setCountdownDefaultMin(minutes: Int) {
        dataStore.edit { it[Keys.COUNTDOWN_DEFAULT_MIN] = minutes.coerceIn(1, 480) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setKeepScreenOnInFocus(enabled: Boolean) {
        dataStore.edit { it[Keys.KEEP_SCREEN_ON_IN_FOCUS] = enabled }
    }

    suspend fun setReduceTransparency(enabled: Boolean) {
        dataStore.edit { it[Keys.REDUCE_TRANSPARENCY] = enabled }
    }

    suspend fun setDynamicColorMode(mode: DynamicColorMode) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR_MODE] = mode.name }
    }

    suspend fun setAppearanceMode(mode: ThemeAppearanceMode) {
        dataStore.edit { it[Keys.APPEARANCE_MODE] = mode.name }
    }

    suspend fun markStarterSubjectsSeeded() {
        dataStore.edit { it[Keys.HAS_SEEDED_STARTER_SUBJECTS] = true }
    }

    suspend fun setFlowtimeBreakDivisor(divisor: Int) {
        val clamped = divisor.coerceIn(
            TimerDefaults.MIN_FLOWTIME_BREAK_DIVISOR,
            TimerDefaults.MAX_FLOWTIME_BREAK_DIVISOR,
        )
        dataStore.edit { it[Keys.FLOWTIME_BREAK_DIVISOR] = clamped }
    }

    suspend fun setForgivingGraceDaysPerWeek(days: Int) {
        val clamped = days.coerceIn(
            TimerDefaults.MIN_FORGIVING_GRACE_DAYS_PER_WEEK,
            TimerDefaults.MAX_FORGIVING_GRACE_DAYS_PER_WEEK,
        )
        dataStore.edit { it[Keys.FORGIVING_GRACE_DAYS_PER_WEEK] = clamped }
    }

    suspend fun setWeeklyTargetDays(days: Int) {
        val clamped = days.coerceIn(
            TimerDefaults.MIN_WEEKLY_TARGET_DAYS,
            TimerDefaults.MAX_WEEKLY_TARGET_DAYS,
        )
        dataStore.edit { it[Keys.WEEKLY_TARGET_DAYS] = clamped }
    }

    suspend fun setAudioCuesEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUDIO_CUES_ENABLED] = enabled }
    }

    suspend fun setWarningCueBeforeEndSec(seconds: Int) {
        dataStore.edit { it[Keys.WARNING_CUE_BEFORE_END_SEC] = seconds.coerceIn(0, 600) }
    }

    suspend fun setSelectedAmbientSoundId(soundId: String?) {
        val cleaned = soundId?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleaned == null) {
                prefs.remove(Keys.SELECTED_AMBIENT_SOUND_ID)
            } else {
                prefs[Keys.SELECTED_AMBIENT_SOUND_ID] = cleaned
            }
        }
    }

    suspend fun setAmbientVolume(volume: Float) {
        dataStore.edit { it[Keys.AMBIENT_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setWallpaperPath(path: String?) {
        val cleaned = path?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleaned == null) {
                prefs.remove(Keys.WALLPAPER_PATH)
            } else {
                prefs[Keys.WALLPAPER_PATH] = cleaned
            }
        }
    }

    suspend fun setWallpaperScrimAlpha(alpha: Float) {
        dataStore.edit { it[Keys.WALLPAPER_SCRIM_ALPHA] = alpha.coerceIn(0f, 0.95f) }
    }

    suspend fun setAutoBackupTreeUri(treeUri: String?) {
        val cleaned = treeUri?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleaned == null) {
                prefs.remove(Keys.AUTO_BACKUP_TREE_URI)
            } else {
                prefs[Keys.AUTO_BACKUP_TREE_URI] = cleaned
            }
        }
    }

    suspend fun setAutoBackupFrequencyDays(days: Int) {
        val normalized = when {
            days <= 0 -> 0
            days == 1 -> 1
            days == 7 -> 7
            else -> days
        }
        dataStore.edit { it[Keys.AUTO_BACKUP_FREQUENCY_DAYS] = normalized }
    }

    suspend fun setLastAutoBackupUtcMs(utcMs: Long) {
        dataStore.edit { it[Keys.LAST_AUTO_BACKUP_UTC_MS] = utcMs.coerceAtLeast(0L) }
    }

    suspend fun setLastStudiedSubjectId(subjectId: String?) {
        val cleaned = subjectId?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleaned == null) {
                prefs.remove(Keys.LAST_STUDIED_SUBJECT_ID)
            } else {
                prefs[Keys.LAST_STUDIED_SUBJECT_ID] = cleaned
            }
        }
    }

    suspend fun setCalendarIcalFeedUrl(url: String?) {
        val cleaned = url?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleaned == null) {
                prefs.remove(Keys.CALENDAR_ICAL_FEED_URL)
            } else {
                prefs[Keys.CALENDAR_ICAL_FEED_URL] = cleaned
            }
        }
    }

    private fun Preferences.toUserPreferences(): UserPreferences = UserPreferences(
        dayResetMinutes = (this[Keys.DAY_RESET_MINUTES] ?: TimerDefaults.DEFAULT_DAY_RESET_MINUTES)
            .coerceIn(TimerDefaults.MIN_DAY_RESET_MINUTES, TimerDefaults.MAX_DAY_RESET_MINUTES),
        activeThemeId = this[Keys.ACTIVE_THEME_ID] ?: TimerDefaults.DEFAULT_ACTIVE_THEME_ID,
        oledTrueBlack = this[Keys.OLED_TRUE_BLACK] ?: false,
        oledDimEnabled = this[Keys.OLED_DIM_ENABLED] ?: true,
        oledDimTimeoutSec = this[Keys.OLED_DIM_TIMEOUT_SEC] ?: TimerDefaults.OLED_DIM_TIMEOUT_SEC,
        oledDimLuminance = this[Keys.OLED_DIM_LUMINANCE] ?: TimerDefaults.OLED_DIM_LUMINANCE,
        oledDimNightAmber = this[Keys.OLED_DIM_NIGHT_AMBER] ?: false,
        oledDimHideSeconds = this[Keys.OLED_DIM_HIDE_SECONDS] ?: false,
        activeTimerFace = parseEnum(this[Keys.ACTIVE_TIMER_FACE], TimerFaceId.SWISS_MINIMALIST),
        minSessionDiscardSec = this[Keys.MIN_SESSION_DISCARD_SEC] ?: TimerDefaults.MIN_SESSION_DISCARD_SEC,
        pauseMergeGraceSec = this[Keys.PAUSE_MERGE_GRACE_SEC] ?: TimerDefaults.PAUSE_MERGE_GRACE_SEC,
        dailyTotalGoalSec = this[Keys.DAILY_TOTAL_GOAL_SEC] ?: TimerDefaults.DEFAULT_DAILY_GOAL_SEC,
        pomodoroFocusMin = this[Keys.POMODORO_FOCUS_MIN] ?: TimerDefaults.DEFAULT_POMODORO_FOCUS_MIN,
        pomodoroBreakMin = this[Keys.POMODORO_BREAK_MIN] ?: TimerDefaults.DEFAULT_POMODORO_BREAK_MIN,
        pomodoroAutoOvertime = this[Keys.POMODORO_AUTO_OVERTIME] ?: TimerDefaults.DEFAULT_POMODORO_AUTO_OVERTIME,
        countdownDefaultMin = this[Keys.COUNTDOWN_DEFAULT_MIN] ?: TimerDefaults.DEFAULT_COUNTDOWN_MIN,
        hapticsEnabled = this[Keys.HAPTICS_ENABLED] ?: true,
        keepScreenOnInFocus = this[Keys.KEEP_SCREEN_ON_IN_FOCUS] ?: true,
        reduceTransparency = this[Keys.REDUCE_TRANSPARENCY] ?: false,
        dynamicColorMode = parseEnum(this[Keys.DYNAMIC_COLOR_MODE], DynamicColorMode.OFF),
        appearanceMode = parseEnum(this[Keys.APPEARANCE_MODE], ThemeAppearanceMode.DARK),
        hasSeededStarterSubjects = this[Keys.HAS_SEEDED_STARTER_SUBJECTS] ?: false,
        flowtimeBreakDivisor = (this[Keys.FLOWTIME_BREAK_DIVISOR] ?: TimerDefaults.DEFAULT_FLOWTIME_BREAK_DIVISOR)
            .coerceIn(TimerDefaults.MIN_FLOWTIME_BREAK_DIVISOR, TimerDefaults.MAX_FLOWTIME_BREAK_DIVISOR),
        forgivingGraceDaysPerWeek = (this[Keys.FORGIVING_GRACE_DAYS_PER_WEEK] ?: TimerDefaults.DEFAULT_FORGIVING_GRACE_DAYS_PER_WEEK)
            .coerceIn(TimerDefaults.MIN_FORGIVING_GRACE_DAYS_PER_WEEK, TimerDefaults.MAX_FORGIVING_GRACE_DAYS_PER_WEEK),
        weeklyTargetDays = (this[Keys.WEEKLY_TARGET_DAYS] ?: TimerDefaults.DEFAULT_WEEKLY_TARGET_DAYS)
            .coerceIn(TimerDefaults.MIN_WEEKLY_TARGET_DAYS, TimerDefaults.MAX_WEEKLY_TARGET_DAYS),
        audioCuesEnabled = this[Keys.AUDIO_CUES_ENABLED] ?: true,
        warningCueBeforeEndSec = (this[Keys.WARNING_CUE_BEFORE_END_SEC] ?: TimerDefaults.DEFAULT_WARNING_CUE_BEFORE_END_SEC)
            .coerceIn(0, 600),
        selectedAmbientSoundId = this[Keys.SELECTED_AMBIENT_SOUND_ID],
        ambientVolume = (this[Keys.AMBIENT_VOLUME] ?: TimerDefaults.DEFAULT_AMBIENT_VOLUME)
            .coerceIn(0f, 1f),
        wallpaperPath = this[Keys.WALLPAPER_PATH],
        wallpaperScrimAlpha = (this[Keys.WALLPAPER_SCRIM_ALPHA] ?: TimerDefaults.DEFAULT_WALLPAPER_SCRIM_ALPHA)
            .coerceIn(0f, 0.95f),
        autoBackupTreeUri = this[Keys.AUTO_BACKUP_TREE_URI],
        autoBackupFrequencyDays = (this[Keys.AUTO_BACKUP_FREQUENCY_DAYS] ?: 0).coerceAtLeast(0),
        lastAutoBackupUtcMs = (this[Keys.LAST_AUTO_BACKUP_UTC_MS] ?: 0L).coerceAtLeast(0L),
        lastStudiedSubjectId = this[Keys.LAST_STUDIED_SUBJECT_ID],
        calendarIcalFeedUrl = this[Keys.CALENDAR_ICAL_FEED_URL],
    )

    private inline fun <reified E : Enum<E>> parseEnum(raw: String?, fallback: E): E =
        if (raw == null) fallback else runCatching { enumValueOf<E>(raw) }.getOrDefault(fallback)

    private object Keys {
        val DAY_RESET_MINUTES = intPreferencesKey("day_reset_minutes")
        val ACTIVE_THEME_ID = stringPreferencesKey("active_theme_id")
        val OLED_TRUE_BLACK = booleanPreferencesKey("oled_true_black")
        val OLED_DIM_ENABLED = booleanPreferencesKey("oled_dim_enabled")
        val OLED_DIM_TIMEOUT_SEC = intPreferencesKey("oled_dim_timeout_sec")
        val OLED_DIM_LUMINANCE = floatPreferencesKey("oled_dim_luminance")
        val OLED_DIM_NIGHT_AMBER = booleanPreferencesKey("oled_dim_night_amber")
        val OLED_DIM_HIDE_SECONDS = booleanPreferencesKey("oled_dim_hide_seconds")
        val ACTIVE_TIMER_FACE = stringPreferencesKey("active_timer_face")
        val MIN_SESSION_DISCARD_SEC = intPreferencesKey("min_session_discard_sec")
        val PAUSE_MERGE_GRACE_SEC = intPreferencesKey("pause_merge_grace_sec")
        val DAILY_TOTAL_GOAL_SEC = intPreferencesKey("daily_total_goal_sec")
        val POMODORO_FOCUS_MIN = intPreferencesKey("pomodoro_focus_min")
        val POMODORO_BREAK_MIN = intPreferencesKey("pomodoro_break_min")
        val POMODORO_AUTO_OVERTIME = booleanPreferencesKey("pomodoro_auto_overtime")
        val COUNTDOWN_DEFAULT_MIN = intPreferencesKey("countdown_default_min")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val KEEP_SCREEN_ON_IN_FOCUS = booleanPreferencesKey("keep_screen_on_in_focus")
        val REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency")
        val DYNAMIC_COLOR_MODE = stringPreferencesKey("dynamic_color_mode")
        val APPEARANCE_MODE = stringPreferencesKey("appearance_mode")
        val HAS_SEEDED_STARTER_SUBJECTS = booleanPreferencesKey("has_seeded_starter_subjects")
        val FLOWTIME_BREAK_DIVISOR = intPreferencesKey("flowtime_break_divisor")
        val FORGIVING_GRACE_DAYS_PER_WEEK = intPreferencesKey("forgiving_grace_days_per_week")
        val WEEKLY_TARGET_DAYS = intPreferencesKey("weekly_target_days")
        val AUDIO_CUES_ENABLED = booleanPreferencesKey("audio_cues_enabled")
        val WARNING_CUE_BEFORE_END_SEC = intPreferencesKey("warning_cue_before_end_sec")
        val SELECTED_AMBIENT_SOUND_ID = stringPreferencesKey("selected_ambient_sound_id")
        val AMBIENT_VOLUME = floatPreferencesKey("ambient_volume")
        val WALLPAPER_PATH = stringPreferencesKey("wallpaper_path")
        val WALLPAPER_SCRIM_ALPHA = floatPreferencesKey("wallpaper_scrim_alpha")
        val AUTO_BACKUP_TREE_URI = stringPreferencesKey("auto_backup_tree_uri")
        val AUTO_BACKUP_FREQUENCY_DAYS = intPreferencesKey("auto_backup_frequency_days")
        val LAST_AUTO_BACKUP_UTC_MS = longPreferencesKey("last_auto_backup_utc_ms")
        val LAST_STUDIED_SUBJECT_ID = stringPreferencesKey("last_studied_subject_id")
        val CALENDAR_ICAL_FEED_URL = stringPreferencesKey("calendar_ical_feed_url")
    }

    companion object {
        const val USER_PREFERENCES_FILE_NAME: String = "user_prefs"
    }
}
