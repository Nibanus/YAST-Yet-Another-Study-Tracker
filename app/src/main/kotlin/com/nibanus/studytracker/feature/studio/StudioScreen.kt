package com.nibanus.studytracker.feature.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.AlabasterPaperPalette
import com.nibanus.studytracker.core.designsystem.theme.Braun1968DarkPalette
import com.nibanus.studytracker.core.designsystem.theme.KyotoWashiPalette
import com.nibanus.studytracker.core.designsystem.theme.MidnightLibraryPalette
import com.nibanus.studytracker.core.designsystem.theme.NordicFrostDarkPalette
import com.nibanus.studytracker.core.designsystem.theme.ObsidianPureOledPalette
import com.nibanus.studytracker.core.designsystem.theme.ObsidianStudioPalette
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerPalette
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.ui.StarterThemeIds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class StarterThemeOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val themeId: String,
    val oledTrueBlack: Boolean,
    val preferredAppearance: ThemeAppearanceMode,
    val previewPalette: StudyTrackerPalette,
)

private val STARTER_THEME_OPTIONS: List<StarterThemeOption> = listOf(
    StarterThemeOption(
        id = "obsidian_studio",
        title = "Obsidian Studio",
        subtitle = "Smear-free #090A0D 120Hz dark ground",
        themeId = StarterThemeIds.OBSIDIAN_STUDIO,
        oledTrueBlack = false,
        preferredAppearance = ThemeAppearanceMode.DARK,
        previewPalette = ObsidianStudioPalette,
    ),
    StarterThemeOption(
        id = "alabaster_paper",
        title = "Alabaster Paper",
        subtitle = "Warm #F7F6F3 daylight reading paper",
        themeId = StarterThemeIds.ALABASTER_PAPER,
        oledTrueBlack = false,
        preferredAppearance = ThemeAppearanceMode.LIGHT,
        previewPalette = AlabasterPaperPalette,
    ),
    StarterThemeOption(
        id = "pure_oled",
        title = "Pure OLED",
        subtitle = "Pixel-off #000000 canvas with crisp hairlines",
        themeId = StarterThemeIds.OBSIDIAN_STUDIO,
        oledTrueBlack = true,
        preferredAppearance = ThemeAppearanceMode.DARK,
        previewPalette = ObsidianPureOledPalette,
    ),
    StarterThemeOption(
        id = "midnight_library",
        title = "Midnight Library",
        subtitle = "Warm low-blue nocturnal amber studio",
        themeId = StarterThemeIds.MIDNIGHT_LIBRARY,
        oledTrueBlack = false,
        preferredAppearance = ThemeAppearanceMode.DARK,
        previewPalette = MidnightLibraryPalette,
    ),
    StarterThemeOption(
        id = "kyoto_washi",
        title = "Kyoto Washi",
        subtitle = "Botanical daylight paper & deep pine",
        themeId = StarterThemeIds.KYOTO_WASHI,
        oledTrueBlack = false,
        preferredAppearance = ThemeAppearanceMode.LIGHT,
        previewPalette = KyotoWashiPalette,
    ),
    StarterThemeOption(
        id = "braun_1968",
        title = "Braun 1968",
        subtitle = "Industrial Dieter Rams graphite horology",
        themeId = StarterThemeIds.BRAUN_1968,
        oledTrueBlack = false,
        preferredAppearance = ThemeAppearanceMode.DARK,
        previewPalette = Braun1968DarkPalette,
    ),
    StarterThemeOption(
        id = "nordic_frost",
        title = "Nordic Frost",
        subtitle = "Glacier slate with crystalline sky accent",
        themeId = StarterThemeIds.NORDIC_FROST,
        oledTrueBlack = false,
        preferredAppearance = ThemeAppearanceMode.DARK,
        previewPalette = NordicFrostDarkPalette,
    ),
)

private val PHASE1_TIMER_FACES: List<Triple<TimerFaceId, String, String>> = listOf(
    Triple(
        TimerFaceId.SWISS_MINIMALIST,
        "Swiss Minimalist",
        "Oversized optical tabular numerals on generous negative space",
    ),
    Triple(
        TimerFaceId.CHRONOMETER_RING,
        "Chronometer Ring",
        "60-tick precision horology dial with sweeping progress arc",
    ),
    Triple(
        TimerFaceId.CALM_OLED_DIM,
        "Calm OLED Dim",
        "Pure #000000 low-luminance focus display with orbital drift",
    ),
)

@HiltViewModel
class StudioViewModel @Inject constructor(
    private val repository: StudyTrackerRepository,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = repository.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UserPreferences(),
    )

    fun setAppearanceMode(mode: ThemeAppearanceMode) {
        viewModelScope.launch {
            val current = preferences.value
            repository.setAppearanceMode(mode)
            when (mode) {
                ThemeAppearanceMode.DARK -> {
                    if (current.activeThemeId == StarterThemeIds.ALABASTER_PAPER ||
                        current.activeThemeId == StarterThemeIds.KYOTO_WASHI
                    ) {
                        repository.setActiveThemeId(StarterThemeIds.OBSIDIAN_STUDIO)
                    }
                }
                ThemeAppearanceMode.LIGHT -> {
                    if (current.activeThemeId == StarterThemeIds.OBSIDIAN_STUDIO ||
                        current.activeThemeId == StarterThemeIds.MIDNIGHT_LIBRARY
                    ) {
                        repository.setActiveThemeId(StarterThemeIds.ALABASTER_PAPER)
                        repository.setOledTrueBlack(false)
                    }
                }
                ThemeAppearanceMode.SYSTEM -> Unit
            }
        }
    }

    fun applyStarterTheme(
        themeId: String,
        oledTrueBlack: Boolean,
        preferredAppearance: ThemeAppearanceMode,
    ) {
        viewModelScope.launch {
            repository.setActiveThemeId(themeId)
            repository.setOledTrueBlack(oledTrueBlack)
            repository.setAppearanceMode(preferredAppearance)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDynamicColorMode(
                if (enabled) DynamicColorMode.ACCENT_ONLY else DynamicColorMode.OFF,
            )
        }
    }

    fun setReduceTransparency(enabled: Boolean) {
        viewModelScope.launch { repository.setReduceTransparency(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticsEnabled(enabled) }
    }

    fun setActiveTimerFace(faceId: TimerFaceId) {
        viewModelScope.launch { repository.setActiveTimerFace(faceId) }
    }
}

@Composable
fun StudioScreen(
    preferences: UserPreferences,
    bottomContentPadding: Dp,
    onAppearanceModeChange: (ThemeAppearanceMode) -> Unit,
    onApplyStarterTheme: (themeId: String, oledTrueBlack: Boolean, preferredAppearance: ThemeAppearanceMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onReduceTransparencyChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onTimerFaceChange: (TimerFaceId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing
    val haptic = LocalHapticEngine.current

    val appearanceOptions = listOf(
        ThemeAppearanceMode.SYSTEM,
        ThemeAppearanceMode.DARK,
        ThemeAppearanceMode.LIGHT,
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.ground),
        contentPadding = PaddingValues(
            start = spacing.screenHorizontal,
            end = spacing.screenHorizontal,
            top = 12.dp,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "studio_header") {
            Text(
                text = "Studio",
                style = typography.headline,
                color = palette.inkPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
            )
        }

        // 1. Appearance Mode (System | Dark | Light)
        item(key = "studio_appearance") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Appearance",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                SegmentedPillBar(
                    options = appearanceOptions,
                    selectedOption = preferences.appearanceMode,
                    onOptionSelected = onAppearanceModeChange,
                    labelProvider = { mode ->
                        when (mode) {
                            ThemeAppearanceMode.SYSTEM -> "System"
                            ThemeAppearanceMode.DARK -> "Dark"
                            ThemeAppearanceMode.LIGHT -> "Light"
                        }
                    },
                )
            }
        }

        // 2. Starter Theme Preview Toggles (live instant animation!)
        item(key = "studio_starter_themes") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Starter Themes",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    STARTER_THEME_OPTIONS.forEach { option ->
                        val isSelected = preferences.activeThemeId == option.themeId &&
                            preferences.oledTrueBlack == option.oledTrueBlack &&
                            (option.themeId != StarterThemeIds.ALABASTER_PAPER || preferences.appearanceMode != ThemeAppearanceMode.DARK)

                        StarterThemePreviewRow(
                            option = option,
                            isSelected = isSelected,
                            onClick = {
                                haptic.modeDetent()
                                onApplyStarterTheme(
                                    option.themeId,
                                    option.oledTrueBlack,
                                    option.preferredAppearance,
                                )
                            },
                        )
                    }
                }
            }
        }

        // 3. Material You, Transparency & Tactile Haptics
        item(key = "studio_craft_toggles") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Surface & Tactile Craft",
                    style = typography.title,
                    color = palette.inkPrimary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                StudioSwitchRow(
                    title = "Material You Dynamic Color",
                    subtitle = "Blend Android 12+ wallpaper accent into buttons & indicators",
                    checked = preferences.dynamicColorMode != DynamicColorMode.OFF,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onDynamicColorChange(it)
                    },
                )
                HairlineDivider()

                StudioSwitchRow(
                    title = "Reduce Transparency",
                    subtitle = "Disable frosted GPU blur on floating chrome for high contrast",
                    checked = preferences.reduceTransparency,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onReduceTransparencyChange(it)
                    },
                )
                HairlineDivider()

                StudioSwitchRow(
                    title = "Tactile Haptics",
                    subtitle = "Motor-aware LRA clicks, detents, and gesture thresholds",
                    checked = preferences.hapticsEnabled,
                    onCheckedChange = {
                        onHapticsChange(it)
                    },
                )
            }
        }

        // 4. Default Timer Face Selector
        item(key = "studio_timer_faces") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Default Timer Face",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PHASE1_TIMER_FACES.forEach { (faceId, title, subtitle) ->
                        val isSelected = preferences.activeTimerFace == faceId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) palette.accentContainer else palette.raised)
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) palette.accent else palette.hairline,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .tactilePressScale(pressedScale = 0.985f)
                                .clickable(role = Role.RadioButton) {
                                    if (!isSelected) {
                                        haptic.modeDetent()
                                        onTimerFaceChange(faceId)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = typography.sectionLabel,
                                    color = palette.inkPrimary,
                                )
                                Text(
                                    text = subtitle,
                                    style = typography.bodyCompact,
                                    color = palette.inkSecondary,
                                )
                            }

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Full custom Theme Studio token editing, .mottheme.json / MOT1: theme sharing, and Split-Flap / Editorial timer faces arrive in upcoming phases.",
                    style = typography.bodyCompact,
                    color = palette.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun StarterThemePreviewRow(
    option: StarterThemeOption,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) palette.accentContainer else palette.raised)
            .border(
                width = if (isSelected) 1.dp else 0.5.dp,
                color = if (isSelected) palette.accent else palette.hairline,
                shape = RoundedCornerShape(16.dp),
            )
            .tactilePressScale(pressedScale = 0.985f)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Miniature palette preview swatch (ground + accent dot)
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(option.previewPalette.ground)
                .border(1.dp, option.previewPalette.specularTopEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(option.previewPalette.accent),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = option.title,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
            )
            Text(
                text = option.subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Active theme",
                tint = palette.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
            )
            Text(
                text = subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkSecondary,
                uncheckedTrackColor = palette.interactive,
                uncheckedBorderColor = palette.hairline,
            ),
        )
    }
}
