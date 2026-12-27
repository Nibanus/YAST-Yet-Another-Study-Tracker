package com.nibanus.studytracker.feature.studio

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LAST_BACKUP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm", Locale.US)

/**
 * Pure-JVM friendly label formatter for a persisted Android SAF document tree URI.
 */
internal fun formatBackupTreeUriLabel(treeUri: String?): String {
    val raw = treeUri?.trim()?.takeIf { it.isNotEmpty() } ?: return "No folder selected"
    val afterTree = raw.substringAfter("/tree/", missingDelimiterValue = raw)
    val decoded = runCatching {
        URLDecoder.decode(afterTree, StandardCharsets.UTF_8.name())
    }.getOrDefault(afterTree)

    return when {
        decoded.startsWith("primary:", ignoreCase = true) -> {
            val rel = decoded.substringAfter(':').trim('/')
            if (rel.isEmpty()) "Internal storage" else rel.split('/').filter { it.isNotBlank() }.joinToString(" / ")
        }
        decoded.startsWith("raw:", ignoreCase = true) -> {
            val rel = decoded.substringAfter(':')
                .removePrefix("/storage/emulated/0/")
                .trim('/')
            if (rel.isEmpty()) "Internal storage" else rel.split('/').filter { it.isNotBlank() }.joinToString(" / ")
        }
        ':' in decoded -> {
            val volume = decoded.substringBefore(':').trim()
            val rel = decoded.substringAfter(':').trim('/')
            if (rel.isEmpty()) volume else "$volume / ${rel.split('/').filter { it.isNotBlank() }.joinToString(" / ")}"
        }
        else -> decoded.substringAfterLast('/').ifBlank { decoded }
    }
}

/**
 * Formats [lastAutoBackupUtcMs] into a crisp human-readable status line (`"Last backup: ..."`).
 */
internal fun formatLastAutoBackupLabel(
    lastAutoBackupUtcMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (lastAutoBackupUtcMs <= 0L) return "Last backup: Not run yet"
    val formatted = Instant.ofEpochMilli(lastAutoBackupUtcMs)
        .atZone(zoneId)
        .format(LAST_BACKUP_FORMATTER)
    return "Last backup: $formatted"
}

/**
 * Non-blurred elevated Modal Bottom Sheet for Open Data Portability (`04-analytics-themes.md` §1.7).
 *
 * - **Zero storage permissions:** Every export & restore routes strictly through Android SAF
 *   ([ActivityResultContracts.CreateDocument] / [ActivityResultContracts.OpenDocument]) +
 *   `contentResolver.openOutputStream` / `openInputStream`.
 * - **Zero backdrop blur:** Uses opaque elevated surface (`palette.elevated`) + crisp G2 squircle
 *   sheet corners (`shapes.sheet`) to keep 120Hz frame budgets rock solid.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataPortabilitySheet(
    status: PortabilityStatus,
    onExportSessionsCsv: (() -> OutputStream?) -> Unit,
    onExportDailySummaryCsv: (() -> OutputStream?) -> Unit,
    onExportJson: (() -> OutputStream?) -> Unit,
    onExportMotBackup: (() -> OutputStream?) -> Unit,
    onExportRawSqlite: (() -> OutputStream?) -> Unit,
    onRestoreBackup: (() -> InputStream?) -> Unit,
    onClearStatus: () -> Unit,
    onDismiss: () -> Unit,
    autoBackupTreeUri: String? = null,
    autoBackupFrequencyDays: Int = 0,
    lastAutoBackupUtcMs: Long = 0L,
    onAutoBackupFolderSelected: (String) -> Unit = {},
    onClearAutoBackupFolder: () -> Unit = {},
    onAutoBackupFrequencyChange: (Int) -> Unit = {},
    onOpenCalendarImport: () -> Unit = {},
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    // Pass lazy ContentResolver stream openers so open, stream I/O, and close all run on Dispatchers.IO.
    val sessionsCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            onExportSessionsCsv { context.contentResolver.openOutputStream(uri) }
        }
    }

    val dailySummaryCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            onExportDailySummaryCsv { context.contentResolver.openOutputStream(uri) }
        }
    }

    val jsonArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            onExportJson { context.contentResolver.openOutputStream(uri) }
        }
    }

    val motBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            onExportMotBackup { context.contentResolver.openOutputStream(uri) }
        }
    }

    val rawSqliteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            onExportRawSqlite { context.contentResolver.openOutputStream(uri) }
        }
    }

    val restorePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    val autoBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            onAutoBackupFolderSelected(uri.toString())
        }
    }

    val isWorking = status is PortabilityStatus.Working

    ModalBottomSheet(
        onDismissRequest = {
            if (!isWorking) {
                onDismiss()
            }
        },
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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backup & Open Export",
                        style = typography.title,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Local-first files via Android SAF · zero cloud lock-in",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = !isWorking,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close backup sheet",
                        tint = palette.inkSecondary,
                    )
                }
            }

            // Live Status Banner
            AnimatedVisibility(visible = status !is PortabilityStatus.Idle) {
                PortabilityStatusBanner(
                    status = status,
                    onDismissStatus = onClearStatus,
                )
            }

            // Export Formats Group
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Export study logs",
                    style = typography.label,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(start = 6.dp),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.raised),
                ) {
                    PortabilityActionRow(
                        icon = Icons.Rounded.TableRows,
                        title = "Export Sessions (CSV)",
                        subtitle = "studytracker-sessions.csv · RFC 4180 UTF-8",
                        enabled = !isWorking,
                        onClick = {
                            haptic.subtleTap()
                            sessionsCsvLauncher.launch("studytracker-sessions.csv")
                        },
                    )
                    HairlineDivider(startIndent = 52.dp)

                    PortabilityActionRow(
                        icon = Icons.Rounded.TableChart,
                        title = "Export Daily Summary (CSV)",
                        subtitle = "studytracker-daily-summary.csv · pivot-ready totals",
                        enabled = !isWorking,
                        onClick = {
                            haptic.subtleTap()
                            dailySummaryCsvLauncher.launch("studytracker-daily-summary.csv")
                        },
                    )
                    HairlineDivider(startIndent = 52.dp)

                    PortabilityActionRow(
                        icon = Icons.Rounded.DataObject,
                        title = "Export Full Archive (JSON)",
                        subtitle = "studytracker-export-v1.json · sessions, goals & themes",
                        enabled = !isWorking,
                        onClick = {
                            haptic.subtleTap()
                            jsonArchiveLauncher.launch("studytracker-export-v1.json")
                        },
                    )
                }
            }

            // Full SQLite Backups & Verified Restore Group
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Full backup & restore",
                    style = typography.label,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(start = 6.dp),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.raised),
                ) {
                    PortabilityActionRow(
                        icon = Icons.Rounded.Archive,
                        iconTint = palette.accent,
                        title = "Create Verified Backup (.motbackup)",
                        subtitle = "studytracker-backup.motbackup · VACUUM INTO + SHA-256",
                        enabled = !isWorking,
                        onClick = {
                            haptic.modeDetent()
                            motBackupLauncher.launch("studytracker-backup.motbackup")
                        },
                    )
                    HairlineDivider(startIndent = 52.dp)

                    PortabilityActionRow(
                        icon = Icons.Rounded.Storage,
                        title = "Export Raw SQLite (.sqlite)",
                        subtitle = "studytracker.sqlite · inspectable in any SQLite tool",
                        enabled = !isWorking,
                        onClick = {
                            haptic.subtleTap()
                            rawSqliteLauncher.launch("studytracker.sqlite")
                        },
                    )
                    HairlineDivider(startIndent = 52.dp)

                    PortabilityActionRow(
                        icon = Icons.Rounded.Restore,
                        iconTint = palette.warning,
                        title = "Restore from Backup (.motbackup / .sqlite)",
                        subtitle = "Verifies SHA-256 & SQLite integrity before replacing data",
                        enabled = !isWorking,
                        onClick = {
                            haptic.subtleTap()
                            restorePickerLauncher.launch(arrayOf("*/*"))
                        },
                    )
                    HairlineDivider(startIndent = 52.dp)

                    PortabilityActionRow(
                        icon = Icons.Rounded.CalendarMonth,
                        iconTint = palette.accent,
                        title = "Import from Calendar",
                        subtitle = "Phone Calendar, Google iCal URL, or .ics / .zip",
                        enabled = !isWorking,
                        onClick = {
                            haptic.subtleTap()
                            onOpenCalendarImport()
                        },
                    )
                }
            }

            // Automatic Local Folder Backups (Zero Server — Android SAF OpenDocumentTree)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Automatic local backups",
                    style = typography.label,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(start = 6.dp),
                )

                val hasAutoBackupFolder = !autoBackupTreeUri.isNullOrBlank()
                val folderLabel = remember(autoBackupTreeUri) {
                    formatBackupTreeUriLabel(autoBackupTreeUri)
                }
                val lastBackupLabel = remember(lastAutoBackupUtcMs) {
                    formatLastAutoBackupLabel(lastAutoBackupUtcMs)
                }
                val selectedFrequency = when (autoBackupFrequencyDays) {
                    StudioViewModel.AUTO_BACKUP_DAILY_DAYS -> StudioViewModel.AUTO_BACKUP_DAILY_DAYS
                    StudioViewModel.AUTO_BACKUP_WEEKLY_DAYS -> StudioViewModel.AUTO_BACKUP_WEEKLY_DAYS
                    else -> StudioViewModel.AUTO_BACKUP_OFF_DAYS
                }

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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(shapes.chip)
                                .background(
                                    if (hasAutoBackupFolder) palette.accentContainer else palette.elevated,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = if (hasAutoBackupFolder) palette.accent else palette.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = folderLabel,
                                style = typography.sectionLabel,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = lastBackupLabel,
                                style = typography.bodyCompact,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                                .tactilePressScale(pressedScale = 0.96f)
                                .clickable(
                                    enabled = !isWorking,
                                    role = Role.Button,
                                    onClickLabel = "Choose local automatic backup folder",
                                ) {
                                    haptic.modeDetent()
                                    autoBackupFolderLauncher.launch(null)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Choose Backup Folder",
                                style = typography.label,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val currentTreeUri = autoBackupTreeUri?.trim()?.takeIf { it.isNotEmpty() }
                        if (currentTreeUri != null) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(shapes.control)
                                    .background(palette.danger.copy(alpha = 0.14f))
                                    .tactilePressScale(pressedScale = 0.96f)
                                    .clickable(
                                        enabled = !isWorking,
                                        role = Role.Button,
                                        onClickLabel = "Clear automatic backup folder",
                                    ) {
                                        haptic.subtleTap()
                                        runCatching {
                                            context.contentResolver.releasePersistableUriPermission(
                                                Uri.parse(currentTreeUri),
                                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                            )
                                        }
                                        onClearAutoBackupFolder()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                    text = "Clear Folder",
                                    style = typography.label,
                                    color = palette.danger,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    HairlineDivider()

                    SegmentedPillBar(
                        options = listOf(
                            StudioViewModel.AUTO_BACKUP_OFF_DAYS,
                            StudioViewModel.AUTO_BACKUP_DAILY_DAYS,
                            StudioViewModel.AUTO_BACKUP_WEEKLY_DAYS,
                        ),
                        selectedOption = selectedFrequency,
                        onOptionSelected = onAutoBackupFrequencyChange,
                        labelProvider = { days ->
                            when (days) {
                                StudioViewModel.AUTO_BACKUP_DAILY_DAYS -> "Daily"
                                StudioViewModel.AUTO_BACKUP_WEEKLY_DAYS -> "Weekly"
                                else -> "Off"
                            }
                        },
                        enabled = !isWorking,
                    )

                    Text(
                        text = "Rotates the last 7 verified .motbackup ZIPs locally — zero servers, zero internet permission.",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    // Crisp confirmation dialog before staged atomic restore
    val uriToConfirm = pendingRestoreUri
    if (uriToConfirm != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            containerColor = palette.elevated,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            shape = shapes.card,
            title = {
                Text(
                    text = "Restore local backup?",
                    style = typography.title,
                )
            },
            text = {
                Text(
                    text = "Verifies SHA-256 & SQLite integrity before replacing current local data. Corrupt or incompatible files are rejected safely without modifying your existing study logs.",
                    style = typography.body,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestoreUri = null
                        haptic.modeDetent()
                        onRestoreBackup { context.contentResolver.openInputStream(uriToConfirm) }
                    },
                ) {
                    Text(
                        text = "Verify & Restore",
                        style = typography.label,
                        color = palette.accent,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text(
                        text = "Cancel",
                        style = typography.label,
                        color = palette.inkSecondary,
                    )
                }
            },
        )
    }
}

@Composable
private fun PortabilityActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    iconTint: Color = StudyTrackerThemeTokens.palette.inkSecondary,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .tactilePressScale(pressedScale = 0.985f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(StudyTrackerThemeTokens.shapes.chip)
                .background(palette.elevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) iconTint else palette.inkTertiary,
                modifier = Modifier.size(18.dp),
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
private fun PortabilityStatusBanner(
    status: PortabilityStatus,
    onDismissStatus: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    when (status) {
        PortabilityStatus.Idle -> Unit
        is PortabilityStatus.Working -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.accentContainer)
                    .border(0.5.dp, palette.accent.copy(alpha = 0.35f), shapes.control)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = palette.accent,
                )
                Text(
                    text = status.actionLabel,
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                )
            }
        }

        is PortabilityStatus.Success -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.positive.copy(alpha = 0.14f))
                    .border(0.5.dp, palette.positive.copy(alpha = 0.38f), shapes.control)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = palette.positive,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = status.summary,
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismissStatus,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss status",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        is PortabilityStatus.Error -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.danger.copy(alpha = 0.14f))
                    .border(0.5.dp, palette.danger.copy(alpha = 0.4f), shapes.control)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                    text = status.message,
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismissStatus,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss error",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
