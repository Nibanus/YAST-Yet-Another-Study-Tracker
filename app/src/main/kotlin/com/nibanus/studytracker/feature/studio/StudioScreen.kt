package com.nibanus.studytracker.feature.studio

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.VerticalHairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.ui.STUDIO_SIDE_BY_SIDE_BREAKPOINT_DP
import kotlinx.coroutines.delay

/**
 * Phase 3 Live Custom Theme Studio & Open Data Portability Hub
 * (`docs/plan/05-ui-ux-craft-upgrade.md` §4.2 & `docs/plan/04-analytics-themes.md` §1.7, §2.1–2.5).
 *
 * Preserves the exact public signature called by `MainShell.kt` while binding directly to the
 * shared [StudioViewModel] for 120fps live draft preview, 30-step Undo/Redo, WCAG AA contrast
 * auditing, `MOT1:` / `.mottheme.json` sharing, and zero-permission Android SAF backup/export.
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
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val spacing = StudyTrackerThemeTokens.spacing
    val haptic = LocalHapticEngine.current
    val context = LocalContext.current

    var selectedTab by rememberSaveable { mutableStateOf(StudioEditorTab.PRESETS) }
    var showPortabilitySheet by rememberSaveable { mutableStateOf(false) }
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

    // Keep effective preferences synced with the parameter passed from MainShell
    val activePrefs = preferences

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.ground),
    ) {
        // 1. Compact Top Toolbar
        StudioTopToolbar(
            canUndo = uiState.canUndo,
            canRedo = uiState.canRedo,
            hasUnsavedChanges = uiState.hasUnsavedChanges,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onOpenPortability = { showPortabilitySheet = true },
            onApplyClick = {
                val draft = uiState.draftSpec
                val starter = StarterThemes.findById(draft.id)
                val needsCustomName = starter != null && draft != starter && uiState.hasUnsavedChanges
                if (needsCustomName) {
                    showSaveNameDialog = true
                } else {
                    viewModel.applyDraftAsActive()
                }
            },
        )

        // 2 & 3. Adaptive Viewport:
        // - Wide (>= 680.dp): Side-by-side split view (Left 44% Live 3-Card Preview | Right 56% 5-Tab Editor)
        // - Compact (< 680.dp): Vertical stacked preview + 5-tab editor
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
                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = spacing.screenHorizontal,
                            end = spacing.screenHorizontal,
                            top = 10.dp,
                            bottom = bottomContentPadding + 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item(key = "studio_tab_${selectedTab.name}") {
                            when (selectedTab) {
                                StudioEditorTab.PRESETS -> PresetsEditorTab(
                                    starterThemes = uiState.starterThemes,
                                    customThemes = uiState.customThemes,
                                    draftSpec = uiState.draftSpec,
                                    lastImportResult = uiState.lastImportResult,
                                    copiedFeedback = copiedFeedback,
                                    onSelectStarterTheme = { starter ->
                                        viewModel.selectStarterTheme(starter)
                                    },
                                    onSelectCustomTheme = viewModel::selectCustomTheme,
                                    onRequestDeleteCustomTheme = { pendingDeleteTheme = it },
                                    onCopyShareCode = {
                                        val code = viewModel.exportShareCode()
                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                        cm?.setPrimaryClip(ClipData.newPlainText("Study Tracker Theme", code))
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
                                )

                                StudioEditorTab.SURFACES -> SurfacesEditorTab(
                                    preferences = activePrefs,
                                    draftSpec = uiState.draftSpec,
                                    onAppearanceModeChange = onAppearanceModeChange,
                                    onOledTrueBlackChange = { enabled ->
                                        viewModel.updateDraft { it.copy(oledTrueBlack = enabled) }
                                    },
                                    onBlurRadiusChange = { blurDp, recordHistory ->
                                        viewModel.updateDraft(recordHistory = recordHistory) {
                                            it.copy(blurRadiusDp = blurDp)
                                        }
                                    },
                                    onReduceTransparencyChange = onReduceTransparencyChange,
                                    onCornerStyleChange = { style ->
                                        viewModel.updateDraft { it.copy(cornerStyle = style) }
                                    },
                                    onDensityChange = { density ->
                                        viewModel.updateDraft { it.copy(density = density) }
                                    },
                                )

                                StudioEditorTab.COLORS -> ColorsEditorTab(
                                    draftSpec = uiState.draftSpec,
                                    contrastAudit = uiState.contrastAudit,
                                    dynamicColorMode = uiState.draftSpec.dynamicColorMode,
                                    onSelectAccentHex = viewModel::updateAccentHex,
                                    onDynamicColorModeChange = { mode ->
                                        viewModel.setDynamicColorMode(mode)
                                        onDynamicColorChange(mode != com.nibanus.studytracker.core.model.DynamicColorMode.OFF)
                                    },
                                    onSelectSubjectSlotHex = viewModel::updateSubjectSlotColor,
                                    onAutoFixContrast = viewModel::autoFixContrast,
                                )

                                StudioEditorTab.TYPE -> TypeEditorTab(
                                    draftSpec = uiState.draftSpec,
                                    hapticsEnabled = activePrefs.hapticsEnabled,
                                    onSelectTypographyPairing = { pairing ->
                                        viewModel.updateDraft { it.copy(typographyPairing = pairing) }
                                    },
                                    onHapticsChange = onHapticsChange,
                                )

                                StudioEditorTab.CLOCK -> ClockEditorTab(
                                    preferences = activePrefs,
                                    draftSpec = uiState.draftSpec,
                                    onSelectTimerFace = { faceId ->
                                        viewModel.setActiveTimerFace(faceId)
                                        onTimerFaceChange(faceId)
                                    },
                                    onOledDimLuminanceChange = viewModel::setOledDimLuminance,
                                    onOledDimNightAmberChange = viewModel::setOledDimNightAmber,
                                    onOledDimHideSecondsChange = viewModel::setOledDimHideSeconds,
                                )
                            }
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
                        preferences = activePrefs,
                        onAutoFixContrast = viewModel::autoFixContrast,
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                            .padding(
                                top = 6.dp,
                                bottom = bottomContentPadding.coerceIn(16.dp, 96.dp),
                            ),
                    )

                    VerticalHairlineDivider(topIndent = 6.dp, bottomIndent = 12.dp)

                    editorDeck(
                        Modifier
                            .weight(0.56f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                val previewWeight = if (isCompactHeight) 0.36f else 0.42f
                val editorWeight = 1f - previewWeight

                Column(modifier = Modifier.fillMaxSize()) {
                    StudioLivePreviewStage(
                        draftSpec = uiState.draftSpec,
                        committedSpec = uiState.committedSpec,
                        contrastAudit = uiState.contrastAudit,
                        preferences = activePrefs,
                        onAutoFixContrast = viewModel::autoFixContrast,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(previewWeight)
                            .padding(bottom = 8.dp),
                    )

                    HairlineDivider()

                    editorDeck(
                        Modifier
                            .fillMaxWidth()
                            .weight(editorWeight),
                    )
                }
            }
        }
    }

    // Open Data Portability Sheet (Non-Blurred Elevated ModalBottomSheet, Android SAF on Dispatchers.IO)
    if (showPortabilitySheet) {
        DataPortabilitySheet(
            status = uiState.portabilityStatus,
            onExportSessionsCsv = { opener -> viewModel.exportSessionsCsv(opener) },
            onExportDailySummaryCsv = { opener -> viewModel.exportDailySummaryCsv(opener) },
            onExportJson = { opener -> viewModel.exportJson(opener) },
            onExportMotBackup = { opener -> viewModel.exportMotBackup(opener) },
            onExportRawSqlite = { opener -> viewModel.exportRawSqlite(opener) },
            onRestoreBackup = { opener -> viewModel.restoreBackup(opener) },
            onClearStatus = viewModel::clearPortabilityStatus,
            onDismiss = { showPortabilitySheet = false },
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
                        text = "Built-in starter presets stay pristine. Save your customized theme to apply it across Study Tracker.",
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
