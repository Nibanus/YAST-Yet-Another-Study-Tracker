package com.nibanus.studytracker.feature.studio

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nibanus.studytracker.core.database.export.BackupSourceFormat
import com.nibanus.studytracker.core.database.export.ExportStats
import com.nibanus.studytracker.core.database.export.RestoreResult
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.ThemeAppearanceMode
import com.nibanus.studytracker.core.model.TimerDefaults
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.UuidV7
import com.nibanus.studytracker.core.model.theme.OklchContrastSolver
import com.nibanus.studytracker.core.model.theme.StarterThemes
import com.nibanus.studytracker.core.model.theme.ThemeCodec
import com.nibanus.studytracker.core.model.theme.ThemeContrastAudit
import com.nibanus.studytracker.core.model.theme.ThemeDecodeResult
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import com.nibanus.studytracker.data.StudyTrackerRepository
import com.nibanus.studytracker.ui.StarterThemeIds
import com.nibanus.studytracker.ui.WallpaperImageStore
import com.nibanus.studytracker.ui.WallpaperStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Status of an Open Data Portability export or backup/restore operation.
 */
@Immutable
sealed interface PortabilityStatus {
    data object Idle : PortabilityStatus
    data class Working(val actionLabel: String) : PortabilityStatus
    data class Success(val summary: String) : PortabilityStatus
    data class Error(val message: String) : PortabilityStatus
}

/**
 * Outcome of importing a `MOT1:` compact share code or `.mottheme.json` payload into the live draft.
 */
@Immutable
sealed interface ThemeImportResult {
    data class Success(
        val theme: ThemeSpecV1,
        val warnings: List<String> = emptyList(),
    ) : ThemeImportResult

    data class Error(val message: String) : ThemeImportResult
}

/**
 * Immutable UI snapshot driving the Live Custom Theme Studio & Data Portability sheet.
 */
@Immutable
data class StudioUiState(
    val preferences: UserPreferences = UserPreferences(),
    val starterThemes: List<ThemeSpecV1> = StarterThemes.all,
    val customThemes: List<ThemeSpecV1> = emptyList(),
    val committedSpec: ThemeSpecV1 = StarterThemes.ObsidianStudio,
    val draftSpec: ThemeSpecV1 = StarterThemes.ObsidianStudio,
    val contrastAudit: ThemeContrastAudit = OklchContrastSolver.auditTheme(StarterThemes.ObsidianStudio),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoDepth: Int = 0,
    val redoDepth: Int = 0,
    val hasUnsavedChanges: Boolean = false,
    val portabilityStatus: PortabilityStatus = PortabilityStatus.Idle,
    val lastImportResult: ThemeImportResult? = null,
    val isImportingWallpaper: Boolean = false,
    val wallpaperError: String? = null,
)

@HiltViewModel
class StudioViewModel internal constructor(
    private val repository: StudyTrackerRepository,
    private val wallpaperStore: WallpaperStorage?,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @Inject
    constructor(
        repository: StudyTrackerRepository,
        wallpaperImageStore: WallpaperImageStore,
    ) : this(
        repository = repository,
        wallpaperStore = wallpaperImageStore,
        ioDispatcher = Dispatchers.IO,
    )

    internal constructor(
        repository: StudyTrackerRepository,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        repository = repository,
        wallpaperStore = null,
        ioDispatcher = ioDispatcher,
    )

    private val undoStack = ArrayDeque<ThemeSpecV1>()
    private val redoStack = ArrayDeque<ThemeSpecV1>()
    private var hasInitializedDraft = false

    val preferences: StateFlow<UserPreferences> = repository.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UserPreferences(),
    )

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.preferences,
                repository.observeCustomThemes(),
            ) { prefs, customThemes ->
                prefs to customThemes
            }.collect { (prefs, customThemes) ->
                val resolvedCommitted = resolveCommittedThemeSpec(prefs, customThemes)
                _uiState.update { current ->
                    val shouldSyncDraft = !hasInitializedDraft || !current.hasUnsavedChanges
                    hasInitializedDraft = true
                    val nextDraft = if (shouldSyncDraft) resolvedCommitted else current.draftSpec
                    current.copy(
                        preferences = prefs,
                        customThemes = customThemes,
                        committedSpec = resolvedCommitted,
                        draftSpec = nextDraft,
                        contrastAudit = OklchContrastSolver.auditTheme(nextDraft),
                        hasUnsavedChanges = nextDraft != resolvedCommitted,
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Draft Editing & 30-Step Undo / Redo History
    // -------------------------------------------------------------------------

    fun selectStarterTheme(spec: ThemeSpecV1) {
        val clean = ThemeCodec.sanitize(spec).copy(isBuiltIn = true)
        mutateDraft(recordHistory = true) { clean }
    }

    fun selectCustomTheme(spec: ThemeSpecV1) {
        val clean = ThemeCodec.sanitize(spec).copy(isBuiltIn = false)
        mutateDraft(recordHistory = true) { clean }
    }

    fun updateDraft(
        recordHistory: Boolean = true,
        transform: (ThemeSpecV1) -> ThemeSpecV1,
    ) {
        mutateDraft(recordHistory = recordHistory, transform = transform)
    }

    fun updateAccentHex(rawHex: String): Boolean {
        val normalized = OklchContrastSolver.normalizeOpaqueHex(rawHex) ?: return false
        val onAccent = OklchContrastSolver.bestOnColor(normalized)
        updateDraft { spec ->
            spec.copy(
                accentHex = normalized,
                onAccentHex = onAccent,
            )
        }
        return true
    }

    fun updateSubjectSlotColor(slotIndex: Int, rawHex: String): Boolean {
        if (slotIndex !in 0 until ThemeSpecV1.REQUIRED_SUBJECT_SLOT_COUNT) return false
        val normalized = OklchContrastSolver.normalizeOpaqueHex(rawHex) ?: return false
        updateDraft { spec ->
            val updatedSlots = spec.subjectSlotsHex.toMutableList()
            while (updatedSlots.size < ThemeSpecV1.REQUIRED_SUBJECT_SLOT_COUNT) {
                updatedSlots.add(normalized)
            }
            updatedSlots[slotIndex] = normalized
            spec.copy(subjectSlotsHex = updatedSlots)
        }
        return true
    }

    fun autoFixContrast() {
        updateDraft { spec -> OklchContrastSolver.autoFixContrast(spec) }
    }

    fun resetDraft() {
        val committed = _uiState.value.committedSpec
        mutateDraft(recordHistory = true) { committed }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val currentDraft = _uiState.value.draftSpec
        val previous = undoStack.removeLast()
        pushCapped(redoStack, currentDraft)
        publishDraft(previous)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val currentDraft = _uiState.value.draftSpec
        val next = redoStack.removeLast()
        pushCapped(undoStack, currentDraft)
        publishDraft(next)
    }

    /**
     * Commits the current [StudioUiState.draftSpec] as the active app theme.
     *
     * - If the draft exactly matches a built-in starter theme (and no custom name was requested),
     *   activates that starter cleanly without creating a duplicate custom theme row.
     * - Otherwise saves the customized theme to Room (`isBuiltIn = false`) and activates its ID
     *   alongside synced appearance, OLED, Dynamic Color, and Timer Face preferences.
     */
    fun applyDraftAsActive(customName: String? = null) {
        val current = _uiState.value
        val sanitizedDraft = ThemeCodec.sanitize(current.draftSpec)
        val matchingBuiltIn = StarterThemes.findById(sanitizedDraft.id)
        val trimmedName = customName?.trim()?.take(ThemeCodec.MAX_NAME_LENGTH)?.takeIf { it.isNotEmpty() }

        val isUnmodifiedStarter = matchingBuiltIn != null &&
            trimmedName == null &&
            sanitizedDraft.matchesStarterTokens(matchingBuiltIn)

        val specToActivate = if (isUnmodifiedStarter) {
            matchingBuiltIn.copy(
                oledTrueBlack = sanitizedDraft.oledTrueBlack,
                dynamicColorMode = sanitizedDraft.dynamicColorMode,
                defaultTimerFace = sanitizedDraft.defaultTimerFace,
            )
        } else {
            val isForkingBuiltIn = sanitizedDraft.isBuiltIn || matchingBuiltIn != null
            val targetId = if (isForkingBuiltIn) {
                "custom_${UuidV7.generate()}"
            } else {
                sanitizedDraft.id
            }
            val targetName = trimmedName ?: if (isForkingBuiltIn) {
                "${sanitizedDraft.name} Custom".take(ThemeCodec.MAX_NAME_LENGTH)
            } else {
                sanitizedDraft.name
            }
            ThemeCodec.sanitize(
                sanitizedDraft.copy(
                    id = targetId,
                    name = targetName,
                    author = if (isForkingBuiltIn) "Custom" else sanitizedDraft.author,
                    isBuiltIn = false,
                ),
            )
        }

        viewModelScope.launch {
            if (!specToActivate.isBuiltIn) {
                repository.saveCustomTheme(specToActivate)
            }
            repository.setActiveThemeId(specToActivate.id)
            repository.setOledTrueBlack(specToActivate.oledTrueBlack && specToActivate.isDark)
            repository.setAppearanceMode(
                if (specToActivate.isDark) ThemeAppearanceMode.DARK else ThemeAppearanceMode.LIGHT,
            )
            repository.setDynamicColorMode(specToActivate.dynamicColorMode)
            repository.setActiveTimerFace(specToActivate.defaultTimerFace)

            undoStack.clear()
            redoStack.clear()
            _uiState.update { state ->
                val updatedCustomThemes = if (!specToActivate.isBuiltIn) {
                    val existingIdx = state.customThemes.indexOfFirst { it.id == specToActivate.id }
                    if (existingIdx >= 0) {
                        state.customThemes.toMutableList().apply { set(existingIdx, specToActivate) }
                    } else {
                        listOf(specToActivate) + state.customThemes
                    }
                } else {
                    state.customThemes
                }
                state.copy(
                    customThemes = updatedCustomThemes,
                    committedSpec = specToActivate,
                    draftSpec = specToActivate,
                    contrastAudit = OklchContrastSolver.auditTheme(specToActivate),
                    canUndo = false,
                    canRedo = false,
                    undoDepth = 0,
                    redoDepth = 0,
                    hasUnsavedChanges = false,
                )
            }
        }
    }

    fun deleteCustomTheme(themeId: String) {
        viewModelScope.launch {
            val stateBefore = _uiState.value
            val wasActive = stateBefore.preferences.activeThemeId == themeId ||
                stateBefore.committedSpec.id == themeId
            val wasInDraft = stateBefore.draftSpec.id == themeId

            repository.deleteCustomTheme(themeId)

            if (wasActive) {
                val fallback = StarterThemes.ObsidianStudio
                repository.setActiveThemeId(fallback.id)
                repository.setOledTrueBlack(false)
                repository.setAppearanceMode(ThemeAppearanceMode.DARK)
            }

            _uiState.update { state ->
                val remaining = state.customThemes.filterNot { it.id == themeId }
                val nextCommitted = if (wasActive) StarterThemes.ObsidianStudio else state.committedSpec
                val nextDraft = if (wasInDraft) nextCommitted else state.draftSpec
                state.copy(
                    customThemes = remaining,
                    committedSpec = nextCommitted,
                    draftSpec = nextDraft,
                    contrastAudit = OklchContrastSolver.auditTheme(nextDraft),
                    hasUnsavedChanges = nextDraft != nextCommitted,
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Theme Sharing & Sandboxed Import (MOT1: + .mottheme.json)
    // -------------------------------------------------------------------------

    fun exportShareCode(): String = ThemeCodec.encodeShareCode(_uiState.value.draftSpec)

    fun exportThemeJson(): String = ThemeCodec.encodeJson(_uiState.value.draftSpec, pretty = true)

    fun importShareCodeOrJson(raw: String): ThemeImportResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            val err = ThemeImportResult.Error("Paste a MOT1: share code or .mottheme.json payload.")
            _uiState.update { it.copy(lastImportResult = err) }
            return err
        }

        val compactNoSpace = trimmed.filterNot { it.isWhitespace() }
        val decoded: ThemeDecodeResult = when {
            compactNoSpace.startsWith(ThemeCodec.SHARE_CODE_PREFIX) ->
                ThemeCodec.decodeShareCode(trimmed)
            trimmed.startsWith("{") ->
                ThemeCodec.decodeJson(trimmed)
            else -> {
                val codeAttempt = ThemeCodec.decodeShareCode(trimmed)
                if (codeAttempt is ThemeDecodeResult.Success) {
                    codeAttempt
                } else {
                    val jsonAttempt = ThemeCodec.decodeJson(trimmed)
                    if (jsonAttempt is ThemeDecodeResult.Success) jsonAttempt else codeAttempt
                }
            }
        }

        return when (decoded) {
            is ThemeDecodeResult.Failure -> {
                val err = ThemeImportResult.Error(decoded.reason)
                _uiState.update { it.copy(lastImportResult = err) }
                err
            }

            is ThemeDecodeResult.Success -> {
                val imported = decoded.theme.let { theme ->
                    val collidesBuiltIn = StarterThemes.findById(theme.id) != null
                    theme.copy(
                        id = if (collidesBuiltIn) "imported_${UuidV7.generate()}" else theme.id,
                        isBuiltIn = false,
                    )
                }
                mutateDraft(recordHistory = true) { imported }
                val ok = ThemeImportResult.Success(theme = imported, warnings = decoded.warnings)
                _uiState.update { it.copy(lastImportResult = ok) }
                ok
            }
        }
    }

    fun clearImportFeedback() {
        _uiState.update { it.copy(lastImportResult = null) }
    }

    /**
     * Exports the active draft `.mottheme.json` via a SAF stream opener strictly on [ioDispatcher],
     * opening, writing, flushing, and closing the stream off the Main thread.
     */
    fun exportThemeJsonToStream(openStream: () -> OutputStream?) {
        val jsonBytes = exportThemeJson().toByteArray(StandardCharsets.UTF_8)
        viewModelScope.launch {
            try {
                withContext(ioDispatcher) {
                    val out = openStream() ?: throw IOException("Unable to open destination file for writing.")
                    out.use { stream ->
                        stream.write(jsonBytes)
                        stream.flush()
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        lastImportResult = ThemeImportResult.Error(
                            e.message ?: "Unable to export .mottheme.json.",
                        ),
                    )
                }
            }
        }
    }

    /**
     * Imports a `.mottheme.json` or `MOT1:` file via a SAF stream opener strictly on [ioDispatcher],
     * capping bytes read to `ThemeCodec.MAX_JSON_BYTES + 1` before closing the stream off Main.
     */
    fun importThemeJsonFromStream(openStream: () -> InputStream?) {
        viewModelScope.launch {
            try {
                val boundedRead = withContext(ioDispatcher) {
                    val input = openStream() ?: throw IOException("Unable to open selected theme file.")
                    input.use { stream ->
                        readBoundedBytes(stream, maxBytes = ThemeCodec.MAX_JSON_BYTES)
                    }
                }
                if (boundedRead.exceededLimit) {
                    _uiState.update {
                        it.copy(
                            lastImportResult = ThemeImportResult.Error(
                                "Theme payload exceeds maximum allowed size (${ThemeCodec.MAX_JSON_BYTES / 1024} KB).",
                            ),
                        )
                    }
                    return@launch
                }
                val rawText = String(boundedRead.bytes, StandardCharsets.UTF_8)
                importShareCodeOrJson(rawText)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        lastImportResult = ThemeImportResult.Error(
                            e.message ?: "Unable to read selected theme file.",
                        ),
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Preference Toggles (Preserves Legacy MainShell.kt API + Phase 3 Controls)
    // -------------------------------------------------------------------------

    fun setAppearanceMode(mode: ThemeAppearanceMode) {
        viewModelScope.launch {
            val current = _uiState.value.preferences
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
        val starter = StarterThemes.findById(themeId)
        if (starter != null) {
            selectStarterTheme(starter.copy(oledTrueBlack = oledTrueBlack && starter.isDark))
        }
        viewModelScope.launch {
            repository.setActiveThemeId(themeId)
            repository.setOledTrueBlack(oledTrueBlack)
            repository.setAppearanceMode(preferredAppearance)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        setDynamicColorMode(if (enabled) DynamicColorMode.ACCENT_ONLY else DynamicColorMode.OFF)
    }

    fun setDynamicColorMode(mode: DynamicColorMode) {
        updateDraft { it.copy(dynamicColorMode = mode) }
        viewModelScope.launch {
            repository.setDynamicColorMode(mode)
        }
    }

    fun setReduceTransparency(enabled: Boolean) {
        viewModelScope.launch { repository.setReduceTransparency(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticsEnabled(enabled) }
    }

    fun setActiveTimerFace(faceId: TimerFaceId) {
        updateDraft { it.copy(defaultTimerFace = faceId) }
        viewModelScope.launch { repository.setActiveTimerFace(faceId) }
    }

    fun setOledDimLuminance(luminance: Float) {
        val clamped = luminance.coerceIn(MIN_OLED_DIM_LUMINANCE, MAX_OLED_DIM_LUMINANCE)
        viewModelScope.launch { repository.setOledDimLuminance(clamped) }
    }

    fun setOledDimNightAmber(enabled: Boolean) {
        viewModelScope.launch { repository.setOledDimNightAmber(enabled) }
    }

    fun setOledDimHideSeconds(hide: Boolean) {
        viewModelScope.launch { repository.setOledDimHideSeconds(hide) }
    }

    // -------------------------------------------------------------------------
    // Custom Photo Wallpaper & Automatic Local SAF Folder Backups
    // -------------------------------------------------------------------------

    fun importWallpaper(openStream: () -> InputStream?) {
        val store = wallpaperStore
        if (store == null) {
            _uiState.update {
                it.copy(
                    isImportingWallpaper = false,
                    wallpaperError = "Wallpaper storage is unavailable.",
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingWallpaper = true, wallpaperError = null) }
            val result = store.importWallpaper(openStream)
            result.fold(
                onSuccess = { savedPath ->
                    repository.setWallpaperPath(savedPath)
                    _uiState.update {
                        it.copy(isImportingWallpaper = false, wallpaperError = null)
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isImportingWallpaper = false,
                            wallpaperError = error.message ?: "Unable to import selected photo.",
                        )
                    }
                },
            )
        }
    }

    fun clearWallpaper() {
        val previousPath = _uiState.value.preferences.wallpaperPath
        viewModelScope.launch {
            repository.setWallpaperPath(null)
            wallpaperStore?.clearWallpaper(previousPath)
            _uiState.update { it.copy(wallpaperError = null) }
        }
    }

    fun setWallpaperScrimAlpha(alpha: Float) {
        val clamped = if (alpha.isNaN()) {
            TimerDefaults.DEFAULT_WALLPAPER_SCRIM_ALPHA
        } else {
            alpha.coerceIn(MIN_WALLPAPER_SCRIM_ALPHA, MAX_WALLPAPER_SCRIM_ALPHA)
        }
        viewModelScope.launch { repository.setWallpaperScrimAlpha(clamped) }
    }

    fun clearWallpaperError() {
        _uiState.update { it.copy(wallpaperError = null) }
    }

    fun setAutoBackupFolder(treeUri: String?) {
        val cleaned = treeUri?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            repository.setAutoBackupTreeUri(cleaned)
        }
    }

    fun clearAutoBackupFolder() {
        viewModelScope.launch {
            repository.setAutoBackupTreeUri(null)
            repository.setAutoBackupFrequencyDays(AUTO_BACKUP_OFF_DAYS)
        }
    }

    fun setAutoBackupFrequency(days: Int) {
        val normalized = when {
            days <= 0 -> AUTO_BACKUP_OFF_DAYS
            days == AUTO_BACKUP_DAILY_DAYS -> AUTO_BACKUP_DAILY_DAYS
            else -> AUTO_BACKUP_WEEKLY_DAYS
        }
        viewModelScope.launch {
            repository.setAutoBackupFrequencyDays(normalized)
        }
    }

    // -------------------------------------------------------------------------
    // Open Data Portability (SAF Streams — Strictly Off-Main via ioDispatcher)
    // -------------------------------------------------------------------------

    fun exportSessionsCsv(outputStream: OutputStream) {
        exportSessionsCsv { outputStream }
    }

    fun exportSessionsCsv(openStream: () -> OutputStream?) {
        runExport(
            actionLabel = "Exporting sessions CSV…",
            unitLabel = "sessions",
            openStream = openStream,
        ) { out ->
            repository.exportSessionsCsv(out)
        }
    }

    fun exportDailySummaryCsv(outputStream: OutputStream) {
        exportDailySummaryCsv { outputStream }
    }

    fun exportDailySummaryCsv(openStream: () -> OutputStream?) {
        runExport(
            actionLabel = "Exporting daily summary CSV…",
            unitLabel = "daily rows",
            openStream = openStream,
        ) { out ->
            repository.exportDailySummaryCsv(out)
        }
    }

    fun exportJson(outputStream: OutputStream) {
        exportJson { outputStream }
    }

    fun exportJson(openStream: () -> OutputStream?) {
        runExport(
            actionLabel = "Exporting JSON archive…",
            unitLabel = "sessions",
            openStream = openStream,
        ) { out ->
            repository.exportJson(out)
        }
    }

    fun exportMotBackup(outputStream: OutputStream) {
        exportMotBackup { outputStream }
    }

    fun exportMotBackup(openStream: () -> OutputStream?) {
        runExport(
            actionLabel = "Creating verified .motbackup…",
            unitLabel = "sessions",
            openStream = openStream,
        ) { out ->
            repository.exportMotBackup(out)
        }
    }

    fun exportRawSqlite(outputStream: OutputStream) {
        exportRawSqlite { outputStream }
    }

    fun exportRawSqlite(openStream: () -> OutputStream?) {
        runExport(
            actionLabel = "Exporting raw SQLite database…",
            unitLabel = "sessions",
            openStream = openStream,
        ) { out ->
            repository.exportRawSqlite(out)
        }
    }

    fun restoreBackup(inputStream: InputStream) {
        restoreBackup { inputStream }
    }

    fun restoreBackup(openStream: () -> InputStream?) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(portabilityStatus = PortabilityStatus.Working("Verifying & restoring backup…"))
            }
            try {
                val result = withContext(ioDispatcher) {
                    val input = openStream() ?: throw IOException("Unable to open selected backup file.")
                    input.use { stream ->
                        repository.restoreBackup(stream)
                    }
                }
                val nextStatus = when (result) {
                    is RestoreResult.Success -> {
                        val formatLabel = when (result.sourceFormat) {
                            BackupSourceFormat.MOTBACKUP_ZIP -> ".motbackup"
                            BackupSourceFormat.RAW_SQLITE -> ".sqlite"
                        }
                        PortabilityStatus.Success(
                            summary = "Restored ${result.sessionCount} sessions & ${result.subjectCount} subjects from $formatLabel",
                        )
                    }

                    is RestoreResult.Failure -> PortabilityStatus.Error(result.reason)
                }
                _uiState.update { it.copy(portabilityStatus = nextStatus) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        portabilityStatus = PortabilityStatus.Error(
                            e.message ?: "Restore failed unexpectedly.",
                        ),
                    )
                }
            }
        }
    }

    fun reportPortabilityError(message: String) {
        _uiState.update { it.copy(portabilityStatus = PortabilityStatus.Error(message)) }
    }

    fun clearPortabilityStatus() {
        _uiState.update { it.copy(portabilityStatus = PortabilityStatus.Idle) }
    }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private fun runExport(
        actionLabel: String,
        unitLabel: String,
        openStream: () -> OutputStream?,
        block: suspend (OutputStream) -> ExportStats,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(portabilityStatus = PortabilityStatus.Working(actionLabel)) }
            try {
                val stats = withContext(ioDispatcher) {
                    val out = openStream() ?: throw IOException("Unable to open destination file for writing.")
                    out.use { stream -> block(stream) }
                }
                _uiState.update {
                    it.copy(
                        portabilityStatus = PortabilityStatus.Success(
                            summary = "Exported ${stats.rowCount} $unitLabel (${formatBytesCompact(stats.bytesWritten)})",
                        ),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        portabilityStatus = PortabilityStatus.Error(
                            e.message ?: "Export failed unexpectedly.",
                        ),
                    )
                }
            }
        }
    }

    private data class BoundedBytesResult(
        val bytes: ByteArray,
        val exceededLimit: Boolean,
    )

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): BoundedBytesResult {
        val out = ByteArrayOutputStream(minOf(4096, maxBytes))
        val buffer = ByteArray(4096)
        var totalRead = 0
        while (true) {
            val remainingAllowed = (maxBytes + 1) - totalRead
            if (remainingAllowed <= 0) {
                return BoundedBytesResult(bytes = ByteArray(0), exceededLimit = true)
            }
            val toRead = minOf(buffer.size, remainingAllowed)
            val count = stream.read(buffer, 0, toRead)
            if (count <= 0) break
            totalRead += count
            if (totalRead > maxBytes) {
                return BoundedBytesResult(bytes = ByteArray(0), exceededLimit = true)
            }
            out.write(buffer, 0, count)
        }
        return BoundedBytesResult(bytes = out.toByteArray(), exceededLimit = false)
    }

    private fun mutateDraft(
        recordHistory: Boolean,
        transform: (ThemeSpecV1) -> ThemeSpecV1,
    ) {
        val currentDraft = _uiState.value.draftSpec
        val rawNext = transform(currentDraft)
        val clampedNext = rawNext.copy(
            blurRadiusDp = rawNext.blurRadiusDp.coerceIn(
                ThemeSpecV1.MIN_BLUR_RADIUS_DP,
                ThemeSpecV1.MAX_BLUR_RADIUS_DP,
            ),
        )
        if (clampedNext == currentDraft) return

        if (recordHistory) {
            pushCapped(undoStack, currentDraft)
            redoStack.clear()
        }
        publishDraft(clampedNext)
    }

    private fun publishDraft(nextDraft: ThemeSpecV1) {
        _uiState.update { state ->
            state.copy(
                draftSpec = nextDraft,
                contrastAudit = OklchContrastSolver.auditTheme(nextDraft),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                undoDepth = undoStack.size,
                redoDepth = redoStack.size,
                hasUnsavedChanges = nextDraft != state.committedSpec,
            )
        }
    }

    private fun pushCapped(stack: ArrayDeque<ThemeSpecV1>, value: ThemeSpecV1) {
        stack.addLast(value)
        while (stack.size > MAX_HISTORY_STEPS) {
            stack.removeFirst()
        }
    }

    private fun resolveCommittedThemeSpec(
        prefs: UserPreferences,
        customThemes: List<ThemeSpecV1>,
    ): ThemeSpecV1 {
        val customMatch = customThemes.firstOrNull { it.id == prefs.activeThemeId }
        if (customMatch != null) {
            return ThemeCodec.sanitize(customMatch).copy(
                oledTrueBlack = prefs.oledTrueBlack && customMatch.isDark,
                dynamicColorMode = prefs.dynamicColorMode,
                defaultTimerFace = prefs.activeTimerFace,
                isBuiltIn = false,
            )
        }

        val starter = StarterThemes.findById(prefs.activeThemeId) ?: StarterThemes.ObsidianStudio
        return starter.copy(
            oledTrueBlack = prefs.oledTrueBlack && starter.isDark,
            dynamicColorMode = prefs.dynamicColorMode,
            defaultTimerFace = prefs.activeTimerFace,
            isBuiltIn = true,
        )
    }

    private fun ThemeSpecV1.matchesStarterTokens(starter: ThemeSpecV1): Boolean =
        isDark == starter.isDark &&
            surfaceCanvasHex.equals(starter.surfaceCanvasHex, ignoreCase = true) &&
            surfaceRaisedHex.equals(starter.surfaceRaisedHex, ignoreCase = true) &&
            surfaceElevatedHex.equals(starter.surfaceElevatedHex, ignoreCase = true) &&
            surfaceInteractiveHex.equals(starter.surfaceInteractiveHex, ignoreCase = true) &&
            inkPrimaryHex.equals(starter.inkPrimaryHex, ignoreCase = true) &&
            inkSecondaryHex.equals(starter.inkSecondaryHex, ignoreCase = true) &&
            inkTertiaryHex.equals(starter.inkTertiaryHex, ignoreCase = true) &&
            accentHex.equals(starter.accentHex, ignoreCase = true) &&
            onAccentHex.equals(starter.onAccentHex, ignoreCase = true) &&
            blurRadiusDp == starter.blurRadiusDp &&
            cornerStyle == starter.cornerStyle &&
            density == starter.density &&
            typographyPairing == starter.typographyPairing &&
            subjectSlotsHex == starter.subjectSlotsHex &&
            positiveHex.equals(starter.positiveHex, ignoreCase = true) &&
            warningHex.equals(starter.warningHex, ignoreCase = true) &&
            dangerHex.equals(starter.dangerHex, ignoreCase = true)

    companion object {
        const val MAX_HISTORY_STEPS: Int = 30
        const val MIN_OLED_DIM_LUMINANCE: Float = 0.15f
        const val MAX_OLED_DIM_LUMINANCE: Float = 0.45f
        const val MIN_WALLPAPER_SCRIM_ALPHA: Float = 0.35f
        const val MAX_WALLPAPER_SCRIM_ALPHA: Float = 0.90f
        const val AUTO_BACKUP_OFF_DAYS: Int = 0
        const val AUTO_BACKUP_DAILY_DAYS: Int = 1
        const val AUTO_BACKUP_WEEKLY_DAYS: Int = 7

        internal fun formatBytesCompact(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.2f MB", mb)
        }
    }
}
