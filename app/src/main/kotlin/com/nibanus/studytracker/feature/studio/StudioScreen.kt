package com.nibanus.studytracker.feature.studio

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nibanus.studytracker.core.designsystem.components.VerticalHairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.feature.calendar.CalendarImportScreen
import com.nibanus.studytracker.ui.STUDIO_SIDE_BY_SIDE_BREAKPOINT_DP
import kotlinx.coroutines.delay

private enum class StudioActiveSheet {
    NONE,
    SHARE_IMPORT,
    WALLPAPER,
    COLORS,
    TYPOGRAPHY,
    CORNER_DENSITY,
    OLED_DIM,
}

/**
 * Apple-Calm Live Custom Theme Studio & Open Data Portability Hub.
 *
 * Preserves the exact public signature called by `MainShell.kt` while binding directly to
 * [StudioViewModel] for 120fps live draft preview, Undo history, WCAG AA contrast auditing,
 * progressive-disclosure focused sheets, `MOT1:` / `.mottheme.json` sharing, and zero-permission
 * Android SAF backup/export.
 */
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
    viewModel: StudioViewModel = hiltViewModel(),
    uiStateOverride: StudioUiState? = null,
) {
    val uiState = uiStateOverride ?: viewModel.uiState.collectAsStateWithLifecycle().value
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val spacing = StudyTrackerThemeTokens.spacing
    val haptic = LocalHapticEngine.current
    val context = LocalContext.current

    // Keep callback reference live for MainShell compatibility without triggering unused-parameter warnings.
    val legacyStarterCallback = onApplyStarterTheme
    val horizontalMargin = spacing.screenHorizontal.coerceAtLeast(22.dp)

    var selectedTab by rememberSaveable { mutableStateOf(StudioEditorTab.THEMES) }
    var activeSheet by rememberSaveable { mutableStateOf(StudioActiveSheet.NONE) }
    var showPortabilitySheet by rememberSaveable { mutableStateOf(false) }
    var showCalendarImportSheet by rememberSaveable { mutableStateOf(false) }
    var showPasteDialog by rememberSaveable { mutableStateOf(false) }
    var showSaveNameDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteTheme by remember { mutableStateOf<ThemeSpecV1?>(null) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1_800L)
            copiedFeedback = false
        }
    }

    // SAF launcher: Export current draft as `.mottheme.json` strictly on Dispatchers.IO
    val exportThemeJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportThemeJsonToStream { context.contentResolver.openOutputStream(uri) }
        }
    }

    // SAF launcher: Import `.mottheme.json` bounded to 32 KB strictly on Dispatchers.IO
    val importThemeJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importThemeJsonFromStream { context.contentResolver.openInputStream(uri) }
        }
    }

    // SAF launcher: Pick custom background photo (zero storage permissions, downsampled on IO)
    val pickWallpaperLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importWallpaper { context.contentResolver.openInputStream(uri) }
        }
    }

    val activePrefs = preferences

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        // 1. Serene Top Toolbar (idle: ONLY Backup icon; editing: Undo + accent Apply pill)
        StudioTopToolbar(
            canUndo = uiState.canUndo,
            hasUnsavedChanges = uiState.hasUnsavedChanges,
            onUndo = viewModel::undo,
            onOpenPortability = { showPortabilitySheet = true },
            onApplyClick = {
                val draft = uiState.draftSpec
                val starter = StarterThemes.findById(draft.id)
                val needsCustomName = starter != null && draft != starter && uiState.hasUnsavedChanges
                if (needsCustomName) {
                    showSaveNameDialog = true
                } else {
                    if (starter != null && draft == starter && !uiState.hasUnsavedChanges) {
                        legacyStarterCallback(
                            starter.id,
                            draft.oledTrueBlack,
                            if (starter.isDark) ThemeAppearanceMode.DARK else ThemeAppearanceMode.LIGHT,
                        )
                    } else {
                        viewModel.applyDraftAsActive()
                    }
                }
            },
        )

        // 2 & 3. Adaptive Viewport:
        // - Wide (>= 680.dp): Side-by-side split view (Left 44% Live Preview | Right 56% 3-Segment Editor)
        // - Portrait phones (< 680.dp): Crisp 144.dp Live Preview + spacious 3-segment scrollable editor
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val isWideSplit = maxWidth >= STUDIO_SIDE_BY_SIDE_BREAKPOINT_DP.dp
            val isCompactHeight = maxHeight < 480.dp

            val editorDeck: @Composable (Modifier) -> Unit = { deckModifier ->
                Column(modifier = deckModifier) {
                    StudioEditorTabBar(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = horizontalMargin,
                            end = horizontalMargin,
                            top = 14.dp,
                            bottom = bottomContentPadding + 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (selectedTab) {
                            StudioEditorTab.THEMES -> themesEditorItems(
                                starterThemes = uiState.starterThemes,
                                customThemes = uiState.customThemes,
                                draftSpec = uiState.draftSpec,
                                lastImportResult = uiState.lastImportResult,
                                onSelectStarterTheme = viewModel::selectStarterTheme,
                                onSelectCustomTheme = viewModel::selectCustomTheme,
                                onRequestDeleteCustomTheme = { pendingDeleteTheme = it },
                                onOpenShareImportSheet = { activeSheet = StudioActiveSheet.SHARE_IMPORT },
                                onDismissImportFeedback = viewModel::clearImportFeedback,
                            )

                            StudioEditorTab.STYLE -> styleEditorItems(
                                preferences = activePrefs,
                                draftSpec = uiState.draftSpec,
                                contrastAudit = uiState.contrastAudit,
                                isImportingWallpaper = uiState.isImportingWallpaper,
                                onAppearanceModeChange = onAppearanceModeChange,
                                onOledTrueBlackChange = { enabled ->
                                    viewModel.updateDraft { it.copy(oledTrueBlack = enabled) }
                                },
                                onOpenWallpaperSheet = { activeSheet = StudioActiveSheet.WALLPAPER },
                                onOpenColorsSheet = { activeSheet = StudioActiveSheet.COLORS },
                                onOpenTypographySheet = { activeSheet = StudioActiveSheet.TYPOGRAPHY },
                                onOpenCornerDensitySheet = { activeSheet = StudioActiveSheet.CORNER_DENSITY },
                                onHapticsChange = onHapticsChange,
                                onReduceTransparencyChange = onReduceTransparencyChange,
                            )

                            StudioEditorTab.CLOCK -> clockEditorItems(
                                preferences = activePrefs,
                                draftSpec = uiState.draftSpec,
                                onSelectTimerFace = { faceId ->
                                    viewModel.setActiveTimerFace(faceId)
                                    onTimerFaceChange(faceId)
                                },
                                onOpenOledDimSheet = { activeSheet = StudioActiveSheet.OLED_DIM },
                            )
                        }
                    }
                }
            }

            if (isWideSplit) {
                Row(modifier = Modifier.fillMaxSize()) {
                    StudioLivePreviewStage(
                        draftSpec = uiState.draftSpec,
                        committedSpec = uiState.committedSpec,
                        contrastAudit = uiState.contrastAudit,
                        hasUnsavedChanges = uiState.hasUnsavedChanges,
                        preferences = activePrefs,
                        onAutoFixContrast = viewModel::autoFixContrast,
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                            .padding(
                                top = 8.dp,
                                bottom = bottomContentPadding.coerceIn(16.dp, 96.dp),
                            ),
                    )

                    VerticalHairlineDivider(topIndent = 8.dp, bottomIndent = 16.dp)

                    editorDeck(
                        Modifier
                            .weight(0.56f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                val portraitPagerHeight = if (isCompactHeight) 120.dp else 144.dp

                Column(modifier = Modifier.fillMaxSize()) {
                    StudioLivePreviewStage(
                        draftSpec = uiState.draftSpec,
                        committedSpec = uiState.committedSpec,
                        contrastAudit = uiState.contrastAudit,
                        hasUnsavedChanges = uiState.hasUnsavedChanges,
                        preferences = activePrefs,
                        onAutoFixContrast = viewModel::autoFixContrast,
                        pagerHeight = portraitPagerHeight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 4.dp),
                    )

                    editorDeck(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        }
    }

    // Focused Progressive-Disclosure Detail Sheets (Non-Blurred Elevated ModalBottomSheet)
    when (activeSheet) {
        StudioActiveSheet.NONE -> Unit

        StudioActiveSheet.SHARE_IMPORT -> ShareImportThemeSheet(
            copiedFeedback = copiedFeedback,
            lastImportResult = uiState.lastImportResult,
            onCopyShareCode = {
                val code = viewModel.exportShareCode()
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("YAST Theme", code))
                copiedFeedback = true
            },
            onOpenPasteDialog = {
                viewModel.clearImportFeedback()
                showPasteDialog = true
            },
            onExportThemeJson = {
                val slug = uiState.draftSpec.name
                    .lowercase()
                    .replace(Regex("[^a-z0-9]+"), "-")
                    .trim('-')
                    .ifEmpty { "custom-theme" }
                exportThemeJsonLauncher.launch("$slug.mottheme.json")
            },
            onImportThemeJson = {
                importThemeJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onDismissImportFeedback = viewModel::clearImportFeedback,
            onDismiss = { activeSheet = StudioActiveSheet.NONE },
        )

        StudioActiveSheet.WALLPAPER -> WallpaperSettingsSheet(
            preferences = activePrefs,
            isImportingWallpaper = uiState.isImportingWallpaper,
            wallpaperError = uiState.wallpaperError,
            onChooseWallpaper = {
                pickWallpaperLauncher.launch(arrayOf("image/*"))
            },
            onClearWallpaper = viewModel::clearWallpaper,
            onWallpaperScrimAlphaChange = viewModel::setWallpaperScrimAlpha,
            onDismissWallpaperError = viewModel::clearWallpaperError,
            onDismiss = { activeSheet = StudioActiveSheet.NONE },
        )

        StudioActiveSheet.COLORS -> ColorsSettingsSheet(
            draftSpec = uiState.draftSpec,
            contrastAudit = uiState.contrastAudit,
            dynamicColorMode = uiState.draftSpec.dynamicColorMode,
            onSelectAccentHex = viewModel::updateAccentHex,
            onDynamicColorModeChange = { mode ->
                viewModel.setDynamicColorMode(mode)
                onDynamicColorChange(mode != DynamicColorMode.OFF)
            },
            onSelectSubjectSlotHex = viewModel::updateSubjectSlotColor,
            onAutoFixContrast = viewModel::autoFixContrast,
            onDismiss = { activeSheet = StudioActiveSheet.NONE },
        )

        StudioActiveSheet.TYPOGRAPHY -> TypographySettingsSheet(
            selectedPairing = uiState.draftSpec.typographyPairing,
            onSelectTypographyPairing = { pairing ->
                viewModel.updateDraft { it.copy(typographyPairing = pairing) }
            },
            onDismiss = { activeSheet = StudioActiveSheet.NONE },
        )

        StudioActiveSheet.CORNER_DENSITY -> CornerDensitySettingsSheet(
            draftSpec = uiState.draftSpec,
            reduceTransparency = activePrefs.reduceTransparency,
            onCornerStyleChange = { style ->
                viewModel.updateDraft { it.copy(cornerStyle = style) }
            },
            onDensityChange = { density ->
                viewModel.updateDraft { it.copy(density = density) }
            },
            onBlurRadiusChange = { blurDp, recordHistory ->
                viewModel.updateDraft(recordHistory = recordHistory) {
                    it.copy(blurRadiusDp = blurDp)
                }
            },
            onDismiss = { activeSheet = StudioActiveSheet.NONE },
        )

        StudioActiveSheet.OLED_DIM -> OledDimSettingsSheet(
            preferences = activePrefs,
            onOledDimLuminanceChange = viewModel::setOledDimLuminance,
            onOledDimNightAmberChange = viewModel::setOledDimNightAmber,
            onOledDimHideSecondsChange = viewModel::setOledDimHideSeconds,
            onDismiss = { activeSheet = StudioActiveSheet.NONE },
        )
    }

    // Open Data Portability Sheet (Non-Blurred Elevated ModalBottomSheet, Android SAF on Dispatchers.IO)
    if (showPortabilitySheet) {
        DataPortabilitySheet(
            status = uiState.portabilityStatus,
            autoBackupTreeUri = activePrefs.autoBackupTreeUri,
            autoBackupFrequencyDays = activePrefs.autoBackupFrequencyDays,
            lastAutoBackupUtcMs = activePrefs.lastAutoBackupUtcMs,
            onAutoBackupFolderSelected = viewModel::setAutoBackupFolder,
            onClearAutoBackupFolder = viewModel::clearAutoBackupFolder,
            onAutoBackupFrequencyChange = viewModel::setAutoBackupFrequency,
            onExportSessionsCsv = { opener -> viewModel.exportSessionsCsv(opener) },
            onExportDailySummaryCsv = { opener -> viewModel.exportDailySummaryCsv(opener) },
            onExportJson = { opener -> viewModel.exportJson(opener) },
            onExportMotBackup = { opener -> viewModel.exportMotBackup(opener) },
            onExportRawSqlite = { opener -> viewModel.exportRawSqlite(opener) },
            onRestoreBackup = { opener -> viewModel.restoreBackup(opener) },
            onClearStatus = viewModel::clearPortabilityStatus,
            onOpenCalendarImport = {
                showPortabilitySheet = false
                showCalendarImportSheet = true
            },
            onDismiss = { showPortabilitySheet = false },
        )
    }

    if (showCalendarImportSheet) {
        CalendarImportScreen(
            onDismiss = { showCalendarImportSheet = false },
        )
    }

    // Paste MOT1: / JSON Import Dialog
    if (showPasteDialog) {
        var rawInput by remember { mutableStateOf("") }
        var inlineError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = palette.elevated,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            shape = shapes.card,
            title = {
                Text(text = "Import Theme Code or JSON", style = typography.title)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a MOT1: compact share code or .mottheme.json payload to load into live preview.",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    OutlinedTextField(
                        value = rawInput,
                        onValueChange = {
                            rawInput = it
                            inlineError = null
                        },
                        minLines = 3,
                        maxLines = 6,
                        placeholder = {
                            Text("MOT1:… or { \"schemaVersion\": 1, … }", style = typography.bodyCompact)
                        },
                        shape = shapes.control,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.hairline,
                            focusedTextColor = palette.inkPrimary,
                            unfocusedTextColor = palette.inkPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (inlineError != null) {
                        Text(
                            text = inlineError!!,
                            style = typography.caption,
                            color = palette.danger,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (val res = viewModel.importShareCodeOrJson(rawInput)) {
                            is ThemeImportResult.Success -> {
                                haptic.modeDetent()
                                showPasteDialog = false
                            }
                            is ThemeImportResult.Error -> {
                                inlineError = res.message
                            }
                        }
                    },
                ) {
                    Text("Preview Theme", style = typography.label, color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("Cancel", style = typography.label, color = palette.inkSecondary)
                }
            },
        )
    }

    // Save Forked Custom Theme Name Dialog
    if (showSaveNameDialog) {
        var customName by remember(uiState.draftSpec.name) {
            mutableStateOf("${uiState.draftSpec.name} Custom")
        }

        AlertDialog(
            onDismissRequest = { showSaveNameDialog = false },
            containerColor = palette.elevated,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            shape = shapes.card,
            title = {
                Text(text = "Save Custom Theme", style = typography.title)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Built-in starter presets stay pristine. Save your customized theme to apply it across YAST.",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { if (it.length <= 48) customName = it },
                        singleLine = true,
                        label = { Text("Theme Name", style = typography.caption) },
                        shape = shapes.control,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.hairline,
                            focusedTextColor = palette.inkPrimary,
                            unfocusedTextColor = palette.inkPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.modeDetent()
                        showSaveNameDialog = false
                        viewModel.applyDraftAsActive(customName = customName)
                    },
                ) {
                    Text("Save & Apply", style = typography.label, color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveNameDialog = false }) {
                    Text("Cancel", style = typography.label, color = palette.inkSecondary)
                }
            },
        )
    }

    // Delete Custom Theme Confirmation
    val toDelete = pendingDeleteTheme
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteTheme = null },
            containerColor = palette.elevated,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            shape = shapes.card,
            title = {
                Text(text = "Delete \"${toDelete.name}\"?", style = typography.title)
            },
            text = {
                Text(
                    text = "This removes the saved custom theme from your local library.",
                    style = typography.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteTheme = null
                        haptic.modeDetent()
                        viewModel.deleteCustomTheme(toDelete.id)
                    },
                ) {
                    Text("Delete", style = typography.label, color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTheme = null }) {
                    Text("Cancel", style = typography.label, color = palette.inkSecondary)
                }
            },
        )
    }
}
