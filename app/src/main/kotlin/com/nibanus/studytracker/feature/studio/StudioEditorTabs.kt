package com.nibanus.studytracker.feature.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.ConicalActivityRing
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.ThemeContrastAudit
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing
import kotlin.math.roundToInt

/**
 * Calm 3-segment Studio editor taxonomy (`Themes | Style | Clock`), replacing the cramped
 * 5-tab horizontally scrolling bar with luxury progressive disclosure.
 */
enum class StudioEditorTab(val label: String) {
    THEMES("Themes"),
    STYLE("Style"),
    CLOCK("Clock"),
}

/**
 * Non-scrolling 3-segment [SegmentedPillBar] (`Themes | Style | Clock`) pinned calmly between
 * the live preview stage and the scrollable editor list.
 */
@Composable
fun StudioEditorTabBar(
    selectedTab: StudioEditorTab,
    onSelectTab: (StudioEditorTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = StudyTrackerThemeTokens.spacing
    val horizontalMargin = spacing.screenHorizontal.coerceAtLeast(22.dp)

    SegmentedPillBar(
        options = StudioEditorTab.entries,
        selectedOption = selectedTab,
        onOptionSelected = onSelectTab,
        labelProvider = { it.label },
        modifier = modifier.padding(horizontal = horizontalMargin),
    )
}

// =============================================================================
// TAB 1: THEMES (6 Curated Starter Themes + Saved Custom + Share/Import Row)
// =============================================================================

fun LazyListScope.themesEditorItems(
    starterThemes: List<ThemeSpecV1>,
    customThemes: List<ThemeSpecV1>,
    draftSpec: ThemeSpecV1,
    lastImportResult: ThemeImportResult?,
    onSelectStarterTheme: (ThemeSpecV1) -> Unit,
    onSelectCustomTheme: (ThemeSpecV1) -> Unit,
    onRequestDeleteCustomTheme: (ThemeSpecV1) -> Unit,
    onOpenShareImportSheet: () -> Unit,
    onDismissImportFeedback: () -> Unit,
) {
    // 1. Calm sentence-case section title
    item(key = "themes_starter_header") {
        StudioSectionTitle(text = "Themes")
    }

    // 2. Generous 2-column gallery of all 6 Curated Starter Themes (virtualized rows)
    val starterRows = starterThemes.chunked(2)
    items(
        items = starterRows,
        key = { pair -> "themes_starter_row_${pair.first().id}" },
    ) { pair ->
        val haptic = LocalHapticEngine.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            pair.forEach { starter ->
                val isSelected = draftSpec.id == starter.id
                StarterThemeSwatchCard(
                    spec = starter,
                    isSelected = isSelected,
                    onClick = {
                        haptic.modeDetent()
                        onSelectStarterTheme(starter)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (pair.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }

    // 3. Saved Custom Themes (only when user has saved custom themes)
    if (customThemes.isNotEmpty()) {
        item(key = "themes_custom_header") {
            StudioSectionTitle(
                text = "Saved themes",
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        item(key = "themes_custom_group") {
            val haptic = LocalHapticEngine.current
            StudioInsetGroup {
                customThemes.forEachIndexed { idx, custom ->
                    if (idx > 0) HairlineDivider(startIndent = 56.dp)
                    val isSelected = draftSpec.id == custom.id
                    CustomThemeSavedRow(
                        spec = custom,
                        isSelected = isSelected,
                        onSelect = {
                            haptic.modeDetent()
                            onSelectCustomTheme(custom)
                        },
                        onDelete = {
                            haptic.subtleTap()
                            onRequestDeleteCustomTheme(custom)
                        },
                    )
                }
            }
        }
    }

    // 4. ONE clean iOS-style inset row: Share or Import Theme >
    item(key = "themes_share_import_row") {
        val haptic = LocalHapticEngine.current
        Column(
            modifier = Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StudioInsetGroup {
                StudioNavigationRow(
                    icon = Icons.Rounded.Share,
                    title = "Share or Import Theme",
                    onClick = {
                        haptic.subtleTap()
                        onOpenShareImportSheet()
                    },
                )
            }

            AnimatedVisibility(visible = lastImportResult != null) {
                ThemeImportFeedbackBanner(
                    result = lastImportResult,
                    onDismiss = onDismissImportFeedback,
                )
            }
        }
    }
}

@Composable
private fun StarterThemeSwatchCard(
    spec: ThemeSpecV1,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val swatchPalette = remember(spec) { spec.toStudyTrackerPalette() }
    val previewDots = remember(spec) { spec.subjectSlotsHex.take(4).map(::parseHexColor) }

    Column(
        modifier = modifier
            .clip(shapes.card)
            .background(if (isSelected) palette.accentContainer else palette.raised)
            .then(
                if (isSelected) {
                    Modifier.border(1.5.dp, palette.accent, shapes.card)
                } else {
                    Modifier
                },
            )
            .tactilePressScale(pressedScale = 0.97f)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Miniature tonal swatch stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(shapes.control)
                .background(swatchPalette.ground)
                .border(0.5.dp, swatchPalette.hairline, shapes.control)
                .padding(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(9.dp)
                        .clip(CircleShape)
                        .background(swatchPalette.accent),
                )
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(swatchPalette.inkPrimary.copy(alpha = 0.65f)),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .clip(shapes.chip)
                    .background(swatchPalette.raised)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                previewDots.forEach { dot ->
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dot),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = spec.name,
                    style = typography.label,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (spec.isDark) "Dark" else "Light",
                    style = typography.caption,
                    color = palette.inkSecondary,
                    maxLines = 1,
                )
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(palette.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected theme",
                        tint = palette.onAccent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomThemeSavedRow(
    spec: ThemeSpecV1,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val swatchPalette = remember(spec) { spec.toStudyTrackerPalette() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .background(if (isSelected) palette.accentContainer else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(swatchPalette.ground)
                .border(0.75.dp, swatchPalette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(swatchPalette.accent),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = spec.name,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (spec.isDark) "Dark" else "Light",
                style = typography.caption,
                color = palette.inkSecondary,
                maxLines = 1,
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Active custom theme",
                tint = palette.accent,
                modifier = Modifier.size(18.dp),
            )
        }

        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete ${spec.name}",
                tint = palette.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun ThemeImportFeedbackBanner(
    result: ThemeImportResult?,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    when (result) {
        is ThemeImportResult.Success -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.positive.copy(alpha = 0.14f))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.positive,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Loaded \"${result.theme.name}\" into preview. Tap Apply to save.",
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                )
            }
        }

        is ThemeImportResult.Error -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.danger.copy(alpha = 0.14f))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = palette.danger,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = result.message,
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                )
            }
        }

        null -> Unit
    }
}

// =============================================================================
// TAB 2: STYLE (Apple iOS Inset-Grouped List with Luxury Progressive Disclosure)
// =============================================================================

fun LazyListScope.styleEditorItems(
    preferences: UserPreferences,
    draftSpec: ThemeSpecV1,
    contrastAudit: ThemeContrastAudit,
    isImportingWallpaper: Boolean,
    onAppearanceModeChange: (ThemeAppearanceMode) -> Unit,
    onOledTrueBlackChange: (Boolean) -> Unit,
    onOpenWallpaperSheet: () -> Unit,
    onOpenColorsSheet: () -> Unit,
    onOpenTypographySheet: () -> Unit,
    onOpenCornerDensitySheet: () -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onReduceTransparencyChange: (Boolean) -> Unit,
) {
    // Group 1 — Appearance
    item(key = "style_group_appearance") {
        val haptic = LocalHapticEngine.current
        val hasWallpaper = !preferences.wallpaperPath.isNullOrBlank()
        val wallpaperValue = when {
            isImportingWallpaper -> "Loading…"
            hasWallpaper -> "Active"
            else -> "None"
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioSectionTitle(text = "Appearance")

            StudioInsetGroup {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    SegmentedPillBar(
                        options = listOf(
                            ThemeAppearanceMode.SYSTEM,
                            ThemeAppearanceMode.DARK,
                            ThemeAppearanceMode.LIGHT,
                        ),
                        selectedOption = preferences.appearanceMode,
                        onOptionSelected = onAppearanceModeChange,
                        labelProvider = {
                            when (it) {
                                ThemeAppearanceMode.SYSTEM -> "System"
                                ThemeAppearanceMode.DARK -> "Dark"
                                ThemeAppearanceMode.LIGHT -> "Light"
                            }
                        },
                    )
                }

                HairlineDivider(startIndent = 56.dp)

                StudioSwitchRow(
                    icon = Icons.Rounded.DarkMode,
                    title = "Pure OLED Black",
                    checked = draftSpec.oledTrueBlack,
                    enabled = draftSpec.isDark,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onOledTrueBlackChange(it)
                    },
                )

                HairlineDivider(startIndent = 56.dp)

                StudioNavigationRow(
                    icon = Icons.Rounded.Wallpaper,
                    title = "Custom Background Photo",
                    trailingValue = wallpaperValue,
                    onClick = {
                        haptic.subtleTap()
                        onOpenWallpaperSheet()
                    },
                )
            }
        }
    }

    // Group 2 — Palette & Type (24.dp vertical separation via spacer + LazyColumn spacing)
    item(key = "style_group_palette_type") {
        val palette = StudyTrackerThemeTokens.palette
        val haptic = LocalHapticEngine.current
        val accentPreviewColor = remember(draftSpec.accentHex) { parseHexColor(draftSpec.accentHex) }

        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StudioSectionTitle(text = "Palette & Type")

            StudioInsetGroup {
                StudioNavigationRow(
                    icon = Icons.Rounded.Palette,
                    title = "Accent & Subject Colors",
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!contrastAudit.passesAll) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = "Low contrast warning",
                                    tint = palette.warning,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(accentPreviewColor)
                                    .border(0.75.dp, palette.hairline, CircleShape),
                            )
                        }
                    },
                    onClick = {
                        haptic.subtleTap()
                        onOpenColorsSheet()
                    },
                )

                HairlineDivider(startIndent = 56.dp)

                StudioNavigationRow(
                    icon = Icons.Rounded.TextFields,
                    title = "Typography",
                    trailingValue = draftSpec.typographyPairing.displayName(),
                    onClick = {
                        haptic.subtleTap()
                        onOpenTypographySheet()
                    },
                )

                HairlineDivider(startIndent = 56.dp)

                StudioNavigationRow(
                    icon = Icons.Rounded.RoundedCorner,
                    title = "Corner Style & Density",
                    trailingValue = draftSpec.cornerStyle.displayName(),
                    onClick = {
                        haptic.subtleTap()
                        onOpenCornerDensitySheet()
                    },
                )
            }
        }
    }

    // Group 3 — Feel
    item(key = "style_group_feel") {
        val haptic = LocalHapticEngine.current

        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StudioSectionTitle(text = "Feel")

            StudioInsetGroup {
                StudioSwitchRow(
                    icon = Icons.Rounded.Vibration,
                    title = "Tactile Haptics",
                    checked = preferences.hapticsEnabled,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onHapticsChange(it)
                    },
                )

                HairlineDivider(startIndent = 56.dp)

                StudioSwitchRow(
                    icon = Icons.Rounded.BlurOff,
                    title = "Reduce Transparency",
                    checked = preferences.reduceTransparency,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onReduceTransparencyChange(it)
                    },
                )
            }
        }
    }
}

// =============================================================================
// TAB 3: CLOCK (Gallery-Worthy 2-Column 4 Active Focus Faces + OLED Dim Row)
// =============================================================================

fun LazyListScope.clockEditorItems(
    preferences: UserPreferences,
    draftSpec: ThemeSpecV1,
    onSelectTimerFace: (TimerFaceId) -> Unit,
    onOpenOledDimSheet: () -> Unit,
) {
    val activeFace = draftSpec.defaultTimerFace

    item(key = "clock_faces_header") {
        StudioSectionTitle(text = "Focus faces")
    }

    // Row 1: Swiss Minimalist | Chronometer Ring
    item(key = "clock_faces_row_1") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val haptic = LocalHapticEngine.current

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ClockFaceGalleryCard(
                title = "Swiss Minimalist",
                subtitle = "Optical tabular",
                isSelected = activeFace == TimerFaceId.SWISS_MINIMALIST,
                onClick = {
                    haptic.modeDetent()
                    onSelectTimerFace(TimerFaceId.SWISS_MINIMALIST)
                },
                modifier = Modifier.weight(1f),
                preview = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "01:14",
                            style = typography.focusSecondaryTimer.copy(
                                fontSize = 22.sp,
                                fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                            ),
                            color = palette.inkPrimary,
                        )
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(palette.accent),
                        )
                    }
                },
            )

            ClockFaceGalleryCard(
                title = "Chronometer Ring",
                subtitle = "60-tick bezel",
                isSelected = activeFace == TimerFaceId.CHRONOMETER_RING,
                onClick = {
                    haptic.modeDetent()
                    onSelectTimerFace(TimerFaceId.CHRONOMETER_RING)
                },
                modifier = Modifier.weight(1f),
                preview = {
                    ConicalActivityRing(
                        progress = 0.68f,
                        size = 48.dp,
                        strokeWidth = 4.5.dp,
                        startColor = palette.accent,
                        animateOnEntry = false,
                    ) {
                        Text(
                            text = "42",
                            style = typography.caption.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                            ),
                            color = palette.inkPrimary,
                        )
                    }
                },
            )
        }
    }

    // Row 2: Mechanical Split-Flap | Calm OLED Dim
    item(key = "clock_faces_row_2") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ClockFaceGalleryCard(
                title = "Mechanical Split-Flap",
                subtitle = "Hinged flip tiles",
                isSelected = activeFace == TimerFaceId.MECHANICAL_SPLIT_FLAP,
                onClick = {
                    haptic.modeDetent()
                    onSelectTimerFace(TimerFaceId.MECHANICAL_SPLIT_FLAP)
                },
                modifier = Modifier.weight(1f),
                preview = {
                    val splitColor = palette.ground.copy(alpha = 0.85f)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf("01", "14").forEach { pair ->
                            Box(
                                modifier = Modifier
                                    .size(width = 30.dp, height = 36.dp)
                                    .clip(shapes.chip)
                                    .background(palette.elevated)
                                    .drawWithContent {
                                        drawContent()
                                        val midY = size.height * 0.5f
                                        drawLine(
                                            color = splitColor,
                                            start = Offset(0f, midY),
                                            end = Offset(size.width, midY),
                                            strokeWidth = 1.2.dp.toPx(),
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = pair,
                                    style = typography.label.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                                    ),
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                },
            )

            ClockFaceGalleryCard(
                title = "Calm OLED Dim",
                subtitle = "Pure black orbit",
                isSelected = activeFace == TimerFaceId.CALM_OLED_DIM,
                onClick = {
                    haptic.modeDetent()
                    onSelectTimerFace(TimerFaceId.CALM_OLED_DIM)
                },
                modifier = Modifier.weight(1f),
                previewBackground = Color.Black,
                preview = {
                    val previewColor = (if (preferences.oledDimNightAmber) Color(0xFFFFA54F) else Color.White)
                        .copy(alpha = (preferences.oledDimLuminance.coerceIn(0.15f, 0.45f) + 0.18f).coerceAtMost(0.70f))
                    Text(
                        text = if (preferences.oledDimHideSeconds) "01:14" else "01:14:28",
                        style = typography.capsuleTimer.copy(
                            fontSize = 16.sp,
                            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                        ),
                        color = previewColor,
                        maxLines = 1,
                    )
                },
            )
        }
    }

    // Single clean iOS inset row: OLED Dim Settings >
    item(key = "clock_oled_dim_row") {
        val haptic = LocalHapticEngine.current
        val lumPct = (preferences.oledDimLuminance.coerceIn(
            StudioViewModel.MIN_OLED_DIM_LUMINANCE,
            StudioViewModel.MAX_OLED_DIM_LUMINANCE,
        ) * 100f).roundToInt()
        val dimSummary = if (preferences.oledDimNightAmber) "$lumPct% · Amber" else "$lumPct%"

        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StudioInsetGroup {
                StudioNavigationRow(
                    icon = Icons.Rounded.Bedtime,
                    title = "OLED Dim Settings",
                    trailingValue = dimSummary,
                    onClick = {
                        haptic.subtleTap()
                        onOpenOledDimSheet()
                    },
                )
            }
        }
    }
}

@Composable
private fun ClockFaceGalleryCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    previewBackground: Color = StudyTrackerThemeTokens.palette.ground,
    preview: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(
        modifier = modifier
            .clip(shapes.card)
            .background(if (isSelected) palette.accentContainer else palette.raised)
            .then(
                if (isSelected) {
                    Modifier.border(1.5.dp, palette.accent, shapes.card)
                } else {
                    Modifier
                },
            )
            .tactilePressScale(pressedScale = 0.97f)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(shapes.control)
                .background(previewBackground)
                .border(0.5.dp, palette.hairline, shapes.control),
            contentAlignment = Alignment.Center,
        ) {
            preview()
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = typography.label,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = typography.caption,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(palette.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected focus face",
                        tint = palette.onAccent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

// =============================================================================
// APPLE iOS INSET-GROUPED PRIMITIVES (Shared by Studio tabs & focused sheets)
// =============================================================================

@Composable
internal fun StudioSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Text(
        text = text,
        style = typography.label,
        color = palette.inkSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 6.dp),
    )
}

/**
 * Pure tonal Apple iOS inset-grouped surface (`palette.raised`, ZERO harsh outer borders).
 */
@Composable
internal fun StudioInsetGroup(
    modifier: Modifier = Modifier,
    containerColor: Color = StudyTrackerThemeTokens.palette.raised,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shapes = StudyTrackerThemeTokens.shapes
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(containerColor),
        content = content,
    )
}

/**
 * Clean `60.dp` single-line iOS navigation row with icon pill, title, optional trailing value or
 * custom trailing indicator, and calm chevron.
 */
@Composable
internal fun StudioNavigationRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingValue: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    iconTint: Color = StudyTrackerThemeTokens.palette.accent,
    enabled: Boolean = true,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(shapes.tile)
                .background(iconTint.copy(alpha = if (palette.isDark) 0.16f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) iconTint else palette.inkTertiary,
                modifier = Modifier.size(16.dp),
            )
        }

        Text(
            text = title,
            style = typography.sectionLabel,
            color = if (enabled) palette.inkPrimary else palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (trailingContent != null) {
            trailingContent()
        } else if (trailingValue != null) {
            Text(
                text = trailingValue,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = palette.inkTertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Clean `60.dp` single-line iOS switch row with icon pill, title, and tactile Material3 [Switch].
 */
@Composable
internal fun StudioSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconTint: Color = StudyTrackerThemeTokens.palette.accent,
    enabled: Boolean = true,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(shapes.tile)
                .background(iconTint.copy(alpha = if (palette.isDark) 0.16f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) iconTint else palette.inkTertiary,
                modifier = Modifier.size(16.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = typography.sectionLabel,
                color = if (enabled) palette.inkPrimary else palette.inkTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkSecondary,
                uncheckedTrackColor = palette.interactive,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

internal fun ThemeCornerStyle.displayName(): String = when (this) {
    ThemeCornerStyle.SOFT_SQUIRCLE -> "Soft Squircle"
    ThemeCornerStyle.BALANCED_SQUIRCLE -> "Balanced"
    ThemeCornerStyle.CRISP -> "Crisp"
}

internal fun ThemeTypographyPairing.displayName(): String = when (this) {
    ThemeTypographyPairing.SWISS_SANS -> "Swiss Sans"
    ThemeTypographyPairing.EDITORIAL_SERIF -> "Editorial Serif"
    ThemeTypographyPairing.MONO_CHRONO -> "Mono Chrono"
    ThemeTypographyPairing.ROUNDED_CLEAN -> "Rounded Clean"
}
