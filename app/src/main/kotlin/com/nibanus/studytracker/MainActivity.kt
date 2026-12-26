package com.nibanus.studytracker

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nibanus.studytracker.core.database.preferences.UserPreferencesRepository
import com.nibanus.studytracker.core.designsystem.components.LocalHazeState
import com.nibanus.studytracker.core.designsystem.components.rememberStudyTrackerHazeState
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTheme
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.timer.TimerEngine
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.ui.MainAppShell
import com.nibanus.studytracker.ui.resolveAppTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var studyTrackerRepository: StudyTrackerRepository

    @Inject
    lateinit var timerEngine: TimerEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        setContent {
            val preferences by userPreferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val customThemes by studyTrackerRepository.observeCustomThemes()
                .collectAsStateWithLifecycle(initialValue = emptyList())
            val isSystemDark = isSystemInDarkTheme()
            val resolvedTheme = remember(preferences, isSystemDark, customThemes) {
                resolveAppTheme(
                    preferences = preferences,
                    isSystemDark = isSystemDark,
                    customThemes = customThemes,
                )
            }
            var isFocusModeExpanded by rememberSaveable { mutableStateOf(false) }

            val useDarkSystemBars = resolvedTheme.darkTheme ||
                (isFocusModeExpanded && preferences.activeTimerFace == TimerFaceId.CALM_OLED_DIM)
            DisposableEffect(useDarkSystemBars, isFocusModeExpanded) {
                val barStyle = if (useDarkSystemBars) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                onDispose {}
            }

            StudyTrackerTheme(
                darkTheme = resolvedTheme.darkTheme,
                oledTrueBlack = resolvedTheme.oledTrueBlack,
                dynamicColor = resolvedTheme.dynamicColor,
                reduceTransparency = resolvedTheme.reduceTransparency,
                paletteOverride = resolvedTheme.palette,
                cornerStyle = resolvedTheme.cornerStyle,
                density = resolvedTheme.density,
                typographyPairing = resolvedTheme.typographyPairing,
                blurRadiusDp = resolvedTheme.blurRadiusDp,
                customSubjectPalette = resolvedTheme.customSubjectPalette,
                hapticsEnabled = preferences.hapticsEnabled,
            ) {
                val hazeState = rememberStudyTrackerHazeState(
                    reduceTransparency = resolvedTheme.reduceTransparency,
                )
                CompositionLocalProvider(
                    LocalHazeState provides hazeState,
                ) {
                    MainAppShell(
                        timerEvents = timerEngine.events,
                        onFocusModeExpandedChanged = { isFocusModeExpanded = it },
                    )
                }
            }
        }
        // Compose paints palette.ground once on the root shell; clear the DecorView
        // window background to eliminate a redundant 1080×2400 full-screen fill every frame.
        window.setBackgroundDrawable(null)
    }
}
