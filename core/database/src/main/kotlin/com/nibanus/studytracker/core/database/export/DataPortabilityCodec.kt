package com.nibanus.studytracker.core.database.export

import com.nibanus.studytracker.core.model.DailyCheckIn
import com.nibanus.studytracker.core.model.DailySubjectRollup
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.StudySession
import com.nibanus.studytracker.core.model.SubTopic
import com.nibanus.studytracker.core.model.Subject
import com.nibanus.studytracker.core.model.Tag
import com.nibanus.studytracker.core.model.export.BackupManifestV1
import com.nibanus.studytracker.core.model.export.StudyTrackerExportV1
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/**
 * Counting wrapper over [OutputStream] so exporters report exact byte counts cleanly.
 */
internal class CountingOutputStream(
    private val delegate: OutputStream,
) : OutputStream() {
    var bytesWritten: Long = 0L
        private set

    override fun write(b: Int) {
        delegate.write(b)
        bytesWritten += 1L
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        delegate.write(b, off, len)
        bytesWritten += len.toLong()
    }

    override fun flush() = delegate.flush()
    override fun close() = delegate.flush() // Never close caller-owned SAF stream prematurely
}

/**
 * Pure-JVM RFC 4180 CSV, streaming JSON, SHA-256, and `.motbackup` ZIP archive codec
 * (`docs/plan/04-analytics-themes.md` §1.7).
 *
 * Kept free of Android framework types so `:core:database:testDebugUnitTest` can verify every
 * formatting, escaping, round-trip, checksum, ZIP-slip, and corrupt-file path directly on JVM.
 */
object DataPortabilityCodec {

    /** Standard 16-byte SQLite 3 file header (`"SQLite format 3\u0000"`). */
    val SQLITE_MAGIC_HEADER: ByteArray =
        "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII)

    /** Standard 4-byte ZIP local file header (`PK\x03\x04`). */
    val ZIP_MAGIC_HEADER: ByteArray = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /** Required core tables every valid YAST backup database must contain. */
    val REQUIRED_SQLITE_TABLES: Set<String> = setOf(
        "subjects",
        "study_sessions",
        "active_timer_state",
    )

    const val SESSIONS_CSV_HEADER: String =
        "session_id,study_day_key,start_iso8601,end_iso8601,timezone_id,subject_name,sub_topic_name,tags,timer_mode,active_seconds,paused_seconds,overtime_seconds,pause_count,longest_uninterrupted_seconds,is_manual,note,focus_feel"

    const val DAILY_SUMMARY_CSV_HEADER: String =
        "study_day_key,date_iso,weekday,subject_name,active_seconds,paused_seconds,session_count,pause_count,deep_work_25m_seconds,deep_work_45m_seconds,longest_uninterrupted_seconds,energy_level,sleep_hours"

    const val DAILY_CHECKINS_CSV_HEADER: String =
        "study_day_key,date_iso,energy_level,sleep_hours,note,bedtime_hhmm,wake_time_hhmm"

    const val MAX_MANIFEST_BYTES: Int = 256 * 1024
    const val MAX_STAGED_DB_BYTES: Long = 512L * 1024L * 1024L
    const val MAX_INCOMING_BACKUP_BYTES: Long = MAX_STAGED_DB_BYTES + 1024L * 1024L

    /** Internal SQLite / Android / Room metadata tables skipped during in-place table copy. */
    val SYSTEM_TABLES_EXCLUDED_FROM_COPY: Set<String> = setOf(
        "android_metadata",
        "room_master_table",
        "room_table_modification_log",
    )

    private val exportJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val manifestJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    // -------------------------------------------------------------------------
    // RFC 4180 CSV Formatting
    // -------------------------------------------------------------------------

    /**
     * Escapes a single CSV field per RFC 4180:
     * - Wraps in double quotes if it contains `,`, `"`, `\r`, or `\n`
     * - Doubles every internal `"` -> `""`
     */
    fun escapeCsvField(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        var needsQuotes = false
        for (ch in value) {
            if (ch == ',' || ch == '"' || ch == '\r' || ch == '\n') {
                needsQuotes = true
                break
            }
        }
        if (!needsQuotes) return value
        val sb = StringBuilder(value.length + 4)
        sb.append('"')
        for (ch in value) {
            if (ch == '"') sb.append("\"\"") else sb.append(ch)
        }
        sb.append('"')
        return sb.toString()
    }

    /** Formats a row of raw values into a single RFC 4180 comma-separated line (no trailing CRLF). */
    fun formatCsvRow(fields: List<String?>): String =
        fields.joinToString(separator = ",") { escapeCsvField(it) }

    /**
     * Streams all finalized sessions as UTF-8 BOM-free RFC 4180 CSV to [outputStream].
     */
    fun writeSessionsCsv(
        sessions: List<StudySession>,
        subjectsById: Map<String, Subject>,
        subTopicsById: Map<String, SubTopic>,
        tagsById: Map<String, Tag>,
        tagIdsBySessionId: Map<String, List<String>>,
        outputStream: OutputStream,
    ): ExportStats {
        val counting = CountingOutputStream(outputStream)
        val writer = BufferedWriter(OutputStreamWriter(counting, StandardCharsets.UTF_8))

        writer.write(SESSIONS_CSV_HEADER)
        writer.write("\r\n")

        var rows = 0
        for (session in sessions) {
            if (session.deletedAtMs != null) continue
            val zone = resolveZone(session.timezoneId, session.utcOffsetMin)
            val startIso = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                Instant.ofEpochMilli(session.startUtcMs).atZone(zone),
            )
            val endIso = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                Instant.ofEpochMilli(session.endUtcMs).atZone(zone),
            )
            val subjectName = subjectsById[session.subjectId]?.name ?: session.subjectId
            val subTopicName = session.subTopicId?.let { subTopicsById[it]?.name } ?: ""
            val tagNames = tagIdsBySessionId[session.id].orEmpty()
                .mapNotNull { tagsById[it]?.name }
                .joinToString(separator = ";")

            val row = formatCsvRow(
                listOf(
                    session.id,
                    session.studyDayKey.value.toString(),
                    startIso,
                    endIso,
                    session.timezoneId,
                    subjectName,
                    subTopicName,
                    tagNames,
                    session.timerMode.name,
                    (session.activeDurationMs / 1_000L).toString(),
                    (session.pausedDurationMs / 1_000L).toString(),
                    (session.overtimeMs / 1_000L).toString(),
                    session.pauseCount.toString(),
                    (session.longestUninterruptedMs / 1_000L).toString(),
                    session.isManualEntry.toString(),
                    session.note.orEmpty(),
                    session.focusFeel?.name.orEmpty(),
                ),
            )
            writer.write(row)
            writer.write("\r\n")
            rows += 1
        }
        writer.flush()
        return ExportStats(rowCount = rows, bytesWritten = counting.bytesWritten)
    }

    /**
     * Streams daily subject rollups (with optional daily check-in sleep/energy context) as UTF-8
     * BOM-free RFC 4180 CSV to [outputStream].
     */
    fun writeDailySummaryCsv(
        rollups: List<DailySubjectRollup>,
        subjectsById: Map<String, Subject>,
        outputStream: OutputStream,
        checkInsByDay: Map<StudyDayKey, DailyCheckIn> = emptyMap(),
    ): ExportStats {
        val counting = CountingOutputStream(outputStream)
        val writer = BufferedWriter(OutputStreamWriter(counting, StandardCharsets.UTF_8))

        writer.write(DAILY_SUMMARY_CSV_HEADER)
        writer.write("\r\n")

        var rows = 0
        for (r in rollups) {
            val localDate = r.studyDayKey.toLocalDate()
            val weekday = localDate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
            val subjectName = subjectsById[r.subjectId]?.name ?: r.subjectId
            val checkIn = checkInsByDay[r.studyDayKey]
            val energyStr = checkIn?.energyLevel?.toString().orEmpty()
            val sleepStr = checkIn?.effectiveSleepHoursTenths
                ?.let { String.format(Locale.US, "%.1f", it / 10.0) }
                .orEmpty()
            val row = formatCsvRow(
                listOf(
                    r.studyDayKey.value.toString(),
                    localDate.toString(),
                    weekday,
                    subjectName,
                    (r.totalActiveMs / 1_000L).toString(),
                    (r.totalPausedMs / 1_000L).toString(),
                    r.sessionCount.toString(),
                    r.pauseCount.toString(),
                    (r.deepWorkMs25m / 1_000L).toString(),
                    (r.deepWorkMs45m / 1_000L).toString(),
                    (r.longestUninterruptedMs / 1_000L).toString(),
                    energyStr,
                    sleepStr,
                ),
            )
            writer.write(row)
            writer.write("\r\n")
            rows += 1
        }
        writer.flush()
        return ExportStats(rowCount = rows, bytesWritten = counting.bytesWritten)
    }

    /**
     * Streams daily sleep/energy check-ins as UTF-8 BOM-free RFC 4180 CSV to [outputStream].
     */
    fun writeDailyCheckInsCsv(
        checkIns: List<DailyCheckIn>,
        outputStream: OutputStream,
    ): ExportStats {
        val counting = CountingOutputStream(outputStream)
        val writer = BufferedWriter(OutputStreamWriter(counting, StandardCharsets.UTF_8))

        writer.write(DAILY_CHECKINS_CSV_HEADER)
        writer.write("\r\n")

        var rows = 0
        for (checkIn in checkIns) {
            val sleepStr = checkIn.effectiveSleepHoursTenths
                ?.let { String.format(Locale.US, "%.1f", it / 10.0) }
                .orEmpty()
            val bedtimeStr = checkIn.bedtimeMinutes
                ?.let(DailyCheckIn::formatClockMinutes)
                .orEmpty()
            val wakeTimeStr = checkIn.wakeTimeMinutes
                ?.let(DailyCheckIn::formatClockMinutes)
                .orEmpty()
            val row = formatCsvRow(
                listOf(
                    checkIn.studyDayKey.value.toString(),
                    checkIn.studyDayKey.formatIso(),
                    checkIn.energyLevel?.toString().orEmpty(),
                    sleepStr,
                    checkIn.note.orEmpty(),
                    bedtimeStr,
                    wakeTimeStr,
                ),
            )
            writer.write(row)
            writer.write("\r\n")
            rows += 1
        }
        writer.flush()
        return ExportStats(rowCount = rows, bytesWritten = counting.bytesWritten)
    }

    // -------------------------------------------------------------------------
    // Streaming JSON Export / Decode
    // -------------------------------------------------------------------------

    @OptIn(ExperimentalSerializationApi::class)
    fun writeFullJson(
        payload: StudyTrackerExportV1,
        outputStream: OutputStream,
    ): ExportStats {
        val counting = CountingOutputStream(outputStream)
        val buffered = BufferedOutputStream(counting)
        exportJson.encodeToStream(StudyTrackerExportV1.serializer(), payload, buffered)
        buffered.flush()
        return ExportStats(
            rowCount = payload.sessions.size,
            bytesWritten = counting.bytesWritten,
        )
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun readFullJson(inputStream: InputStream): StudyTrackerExportV1 =
        exportJson.decodeFromStream(StudyTrackerExportV1.serializer(), BufferedInputStream(inputStream))

    // -------------------------------------------------------------------------
    // SHA-256, Header Detection & .motbackup ZIP Packaging / Staging
    // -------------------------------------------------------------------------

    /** Computes lowercase hex SHA-256 digest of [file] using streaming 8 KB buffer. */
    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(8 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString(separator = "") { b ->
            String.format(Locale.US, "%02x", b.toInt() and 0xFF)
        }
    }

    /** Computes lowercase hex SHA-256 digest of an in-memory [ByteArray]. */
    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString(separator = "") { b ->
            String.format(Locale.US, "%02x", b.toInt() and 0xFF)
        }
    }

    /** Inspects leading magic bytes of [file] to detect `.motbackup` ZIP vs raw `.sqlite`. */
    fun detectBackupFormat(file: File): BackupSourceFormat? {
        if (!file.exists() || file.length() < 4L) return null
        val header = ByteArray(16)
        val readCount = FileInputStream(file).use { it.read(header) }
        if (readCount >= ZIP_MAGIC_HEADER.size &&
            header[0] == ZIP_MAGIC_HEADER[0] &&
            header[1] == ZIP_MAGIC_HEADER[1] &&
            header[2] == ZIP_MAGIC_HEADER[2] &&
            header[3] == ZIP_MAGIC_HEADER[3]
        ) {
            return BackupSourceFormat.MOTBACKUP_ZIP
        }
        if (readCount >= SQLITE_MAGIC_HEADER.size &&
            SQLITE_MAGIC_HEADER.indices.all { i -> header[i] == SQLITE_MAGIC_HEADER[i] }
        ) {
            return BackupSourceFormat.RAW_SQLITE
        }
        return null
    }

    /**
     * Packages [sqliteSnapshotFile] + [manifest] into a standard `.motbackup` ZIP written to
     * [outputStream] (entries: `studytracker.sqlite` and `manifest.json`).
     */
    fun writeMotBackupZip(
        sqliteSnapshotFile: File,
        manifest: BackupManifestV1,
        outputStream: OutputStream,
    ): ExportStats {
        val counting = CountingOutputStream(outputStream)
        val zipOut = ZipOutputStream(BufferedOutputStream(counting))

        // 1. Write manifest.json first for quick inspection
        val manifestBytes = manifestJson.encodeToString(BackupManifestV1.serializer(), manifest)
            .toByteArray(StandardCharsets.UTF_8)
        zipOut.putNextEntry(ZipEntry(BackupManifestV1.MANIFEST_ENTRY_NAME))
        zipOut.write(manifestBytes)
        zipOut.closeEntry()

        // 2. Stream compacted SQLite snapshot
        zipOut.putNextEntry(ZipEntry(BackupManifestV1.DATABASE_ENTRY_NAME))
        FileInputStream(sqliteSnapshotFile).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                zipOut.write(buf, 0, read)
            }
        }
        zipOut.closeEntry()
        zipOut.finish()
        zipOut.flush()

        return ExportStats(
            rowCount = manifest.sessionCount,
            bytesWritten = counting.bytesWritten,
        )
    }

    /**
     * Outcome of extracting & cryptographically verifying an incoming `.motbackup` or raw `.sqlite`
     * file into a private staging directory (before touching any live SQLite database!).
     */
    sealed interface StagedBackupExtraction {
        data class Ready(
            val stagedSqliteFile: File,
            val sourceFormat: BackupSourceFormat,
            val manifest: BackupManifestV1?,
        ) : StagedBackupExtraction

        data class Invalid(
            val reason: String,
            val code: RestoreErrorCode,
        ) : StagedBackupExtraction
    }

    /**
     * Validates format, extracts (with ZIP-slip protection & bounded size), checks schema version,
     * and verifies `SHA-256` checksum of [incomingFile] inside [stagingDir].
     */
    fun extractAndVerifyBackup(
        incomingFile: File,
        stagingDir: File,
        maxSupportedSchemaVersion: Int = BackupManifestV1.CURRENT_DB_SCHEMA_VERSION,
    ): StagedBackupExtraction {
        val format = detectBackupFormat(incomingFile)
            ?: return StagedBackupExtraction.Invalid(
                reason = "File is neither a .motbackup archive nor a valid SQLite 3 database.",
                code = RestoreErrorCode.INVALID_FORMAT,
            )

        if (format == BackupSourceFormat.RAW_SQLITE) {
            return StagedBackupExtraction.Ready(
                stagedSqliteFile = incomingFile,
                sourceFormat = BackupSourceFormat.RAW_SQLITE,
                manifest = null,
            )
        }

        // .motbackup ZIP path: extract manifest.json & studytracker.sqlite safely
        val canonicalStaging = stagingDir.canonicalPath
        var manifest: BackupManifestV1? = null
        var extractedDb: File? = null

        try {
            ZipInputStream(BufferedInputStream(FileInputStream(incomingFile))).use { zipIn ->
                while (true) {
                    val entry = zipIn.nextEntry ?: break
                    val entryName = entry.name
                    if (entry.isDirectory) {
                        zipIn.closeEntry()
                        continue
                    }

                    // Strict ZIP-slip traversal guard
                    val resolvedFile = File(stagingDir, entryName)
                    if (!resolvedFile.canonicalPath.startsWith(canonicalStaging + File.separator)) {
                        return StagedBackupExtraction.Invalid(
                            reason = "Unsafe path entry inside backup archive: '$entryName'.",
                            code = RestoreErrorCode.INVALID_FORMAT,
                        )
                    }

                    when (entryName) {
                        BackupManifestV1.MANIFEST_ENTRY_NAME -> {
                            val bytes = readBoundedBytes(zipIn, MAX_MANIFEST_BYTES)
                                ?: return StagedBackupExtraction.Invalid(
                                    reason = "Backup manifest exceeds maximum allowed size.",
                                    code = RestoreErrorCode.INVALID_FORMAT,
                                )
                            manifest = try {
                                manifestJson.decodeFromString(
                                    BackupManifestV1.serializer(),
                                    String(bytes, StandardCharsets.UTF_8),
                                )
                            } catch (e: Exception) {
                                return StagedBackupExtraction.Invalid(
                                    reason = "Malformed backup manifest.json: ${e.message}",
                                    code = RestoreErrorCode.INVALID_FORMAT,
                                )
                            }
                        }

                        BackupManifestV1.DATABASE_ENTRY_NAME,
                        BackupManifestV1.LEGACY_DATABASE_ENTRY_NAME,
                        -> {
                            val target = File(stagingDir, "staged_restore.sqlite")
                            val ok = copyBoundedToFile(zipIn, target, MAX_STAGED_DB_BYTES)
                            if (!ok) {
                                return StagedBackupExtraction.Invalid(
                                    reason = "Backup database exceeds maximum allowed size.",
                                    code = RestoreErrorCode.INVALID_FORMAT,
                                )
                            }
                            extractedDb = target
                        }
                    }
                    zipIn.closeEntry()
                }
            }
        } catch (e: Exception) {
            return StagedBackupExtraction.Invalid(
                reason = "Unable to read .motbackup archive: ${e.message}",
                code = RestoreErrorCode.INVALID_FORMAT,
            )
        }

        val parsedManifest = manifest
            ?: return StagedBackupExtraction.Invalid(
                reason = "Backup archive is missing manifest.json.",
                code = RestoreErrorCode.INVALID_FORMAT,
            )

        if (parsedManifest.schemaVersion > maxSupportedSchemaVersion) {
            return StagedBackupExtraction.Invalid(
                reason = "Backup schema version ${parsedManifest.schemaVersion} is newer than supported version $maxSupportedSchemaVersion.",
                code = RestoreErrorCode.UNSUPPORTED_SCHEMA_VERSION,
            )
        }

        val dbFile = extractedDb
            ?: return StagedBackupExtraction.Invalid(
                reason = "Backup archive is missing ${BackupManifestV1.DATABASE_ENTRY_NAME}.",
                code = RestoreErrorCode.INVALID_FORMAT,
            )

        val actualSha256 = computeSha256Hex(dbFile)
        if (!actualSha256.equals(parsedManifest.sha256.trim(), ignoreCase = true)) {
            return StagedBackupExtraction.Invalid(
                reason = "Backup SHA-256 checksum mismatch (file may be corrupted or modified).",
                code = RestoreErrorCode.CHECKSUM_MISMATCH,
            )
        }

        if (detectBackupFormat(dbFile) != BackupSourceFormat.RAW_SQLITE) {
            return StagedBackupExtraction.Invalid(
                reason = "Extracted backup payload does not have a valid SQLite 3 header.",
                code = RestoreErrorCode.CORRUPT_DATABASE,
            )
        }

        return StagedBackupExtraction.Ready(
            stagedSqliteFile = dbFile,
            sourceFormat = BackupSourceFormat.MOTBACKUP_ZIP,
            manifest = parsedManifest,
        )
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Copies at most [maxBytes] from [input] into [dest].
     * Returns `true` if EOF was reached within [maxBytes], or `false` if the stream exceeded
     * [maxBytes] (deleting the partial [dest] file cleanly).
     */
    fun copyBoundedToFile(input: InputStream, dest: File, maxBytes: Long): Boolean {
        var exceeded = false
        FileOutputStream(dest).use { out ->
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read.toLong()
                if (total > maxBytes) {
                    exceeded = true
                    break
                }
                out.write(buf, 0, read)
            }
            if (!exceeded) {
                out.flush()
            }
        }
        if (exceeded) {
            dest.delete()
            return false
        }
        return true
    }

    /** Returns `true` for user data tables eligible for in-place restore copying. */
    fun isRestorableUserTable(tableName: String): Boolean =
        tableName.isNotBlank() &&
            !tableName.startsWith("sqlite_", ignoreCase = true) &&
            tableName.lowercase(Locale.US) !in SYSTEM_TABLES_EXCLUDED_FROM_COPY

    /** Escapes an SQLite double-quoted identifier safely. */
    fun quoteSqliteIdentifier(identifier: String): String =
        "\"${identifier.replace("\"", "\"\"")}\""

    /**
     * Builds the ordered `DELETE` and `INSERT INTO main... SELECT ... FROM restore_src...`
     * statements for an atomic in-place `ATTACH DATABASE` restore.
     */
    fun buildInPlaceRestoreStatements(
        mainTableColumns: Map<String, List<String>>,
        sourceTableColumns: Map<String, List<String>>,
        attachAlias: String = "restore_src",
    ): List<String> {
        val statements = mutableListOf<String>()
        val quotedAlias = quoteSqliteIdentifier(attachAlias)
        for ((tableName, mainCols) in mainTableColumns) {
            if (!isRestorableUserTable(tableName)) continue
            val quotedTable = quoteSqliteIdentifier(tableName)
            statements += "DELETE FROM main.$quotedTable;"
            val srcColSet = sourceTableColumns[tableName]?.toSet().orEmpty()
            val commonCols = mainCols.filter { it in srcColSet }
            if (commonCols.isNotEmpty()) {
                val colList = commonCols.joinToString(separator = ", ") { quoteSqliteIdentifier(it) }
                statements += "INSERT INTO main.$quotedTable ($colList) SELECT $colList FROM $quotedAlias.$quotedTable;"
            }
        }
        return statements
    }

    private fun resolveZone(timezoneId: String, utcOffsetMin: Int): ZoneId =
        runCatching { ZoneId.of(timezoneId) }
            .getOrElse { ZoneOffset.ofTotalSeconds(utcOffsetMin * 60) }
}
