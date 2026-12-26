package com.nibanus.studytracker.audio

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Metadata for a validated user-imported custom background sound stored in app-private storage.
 */
data class ImportedAudioFile(
    val id: String,
    val displayName: String,
    val filePath: String,
    val extension: String,
    val sizeBytes: Long,
)

/**
 * Supported real audio container formats detected via magic-byte header inspection.
 */
enum class SupportedAudioFormat(
    val extension: String,
) {
    MP3("mp3"),
    OGG("ogg"),
    WAV("wav"),
    M4A("m4a"),
    FLAC("flac"),
}

/**
 * Safely imports user-chosen background voice/sound files into app-private storage
 * (`context.filesDir/custom_sounds/<uuid>.<ext>`).
 *
 * Security & reliability guarantees:
 * - Executes strictly on [Dispatchers.IO].
 * - Enforces a streaming byte limit ([maxFileSizeBytes], default 30 MB) without buffering whole
 *   files in memory.
 * - Validates genuine audio file magic bytes (MP3 `ID3` / MPEG frame sync, `OggS`, `fLaC`,
 *   `RIFF`/`WAVE`, MP4/M4A `ftyp`) and rejects HTML, text, image, or corrupt payloads.
 * - Never uses untrusted filenames for disk paths (uses random UUID + detected extension) and
 *   sanitizes display names against path traversal and control characters.
 * - Always cleans up temporary files on any failure.
 */
@Singleton
class CustomAudioImporter internal constructor(
    private val storageDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxFileSizeBytes: Long = DEFAULT_MAX_FILE_SIZE_BYTES,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        storageDir = File(context.filesDir, CUSTOM_SOUNDS_DIR_NAME),
        ioDispatcher = Dispatchers.IO,
        maxFileSizeBytes = DEFAULT_MAX_FILE_SIZE_BYTES,
    )

    /**
     * Convenience wrapper for Android Storage Access Framework (`OpenDocument`) URIs.
     *
     * Runs strictly on [ioDispatcher] so both [ContentResolver.query] (display-name lookup) and
     * stream copying never execute on the main thread.
     */
    suspend fun importFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        suggestedDisplayName: String? = null,
    ): Result<ImportedAudioFile> = withContext(ioDispatcher) {
        val resolvedName = suggestedDisplayName?.takeIf { it.isNotBlank() }
            ?: resolveDisplayNameFromUri(contentResolver, uri)
            ?: DEFAULT_DISPLAY_NAME
        importFromStream(
            openStream = { contentResolver.openInputStream(uri) },
            suggestedDisplayName = resolvedName,
        )
    }

    /**
     * Reads, validates, and copies an audio stream into `custom_sounds/<uuid>.<ext>`.
     */
    suspend fun importFromStream(
        openStream: () -> InputStream?,
        suggestedDisplayName: String,
    ): Result<ImportedAudioFile> = withContext(ioDispatcher) {
        val id = UUID.randomUUID().toString()
        var tempFile: File? = null
        var finalFile: File? = null

        try {
            if (!storageDir.exists() && !storageDir.mkdirs()) {
                return@withContext Result.failure(
                    IOException("Unable to create custom sounds storage directory"),
                )
            }

            val stream = openStream()
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Unable to open audio input stream"),
                )

            tempFile = File(storageDir, "$id.tmp")
            val headerBuffer = ByteArray(HEADER_INSPECTION_BYTES)
            var headerFilled = 0
            var headerValidated = false
            var detectedFormat: SupportedAudioFormat? = null
            var totalBytes = 0L

            stream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val copyBuffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(copyBuffer)
                        if (read <= 0) break

                        totalBytes += read
                        if (totalBytes > maxFileSizeBytes) {
                            throw IllegalArgumentException(
                                "Audio file exceeds maximum allowed size of ${maxFileSizeBytes / (1024L * 1024L)} MB",
                            )
                        }

                        if (headerFilled < HEADER_INSPECTION_BYTES) {
                            val toCopy = minOf(read, HEADER_INSPECTION_BYTES - headerFilled)
                            System.arraycopy(copyBuffer, 0, headerBuffer, headerFilled, toCopy)
                            headerFilled += toCopy
                        }

                        // Fail fast as soon as we have enough bytes to inspect the magic header.
                        if (!headerValidated && headerFilled >= MIN_HEADER_BYTES) {
                            detectedFormat = detectAudioFormat(headerBuffer, headerFilled)
                                ?: throw IllegalArgumentException(
                                    "Unsupported or invalid audio file format",
                                )
                            headerValidated = true
                        }

                        output.write(copyBuffer, 0, read)
                    }
                    output.flush()
                }
            }

            if (totalBytes < MIN_HEADER_BYTES) {
                throw IllegalArgumentException("Audio file is empty or truncated")
            }

            val format = detectedFormat
                ?: detectAudioFormat(headerBuffer, headerFilled)
                ?: throw IllegalArgumentException("Unsupported or invalid audio file format")

            val destination = File(storageDir, "$id.${format.extension}")
            finalFile = destination
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
            tempFile = null

            Result.success(
                ImportedAudioFile(
                    id = id,
                    displayName = sanitizeDisplayName(suggestedDisplayName),
                    filePath = destination.absolutePath,
                    extension = format.extension,
                    sizeBytes = totalBytes,
                ),
            )
        } catch (t: Throwable) {
            tempFile?.let { runCatching { it.delete() } }
            finalFile?.let { runCatching { it.delete() } }
            Result.failure(t)
        }
    }

    /**
     * Deletes a previously imported custom audio file, strictly confined to [storageDir].
     */
    fun deleteFile(filePath: String): Boolean {
        if (filePath.isBlank()) return false
        return runCatching {
            val rootCanonical = storageDir.canonicalFile
            val targetCanonical = File(filePath).canonicalFile
            val isInsideStorageDir = targetCanonical.parentFile == rootCanonical &&
                targetCanonical != rootCanonical
            if (!isInsideStorageDir || !targetCanonical.isFile) {
                false
            } else {
                targetCanonical.delete()
            }
        }.getOrDefault(false)
    }

    private fun resolveDisplayNameFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
    ): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
    }.getOrNull() ?: uri.lastPathSegment

    companion object {
        const val CUSTOM_SOUNDS_DIR_NAME: String = "custom_sounds"
        const val DEFAULT_MAX_FILE_SIZE_BYTES: Long = 30L * 1024L * 1024L
        const val DEFAULT_DISPLAY_NAME: String = "Custom Sound"
        const val MAX_DISPLAY_NAME_LENGTH: Int = 80

        private const val MIN_HEADER_BYTES: Int = 12
        private const val HEADER_INSPECTION_BYTES: Int = 64
        private const val COPY_BUFFER_BYTES: Int = 16 * 1024

        private val KNOWN_AUDIO_EXTENSIONS: Set<String> = setOf(
            "mp3", "ogg", "oga", "opus", "wav", "m4a", "mp4", "aac", "flac",
        )

        private val ALLOWED_MP4_AUDIO_BRANDS: Set<String> = setOf(
            "M4A ", "M4B ", "M4P ", "mp41", "mp42", "isom", "iso2", "iso5",
            "3gp4", "3gp5", "3gp6", "3g2a", "qt  ", "dash", "MSNV", "NDAS",
        )

        private val UNSAFE_NAME_CHARS: Regex = Regex("""[<>:"|?*\\/]+""")
        private val WHITESPACE_RUN: Regex = Regex("""\s+""")

        /**
         * Inspects leading file bytes and returns the matched [SupportedAudioFormat],
         * or `null` if the payload is not a supported real audio container.
         */
        fun detectAudioFormat(header: ByteArray, length: Int = header.size): SupportedAudioFormat? {
            if (length < MIN_HEADER_BYTES || header.size < length) return null

            // Ogg container ("OggS")
            if (matchesAscii(header, 0, "OggS")) {
                return SupportedAudioFormat.OGG
            }

            // FLAC stream ("fLaC")
            if (matchesAscii(header, 0, "fLaC")) {
                return SupportedAudioFormat.FLAC
            }

            // RIFF WAVE ("RIFF" + 4-byte size + "WAVE")
            if (matchesAscii(header, 0, "RIFF") && matchesAscii(header, 8, "WAVE")) {
                return SupportedAudioFormat.WAV
            }

            // ISO BMFF / M4A / MP4 audio (4-byte box size + "ftyp" + 4-byte major brand)
            if (matchesAscii(header, 4, "ftyp")) {
                val boxSize = readBigEndianInt(header, 0)
                val majorBrand = String(header, 8, 4, Charsets.ISO_8859_1)
                if (boxSize in 12..4096 && majorBrand in ALLOWED_MP4_AUDIO_BRANDS) {
                    return SupportedAudioFormat.M4A
                }
                return null
            }

            // MP3 with ID3v2 header ("ID3" + version + flags + 4 synchsafe size bytes)
            if (matchesAscii(header, 0, "ID3")) {
                val majorVersion = header[3].toInt() and 0xFF
                val revision = header[4].toInt() and 0xFF
                val synchsafeValid = (6..9).all { (header[it].toInt() and 0x80) == 0 }
                if (majorVersion in 2..4 && revision != 0xFF && synchsafeValid) {
                    return SupportedAudioFormat.MP3
                }
                return null
            }

            // Raw MP3 frame sync (11 set sync bits, valid MPEG version, layer, bitrate, sample rate)
            val b0 = header[0].toInt() and 0xFF
            val b1 = header[1].toInt() and 0xFF
            val b2 = header[2].toInt() and 0xFF
            val hasFrameSync = b0 == 0xFF && (b1 and 0xE0) == 0xE0
            val validVersion = (b1 and 0x18) != 0x08
            val validLayer = (b1 and 0x06) != 0x00
            val bitrateIndex = (b2 ushr 4) and 0x0F
            val sampleRateIndex = (b2 ushr 2) and 0x03
            if (hasFrameSync && validVersion && validLayer &&
                bitrateIndex in 1..14 && sampleRateIndex != 0x03
            ) {
                return SupportedAudioFormat.MP3
            }

            return null
        }

        /**
         * Sanitizes an untrusted file/display name for safe UI display.
         */
        fun sanitizeDisplayName(raw: String): String {
            // Replace control characters (including newlines, tabs, null bytes) with spaces.
            val noControl = buildString(raw.length) {
                for (ch in raw) {
                    if (ch.code < 0x20 || ch.code == 0x7F) append(' ') else append(ch)
                }
            }

            // Keep only the final path segment if a full path or traversal sequence was passed.
            val lastSlash = maxOf(noControl.lastIndexOf('/'), noControl.lastIndexOf('\\'))
            var candidate = if (lastSlash >= 0) noControl.substring(lastSlash + 1) else noControl

            // Remove any remaining ".." traversal tokens and filesystem-unsafe punctuation.
            while (".." in candidate) {
                candidate = candidate.replace("..", "")
            }
            candidate = UNSAFE_NAME_CHARS.replace(candidate, " ")

            // Strip known audio extension suffix (e.g. "rain.mp3" -> "rain").
            val trimmedForExt = candidate.trim()
            val dotIdx = trimmedForExt.lastIndexOf('.')
            if (dotIdx > 0 && dotIdx < trimmedForExt.lastIndex) {
                val ext = trimmedForExt.substring(dotIdx + 1).lowercase()
                if (ext in KNOWN_AUDIO_EXTENSIONS) {
                    candidate = trimmedForExt.substring(0, dotIdx)
                }
            }

            val cleaned = WHITESPACE_RUN.replace(candidate, " ")
                .trim()
                .trimStart('.')
                .trim()
                .take(MAX_DISPLAY_NAME_LENGTH)
                .trim()

            return cleaned.ifBlank { DEFAULT_DISPLAY_NAME }
        }

        private fun matchesAscii(bytes: ByteArray, offset: Int, token: String): Boolean {
            if (offset + token.length > bytes.size) return false
            for (i in token.indices) {
                if ((bytes[offset + i].toInt() and 0xFF) != token[i].code) return false
            }
            return true
        }

        private fun readBigEndianInt(bytes: ByteArray, offset: Int): Int {
            return ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
        }
    }
}
