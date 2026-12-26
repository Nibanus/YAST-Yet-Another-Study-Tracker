package com.nibanus.studytracker

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTheme
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            StudyTrackerTheme(darkTheme = true) {
                StudyTrackerShell()
            }
        }
    }
}

@Composable
private fun StudyTrackerShell() {
    val colors = StudyTrackerThemeTokens.colors
    val typography = StudyTrackerThemeTokens.typography

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceGround)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Nibanus's Study Tracker",
            style = typography.headlineScreen,
            color = colors.inkPrimary,
        )
        Text(
            text = "00:00:00",
            style = typography.timerFocusHero,
            color = colors.inkPrimary,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0D)
@Composable
private fun StudyTrackerShellPreview() {
    StudyTrackerTheme(darkTheme = true) {
        StudyTrackerShell()
    }
}
