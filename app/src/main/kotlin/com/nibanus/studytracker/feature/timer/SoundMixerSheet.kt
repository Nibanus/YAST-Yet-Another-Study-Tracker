package com.nibanus.studytracker.feature.timer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nibanus.studytracker.audio.AmbientPlaybackState
import com.nibanus.studytracker.audio.BuiltInAmbientSound
import com.nibanus.studytracker.audio.BuiltInSoundCatalog
import com.nibanus.studytracker.audio.CustomAudioImporter
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.TactilePillSlider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.model.CustomSound
import java.io.InputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Real Focus Soundscape & Custom Audio Mixer sheet.
 *
 * - Plays 4 real public-domain bundled ambient recordings ([BuiltInSoundCatalog.ambientSounds]).
 * - Lists & plays user-imported local audio files ([CustomSound] in Room) with Android SAF
 *   `OpenDocument` audio picker import (zero storage permissions, runs on `Dispatchers.IO`).
 * - Exposes live [TactilePillSlider] volume control and Interval Audio Cues toggle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundMixerSheet(
    playbackState: AmbientPlaybackState,
    customSounds: List<CustomSound>,
    ambientVolume: Float,
    audioCuesEnabled: Boolean,
    audioImportError: String?,
    onDismiss: () -> Unit,
    onToggleBuiltInAmbient: (soundId: String) -> Unit,
    onPlayCustomAmbient: (CustomSound) -> Unit,
    onStopAmbient: () -> Unit,
    onSetAmbientVolume: (Float) -> Unit,
    onImportCustomSound: (openStream: () -> InputStream?, suggestedDisplayName: String) -> Unit,
    onDeleteCustomSound: (CustomSound) -> Unit,
    onClearImportError: () -> Unit,
    onAudioCuesEnabledChange: (Boolean) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val appContext = context.applicationContext ?: context
            coroutineScope.launch {
                val suggestedName = withContext(Dispatchers.IO) {
                    resolveSafDisplayName(appContext, uri)
                }
                onImportCustomSound(
                    { appContext.contentResolver.openInputStream(uri) },
                    suggestedName,
                )
            }
        }
    }

    val effectiveVolume = if (playbackState.isPlaying) {
        playbackState.volume.coerceIn(0f, 1f)
    } else {
        ambientVolume.coerceIn(0f, 1f)
    }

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
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Header + active Stop pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Focus Soundscape",
                        style = typography.headline,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (playbackState.isPlaying && !playbackState.activeTitle.isNullOrBlank()) {
                            "Playing · ${playbackState.activeTitle}"
                        } else {
                            "Real recorded ambient audio, offline"
                        },
                        style = typography.bodyCompact,
                        color = if (playbackState.isPlaying) palette.accent else palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (playbackState.isPlaying) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(shapes.pill)
                            .background(palette.accentContainer)
                            .border(0.5.dp, palette.accent.copy(alpha = 0.5f), shapes.pill)
                            .tactilePressScale(pressedScale = 0.94f)
                            .clickable(role = Role.Button) {
                                haptic.subtleTap()
                                onStopAmbient()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Stop",
                            style = typography.label,
                            color = palette.accent,
                        )
                    }
                }
            }

            // 1. Built-In Real Ambient Sounds (4)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Built-In Sounds",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shapes.card)
                        .background(palette.ground.copy(alpha = if (palette.isDark) 0.50f else 0.60f))
                        .border(0.5.dp, palette.hairline, shapes.card)
                        .padding(vertical = 4.dp),
                ) {
                    BuiltInSoundCatalog.ambientSounds.forEachIndexed { idx, sound ->
                        val isPlayingThis = playbackState.isPlaying && playbackState.activeSoundId == sound.id
                        BuiltInSoundRow(
                            sound = sound,
                            icon = iconForBuiltInSound(sound.id),
                            isPlaying = isPlayingThis,
                            onClick = {
                                haptic.modeDetent()
                                onToggleBuiltInAmbient(sound.id)
                            },
                        )
                        if (idx < BuiltInSoundCatalog.ambientSounds.lastIndex) {
                            HairlineDivider(startIndent = 56.dp)
                        }
                    }
                }
            }

            // 2. Live Volume TactilePillSlider
            TactilePillSlider(
                value = effectiveVolume,
                onValueChange = { onSetAmbientVolume(it.coerceIn(0f, 1f)) },
                label = "Ambient Volume",
                valueText = "${(effectiveVolume * 100f).roundToInt()}%",
                valueRange = 0f..1f,
                steps = 19,
            )

            HairlineDivider()

            // 3. My Custom Sounds + SAF Import
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "My Custom Sounds",
                    style = typography.title,
                    color = palette.inkPrimary,
                )

                if (!audioImportError.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.control)
                            .background(palette.danger.copy(alpha = 0.14f))
                            .border(0.5.dp, palette.danger.copy(alpha = 0.45f), shapes.control)
                            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = audioImportError,
                            style = typography.bodyCompact,
                            color = palette.danger,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onClearImportError() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                tint = palette.danger,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                if (customSounds.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shapes.card)
                            .background(palette.ground.copy(alpha = if (palette.isDark) 0.50f else 0.60f))
                            .border(0.5.dp, palette.hairline, shapes.card)
                            .padding(vertical = 4.dp),
                    ) {
                        customSounds.forEachIndexed { idx, sound ->
                            val isPlayingThis = playbackState.isPlaying && playbackState.activeSoundId == sound.id
                            CustomSoundRow(
                                sound = sound,
                                isPlaying = isPlayingThis,
                                onPlayToggle = {
                                    haptic.modeDetent()
                                    onPlayCustomAmbient(sound)
                                },
                                onDelete = {
                                    haptic.subtleTap()
                                    onDeleteCustomSound(sound)
                                },
                            )
                            if (idx < customSounds.lastIndex) {
                                HairlineDivider(startIndent = 56.dp)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(shapes.control)
                        .background(palette.interactive.copy(alpha = 0.65f))
                        .border(0.5.dp, palette.hairline, shapes.control)
                        .tactilePressScale(pressedScale = 0.98f)
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Import My Own Sound",
                        style = typography.label,
                        color = palette.inkPrimary,
                    )
                }

                Text(
                    text = "Supports MP3, OGG, WAV, M4A, and FLAC up to 30 MB · stored locally on device.",
                    style = typography.caption,
                    color = palette.inkTertiary,
                )
            }

            HairlineDivider()

            // 4. Interval Audio Cues toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Switch) {
                        haptic.subtleTap()
                        onAudioCuesEnabledChange(!audioCuesEnabled)
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Interval Audio Cues",
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Play gentle singing bowl & bell chimes on countdown and break milestones",
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }
                Switch(
                    checked = audioCuesEnabled,
                    onCheckedChange = {
                        haptic.subtleTap()
                        onAudioCuesEnabledChange(it)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onAccent,
                        checkedTrackColor = palette.accent,
                        uncheckedThumbColor = palette.inkSecondary,
                        uncheckedTrackColor = palette.interactive,
                        uncheckedBorderColor = palette.hairline,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun BuiltInSoundRow(
    sound: BuiltInAmbientSound,
    icon: ImageVector,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(shapes.control)
            .background(if (isPlaying) palette.accentContainer.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent)
            .semantics {
                selected = isPlaying
                contentDescription = if (isPlaying) "Stop ${sound.title}" else "Play ${sound.title}"
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isPlaying) palette.accent else palette.elevated)
                .border(0.5.dp, if (isPlaying) palette.accent else palette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else icon,
                contentDescription = null,
                tint = if (isPlaying) palette.onAccent else palette.inkSecondary,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = sound.title,
                style = typography.sectionLabel,
                color = if (isPlaying) palette.accent else palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sound.subtitle,
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = if (isPlaying) palette.accent else palette.inkSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CustomSoundRow(
    sound: CustomSound,
    isPlaying: Boolean,
    onPlayToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(shapes.control)
            .background(if (isPlaying) palette.accentContainer.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Button, onClick = onPlayToggle)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isPlaying) palette.accent else palette.elevated)
                .border(0.5.dp, if (isPlaying) palette.accent else palette.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (isPlaying) palette.onAccent else palette.inkSecondary,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = sound.title,
                style = typography.sectionLabel,
                color = if (isPlaying) palette.accent else palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isPlaying) "Playing loop" else "Imported audio",
                style = typography.caption,
                color = palette.inkSecondary,
                maxLines = 1,
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .semantics { contentDescription = "Delete ${sound.title}" }
                .clickable(role = Role.Button, onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = palette.inkTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun iconForBuiltInSound(soundId: String): ImageVector = when (soundId) {
    BuiltInSoundCatalog.ID_RAIN -> Icons.Rounded.WaterDrop
    BuiltInSoundCatalog.ID_FIREPLACE -> Icons.Rounded.LocalFireDepartment
    BuiltInSoundCatalog.ID_LIBRARY -> Icons.AutoMirrored.Rounded.MenuBook
    BuiltInSoundCatalog.ID_STREAM -> Icons.Rounded.Waves
    else -> Icons.Rounded.MusicNote
}

private fun resolveSafDisplayName(
    context: Context,
    uri: Uri,
): String {
    val queried = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull()
    return queried?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
        ?: CustomAudioImporter.DEFAULT_DISPLAY_NAME
}
