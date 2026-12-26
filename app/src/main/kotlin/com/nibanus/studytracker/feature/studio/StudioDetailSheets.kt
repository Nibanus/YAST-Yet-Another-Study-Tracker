package com.nibanus.studytracker.feature.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.components.TactilePillSlider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.designsystem.theme.studyTrackerTypographyForPairing
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.ThemeContrastAudit
import com.nibanus.studytracker.core.model.theme.ThemeCornerStyle
import com.nibanus.studytracker.core.model.theme.ThemeDensity
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.core.model.theme.ThemeTypographyPairing
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Focused non-blurred modal sheet container shared by all Studio progressive-disclosure sheets.
 * Uses opaque `palette.elevated` + `shapes.sheet` (zero backdrop blur) for rock-solid Adreno 610
 * frame pacing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioFocusedSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = shapes.sheet,
        containerColor = palette.elevated,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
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
                        style = typography.title,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close $title",
                        tint = palette.inkSecondary,
                    )
                }
            }

            content()

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

// =============================================================================
// 1. SHARE OR IMPORT THEME SHEET
// =============================================================================

@Composable
internal fun ShareImportThemeSheet(
    copiedFeedback: Boolean,
    lastImportResult: ThemeImportResult?,
    onCopyShareCode: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onExportThemeJson: () -> Unit,
    onImportThemeJson: () -> Unit,
    onDismissImportFeedback: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val haptic = LocalHapticEngine.current

    StudioFocusedSheet(
        title = "Share or Import Theme",
        subtitle = "Pure declarative JSON or MOT1: text codes — no remote assets.",
        onDismiss = onDismiss,
    ) {
        StudioInsetGroup(containerColor = palette.raised) {
            SheetActionRow(
                icon = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                title = if (copiedFeedback) "Copied MOT1: Code" else "Copy MOT1: Code",
                subtitle = "Compact shareable text code for the current preview",
                iconTint = if (copiedFeedback) palette.positive else palette.accent,
                onClick = {
                    haptic.modeDetent()
                    onCopyShareCode()
                },
            )
            HairlineDivider(startIndent = 56.dp)

            SheetActionRow(
                icon = Icons.Rounded.ContentPaste,
                title = "Paste Code",
                subtitle = "Preview a MOT1: share code or raw JSON payload",
                onClick = {
                    haptic.subtleTap()
                    onDismiss()
                    onOpenPasteDialog()
                },
            )
            HairlineDivider(startIndent = 56.dp)

            SheetActionRow(
                icon = Icons.Rounded.FileUpload,
                title = "Export .mottheme.json",
                subtitle = "Save theme file locally via Android file picker",
                onClick = {
                    haptic.subtleTap()
                    onExportThemeJson()
                },
            )
            HairlineDivider(startIndent = 56.dp)

            SheetActionRow(
                icon = Icons.Rounded.FileDownload,
                title = "Import .mottheme.json",
                subtitle = "Load a theme file into live preview",
                onClick = {
                    haptic.subtleTap()
                    onImportThemeJson()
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

// =============================================================================
// 2. CUSTOM BACKGROUND PHOTO SHEET
// =============================================================================

@Composable
internal fun WallpaperSettingsSheet(
    preferences: UserPreferences,
    isImportingWallpaper: Boolean,
    wallpaperError: String?,
    onChooseWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onWallpaperScrimAlphaChange: (Float) -> Unit,
    onDismissWallpaperError: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val hasWallpaper = !preferences.wallpaperPath.isNullOrBlank()
    val scrimAlpha = preferences.wallpaperScrimAlpha.coerceIn(
        StudioViewModel.MIN_WALLPAPER_SCRIM_ALPHA,
        StudioViewModel.MAX_WALLPAPER_SCRIM_ALPHA,
    )

    StudioFocusedSheet(
        title = "Custom Background Photo",
        subtitle = when {
            isImportingWallpaper -> "Optimizing photo locally…"
            hasWallpaper -> "Active behind Today, Timeline, Insights & Studio"
            else -> "Downsampled offline via Android SAF · zero storage permissions"
        },
        onDismiss = onDismiss,
    ) {
        StudioInsetGroup(containerColor = palette.raised) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .clip(shapes.control)
                            .background(palette.accentContainer)
                            .tactilePressScale(pressedScale = 0.96f)
                            .clickable(
                                enabled = !isImportingWallpaper,
                                role = Role.Button,
                                onClickLabel = "Choose custom background photo",
                            ) {
                                haptic.modeDetent()
                                onChooseWallpaper()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        if (isImportingWallpaper) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.accent,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = if (hasWallpaper) "Replace Photo" else "Choose Photo",
                            style = typography.label,
                            color = palette.accent,
                            maxLines = 1,
                        )
                    }

                    if (hasWallpaper) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 50.dp)
                                .clip(shapes.control)
                                .background(palette.danger.copy(alpha = 0.14f))
                                .tactilePressScale(pressedScale = 0.96f)
                                .clickable(
                                    enabled = !isImportingWallpaper,
                                    role = Role.Button,
                                    onClickLabel = "Clear custom background photo",
                                ) {
                                    haptic.subtleTap()
                                    onClearWallpaper()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = palette.danger,
                                modifier = Modifier.size(17.dp),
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
                            .clickable(onClick = onDismissWallpaperError)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
}

// =============================================================================
// 3. ACCENT & SUBJECT COLORS SHEET
// =============================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorsSettingsSheet(
    draftSpec: ThemeSpecV1,
    contrastAudit: ThemeContrastAudit,
    dynamicColorMode: DynamicColorMode,
    onSelectAccentHex: (String) -> Boolean,
    onDynamicColorModeChange: (DynamicColorMode) -> Unit,
    onSelectSubjectSlotHex: (slotIndex: Int, hex: String) -> Boolean,
    onAutoFixContrast: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val curatedSwatches = if (draftSpec.isDark) CURATED_DARK_ACCENT_SWATCHES else CURATED_LIGHT_ACCENT_SWATCHES
    var accentHexInput by remember(draftSpec.accentHex) { mutableStateOf(draftSpec.accentHex) }
    var accentHexError by remember { mutableStateOf<String?>(null) }

    var selectedSlotIndex by remember { mutableIntStateOf(0) }
    val selectedSlotHex = draftSpec.subjectSlotsHex.getOrElse(selectedSlotIndex) { "#6BA3FF" }
    var slotHexInput by remember(selectedSlotIndex, selectedSlotHex) { mutableStateOf(selectedSlotHex) }
    var slotHexError by remember { mutableStateOf<String?>(null) }

    StudioFocusedSheet(
        title = "Accent & Subject Colors",
        subtitle = "Perceptually balanced OKLCH tokens with automatic contrast guard.",
        onDismiss = onDismiss,
    ) {
        // Low-contrast banner ONLY when contrast fails AA (with 1-tap Auto-Fix)
        if (!contrastAudit.passesAll) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(palette.warning.copy(alpha = 0.14f))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = palette.warning,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "${contrastAudit.issues.size} contrast warnings",
                        style = typography.label,
                        color = palette.warning,
                    )
                    Text(
                        text = "Balance lightness automatically for crisp legibility.",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(shapes.pill)
                        .background(palette.warning.copy(alpha = 0.22f))
                        .tactilePressScale(pressedScale = 0.95f)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Auto-fix contrast",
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
                        tint = palette.warning,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Auto-Fix",
                        style = typography.label,
                        color = palette.warning,
                    )
                }
            }
        }

        // Primary Accent
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSectionTitle(text = "Primary accent")
            StudioInsetGroup(containerColor = palette.raised) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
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
                        label = "Custom accent hex",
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
        }

        // Material You Dynamic Color
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSectionTitle(text = "Material You")
            StudioInsetGroup(containerColor = palette.raised) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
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
                                DynamicColorMode.ACCENT_ONLY -> "Accent"
                                DynamicColorMode.FULL_TONAL -> "Full Tonal"
                            }
                        },
                    )
                }
            }
        }

        // 12-Slot OKLCH Subject Palette
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Subject palette",
                    style = typography.label,
                    color = palette.inkSecondary,
                )
                Row(
                    modifier = Modifier
                        .clip(shapes.pill)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Auto-fix all contrast ratios",
                        ) {
                            haptic.modeDetent()
                            onAutoFixContrast()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Balance contrast",
                        style = typography.caption,
                        color = palette.accent,
                    )
                }
            }

            StudioInsetGroup(containerColor = palette.raised) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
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
                                                    else -> Color.Transparent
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

                    HairlineDivider()

                    val slotRatio = remember(selectedSlotHex, draftSpec.effectiveCanvasHex, draftSpec.surfaceRaisedHex) {
                        val r1 = runCatching {
                            OklchContrastSolver.contrastRatio(selectedSlotHex, draftSpec.effectiveCanvasHex)
                        }.getOrDefault(1.0)
                        val r2 = runCatching {
                            OklchContrastSolver.contrastRatio(selectedSlotHex, draftSpec.surfaceRaisedHex)
                        }.getOrDefault(1.0)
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
                        if (!slotPasses) {
                            Text(
                                text = "Low contrast",
                                style = typography.caption,
                                color = palette.warning,
                            )
                        }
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
                                sizeDp = 32,
                                onClick = {
                                    haptic.subtleTap()
                                    slotHexError = null
                                    onSelectSubjectSlotHex(selectedSlotIndex, swatch.hex)
                                },
                            )
                        }
                    }

                    HexInputRow(
                        label = "Slot ${selectedSlotIndex + 1} hex",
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
}

// =============================================================================
// 4. TYPOGRAPHY SHEET
// =============================================================================

private val TYPOGRAPHY_PAIRING_SPECS: List<Triple<ThemeTypographyPairing, String, String>> = listOf(
    Triple(ThemeTypographyPairing.SWISS_SANS, "Swiss Sans", "Optical neo-grotesk precision & calm clarity"),
    Triple(ThemeTypographyPairing.EDITORIAL_SERIF, "Editorial Serif", "Literary serif headers paired with tabular numerals"),
    Triple(ThemeTypographyPairing.MONO_CHRONO, "Mono Chrono", "Instrument monospace chronometer & telemetry digits"),
    Triple(ThemeTypographyPairing.ROUNDED_CLEAN, "Rounded Clean", "Open-tracked gentle sans for daylight focus"),
)

@Composable
internal fun TypographySettingsSheet(
    selectedPairing: ThemeTypographyPairing,
    onSelectTypographyPairing: (ThemeTypographyPairing) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    StudioFocusedSheet(
        title = "Typography",
        subtitle = "Tabular numerals stay locked across all timers and charts.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TYPOGRAPHY_PAIRING_SPECS.forEach { (pairing, title, description) ->
                val isSelected = selectedPairing == pairing
                val previewType = remember(pairing) {
                    studyTrackerTypographyForPairing(pairing.toDesignSystem())
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(if (isSelected) palette.accentContainer else palette.raised)
                        .then(
                            if (isSelected) {
                                Modifier.border(1.5.dp, palette.accent, shapes.card)
                            } else {
                                Modifier
                            },
                        )
                        .tactilePressScale(pressedScale = 0.985f)
                        .semantics { selected = isSelected }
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
        }
    }
}

// =============================================================================
// 5. CORNER STYLE, DENSITY & SURFACE FROST SHEET
// =============================================================================

@Composable
internal fun CornerDensitySettingsSheet(
    draftSpec: ThemeSpecV1,
    reduceTransparency: Boolean,
    onCornerStyleChange: (ThemeCornerStyle) -> Unit,
    onDensityChange: (ThemeDensity) -> Unit,
    onBlurRadiusChange: (blurDp: Float, recordHistory: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    var isBlurDragging by remember { mutableStateOf(false) }

    StudioFocusedSheet(
        title = "Corner Style & Density",
        subtitle = "Adjust geometry curvature, spacing cadence, and satin frost.",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSectionTitle(text = "Corner style")
            StudioInsetGroup(containerColor = palette.raised) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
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
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSectionTitle(text = "Layout density")
            StudioInsetGroup(containerColor = palette.raised) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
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

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSectionTitle(text = "Surface frost")
            StudioInsetGroup(containerColor = palette.raised) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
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
                        enabled = !reduceTransparency,
                    )
                }
            }
        }
    }
}

// =============================================================================
// 6. OLED DIM SETTINGS SHEET
// =============================================================================

@Composable
internal fun OledDimSettingsSheet(
    preferences: UserPreferences,
    onOledDimLuminanceChange: (Float) -> Unit,
    onOledDimNightAmberChange: (Boolean) -> Unit,
    onOledDimHideSecondsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val lum = preferences.oledDimLuminance.coerceIn(
        StudioViewModel.MIN_OLED_DIM_LUMINANCE,
        StudioViewModel.MAX_OLED_DIM_LUMINANCE,
    )
    val sampleColor = (if (preferences.oledDimNightAmber) Color(0xFFFFA54F) else Color.White)
        .copy(alpha = lum)
    val sampleDigits = if (preferences.oledDimHideSeconds) "01:14" else "01:14:28"

    StudioFocusedSheet(
        title = "OLED Dim Settings",
        subtitle = "Pure #000000 low-luminance display for quiet desk focus.",
        onDismiss = onDismiss,
    ) {
        // Live #000000 specimen preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(shapes.card)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = sampleDigits,
                style = typography.focusHeroTimer.copy(
                    fontSize = 36.sp,
                    lineHeight = 40.sp,
                    fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                ),
                color = sampleColor,
            )
        }

        StudioInsetGroup(containerColor = palette.raised) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                TactilePillSlider(
                    value = lum,
                    onValueChange = onOledDimLuminanceChange,
                    label = "Dim Luminance",
                    valueText = "${(lum * 100f).roundToInt()}%",
                    valueRange = StudioViewModel.MIN_OLED_DIM_LUMINANCE..StudioViewModel.MAX_OLED_DIM_LUMINANCE,
                    steps = 29,
                )
            }

            HairlineDivider(startIndent = 56.dp)

            StudioSwitchRow(
                icon = Icons.Rounded.Bedtime,
                title = "Night Amber Tint",
                subtitle = "Low-blue warm amber digits for late-night sessions",
                checked = preferences.oledDimNightAmber,
                onCheckedChange = {
                    haptic.subtleTap()
                    onOledDimNightAmberChange(it)
                },
            )

            HairlineDivider(startIndent = 56.dp)

            StudioSwitchRow(
                icon = Icons.Rounded.TimerOff,
                title = "Hide Seconds in Dim Mode",
                subtitle = "Calm minute-only cadence with lower display wake rate",
                checked = preferences.oledDimHideSeconds,
                onCheckedChange = {
                    haptic.subtleTap()
                    onOledDimHideSecondsChange(it)
                },
            )
        }
    }
}

// =============================================================================
// SHARED SHEET SUB-CONTROLS
// =============================================================================

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    iconTint: Color = StudyTrackerThemeTokens.palette.accent,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .tactilePressScale(pressedScale = 0.985f)
            .clickable(role = Role.Button, onClick = onClick)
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
                tint = iconTint,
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
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    .tactilePressScale(pressedScale = 0.95f)
                    .clickable(role = Role.Button, onClick = onApply)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
