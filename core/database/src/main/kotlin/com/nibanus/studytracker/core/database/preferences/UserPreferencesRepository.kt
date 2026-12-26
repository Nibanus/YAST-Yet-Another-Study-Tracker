package com.nibanus.studytracker.core.database.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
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
    }

    companion object {
        const val USER_PREFERENCES_FILE_NAME: String = "user_prefs"
    }
}
