package com.nibanus.studytracker.feature.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.ConicalActivityRing
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.components.TactilePillSlider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.designsystem.theme.studyTrackerTypographyForPairing
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.ThemeContrastAudit
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeDensity
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing
import java.util.Locale
import kotlin.math.roundToInt

enum class StudioEditorTab(val label: String) {
    PRESETS("Presets"),
    SURFACES("Surfaces"),
    COLORS("Colors"),
    TYPE("Type"),
    CLOCK("Clock"),
}

/**
 * Clean 5-tab pill bar (`Presets | Surfaces | Colors | Type | Clock`) pinned between the
 * live preview stage and the scrollable editor deck.
 */
@Composable
fun StudioEditorTabBar(
    selectedTab: StudioEditorTab,
    onSelectTab: (StudioEditorTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val spacing = StudyTrackerThemeTokens.spacing
    val haptic = LocalHapticEngine.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioEditorTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            val bg by animateColorAsState(
                targetValue = if (isSelected) palette.accentContainer else palette.raised,
                animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
                label = "studioTabBg",
            )
            val border by animateColorAsState(
                targetValue = if (isSelected) palette.accent else palette.hairline,
                animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
                label = "studioTabBorder",
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) palette.accent else palette.inkSecondary,
                animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
                label = "studioTabText",
            )

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 38.dp)
                    .clip(shapes.pill)
                    .background(bg)
                    .border(if (isSelected) 1.dp else 0.5.dp, border, shapes.pill)
                    .tactilePressScale(pressedScale = 0.95f)
                    .semantics {
                        selected = isSelected
                        contentDescription = "${tab.label} studio tab"
                    }
                    .clickable(
                        role = Role.Tab,
                        onClickLabel = "Open ${tab.label} controls",
                    ) {
                        if (!isSelected) {
                            haptic.modeDetent()
                            onSelectTab(tab)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    style = typography.label,
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

// =============================================================================
// TAB 1: PRESETS (6 Curated Starter Themes + Custom Themes + Share/Import Hub)
// =============================================================================

fun LazyListScope.presetsEditorItems(
    starterThemes: List<ThemeSpecV1>,
    customThemes: List<ThemeSpecV1>,
    draftSpec: ThemeSpecV1,
    lastImportResult: ThemeImportResult?,
    copiedFeedback: Boolean,
    onSelectStarterTheme: (ThemeSpecV1) -> Unit,
    onSelectCustomTheme: (ThemeSpecV1) -> Unit,
    onRequestDeleteCustomTheme: (ThemeSpecV1) -> Unit,
    onCopyShareCode: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onExportThemeJson: () -> Unit,
    onImportThemeJson: () -> Unit,
    onDismissImportFeedback: () -> Unit,
) {
    // 1. Curated 6 Starter Themes (virtualized 2-column visual swatch rows)
    item(key = "presets_starter_header") {
        Text(
            text = "CURATED STARTER THEMES",
            style = StudyTrackerThemeTokens.typography.caption,
            color = StudyTrackerThemeTokens.palette.inkTertiary,
        )
    }

    val starterRows = starterThemes.chunked(2)
    items(
        items = starterRows,
        key = { pair -> "presets_starter_row_${pair.first().id}" },
    ) { pair ->
        val haptic = LocalHapticEngine.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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

    // 2. Saved Custom Themes (with delete action)
    if (customThemes.isNotEmpty()) {
        item(key = "presets_custom_header") {
            Text(
                text = "SAVED CUSTOM THEMES",
                style = StudyTrackerThemeTokens.typography.caption,
                color = StudyTrackerThemeTokens.palette.inkTertiary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        item(key = "presets_custom_card") {
            val palette = StudyTrackerThemeTokens.palette
            val shapes = StudyTrackerThemeTokens.shapes
            val haptic = LocalHapticEngine.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, shapes.card),
            ) {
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

    // 3. Share & Import Card (MOT1: + .mottheme.json via SAF)
    item(key = "presets_share_header") {
        Text(
            text = "SHARE & IMPORT THEME",
            style = StudyTrackerThemeTokens.typography.caption,
            color = StudyTrackerThemeTokens.palette.inkTertiary,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    item(key = "presets_share_card") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.card)
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, shapes.card)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Themes are pure declarative JSON or compact MOT1: text codes — zero remote assets or scripts.",
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShareActionPill(
                    icon = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    label = if (copiedFeedback) "Copied MOT1:" else "Copy MOT1:",
                    highlighted = copiedFeedback,
                    onClick = {
                        haptic.modeDetent()
                        onCopyShareCode()
                    },
                    modifier = Modifier.weight(1f),
                )
                ShareActionPill(
                    icon = Icons.Rounded.ContentPaste,
                    label = "Paste Code",
                    highlighted = false,
                    onClick = {
                        haptic.subtleTap()
                        onOpenPasteDialog()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShareActionPill(
                    icon = Icons.Rounded.FileUpload,
                    label = "Export JSON",
                    highlighted = false,
                    onClick = {
                        haptic.subtleTap()
                        onExportThemeJson()
                    },
                    modifier = Modifier.weight(1f),
                )
                ShareActionPill(
                    icon = Icons.Rounded.FileDownload,
                    label = "Import JSON",
                    highlighted = false,
                    onClick = {
                        haptic.subtleTap()
                        onImportThemeJson()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedVisibility(visible = lastImportResult != null) {
                when (val feedback = lastImportResult) {
                    is ThemeImportResult.Success -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shapes.control)
                                .background(palette.positive.copy(alpha = 0.14f))
                                .border(0.5.dp, palette.positive.copy(alpha = 0.35f), shapes.control)
                                .clickable(onClick = onDismissImportFeedback)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = palette.positive,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Loaded \"${feedback.theme.name}\" into preview. Tap Apply to save.",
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
                                .border(0.5.dp, palette.danger.copy(alpha = 0.38f), shapes.control)
                                .clickable(onClick = onDismissImportFeedback)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = palette.danger,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = feedback.message,
                                style = typography.bodyCompact,
                                color = palette.inkPrimary,
                            )
                        }
                    }

                    null -> Unit
                }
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
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) palette.accent else palette.hairline,
                shape = shapes.card,
            )
            .tactilePressScale(pressedScale = 0.97f)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Miniature visual swatch frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(shapes.control)
                .background(swatchPalette.ground)
                .border(0.5.dp, swatchPalette.specularTopEdge, shapes.control)
                .padding(8.dp),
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
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(swatchPalette.accent),
                )
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(swatchPalette.inkPrimary.copy(alpha = 0.7f)),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .clip(shapes.chip)
                    .background(swatchPalette.raised)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.name,
                    style = typography.label,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (spec.isDark) "Dark · ${spec.blurRadiusDp.roundToInt()}dp" else "Light · ${spec.blurRadiusDp.roundToInt()}dp",
                    style = typography.caption,
                    color = palette.inkSecondary,
                    maxLines = 1,
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected preset",
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp),
                )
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
            .heightIn(min = 58.dp)
            .background(if (isSelected) palette.accentContainer else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(swatchPalette.ground)
                .border(1.dp, swatchPalette.specularTopEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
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
                text = "${if (spec.isDark) "Dark" else "Light"} · ${spec.cornerStyle.displayName()}",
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
private fun ShareActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shapes.control)
            .background(if (highlighted) palette.accentContainer else palette.elevated)
            .border(
                width = 0.5.dp,
                color = if (highlighted) palette.accent else palette.hairline,
                shape = shapes.control,
            )
            .tactilePressScale(pressedScale = 0.96f)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlighted) palette.accent else palette.inkPrimary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = typography.label,
            color = if (highlighted) palette.accent else palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// =============================================================================
// TAB 2: SURFACES (Appearance, Pure OLED, Frosted Blur, Custom Photo, Corners, Density)
// =============================================================================

fun LazyListScope.surfacesEditorItems(
    preferences: UserPreferences,
    draftSpec: ThemeSpecV1,
    isImportingWallpaper: Boolean = false,
    wallpaperError: String? = null,
    onAppearanceModeChange: (ThemeAppearanceMode) -> Unit,
    onOledTrueBlackChange: (Boolean) -> Unit,
    onBlurRadiusChange: (blurDp: Float, recordHistory: Boolean) -> Unit,
    onReduceTransparencyChange: (Boolean) -> Unit,
    onChooseWallpaper: () -> Unit = {},
    onClearWallpaper: () -> Unit = {},
    onWallpaperScrimAlphaChange: (Float) -> Unit = {},
    onDismissWallpaperError: () -> Unit = {},
    onCornerStyleChange: (ThemeCornerStyle) -> Unit,
    onDensityChange: (ThemeDensity) -> Unit,
) {
    // Appearance Mode
    item(key = "surfaces_appearance") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "APPEARANCE MODE",
                style = typography.caption,
                color = palette.inkTertiary,
            )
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
    }

    // OLED True Black + Frosted Blur + Reduce Transparency
    item(key = "surfaces_toggles_blur") {
        val palette = StudyTrackerThemeTokens.palette
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current
        var isBlurDragging by remember { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(shapes.card)
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, shapes.card)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StudioToggleRow(
                title = "Pure OLED True Black (#000000)",
                subtitle = if (draftSpec.isDark) {
                    "Pixel-off #000000 canvas with crisp luminous hairlines"
                } else {
                    "Applies when a dark theme surface is active"
                },
                checked = draftSpec.oledTrueBlack,
                enabled = draftSpec.isDark,
                onCheckedChange = {
                    haptic.subtleTap()
                    onOledTrueBlackChange(it)
                },
            )

            HairlineDivider()

            TactilePillSlider(
                value = draftSpec.effectiveBlurRadiusDp,
                onValueChange = { nextBlur ->
                    val shouldRecord = !isBlurDragging
                    isBlurDragging = true
                    onBlurRadiusChange(nextBlur.roundToInt().toFloat(), shouldRecord)
                },
                onValueChangeFinished = { isBlurDragging = false },
                label = "Frosted Blur Intensity",
                valueText = "${draftSpec.effectiveBlurRadiusDp.roundToInt()} dp",
                valueRange = ThemeSpecV1.MIN_BLUR_RADIUS_DP..ThemeSpecV1.MAX_BLUR_RADIUS_DP,
                steps = 19,
                enabled = !preferences.reduceTransparency,
            )

            HairlineDivider()

            StudioToggleRow(
                title = "Reduce Transparency",
                subtitle = "Disable frosted blur on floating chrome for maximum contrast",
                checked = preferences.reduceTransparency,
                onCheckedChange = {
                    haptic.subtleTap()
                    onReduceTransparencyChange(it)
                },
            )
        }
    }

    // Custom Background Photo (Zero storage permissions via Android SAF + Single-pass dim scrim)
    item(key = "surfaces_wallpaper") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current
        val hasWallpaper = !preferences.wallpaperPath.isNullOrBlank()
        val scrimAlpha = preferences.wallpaperScrimAlpha.coerceIn(
            StudioViewModel.MIN_WALLPAPER_SCRIM_ALPHA,
            StudioViewModel.MAX_WALLPAPER_SCRIM_ALPHA,
        )

        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "CUSTOM BACKGROUND PHOTO",
                style = typography.caption,
                color = palette.inkTertiary,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, shapes.card)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(shapes.chip)
                            .background(if (hasWallpaper) palette.accentContainer else palette.elevated)
                            .border(
                                width = 0.5.dp,
                                color = if (hasWallpaper) palette.accent.copy(alpha = 0.45f) else palette.hairline,
                                shape = shapes.chip,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = null,
                            tint = if (hasWallpaper) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Custom Background Photo",
                            style = typography.sectionLabel,
                            color = palette.inkPrimary,
                        )
                        Text(
                            text = when {
                                isImportingWallpaper -> "Optimizing photo locally…"
                                hasWallpaper -> "Active behind Today, Timeline, Insights & Studio"
                                else -> "Downsampled offline via Android SAF · zero storage permissions"
                            },
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }

                    if (isImportingWallpaper) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(shapes.control)
                            .background(palette.accentContainer)
                            .border(0.5.dp, palette.accent.copy(alpha = 0.45f), shapes.control)
                            .tactilePressScale(pressedScale = 0.96f)
                            .clickable(
                                enabled = !isImportingWallpaper,
                                role = Role.Button,
                                onClickLabel = "Choose custom background photo",
                            ) {
                                haptic.modeDetent()
                                onChooseWallpaper()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Choose Photo",
                            style = typography.label,
                            color = palette.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hasWallpaper) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.control)
                                .background(palette.elevated)
                                .border(0.5.dp, palette.hairline, shapes.control)
                                .tactilePressScale(pressedScale = 0.96f)
                                .clickable(
                                    enabled = !isImportingWallpaper,
                                    role = Role.Button,
                                    onClickLabel = "Clear custom background photo",
                                ) {
                                    haptic.subtleTap()
                                    onClearWallpaper()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = palette.danger,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Clear",
                                style = typography.label,
                                color = palette.danger,
                                maxLines = 1,
                            )
                        }
                    }
                }

                HairlineDivider()

                TactilePillSlider(
                    value = scrimAlpha,
                    onValueChange = onWallpaperScrimAlphaChange,
                    label = "Readability Dim",
                    valueText = "${(scrimAlpha * 100f).roundToInt()}%",
                    valueRange = StudioViewModel.MIN_WALLPAPER_SCRIM_ALPHA..StudioViewModel.MAX_WALLPAPER_SCRIM_ALPHA,
                    steps = 54,
                    enabled = hasWallpaper && !isImportingWallpaper,
                )

                if (wallpaperError != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.control)
                            .background(palette.danger.copy(alpha = 0.14f))
                            .border(0.5.dp, palette.danger.copy(alpha = 0.38f), shapes.control)
                            .clickable(onClick = onDismissWallpaperError)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = wallpaperError,
                            style = typography.bodyCompact,
                            color = palette.inkPrimary,
                        )
                    }
                }
            }
        }
    }

    // Corner Style
    item(key = "surfaces_corner_style") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "CORNER STYLE",
                style = typography.caption,
                color = palette.inkTertiary,
            )
            SegmentedPillBar(
                options = listOf(
                    ThemeCornerStyle.SOFT_SQUIRCLE,
                    ThemeCornerStyle.BALANCED_SQUIRCLE,
                    ThemeCornerStyle.CRISP,
                ),
                selectedOption = draftSpec.cornerStyle,
                onOptionSelected = onCornerStyleChange,
                labelProvider = { it.displayName() },
            )
        }
    }

    // Density
    item(key = "surfaces_density") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "LAYOUT DENSITY",
                style = typography.caption,
                color = palette.inkTertiary,
            )
            SegmentedPillBar(
                options = listOf(
                    ThemeDensity.COMFORTABLE,
                    ThemeDensity.COMPACT,
                ),
                selectedOption = draftSpec.density,
                onOptionSelected = onDensityChange,
                labelProvider = {
                    when (it) {
                        ThemeDensity.COMFORTABLE -> "Comfortable"
                        ThemeDensity.COMPACT -> "Compact"
                    }
                },
            )
        }
    }
}

// =============================================================================
// TAB 3: COLORS (Accent Swatches, Custom Hex, Dynamic Color, 12-Slot OKLCH + Auto-Fix)
// =============================================================================

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.colorsEditorItems(
    draftSpec: ThemeSpecV1,
    contrastAudit: ThemeContrastAudit,
    dynamicColorMode: DynamicColorMode,
    onSelectAccentHex: (String) -> Boolean,
    onDynamicColorModeChange: (DynamicColorMode) -> Unit,
    onSelectSubjectSlotHex: (slotIndex: Int, hex: String) -> Boolean,
    onAutoFixContrast: () -> Unit,
) {
    val curatedSwatches = if (draftSpec.isDark) CURATED_DARK_ACCENT_SWATCHES else CURATED_LIGHT_ACCENT_SWATCHES

    // 1. Live WCAG AA Contrast Guard + 1-Tap Auto-Fix All Contrast
    item(key = "colors_contrast_audit") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current
        val stackContrastHeader = LocalDensity.current.fontScale >= 1.25f

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.card)
                .background(palette.raised)
                .border(
                    width = 0.75.dp,
                    color = if (contrastAudit.passesAll) palette.positive.copy(alpha = 0.35f) else palette.warning.copy(alpha = 0.5f),
                    shape = shapes.card,
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val autoFixButton: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(shapes.pill)
                        .background(
                            if (contrastAudit.passesAll) palette.elevated else palette.warning.copy(alpha = 0.18f),
                        )
                        .border(
                            0.5.dp,
                            if (contrastAudit.passesAll) palette.hairline else palette.warning.copy(alpha = 0.55f),
                            shapes.pill,
                        )
                        .tactilePressScale(pressedScale = 0.95f)
                        .semantics { contentDescription = "Auto-fix all WCAG contrast ratios" }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Auto-fix all contrast ratios",
                        ) {
                            haptic.modeDetent()
                            onAutoFixContrast()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = if (contrastAudit.passesAll) palette.inkPrimary else palette.warning,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Auto-Fix All Contrast",
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = if (contrastAudit.passesAll) palette.inkPrimary else palette.warning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (stackContrastHeader) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (contrastAudit.passesAll) "WCAG 2.1 AA Verified" else "${contrastAudit.issues.size} Contrast Warnings",
                            style = typography.sectionLabel,
                            color = if (contrastAudit.passesAll) palette.positive else palette.warning,
                        )
                        Text(
                            text = "Text ${OklchContrastSolver.formatContrastBadge(contrastAudit.primaryTextRatio)} · Accent ${String.format(Locale.US, "%.1f:1", contrastAudit.accentOnRaisedRatio)} · Slots ≥${String.format(Locale.US, "%.1f:1", contrastAudit.worstSubjectFillRatio)}",
                            style = typography.caption,
                            color = palette.inkSecondary,
                        )
                    }
                    autoFixButton()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (contrastAudit.passesAll) "WCAG 2.1 AA Verified" else "${contrastAudit.issues.size} Contrast Warnings",
                            style = typography.sectionLabel,
                            color = if (contrastAudit.passesAll) palette.positive else palette.warning,
                        )
                        Text(
                            text = "Text ${OklchContrastSolver.formatContrastBadge(contrastAudit.primaryTextRatio)} · Accent ${String.format(Locale.US, "%.1f:1", contrastAudit.accentOnRaisedRatio)} · Slots ≥${String.format(Locale.US, "%.1f:1", contrastAudit.worstSubjectFillRatio)}",
                            style = typography.caption,
                            color = palette.inkSecondary,
                        )
                    }
                    autoFixButton()
                }
            }
        }
    }

    // 2. Primary Accent Swatches + Custom Hex Input
    item(key = "colors_primary_accent") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val haptic = LocalHapticEngine.current
        var accentHexInput by remember(draftSpec.accentHex) { mutableStateOf(draftSpec.accentHex) }
        var accentHexError by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "PRIMARY ACCENT",
                style = typography.caption,
                color = palette.inkTertiary,
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                curatedSwatches.forEach { swatch ->
                    val isSelected = draftSpec.accentHex.equals(swatch.hex, ignoreCase = true)
                    ColorSwatchDot(
                        hex = swatch.hex,
                        contentLabel = swatch.name,
                        isSelected = isSelected,
                        onClick = {
                            haptic.subtleTap()
                            accentHexError = null
                            onSelectAccentHex(swatch.hex)
                        },
                    )
                }
            }

            HexInputRow(
                label = "Custom Accent Hex",
                hexValue = accentHexInput,
                errorText = accentHexError,
                onHexValueChange = {
                    accentHexInput = it.uppercase(Locale.US)
                    accentHexError = null
                },
                onApply = {
                    val ok = onSelectAccentHex(accentHexInput)
                    if (ok) {
                        haptic.modeDetent()
                        accentHexError = null
                    } else {
                        accentHexError = "Use #RRGGBB format (e.g. #5E8BFF)"
                    }
                },
            )
        }
    }

    // 3. Material You Dynamic Color
    item(key = "colors_dynamic_color") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "MATERIAL YOU DYNAMIC COLOR",
                style = typography.caption,
                color = palette.inkTertiary,
            )
            SegmentedPillBar(
                options = listOf(
                    DynamicColorMode.OFF,
                    DynamicColorMode.ACCENT_ONLY,
                    DynamicColorMode.FULL_TONAL,
                ),
                selectedOption = dynamicColorMode,
                onOptionSelected = onDynamicColorModeChange,
                labelProvider = {
                    when (it) {
                        DynamicColorMode.OFF -> "Off"
                        DynamicColorMode.ACCENT_ONLY -> "Accent Only"
                        DynamicColorMode.FULL_TONAL -> "Full Tonal"
                    }
                },
            )
        }
    }

    // 4. 12-Slot OKLCH Subject Palette Editor
    item(key = "colors_subject_palette") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current

        var selectedSlotIndex by remember { mutableIntStateOf(0) }
        val selectedSlotHex = draftSpec.subjectSlotsHex.getOrElse(selectedSlotIndex) { "#6BA3FF" }
        var slotHexInput by remember(selectedSlotIndex, selectedSlotHex) { mutableStateOf(selectedSlotHex) }
        var slotHexError by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "12-SLOT OKLCH SUBJECT PALETTE (TAP ANY SLOT)",
                style = typography.caption,
                color = palette.inkTertiary,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, shapes.card)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val slotRows = remember(draftSpec.subjectSlotsHex) {
                    draftSpec.subjectSlotsHex.mapIndexed { idx, hex -> idx to hex }.chunked(6)
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    slotRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            row.forEach { (idx, hex) ->
                                val isSelected = idx == selectedSlotIndex
                                val crCanvas = runCatching {
                                    OklchContrastSolver.contrastRatio(hex, draftSpec.effectiveCanvasHex)
                                }.getOrDefault(1.0)
                                val crRaised = runCatching {
                                    OklchContrastSolver.contrastRatio(hex, draftSpec.surfaceRaisedHex)
                                }.getOrDefault(1.0)
                                val hasWarning = minOf(crCanvas, crRaised) < OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO

                                val slotDisplayName = SUBJECT_SLOT_NAMES.getOrElse(idx) { "Subject" }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(hex))
                                            .border(
                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                color = when {
                                                    isSelected -> palette.inkPrimary
                                                    hasWarning -> palette.warning
                                                    else -> palette.hairline
                                                },
                                                shape = CircleShape,
                                            )
                                            .tactilePressScale(pressedScale = 0.92f)
                                            .semantics {
                                                selected = isSelected
                                                contentDescription = "Subject color slot ${idx + 1}, $slotDisplayName"
                                            }
                                            .clickable(
                                                role = Role.RadioButton,
                                                onClickLabel = "Edit subject color slot ${idx + 1}",
                                            ) {
                                                haptic.subtleTap()
                                                selectedSlotIndex = idx
                                                slotHexError = null
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = typography.caption.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = parseHexColor(OklchContrastSolver.bestOnColor(hex)),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HairlineDivider()

                // Inline selected slot inspector & color picker
                val slotRatio = remember(selectedSlotHex, draftSpec.effectiveCanvasHex, draftSpec.surfaceRaisedHex) {
                    val r1 = runCatching { OklchContrastSolver.contrastRatio(selectedSlotHex, draftSpec.effectiveCanvasHex) }.getOrDefault(1.0)
                    val r2 = runCatching { OklchContrastSolver.contrastRatio(selectedSlotHex, draftSpec.surfaceRaisedHex) }.getOrDefault(1.0)
                    minOf(r1, r2)
                }
                val slotPasses = slotRatio >= OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Slot ${selectedSlotIndex + 1} · ${SUBJECT_SLOT_NAMES.getOrElse(selectedSlotIndex) { "Subject" }}",
                        style = typography.label,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f:1 %s", slotRatio, if (slotPasses) "✓" else "Low"),
                        style = typography.caption,
                        color = if (slotPasses) palette.positive else palette.warning,
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    curatedSwatches.forEach { swatch ->
                        ColorSwatchDot(
                            hex = swatch.hex,
                            contentLabel = "Set slot ${selectedSlotIndex + 1} to ${swatch.name}",
                            isSelected = selectedSlotHex.equals(swatch.hex, ignoreCase = true),
                            sizeDp = 30,
                            onClick = {
                                haptic.subtleTap()
                                slotHexError = null
                                onSelectSubjectSlotHex(selectedSlotIndex, swatch.hex)
                            },
                        )
                    }
                }

                HexInputRow(
                    label = "Slot ${selectedSlotIndex + 1} Hex",
                    hexValue = slotHexInput,
                    errorText = slotHexError,
                    onHexValueChange = {
                        slotHexInput = it.uppercase(Locale.US)
                        slotHexError = null
                    },
                    onApply = {
                        val ok = onSelectSubjectSlotHex(selectedSlotIndex, slotHexInput)
                        if (ok) {
                            haptic.modeDetent()
                            slotHexError = null
                        } else {
                            slotHexError = "Use #RRGGBB format"
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ColorSwatchDot(
    hex: String,
    contentLabel: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    sizeDp: Int = 34,
) {
    val palette = StudyTrackerThemeTokens.palette
    val color = parseHexColor(hex)
    val checkTint = parseHexColor(OklchContrastSolver.bestOnColor(hex))

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (isSelected) 2.dp else 0.75.dp,
                color = if (isSelected) palette.inkPrimary else palette.hairline,
                shape = CircleShape,
            )
            .tactilePressScale(pressedScale = 0.90f)
            .semantics {
                selected = isSelected
                contentDescription = contentLabel
            }
            .clickable(
                role = Role.RadioButton,
                onClickLabel = "Select $contentLabel",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier.size((sizeDp * 0.48f).dp),
            )
        }
    }
}

@Composable
private fun HexInputRow(
    label: String,
    hexValue: String,
    errorText: String?,
    onHexValueChange: (String) -> Unit,
    onApply: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = hexValue,
                onValueChange = { if (it.length <= 9) onHexValueChange(it) },
                singleLine = true,
                label = { Text(label, style = typography.caption) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(hexValue, palette.accent))
                            .border(0.5.dp, palette.hairline, CircleShape),
                    )
                },
                shape = shapes.control,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairline,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.inkSecondary,
                ),
                modifier = Modifier.weight(1f),
            )

            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(shapes.control)
                    .background(palette.accentContainer)
                    .border(0.5.dp, palette.accent.copy(alpha = 0.45f), shapes.control)
                    .tactilePressScale(pressedScale = 0.95f)
                    .clickable(role = Role.Button, onClick = onApply)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Set",
                    style = typography.label,
                    color = palette.accent,
                )
            }
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = typography.caption,
                color = palette.danger,
            )
        }
    }
}

// =============================================================================
// TAB 4: TYPE (4 Typography Pairings + Haptics Toggle)
// =============================================================================

private val TYPOGRAPHY_PAIRING_SPECS: List<Triple<ThemeTypographyPairing, String, String>> = listOf(
    Triple(ThemeTypographyPairing.SWISS_SANS, "Swiss Sans", "Optical neo-grotesk precision & calm clarity"),
    Triple(ThemeTypographyPairing.EDITORIAL_SERIF, "Editorial Serif", "Literary serif headers paired with tabular numerals"),
    Triple(ThemeTypographyPairing.MONO_CHRONO, "Mono Chrono", "Instrument monospace chronometer & telemetry digits"),
    Triple(ThemeTypographyPairing.ROUNDED_CLEAN, "Rounded Clean", "Open-tracked gentle sans for daylight focus"),
)

fun LazyListScope.typeEditorItems(
    draftSpec: ThemeSpecV1,
    hapticsEnabled: Boolean,
    onSelectTypographyPairing: (ThemeTypographyPairing) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
) {
    item(key = "type_header") {
        Text(
            text = "TYPOGRAPHY PAIRING (TABULAR tnum LOCKED)",
            style = StudyTrackerThemeTokens.typography.caption,
            color = StudyTrackerThemeTokens.palette.inkTertiary,
        )
    }

    items(
        items = TYPOGRAPHY_PAIRING_SPECS,
        key = { "type_pairing_${it.first.name}" },
    ) { (pairing, title, description) ->
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current
        val isSelected = draftSpec.typographyPairing == pairing
        val previewType = remember(pairing) {
            studyTrackerTypographyForPairing(pairing.toDesignSystem())
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.card)
                .background(if (isSelected) palette.accentContainer else palette.raised)
                .border(
                    width = if (isSelected) 1.5.dp else 0.5.dp,
                    color = if (isSelected) palette.accent else palette.hairline,
                    shape = shapes.card,
                )
                .tactilePressScale(pressedScale = 0.985f)
                .clickable(role = Role.RadioButton) {
                    haptic.modeDetent()
                    onSelectTypographyPairing(pairing)
                }
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = previewType.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = description,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "02:45:18",
                    style = previewType.focusSecondaryTimer.copy(
                        fontSize = 18.sp,
                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                    ),
                    color = if (isSelected) palette.accent else palette.inkPrimary,
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected typography",
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }

    // Haptics Toggle
    item(key = "type_haptics") {
        val palette = StudyTrackerThemeTokens.palette
        val shapes = StudyTrackerThemeTokens.shapes
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(shapes.card)
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, shapes.card)
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            StudioToggleRow(
                title = "Tactile Haptics",
                subtitle = "Motor-aware LRA detents, ruler ticks & hold confirmations",
                checked = hapticsEnabled,
                onCheckedChange = onHapticsChange,
            )
        }
    }
}

// =============================================================================
// TAB 5: CLOCK (4 Active Faces + Upcoming Preview + OLED Dim Controls)
// =============================================================================

fun LazyListScope.clockEditorItems(
    preferences: UserPreferences,
    draftSpec: ThemeSpecV1,
    onSelectTimerFace: (TimerFaceId) -> Unit,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
) {
    val activeFace = draftSpec.defaultTimerFace

    item(key = "clock_faces_header") {
        Text(
            text = "TIMER FACES",
            style = StudyTrackerThemeTokens.typography.caption,
            color = StudyTrackerThemeTokens.palette.inkTertiary,
        )
    }

    item(key = "clock_face_swiss") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val haptic = LocalHapticEngine.current
        TimerFaceCard(
            title = "Swiss Minimalist",
            subtitle = "Optical tabular numerals on calm negative space",
            isSelected = activeFace == TimerFaceId.SWISS_MINIMALIST,
            tag = null,
            enabled = true,
            onClick = {
                haptic.modeDetent()
                onSelectTimerFace(TimerFaceId.SWISS_MINIMALIST)
            },
            preview = {
                Text(
                    text = "01:14",
                    style = typography.capsuleTimer.copy(
                        fontSize = 14.sp,
                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                    ),
                    color = palette.inkPrimary,
                )
            },
        )
    }

    item(key = "clock_face_ring") {
        val palette = StudyTrackerThemeTokens.palette
        val haptic = LocalHapticEngine.current
        TimerFaceCard(
            title = "Chronometer Ring",
            subtitle = "60-tick precision horology bezel with conical sweep",
            isSelected = activeFace == TimerFaceId.CHRONOMETER_RING,
            tag = null,
            enabled = true,
            onClick = {
                haptic.modeDetent()
                onSelectTimerFace(TimerFaceId.CHRONOMETER_RING)
            },
            preview = {
                ConicalActivityRing(
                    progress = 0.68f,
                    size = 34.dp,
                    strokeWidth = 3.5.dp,
                    startColor = palette.accent,
                    animateOnEntry = false,
                )
            },
        )
    }

    item(key = "clock_face_split_flap") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current
        TimerFaceCard(
            title = "Mechanical Split-Flap",
            subtitle = "Anodized flip-clock tiles with hinged mechanical split line",
            isSelected = activeFace == TimerFaceId.MECHANICAL_SPLIT_FLAP,
            tag = null,
            enabled = true,
            onClick = {
                haptic.modeDetent()
                onSelectTimerFace(TimerFaceId.MECHANICAL_SPLIT_FLAP)
            },
            preview = {
                val splitColor = palette.ground.copy(alpha = 0.85f)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("01", "14").forEach { pair ->
                        Box(
                            modifier = Modifier
                                .size(width = 20.dp, height = 24.dp)
                                .clip(shapes.chip)
                                .background(palette.elevated)
                                .border(0.5.dp, palette.hairline, shapes.chip)
                                .drawWithContent {
                                    drawContent()
                                    val midY = size.height * 0.5f
                                    drawLine(
                                        color = splitColor,
                                        start = Offset(0f, midY),
                                        end = Offset(size.width, midY),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = pair,
                                style = typography.caption.copy(
                                    fontSize = 10.sp,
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
    }

    item(key = "clock_face_oled") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current
        TimerFaceCard(
            title = "Calm OLED Dim",
            subtitle = "Pure #000000 low-luminance display with burn-in orbit",
            isSelected = activeFace == TimerFaceId.CALM_OLED_DIM,
            tag = null,
            enabled = true,
            onClick = {
                haptic.modeDetent()
                onSelectTimerFace(TimerFaceId.CALM_OLED_DIM)
            },
            preview = {
                val previewColor = (if (preferences.oledDimNightAmber) Color(0xFFFFA54F) else Color.White)
                    .copy(alpha = preferences.oledDimLuminance.coerceIn(0.15f, 0.45f) + 0.15f)
                Box(
                    modifier = Modifier
                        .size(width = 48.dp, height = 34.dp)
                        .clip(shapes.chip)
                        .background(Color.Black)
                        .border(0.5.dp, palette.hairline, shapes.chip),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "01:14",
                        style = typography.caption.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE),
                        color = previewColor,
                    )
                }
            },
        )
    }

    // Subtle Upcoming Face Preview Card (Editorial Vertical)
    item(key = "clock_faces_upcoming") {
        UpcomingTimerFaceCard(
            title = "Editorial Vertical",
            specimen = "01\n14",
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // OLED Dim Luminance & Night Controls
    item(key = "clock_oled_controls") {
        val palette = StudyTrackerThemeTokens.palette
        val typography = StudyTrackerThemeTokens.typography
        val shapes = StudyTrackerThemeTokens.shapes
        val haptic = LocalHapticEngine.current

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(shapes.card)
                .background(palette.raised)
                .border(0.5.dp, palette.hairline, shapes.card)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "CALM OLED DIM CONTROLS",
                style = typography.caption,
                color = palette.inkTertiary,
            )

            val lum = preferences.oledDimLuminance.coerceIn(
                StudioViewModel.MIN_OLED_DIM_LUMINANCE,
                StudioViewModel.MAX_OLED_DIM_LUMINANCE,
            )
            TactilePillSlider(
                value = lum,
                onValueChange = onOledDimLuminanceChange,
                label = "OLED Dim Luminance",
                valueText = "${(lum * 100f).roundToInt()}%",
                valueRange = StudioViewModel.MIN_OLED_DIM_LUMINANCE..StudioViewModel.MAX_OLED_DIM_LUMINANCE,
                steps = 29,
                leadingPreview = {
                    val sampleColor = (if (preferences.oledDimNightAmber) Color(0xFFFFA54F) else Color.White)
                        .copy(alpha = lum)
                    Box(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(Color.Black)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "12:45",
                            style = typography.caption.copy(
                                fontSize = 10.sp,
                                fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                            ),
                            color = sampleColor,
                        )
                    }
                },
            )

            HairlineDivider()

            StudioToggleRow(
                title = "Night Amber Tint",
                subtitle = "Low-blue warm amber digits for late-night desk sessions",
                checked = preferences.oledDimNightAmber,
                onCheckedChange = {
                    haptic.subtleTap()
                    onOledDimNightAmberChange(it)
                },
            )

            HairlineDivider()

            StudioToggleRow(
                title = "Hide Seconds in Dim Mode",
                subtitle = "Calm minute-only cadence & lower display wake frequency",
                checked = preferences.oledDimHideSeconds,
                onCheckedChange = {
                    haptic.subtleTap()
                    onOledDimHideSecondsChange(it)
                },
            )
        }
    }
}

@Composable
private fun TimerFaceCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    tag: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    preview: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shapes.card)
            .background(if (isSelected) palette.accentContainer else palette.raised)
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) palette.accent else palette.hairline,
                shape = shapes.card,
            )
            .tactilePressScale(pressedScale = 0.985f)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 40.dp)
                .clip(shapes.control)
                .background(palette.ground)
                .border(0.5.dp, palette.hairline, shapes.control),
            contentAlignment = Alignment.Center,
        ) {
            preview()
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                )
                if (tag != null) {
                    Text(
                        text = tag,
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                }
            }
            Text(
                text = subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected face",
                tint = palette.accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun UpcomingTimerFaceCard(
    title: String,
    specimen: String,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(
        modifier = modifier
            .clip(shapes.card)
            .background(palette.raised.copy(alpha = 0.72f))
            .border(0.5.dp, palette.hairline, shapes.card)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 32.dp)
                    .clip(shapes.chip)
                    .background(palette.ground)
                    .border(0.5.dp, palette.hairline, shapes.chip),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = specimen,
                    style = typography.caption.copy(
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                    ),
                    color = palette.inkSecondary,
                )
            }

            Box(
                modifier = Modifier
                    .clip(shapes.pill)
                    .background(palette.elevated)
                    .border(0.5.dp, palette.hairline, shapes.pill)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Soon",
                    style = typography.caption.copy(fontSize = 10.sp),
                    color = palette.inkTertiary,
                )
            }
        }

        Text(
            text = title,
            style = typography.label,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// =============================================================================
// SHARED STUDIO CONTROLS
// =============================================================================

@Composable
private fun StudioToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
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
                color = if (enabled) palette.inkPrimary else palette.inkTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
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
                uncheckedBorderColor = palette.hairline,
            ),
        )
    }
}

private fun ThemeCornerStyle.displayName(): String = when (this) {
    ThemeCornerStyle.SOFT_SQUIRCLE -> "Soft Squircle"
    ThemeCornerStyle.BALANCED_SQUIRCLE -> "Balanced"
    ThemeCornerStyle.CRISP -> "Crisp"
}
