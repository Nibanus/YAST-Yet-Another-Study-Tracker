package com.nibanus.studytracker.core.database.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Test

class UserPreferencesRepositoryTest {

    private class InMemoryPreferencesDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        private val mutex = Mutex()
        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
    }

    @Test
    fun freshStore_emitsAllLockedDefaults() = runTest {
        val repo = UserPreferencesRepository(InMemoryPreferencesDataStore())
        val prefs = repo.preferences.first()

        assertThat(prefs.dayResetMinutes).isEqualTo(0)
        assertThat(prefs.activeThemeId).isEqualTo("obsidian_studio")
        assertThat(prefs.oledTrueBlack).isFalse()
        assertThat(prefs.oledDimEnabled).isTrue()
        assertThat(prefs.oledDimTimeoutSec).isEqualTo(60)
        assertThat(prefs.oledDimLuminance).isWithin(1e-5f).of(0.28f)
        assertThat(prefs.oledDimNightAmber).isFalse()
        assertThat(prefs.oledDimHideSeconds).isFalse()
        assertThat(prefs.activeTimerFace).isEqualTo(TimerFaceId.SWISS_MINIMALIST)
        assertThat(prefs.minSessionDiscardSec).isEqualTo(15)
        assertThat(prefs.pauseMergeGraceSec).isEqualTo(15)
        assertThat(prefs.dailyTotalGoalSec).isEqualTo(14_400)
        assertThat(prefs.pomodoroFocusMin).isEqualTo(25)
        assertThat(prefs.pomodoroBreakMin).isEqualTo(5)
        assertThat(prefs.pomodoroAutoOvertime).isTrue()
        assertThat(prefs.countdownDefaultMin).isEqualTo(45)
        assertThat(prefs.hapticsEnabled).isTrue()
        assertThat(prefs.keepScreenOnInFocus).isTrue()
        assertThat(prefs.reduceTransparency).isFalse()
        assertThat(prefs.dynamicColorMode).isEqualTo(DynamicColorMode.OFF)
        assertThat(prefs.appearanceMode).isEqualTo(ThemeAppearanceMode.DARK)
        assertThat(prefs.hasSeededStarterSubjects).isFalse()
        assertThat(prefs.flowtimeBreakDivisor).isEqualTo(5)
        assertThat(prefs.forgivingGraceDaysPerWeek).isEqualTo(1)
        assertThat(prefs.weeklyTargetDays).isEqualTo(6)
        assertThat(prefs.audioCuesEnabled).isTrue()
        assertThat(prefs.warningCueBeforeEndSec).isEqualTo(60)
        assertThat(prefs.selectedAmbientSoundId).isNull()
        assertThat(prefs.ambientVolume).isWithin(1e-5f).of(0.45f)
        assertThat(prefs.wallpaperPath).isNull()
        assertThat(prefs.wallpaperScrimAlpha).isWithin(1e-5f).of(0.65f)
        assertThat(prefs.autoBackupTreeUri).isNull()
        assertThat(prefs.autoBackupFrequencyDays).isEqualTo(0)
        assertThat(prefs.lastAutoBackupUtcMs).isEqualTo(0L)
        assertThat(prefs.lastStudiedSubjectId).isNull()
        assertThat(prefs.calendarIcalFeedUrl).isNull()
    }

    @Test
    fun typedSetters_persistAndEmitUpdatedValues() = runTest {
        val repo = UserPreferencesRepository(InMemoryPreferencesDataStore())

        repo.setDayResetMinutes(240)
        repo.setActiveThemeId("midnight_library")
        repo.setOledTrueBlack(true)
        repo.setOledDimEnabled(false)
        repo.setOledDimTimeoutSec(90)
        repo.setOledDimLuminance(0.35f)
        repo.setOledDimNightAmber(true)
        repo.setOledDimHideSeconds(true)
        repo.setActiveTimerFace(TimerFaceId.CHRONOMETER_RING)
        repo.setMinSessionDiscardSec(30)
        repo.setPauseMergeGraceSec(20)
        repo.setDailyTotalGoalSec(21_600)
        repo.setPomodoroFocusMin(50)
        repo.setPomodoroBreakMin(10)
        repo.setPomodoroAutoOvertime(false)
        repo.setCountdownDefaultMin(60)
        repo.setHapticsEnabled(false)
        repo.setKeepScreenOnInFocus(false)
        repo.setReduceTransparency(true)
        repo.setDynamicColorMode(DynamicColorMode.ACCENT_ONLY)
        repo.setAppearanceMode(ThemeAppearanceMode.SYSTEM)
        repo.markStarterSubjectsSeeded()
        repo.setFlowtimeBreakDivisor(4)
        repo.setForgivingGraceDaysPerWeek(2)
        repo.setWeeklyTargetDays(5)
        repo.setAudioCuesEnabled(false)
        repo.setWarningCueBeforeEndSec(30)
        repo.setSelectedAmbientSoundId("builtin_rain")
        repo.setAmbientVolume(0.75f)
        repo.setWallpaperPath("/files/wallpaper.jpg")
        repo.setWallpaperScrimAlpha(0.80f)
        repo.setAutoBackupTreeUri("content://com.android.externalstorage.documents/tree/primary%3ABackups")
        repo.setAutoBackupFrequencyDays(7)
        repo.setLastAutoBackupUtcMs(1_798_282_800_000L)
        repo.setLastStudiedSubjectId("subj_math")
        repo.setCalendarIcalFeedUrl("  https://calendar.google.com/calendar/ical/test/basic.ics  ")

        val updated = repo.preferences.first()
        assertThat(updated.dayResetMinutes).isEqualTo(240)
        assertThat(updated.activeThemeId).isEqualTo("midnight_library")
        assertThat(updated.oledTrueBlack).isTrue()
        assertThat(updated.oledDimEnabled).isFalse()
        assertThat(updated.oledDimTimeoutSec).isEqualTo(90)
        assertThat(updated.oledDimLuminance).isWithin(1e-5f).of(0.35f)
        assertThat(updated.oledDimNightAmber).isTrue()
        assertThat(updated.oledDimHideSeconds).isTrue()
        assertThat(updated.activeTimerFace).isEqualTo(TimerFaceId.CHRONOMETER_RING)
        assertThat(updated.minSessionDiscardSec).isEqualTo(30)
        assertThat(updated.pauseMergeGraceSec).isEqualTo(20)
        assertThat(updated.dailyTotalGoalSec).isEqualTo(21_600)
        assertThat(updated.pomodoroFocusMin).isEqualTo(50)
        assertThat(updated.pomodoroBreakMin).isEqualTo(10)
        assertThat(updated.pomodoroAutoOvertime).isFalse()
        assertThat(updated.countdownDefaultMin).isEqualTo(60)
        assertThat(updated.hapticsEnabled).isFalse()
        assertThat(updated.keepScreenOnInFocus).isFalse()
        assertThat(updated.reduceTransparency).isTrue()
        assertThat(updated.dynamicColorMode).isEqualTo(DynamicColorMode.ACCENT_ONLY)
        assertThat(updated.appearanceMode).isEqualTo(ThemeAppearanceMode.SYSTEM)
        assertThat(updated.hasSeededStarterSubjects).isTrue()
        assertThat(updated.flowtimeBreakDivisor).isEqualTo(4)
        assertThat(updated.forgivingGraceDaysPerWeek).isEqualTo(2)
        assertThat(updated.weeklyTargetDays).isEqualTo(5)
        assertThat(updated.audioCuesEnabled).isFalse()
        assertThat(updated.warningCueBeforeEndSec).isEqualTo(30)
        assertThat(updated.selectedAmbientSoundId).isEqualTo("builtin_rain")
        assertThat(updated.ambientVolume).isWithin(1e-5f).of(0.75f)
        assertThat(updated.wallpaperPath).isEqualTo("/files/wallpaper.jpg")
        assertThat(updated.wallpaperScrimAlpha).isWithin(1e-5f).of(0.80f)
        assertThat(updated.autoBackupTreeUri).isEqualTo("content://com.android.externalstorage.documents/tree/primary%3ABackups")
        assertThat(updated.autoBackupFrequencyDays).isEqualTo(7)
        assertThat(updated.lastAutoBackupUtcMs).isEqualTo(1_798_282_800_000L)
        assertThat(updated.lastStudiedSubjectId).isEqualTo("subj_math")
        assertThat(updated.calendarIcalFeedUrl)
            .isEqualTo("https://calendar.google.com/calendar/ical/test/basic.ics")

        // Verify bounds clamping and nullable key removal
        repo.setFlowtimeBreakDivisor(99)
        repo.setForgivingGraceDaysPerWeek(10)
        repo.setWeeklyTargetDays(0)
        repo.setSelectedAmbientSoundId(null)
        repo.setWallpaperPath("   ")
        repo.setAutoBackupTreeUri(null)
        repo.setLastStudiedSubjectId(null)
        repo.setCalendarIcalFeedUrl("   ")

        val cleared = repo.preferences.first()
        assertThat(cleared.flowtimeBreakDivisor).isEqualTo(6)
        assertThat(cleared.forgivingGraceDaysPerWeek).isEqualTo(2)
        assertThat(cleared.weeklyTargetDays).isEqualTo(1)
        assertThat(cleared.selectedAmbientSoundId).isNull()
        assertThat(cleared.wallpaperPath).isNull()
        assertThat(cleared.autoBackupTreeUri).isNull()
        assertThat(cleared.lastStudiedSubjectId).isNull()
        assertThat(cleared.calendarIcalFeedUrl).isNull()
    }

    @Test
    fun ioExceptionOnRead_fallsBackGracefullyToLockedDefaults() = runTest {
        val failingStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("simulated disk read error") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                emptyPreferences()
        }

        val repo = UserPreferencesRepository(failingStore)
        val prefs = repo.preferences.first()
        assertThat(prefs.dayResetMinutes).isEqualTo(0)
        assertThat(prefs.activeThemeId).isEqualTo("obsidian_studio")
    }

    @Test
    fun invalidDayResetMinutes_throwsIllegalArgument() = runTest {
        val repo = UserPreferencesRepository(InMemoryPreferencesDataStore())
        var threw = false
        try {
            repo.setDayResetMinutes(420)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertThat(threw).isTrue()
    }
}
