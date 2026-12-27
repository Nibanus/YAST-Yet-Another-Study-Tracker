package com.nibanus.studytracker.feature.calendar

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.subjectColorForSlot
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.calendar.CalendarDateWindow
import com.nibanus.studytracker.core.model.calendar.CalendarImportCandidate
import com.nibanus.studytracker.core.model.calendar.CalendarImportResult
import com.nibanus.studytracker.core.model.calendar.CalendarImportTarget
import com.nibanus.studytracker.core.model.calendar.DeviceCalendarAccount
import com.nibanus.studytracker.core.model.calendar.ParsedCalendarEvent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SOURCE_ICON_BADGE_SHAPE = RoundedCornerShape(10.dp)
private val EVENT_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val EVENT_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

private val ICS_PICKER_MIME_TYPES: Array<String> = arrayOf(
    "text/calendar",
    "application/zip",
    "application/octet-stream",
    "*/*",
)

/**
 * Full-screen Apple-calm Calendar Import flow supporting:
 * 1. Synced Android Phone Calendars (`READ_CALENDAR` runtime permission)
 * 2. Google Calendar Secret iCal HTTPS links (`https://` / `webcal://`)
 * 3. Local `.ics` and Google Calendar `.zip` archives via Android SAF (`OpenDocument`)
 *
 * Uses pure tonal surfaces (`palette.ground`, `palette.raised`, `palette.elevated`), analytic
 * `RoundedCornerShape` tokens, zero wireframe card borders, sp-only tracking, and strict
 * `Dispatchers.IO` execution for every ContentResolver, SAF stream, and HTTPS transfer.
 */
@Composable
fun CalendarImportScreen(
    onDismiss: () -> Unit,
    viewModel: CalendarImportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val context = LocalContext.current

    var permissionDeniedOnce by rememberSaveable { mutableStateOf(false) }
    var pickingSubjectForCandidateKey by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.onScreenOpened()
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionDeniedOnce = false
            viewModel.refreshCalendarPermissionAndLoad()
        } else {
            permissionDeniedOnce = true
        }
    }

    val icsDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val hintName = extractSafeFileNameHint(uri)
            viewModel.loadFromIcsStream(
                fileName = hintName,
                streamProvider = { context.contentResolver.openInputStream(uri) },
            )
        }
    }

    val handleDismiss: () -> Unit = {
        if (!uiState.isImporting) {
            if (uiState.step == CalendarImportStep.COMPLETE) {
                viewModel.resetForAnotherImport()
            }
            onDismiss()
        }
    }

    val sourceListState = rememberLazyListState()
    val showCompactSourceTitle by remember {
        derivedStateOf { sourceListState.firstVisibleItemIndex > 0 }
    }

    Dialog(
        onDismissRequest = handleDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.ground),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Serene Top Navigation Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .tactilePressScale(pressedScale = 0.92f)
                            .semantics {
                                contentDescription = if (uiState.step == CalendarImportStep.PREVIEW) {
                                    "Back to calendar sources"
                                } else {
                                    "Close calendar import"
                                }
                            }
                            .clickable(
                                enabled = !uiState.isImporting,
                                role = Role.Button,
                                onClickLabel = "Back",
                            ) {
                                haptic.subtleTap()
                                if (uiState.step == CalendarImportStep.PREVIEW) {
                                    viewModel.backToSource()
                                } else {
                                    handleDismiss()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    val topBarTitle = when (uiState.step) {
                        CalendarImportStep.SOURCE -> if (showCompactSourceTitle) "Import from Calendar" else ""
                        CalendarImportStep.PREVIEW -> "Review Events"
                        CalendarImportStep.COMPLETE -> "Import Complete"
                    }

                    Text(
                        text = topBarTitle,
                        style = typography.title,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    if (uiState.step == CalendarImportStep.PREVIEW) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .tactilePressScale(pressedScale = 0.92f)
                                .semantics { contentDescription = "Close calendar import" }
                                .clickable(
                                    enabled = !uiState.isImporting,
                                    role = Role.Button,
                                ) {
                                    haptic.subtleTap()
                                    handleDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                when (uiState.step) {
                    CalendarImportStep.SOURCE -> {
                        CalendarSourceStepContent(
                            uiState = uiState,
                            listState = sourceListState,
                            permissionDeniedOnce = permissionDeniedOnce,
                            onSelectDateWindow = viewModel::selectDateWindow,
                            onRequestCalendarPermission = {
                                calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                            },
                            onRefreshCalendars = viewModel::refreshCalendarPermissionAndLoad,
                            onToggleDeviceCalendar = viewModel::toggleDeviceCalendar,
                            onPreviewDeviceCalendars = viewModel::loadFromDeviceCalendars,
                            onIcalUrlInputChange = viewModel::onIcalUrlInputChange,
                            onFetchIcalUrl = { viewModel.loadFromIcalUrl(saveUrlOnSuccess = true) },
                            onClearSavedIcalUrl = viewModel::clearSavedIcalUrl,
                            onPickIcsFile = { icsDocumentLauncher.launch(ICS_PICKER_MIME_TYPES) },
                            onDismissError = viewModel::clearError,
                        )
                    }

                    CalendarImportStep.PREVIEW -> {
                        CalendarPreviewStepContent(
                            uiState = uiState,
                            onSetDefaultSubject = viewModel::setDefaultSubject,
                            onSetPreviewFilter = viewModel::setPreviewFilter,
                            onSelectAllNew = viewModel::selectAllNew,
                            onDeselectAll = viewModel::deselectAll,
                            onToggleCandidate = viewModel::toggleCandidateSelection,
                            onCycleCandidateTarget = viewModel::cycleCandidateTarget,
                            onOpenSubjectPicker = { candidateKey ->
                                pickingSubjectForCandidateKey = candidateKey
                            },
                            onDismissError = viewModel::clearError,
                            onExecuteImport = viewModel::executeImport,
                        )
                    }

                    CalendarImportStep.COMPLETE -> {
                        val result = uiState.importResult ?: CalendarImportResult(0, 0, 0, 0, 0)
                        CalendarCompleteStepContent(
                            result = result,
                            onImportAnother = viewModel::resetForAnotherImport,
                            onDone = handleDismiss,
                        )
                    }
                }
            }

            // Focused per-candidate Subject Picker Sheet
            val activeCandidateKey = pickingSubjectForCandidateKey
            val activeCandidate = if (activeCandidateKey != null) {
                uiState.candidates.firstOrNull { it.key == activeCandidateKey }
            } else {
                null
            }
            if (activeCandidate != null && uiState.subjects.isNotEmpty()) {
                CandidateSubjectPickerSheet(
                    candidate = activeCandidate,
                    subjects = uiState.subjects,
                    onSelectSubject = { subjectId ->
                        viewModel.setCandidateSubject(activeCandidate.key, subjectId)
                        pickingSubjectForCandidateKey = null
                    },
                    onDismiss = { pickingSubjectForCandidateKey = null },
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Step 1: Source Selection
// -----------------------------------------------------------------------------

@Composable
private fun CalendarSourceStepContent(
    uiState: CalendarImportUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    permissionDeniedOnce: Boolean,
    onSelectDateWindow: (CalendarDateWindow) -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onRefreshCalendars: () -> Unit,
    onToggleDeviceCalendar: (Long) -> Unit,
    onPreviewDeviceCalendars: () -> Unit,
    onIcalUrlInputChange: (String) -> Unit,
    onFetchIcalUrl: () -> Unit,
    onClearSavedIcalUrl: () -> Unit,
    onPickIcsFile: () -> Unit,
    onDismissError: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(
            start = 22.dp,
            end = 22.dp,
            top = 4.dp,
            bottom = 36.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "source_header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Import from Calendar",
                    style = typography.headline.copy(
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        letterSpacing = (-0.5).sp,
                    ),
                    color = palette.inkPrimary,
                )
                Text(
                    text = "Turn calendar events into study sessions, scheduled tasks, and exam D-Days.",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
        }

        if (uiState.errorMessage != null) {
            item(key = "source_error") {
                CalmErrorBanner(
                    message = uiState.errorMessage,
                    onDismiss = onDismissError,
                )
            }
        }

        if (uiState.isLoading) {
            item(key = "source_loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.control)
                        .background(palette.accentContainer)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = palette.accent,
                    )
                    Text(
                        text = "Reading calendar events…",
                        style = typography.bodyCompact,
                        color = palette.inkPrimary,
                    )
                }
            }
        }

        // Date Window Selector
        item(key = "date_window_selector") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Date Window",
                    style = typography.label,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(start = 6.dp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp),
                ) {
                    items(
                        items = CalendarDateWindow.entries,
                        key = { it.name },
                    ) { window ->
                        val isSelected = uiState.dateWindow == window
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) palette.accentContainer else palette.raised,
                                )
                                .tactilePressScale(pressedScale = 0.96f)
                                .semantics {
                                    selected = isSelected
                                }
                                .clickable(
                                    enabled = !uiState.isLoading,
                                    role = Role.Tab,
                                ) {
                                    if (!isSelected) {
                                        haptic.modeDetent()
                                        onSelectDateWindow(window)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = window.label,
                                style = typography.label,
                                color = if (isSelected) palette.accent else palette.inkSecondary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        // Card 1 — Phone Calendar (Google Calendar App)
        item(key = "card_phone_calendar") {
            SourceCardContainer(
                icon = Icons.Rounded.PhoneAndroid,
                iconTint = palette.accent,
                title = "Phone Calendar",
                subtitle = "Reads Google Calendars already synced on your phone — zero login needed.",
            ) {
                if (!uiState.hasCalendarPermission) {
                    PrimaryTonalButton(
                        label = "Grant Calendar Access & Load",
                        enabled = !uiState.isLoading,
                        onClick = {
                            haptic.modeDetent()
                            onRequestCalendarPermission()
                        },
                    )
                    if (permissionDeniedOnce) {
                        Text(
                            text = "Permission was declined — you can still import via Google Calendar Link or an .ics file below.",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }
                } else if (uiState.deviceCalendars.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "No synced calendars found on this device.",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(shapes.chip)
                                .background(palette.elevated)
                                .clickable(enabled = !uiState.isLoading, role = Role.Button) {
                                    haptic.subtleTap()
                                    onRefreshCalendars()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Refresh",
                                style = typography.label,
                                color = palette.inkPrimary,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.control)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.55f else 0.72f)),
                    ) {
                        uiState.deviceCalendars.forEachIndexed { index, account ->
                            val isSelected = account.id in uiState.selectedCalendarIds
                            DeviceCalendarAccountRow(
                                account = account,
                                isSelected = isSelected,
                                enabled = !uiState.isLoading,
                                onToggle = {
                                    haptic.subtleTap()
                                    onToggleDeviceCalendar(account.id)
                                },
                            )
                            if (index < uiState.deviceCalendars.lastIndex) {
                                HairlineDivider(startIndent = 44.dp)
                            }
                        }
                    }

                    PrimaryTonalButton(
                        label = "Preview Events",
                        enabled = uiState.selectedCalendarIds.isNotEmpty() && !uiState.isLoading,
                        onClick = {
                            haptic.modeDetent()
                            onPreviewDeviceCalendars()
                        },
                    )
                }
            }
        }

        // Card 2 — Google Calendar Link (iCal URL)
        item(key = "card_ical_url") {
            SourceCardContainer(
                icon = Icons.Rounded.Link,
                iconTint = palette.positive,
                title = "Google Calendar Link",
                subtitle = "Google Calendar web → Settings → Secret address in iCal format",
            ) {
                OutlinedTextField(
                    value = uiState.icalUrlInput,
                    onValueChange = onIcalUrlInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !uiState.isLoading,
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "https://calendar.google.com/calendar/ical/.../basic.ics",
                            style = typography.bodyCompact,
                            color = palette.inkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    textStyle = typography.bodyCompact.copy(color = palette.inkPrimary),
                    shape = shapes.control,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.hairline,
                        focusedTextColor = palette.inkPrimary,
                        unfocusedTextColor = palette.inkPrimary,
                        cursorColor = palette.accent,
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            if (uiState.icalUrlInput.isNotBlank() && !uiState.isLoading) {
                                onFetchIcalUrl()
                            }
                        },
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        PrimaryTonalButton(
                            label = "Fetch & Preview",
                            enabled = uiState.icalUrlInput.isNotBlank() && !uiState.isLoading,
                            isSecondaryAccent = true,
                            onClick = {
                                haptic.modeDetent()
                                onFetchIcalUrl()
                            },
                        )
                    }

                    if (uiState.hasSavedIcalUrl) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.control)
                                .background(palette.elevated)
                                .tactilePressScale(pressedScale = 0.96f)
                                .clickable(
                                    enabled = !uiState.isLoading,
                                    role = Role.Button,
                                ) {
                                    haptic.subtleTap()
                                    onClearSavedIcalUrl()
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear",
                                style = typography.label,
                                color = palette.inkSecondary,
                            )
                        }
                    }
                }
            }
        }

        // Card 3 — .ics or Google Calendar .zip File
        item(key = "card_ics_file") {
            SourceCardContainer(
                icon = Icons.Rounded.FolderOpen,
                iconTint = palette.warning,
                title = ".ics or .zip File",
                subtitle = "Works with Google Calendar Export, Apple Calendar, Outlook & Notion.",
            ) {
                PrimaryTonalButton(
                    label = "Choose .ics or .zip File",
                    enabled = !uiState.isLoading,
                    isSecondaryAccent = true,
                    onClick = {
                        haptic.subtleTap()
                        onPickIcsFile()
                    },
                )
            }
        }
    }
}

@Composable
private fun SourceCardContainer(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(SOURCE_ICON_BADGE_SHAPE)
                    .background(iconTint.copy(alpha = if (palette.isDark) 0.16f else 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = typography.title,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )
            }
        }

        content()
    }
}

@Composable
private fun DeviceCalendarAccountRow(
    account: DeviceCalendarAccount,
    isSelected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val dotColor = remember(account.colorArgb, palette.accent) {
        if (account.colorArgb == 0) palette.accent else Color(account.colorArgb or 0xFF000000.toInt())
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onToggle,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SelectionCheckCircle(checked = isSelected)

        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = account.displayName,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (account.accountName.isNotBlank() &&
                !account.accountName.equals(account.displayName, ignoreCase = true)
            ) {
                Text(
                    text = account.accountName,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Step 2: Review & Preview Candidates
// -----------------------------------------------------------------------------

@Composable
private fun CalendarPreviewStepContent(
    uiState: CalendarImportUiState,
    onSetDefaultSubject: (String) -> Unit,
    onSetPreviewFilter: (PreviewFilter) -> Unit,
    onSelectAllNew: () -> Unit,
    onDeselectAll: () -> Unit,
    onToggleCandidate: (String) -> Unit,
    onCycleCandidateTarget: (String) -> Unit,
    onOpenSubjectPicker: (String) -> Unit,
    onDismissError: () -> Unit,
    onExecuteImport: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val zoneId = remember { ZoneId.systemDefault() }
    val subjectsById = remember(uiState.subjects) { uiState.subjects.associateBy { it.id } }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Default Subject + Filters
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = uiState.sourceLabel.ifBlank { "Calendar Preview" },
                    style = typography.title,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val eventWord = if (uiState.candidates.size == 1) "event" else "events"
                val dupPart = if (uiState.duplicateCount == 1) {
                    "1 duplicate skipped"
                } else {
                    "${uiState.duplicateCount} duplicates skipped"
                }
                Text(
                    text = "${uiState.candidates.size} $eventWord found · $dupPart",
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (uiState.errorMessage != null) {
                CalmErrorBanner(
                    message = uiState.errorMessage,
                    onDismiss = onDismissError,
                )
            }

            // Default Subject Strip
            if (uiState.subjects.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Default subject for sessions",
                        style = typography.caption,
                        color = palette.inkSecondary,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = uiState.subjects,
                            key = { it.id },
                        ) { subject ->
                            val isSelected = subject.id == uiState.defaultSubjectId
                            val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) slot.container else palette.raised)
                                    .tactilePressScale(pressedScale = 0.96f)
                                    .clickable(role = Role.RadioButton) {
                                        haptic.subtleTap()
                                        onSetDefaultSubject(subject.id)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(slot.accent),
                                )
                                Text(
                                    text = subject.name,
                                    style = typography.label,
                                    color = if (isSelected) slot.onContainer else palette.inkSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            // Filter Strip + Bulk Selection Controls
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = PreviewFilter.entries,
                    key = { it.name },
                ) { filter ->
                    val count = when (filter) {
                        PreviewFilter.ALL -> uiState.candidates.size
                        PreviewFilter.SESSIONS -> uiState.candidates.count { it.target == CalendarImportTarget.STUDY_SESSION }
                        PreviewFilter.TODOS -> uiState.candidates.count { it.target == CalendarImportTarget.TODO }
                        PreviewFilter.D_DAYS -> uiState.candidates.count { it.target == CalendarImportTarget.D_DAY_GOAL }
                    }
                    val isSelected = uiState.previewFilter == filter
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) palette.accentContainer else palette.raised)
                            .tactilePressScale(pressedScale = 0.96f)
                            .clickable(role = Role.Tab) {
                                haptic.subtleTap()
                                onSetPreviewFilter(filter)
                            }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${filter.label} ($count)",
                            style = typography.label,
                            color = if (isSelected) palette.accent else palette.inkSecondary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Tap a badge to change type or subject",
                    style = typography.caption,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Select new",
                        style = typography.label,
                        color = palette.accent,
                        modifier = Modifier
                            .clip(shapes.tile)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onSelectAllNew()
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                    Text(
                        text = "Clear",
                        style = typography.label,
                        color = palette.inkSecondary,
                        modifier = Modifier
                            .clip(shapes.tile)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onDeselectAll()
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Scrollable Candidates List
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 22.dp,
                end = 22.dp,
                top = 8.dp,
                bottom = 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (uiState.filteredCandidates.isEmpty()) {
                item(key = "empty_filter") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.raised)
                            .padding(vertical = 32.dp, horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No events match the ${uiState.previewFilter.label} filter.",
                            style = typography.bodyCompact,
                            color = palette.inkSecondary,
                        )
                    }
                }
            } else {
                items(
                    items = uiState.filteredCandidates,
                    key = { it.key },
                ) { candidate ->
                    val subject = candidate.matchedSubjectId?.let { subjectsById[it] }
                    CandidatePreviewCard(
                        candidate = candidate,
                        subject = subject,
                        hasAnySubjects = uiState.subjects.isNotEmpty(),
                        zoneId = zoneId,
                        onToggleSelection = {
                            haptic.subtleTap()
                            onToggleCandidate(candidate.key)
                        },
                        onCycleTarget = {
                            haptic.modeDetent()
                            onCycleCandidateTarget(candidate.key)
                        },
                        onPickSubject = {
                            haptic.subtleTap()
                            onOpenSubjectPicker(candidate.key)
                        },
                    )
                }
            }
        }

        // Sticky Bottom Import CTA Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.ground),
        ) {
            HairlineDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 14.dp),
            ) {
                val canImport = uiState.selectedCount > 0 && !uiState.isImporting
                val breakdownText = remember(
                    uiState.selectedSessionCount,
                    uiState.selectedTodoCount,
                    uiState.selectedDDayCount,
                ) {
                    buildBreakdownSubtitle(
                        sessions = uiState.selectedSessionCount,
                        todos = uiState.selectedTodoCount,
                        dDays = uiState.selectedDDayCount,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clip(shapes.control)
                        .background(if (canImport) palette.accent else palette.interactive)
                        .tactilePressScale(pressedScale = 0.98f)
                        .clickable(
                            enabled = canImport,
                            role = Role.Button,
                        ) {
                            haptic.modeDetent()
                            onExecuteImport()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (uiState.isImporting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = palette.onAccent,
                            )
                            Text(
                                text = "Importing…",
                                style = typography.label,
                                color = palette.onAccent,
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val itemWord = if (uiState.selectedCount == 1) "item" else "items"
                            Text(
                                text = "Import ${uiState.selectedCount} $itemWord",
                                style = typography.sectionLabel,
                                color = if (canImport) palette.onAccent else palette.inkTertiary,
                                maxLines = 1,
                            )
                            if (breakdownText.isNotEmpty()) {
                                Text(
                                    text = breakdownText,
                                    style = typography.caption,
                                    color = if (canImport) {
                                        palette.onAccent.copy(alpha = 0.85f)
                                    } else {
                                        palette.inkTertiary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidatePreviewCard(
    candidate: CalendarImportCandidate,
    subject: Subject?,
    hasAnySubjects: Boolean,
    zoneId: ZoneId,
    onToggleSelection: () -> Unit,
    onCycleTarget: () -> Unit,
    onPickSubject: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val formattedTime = remember(candidate.event.startUtcMs, candidate.event.endUtcMs, candidate.event.isAllDay, zoneId) {
        formatEventScheduleLine(candidate.event, zoneId)
    }

    val (targetLabel, targetContainer, targetContent) = when (candidate.target) {
        CalendarImportTarget.STUDY_SESSION -> Triple(
            "Session",
            palette.accentContainer,
            palette.accent,
        )
        CalendarImportTarget.TODO -> Triple(
            "Todo",
            palette.positive.copy(alpha = if (palette.isDark) 0.18f else 0.12f),
            palette.positive,
        )
        CalendarImportTarget.D_DAY_GOAL -> Triple(
            "D-Day",
            palette.warning.copy(alpha = if (palette.isDark) 0.20f else 0.14f),
            palette.warning,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised)
            .alpha(if (candidate.isSelected) 1f else 0.68f)
            .clickable(role = Role.Checkbox, onClick = onToggleSelection)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.padding(top = 2.dp)) {
                SelectionCheckCircle(checked = candidate.isSelected)
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = candidate.event.title,
                    style = typography.sectionLabel,
                    color = palette.inkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formattedTime,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 34.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Interactive Target Pill (tap to cycle Session -> Todo -> D-Day)
            Row(
                modifier = Modifier
                    .clip(shapes.chip)
                    .background(targetContainer)
                    .tactilePressScale(pressedScale = 0.95f)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Change import type",
                        onClick = onCycleTarget,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = targetLabel,
                    style = typography.caption,
                    color = targetContent,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = targetContent,
                    modifier = Modifier.size(13.dp),
                )
            }

            // Interactive Subject Pill
            if (hasAnySubjects) {
                val subjectSlot = subject?.let { subjectColorForSlot(it.colorSlotIndex, palette.isDark) }
                Row(
                    modifier = Modifier
                        .clip(shapes.chip)
                        .background(subjectSlot?.container ?: palette.elevated)
                        .tactilePressScale(pressedScale = 0.95f)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Pick subject",
                            onClick = onPickSubject,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (subjectSlot != null) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(subjectSlot.accent),
                        )
                    }
                    Text(
                        text = subject?.name ?: "No subject",
                        style = typography.caption,
                        color = subjectSlot?.onContainer ?: palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Duplicate Indicator Badge
            if (candidate.isDuplicate) {
                Box(
                    modifier = Modifier
                        .clip(shapes.chip)
                        .background(palette.elevated)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Already imported",
                        style = typography.caption,
                        color = palette.inkSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Step 3: Completion Summary
// -----------------------------------------------------------------------------

@Composable
private fun CalendarCompleteStepContent(
    result: CalendarImportResult,
    onImportAnother: () -> Unit,
    onDone: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(palette.positive.copy(alpha = if (palette.isDark) 0.18f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = palette.positive,
                modifier = Modifier.size(38.dp),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Calendar Imported",
                style = typography.headline,
                color = palette.inkPrimary,
            )
            val itemWord = if (result.totalImported == 1) "item" else "items"
            Text(
                text = "${result.totalImported} $itemWord added to your study workspace.",
                style = typography.bodyCompact,
                color = palette.inkSecondary,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shapes.card)
                .background(palette.raised),
        ) {
            ImportStatRow(
                label = "Study sessions added",
                value = result.importedSessions.toString(),
                valueColor = palette.accent,
            )
            HairlineDivider(startIndent = 18.dp)
            ImportStatRow(
                label = "Todos scheduled",
                value = result.importedTodos.toString(),
                valueColor = palette.positive,
            )
            HairlineDivider(startIndent = 18.dp)
            ImportStatRow(
                label = "D-Day goals added",
                value = result.importedDDays.toString(),
                valueColor = palette.warning,
            )
            HairlineDivider(startIndent = 18.dp)
            ImportStatRow(
                label = "Duplicates skipped",
                value = result.skippedDuplicates.toString(),
                valueColor = palette.inkSecondary,
            )
            if (result.failedCount > 0) {
                HairlineDivider(startIndent = 18.dp)
                ImportStatRow(
                    label = "Skipped (invalid duration)",
                    value = result.failedCount.toString(),
                    valueColor = palette.danger,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryTonalButton(
                label = "Done",
                enabled = true,
                onClick = {
                    haptic.modeDetent()
                    onDone()
                },
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clip(shapes.control)
                    .background(palette.raised)
                    .tactilePressScale(pressedScale = 0.98f)
                    .clickable(role = Role.Button) {
                        haptic.subtleTap()
                        onImportAnother()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Import Another",
                    style = typography.label,
                    color = palette.inkPrimary,
                )
            }
        }
    }
}

@Composable
private fun ImportStatRow(
    label: String,
    value: String,
    valueColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = typography.sectionLabel,
            color = palette.inkPrimary,
        )
        Text(
            text = value,
            style = typography.title,
            color = valueColor,
        )
    }
}

// -----------------------------------------------------------------------------
// Shared Tonal Primitives & Subject Picker Sheet
// -----------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CandidateSubjectPickerSheet(
    candidate: CalendarImportCandidate,
    subjects: List<Subject>,
    onSelectSubject: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) palette.elevated else palette.raised,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
        shape = shapes.sheet,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Assign Subject",
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = candidate.event.title,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.card)
                    .background(palette.ground.copy(alpha = if (palette.isDark) 0.55f else 0.72f)),
            ) {
                if (candidate.target != CalendarImportTarget.STUDY_SESSION) {
                    SubjectPickerRow(
                        name = "No subject",
                        dotColor = null,
                        isSelected = candidate.matchedSubjectId == null,
                        onClick = {
                            haptic.subtleTap()
                            onSelectSubject(null)
                        },
                    )
                    HairlineDivider(startIndent = 44.dp)
                }

                subjects.forEachIndexed { index, subject ->
                    val slot = subjectColorForSlot(subject.colorSlotIndex, palette.isDark)
                    SubjectPickerRow(
                        name = subject.name,
                        dotColor = slot.accent,
                        isSelected = candidate.matchedSubjectId == subject.id,
                        onClick = {
                            haptic.subtleTap()
                            onSelectSubject(subject.id)
                        },
                    )
                    if (index < subjects.lastIndex) {
                        HairlineDivider(startIndent = 44.dp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SubjectPickerRow(
    name: String,
    dotColor: Color?,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(dotColor ?: palette.inkTertiary.copy(alpha = 0.4f)),
        )
        Text(
            text = name,
            style = typography.sectionLabel,
            color = palette.inkPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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

@Composable
private fun SelectionCheckCircle(checked: Boolean) {
    val palette = StudyTrackerThemeTokens.palette
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) palette.accent else palette.elevated),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = palette.onAccent,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun PrimaryTonalButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isSecondaryAccent: Boolean = false,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val bgColor = when {
        !enabled -> palette.interactive
        isSecondaryAccent -> palette.accentContainer
        else -> palette.accent
    }
    val fgColor = when {
        !enabled -> palette.inkTertiary
        isSecondaryAccent -> palette.accent
        else -> palette.onAccent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shapes.control)
            .background(bgColor)
            .tactilePressScale(pressedScale = 0.98f)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = typography.label,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CalmErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shapes.control)
            .background(palette.danger.copy(alpha = if (palette.isDark) 0.16f else 0.12f))
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = palette.danger,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = message,
            style = typography.bodyCompact,
            color = palette.inkPrimary,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss error",
                tint = palette.inkSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Pure Display Formatters
// -----------------------------------------------------------------------------

private fun extractSafeFileNameHint(uri: Uri): String {
    val raw = uri.lastPathSegment?.trim().orEmpty()
    val cleaned = raw.substringAfterLast('/').substringAfterLast(':').trim()
    return cleaned.ifEmpty { "calendar.ics" }
}

internal fun formatEventScheduleLine(
    event: ParsedCalendarEvent,
    zoneId: ZoneId,
): String {
    val startZoned = Instant.ofEpochMilli(event.startUtcMs).atZone(zoneId)
    val dateLabel = startZoned.format(EVENT_DATE_FORMATTER)
    if (event.isAllDay) {
        return "$dateLabel · All day"
    }
    val startTime = startZoned.format(EVENT_TIME_FORMATTER)
    val endTime = Instant.ofEpochMilli(event.endUtcMs).atZone(zoneId).format(EVENT_TIME_FORMATTER)
    return if (event.durationMs >= 60_000L) {
        val duration = DurationFormatter.formatCompact(event.durationMs)
        "$dateLabel · $startTime–$endTime · $duration"
    } else {
        "$dateLabel · $startTime–$endTime"
    }
}

internal fun buildBreakdownSubtitle(
    sessions: Int,
    todos: Int,
    dDays: Int,
): String {
    val parts = ArrayList<String>(3)
    if (sessions > 0) parts.add("$sessions ${if (sessions == 1) "session" else "sessions"}")
    if (todos > 0) parts.add("$todos ${if (todos == 1) "todo" else "todos"}")
    if (dDays > 0) parts.add("$dDays ${if (dDays == 1) "D-Day" else "D-Days"}")
    return parts.joinToString(" · ")
}
