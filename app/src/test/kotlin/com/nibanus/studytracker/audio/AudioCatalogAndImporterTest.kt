package com.nibanus.studytracker.audio

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioCatalogAndImporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // region BuiltInSoundCatalog

    @Test
    fun catalogExposesAllFourRealAmbientSoundsWithUniqueIdsAndRawResIds() {
        val sounds = BuiltInSoundCatalog.ambientSounds

        assertThat(sounds).hasSize(4)
        assertThat(sounds.map { it.id }).containsExactly(
            BuiltInSoundCatalog.ID_RAIN,
            BuiltInSoundCatalog.ID_FIREPLACE,
            BuiltInSoundCatalog.ID_LIBRARY,
            BuiltInSoundCatalog.ID_STREAM,
        ).inOrder()

        assertThat(sounds.map { it.id }.toSet()).hasSize(4)
        assertThat(sounds.map { it.rawResId }.toSet()).hasSize(4)
        sounds.forEach { sound ->
            assertThat(sound.title.trim()).isNotEmpty()
            assertThat(sound.subtitle.trim()).isNotEmpty()
            assertThat(sound.rawResId).isNotEqualTo(0)
            assertThat(BuiltInSoundCatalog.findById(sound.id)).isEqualTo(sound)
        }
        assertThat(BuiltInSoundCatalog.findById("unknown_id")).isNull()
    }

    @Test
    fun cueTypesExposeThreeDistinctRealAudioResources() {
        val cues = AudioCueType.entries

        assertThat(cues).containsExactly(
            AudioCueType.WARNING,
            AudioCueType.COMPLETE,
            AudioCueType.BREAK_OVER,
        ).inOrder()
        assertThat(cues.map { it.rawResId }.toSet()).hasSize(3)
        cues.forEach { cue ->
            assertThat(cue.rawResId).isNotEqualTo(0)
            assertThat(BuiltInSoundCatalog.cueRawResId(cue)).isEqualTo(cue.rawResId)
        }
    }

    @Test
    fun bundledRawAssetsExistAreValidOggRecordingsAndStayWithinSizeBudget() {
        val rawDir = File("src/main/res/raw").takeIf { it.isDirectory }
            ?: File("app/src/main/res/raw")
        assertThat(rawDir.isDirectory).isTrue()

        val expectedFiles = listOf(
            "yast_amb_rain.ogg",
            "yast_amb_fireplace.ogg",
            "yast_amb_library.ogg",
            "yast_amb_stream.ogg",
            "yast_cue_warning.ogg",
            "yast_cue_complete.ogg",
            "yast_cue_break_over.ogg",
        )

        var totalBytes = 0L
        for (name in expectedFiles) {
            val file = File(rawDir, name)
            assertThat(file.isFile).isTrue()
            assertThat(file.length()).isGreaterThan(10_000L)
            totalBytes += file.length()

            val header = file.inputStream().use { input ->
                ByteArray(64).also { buf ->
                    val read = input.read(buf)
                    assertThat(read).isAtLeast(12)
                }
            }
            assertThat(CustomAudioImporter.detectAudioFormat(header))
                .isEqualTo(SupportedAudioFormat.OGG)
        }

        // Keep total res/raw footprint cleanly under 3.5 MB
        assertThat(totalBytes).isAtMost((3.5 * 1024 * 1024).toLong())
    }

    // endregion

    // region CustomAudioImporter - Magic Byte Validation

    @Test
    fun detectAudioFormatRecognizesAllFiveSupportedRealHeaders() {
        assertThat(CustomAudioImporter.detectAudioFormat(validOggPayload())).isEqualTo(SupportedAudioFormat.OGG)
        assertThat(CustomAudioImporter.detectAudioFormat(validId3Mp3Payload())).isEqualTo(SupportedAudioFormat.MP3)
        assertThat(CustomAudioImporter.detectAudioFormat(validRawMp3FramePayload())).isEqualTo(SupportedAudioFormat.MP3)
        assertThat(CustomAudioImporter.detectAudioFormat(validWavPayload())).isEqualTo(SupportedAudioFormat.WAV)
        assertThat(CustomAudioImporter.detectAudioFormat(validM4aPayload())).isEqualTo(SupportedAudioFormat.M4A)
        assertThat(CustomAudioImporter.detectAudioFormat(validFlacPayload())).isEqualTo(SupportedAudioFormat.FLAC)
    }

    @Test
    fun detectAudioFormatRejectsHtmlTextImagesAndCorruptPayloads() {
        val html = "<!DOCTYPE html><html><body>404 Not Found</body></html>".toByteArray()
        val plainText = "hello world this is definitely not audio".toByteArray()
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        )
        val jpegHeader = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
        )
        val aviRiffHeader = "RIFF\u0024\u0000\u0000\u0000AVI list".toByteArray(Charsets.ISO_8859_1)
        val heicFtypHeader = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'h'.code.toByte(), 'e'.code.toByte(), 'i'.code.toByte(), 'c'.code.toByte(),
        )
        val allOnes = ByteArray(32) { 0xFF.toByte() }
        val tooShort = "OggS".toByteArray()

        assertThat(CustomAudioImporter.detectAudioFormat(html)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(plainText)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(pngHeader)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(jpegHeader)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(aviRiffHeader)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(heicFtypHeader)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(allOnes)).isNull()
        assertThat(CustomAudioImporter.detectAudioFormat(tooShort)).isNull()
    }

    // endregion

    // region CustomAudioImporter - End-to-End Stream Import & Cleanup

    @Test
    fun importFromStreamSavesValidAudioFormatsAndSupportsChunkedReads() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storageDir = File(tempFolder.root, "custom_sounds")
        val importer = CustomAudioImporter(storageDir = storageDir, ioDispatcher = dispatcher)

        val cases = listOf(
            Triple("Rain Loop.ogg", validOggPayload(128), "ogg"),
            Triple("Study Voice.mp3", validId3Mp3Payload(256), "mp3"),
            Triple("Raw Track.MP3", validRawMp3FramePayload(192), "mp3"),
            Triple("Desk Audio.wav", validWavPayload(220), "wav"),
            Triple("Memo.m4a", validM4aPayload(300), "m4a"),
            Triple("Lossless.flac", validFlacPayload(180), "flac"),
        )

        for ((suggestedName, bytes, expectedExt) in cases) {
            val result = importer.importFromStream(
                openStream = { ChunkedInputStream(bytes, maxChunkSize = 3) },
                suggestedDisplayName = suggestedName,
            )

            assertThat(result.isSuccess).isTrue()
            val imported = result.getOrThrow()
            assertThat(imported.extension).isEqualTo(expectedExt)
            assertThat(imported.sizeBytes).isEqualTo(bytes.size.toLong())

            val savedFile = File(imported.filePath)
            assertThat(savedFile.exists()).isTrue()
            assertThat(savedFile.parentFile?.canonicalFile).isEqualTo(storageDir.canonicalFile)
            assertThat(savedFile.name).isEqualTo("${imported.id}.$expectedExt")
            assertThat(savedFile.readBytes()).isEqualTo(bytes)
        }

        // Verify zero leftover .tmp files
        assertThat(storageDir.listFiles()?.none { it.name.endsWith(".tmp") }).isTrue()
    }

    @Test
    fun importFromStreamRejectsHtmlCorruptAndEmptyStreamsAndDeletesTempFiles() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storageDir = File(tempFolder.root, "custom_sounds")
        val importer = CustomAudioImporter(storageDir = storageDir, ioDispatcher = dispatcher)

        val htmlResult = importer.importFromStream(
            openStream = { ByteArrayInputStream("<!DOCTYPE html><html>fake</html>".toByteArray()) },
            suggestedDisplayName = "fake.mp3",
        )
        val emptyResult = importer.importFromStream(
            openStream = { ByteArrayInputStream(ByteArray(0)) },
            suggestedDisplayName = "empty.ogg",
        )
        val nullStreamResult = importer.importFromStream(
            openStream = { null },
            suggestedDisplayName = "missing.wav",
        )
        val ioFailureResult = importer.importFromStream(
            openStream = { FailingMidStreamInputStream(validOggPayload(64)) },
            suggestedDisplayName = "broken.ogg",
        )

        assertThat(htmlResult.isFailure).isTrue()
        assertThat(emptyResult.isFailure).isTrue()
        assertThat(nullStreamResult.isFailure).isTrue()
        assertThat(ioFailureResult.isFailure).isTrue()

        // No orphaned files should remain in storageDir
        assertThat(storageDir.listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun importFromStreamRejectsOversizedAudioAndCleansUpTempFile() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storageDir = File(tempFolder.root, "custom_sounds")
        val importer = CustomAudioImporter(
            storageDir = storageDir,
            ioDispatcher = dispatcher,
            maxFileSizeBytes = 1024L,
        )

        val oversizedOgg = validOggPayload(2048)
        val result = importer.importFromStream(
            openStream = { ByteArrayInputStream(oversizedOgg) },
            suggestedDisplayName = "huge_ambience.ogg",
        )

        assertThat(result.isFailure).isTrue()
        assertThat(storageDir.listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun deleteFileDeletesImportedAudioOnlyInsideStorageDirectory() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storageDir = File(tempFolder.root, "custom_sounds")
        val importer = CustomAudioImporter(storageDir = storageDir, ioDispatcher = dispatcher)

        val imported = importer.importFromStream(
            openStream = { ByteArrayInputStream(validOggPayload(96)) },
            suggestedDisplayName = "library_note.ogg",
        ).getOrThrow()

        val outsideFile = File(tempFolder.root, "do_not_delete.txt").apply {
            writeText("protected")
        }

        // Must refuse deleting files outside custom_sounds/ (including path traversal attempts)
        assertThat(importer.deleteFile(outsideFile.absolutePath)).isFalse()
        assertThat(importer.deleteFile("${storageDir.absolutePath}/../do_not_delete.txt")).isFalse()
        assertThat(outsideFile.exists()).isTrue()

        // Must delete genuine imported file inside custom_sounds/
        assertThat(importer.deleteFile(imported.filePath)).isTrue()
        assertThat(File(imported.filePath).exists()).isFalse()
        assertThat(importer.deleteFile(imported.filePath)).isFalse()
    }

    // endregion

    // region Filename Sanitization

    @Test
    fun sanitizeDisplayNamePreventsPathTraversalStripsUnsafeCharsAndNormalizesNames() {
        assertThat(CustomAudioImporter.sanitizeDisplayName("Gentle_Rain.ogg"))
            .isEqualTo("Gentle_Rain")
        assertThat(CustomAudioImporter.sanitizeDisplayName("../../etc/passwd/my_voice.mp3"))
            .isEqualTo("my_voice")
        assertThat(CustomAudioImporter.sanitizeDisplayName("C:\\Users\\Alice\\Study Cafe.M4A"))
            .isEqualTo("Study Cafe")
        assertThat(CustomAudioImporter.sanitizeDisplayName("../../../"))
            .isEqualTo(CustomAudioImporter.DEFAULT_DISPLAY_NAME)
        assertThat(CustomAudioImporter.sanitizeDisplayName("   \u0000\n\t  "))
            .isEqualTo(CustomAudioImporter.DEFAULT_DISPLAY_NAME)
        assertThat(CustomAudioImporter.sanitizeDisplayName("...hidden..track<script>?.wav"))
            .isEqualTo("hiddentrack script")

        val veryLong = "A".repeat(150) + ".flac"
        assertThat(CustomAudioImporter.sanitizeDisplayName(veryLong))
            .hasLength(CustomAudioImporter.MAX_DISPLAY_NAME_LENGTH)
    }

    // endregion

    // region Test Payload Helpers

    private fun validOggPayload(size: Int = 64): ByteArray = ByteArray(size).also { buf ->
        "OggS".toByteArray(Charsets.ISO_8859_1).copyInto(buf, 0)
    }

    private fun validFlacPayload(size: Int = 64): ByteArray = ByteArray(size).also { buf ->
        "fLaC".toByteArray(Charsets.ISO_8859_1).copyInto(buf, 0)
    }

    private fun validWavPayload(size: Int = 64): ByteArray = ByteArray(size).also { buf ->
        "RIFF".toByteArray(Charsets.ISO_8859_1).copyInto(buf, 0)
        "WAVE".toByteArray(Charsets.ISO_8859_1).copyInto(buf, 8)
    }

    private fun validM4aPayload(size: Int = 64): ByteArray = ByteArray(size).also { buf ->
        // Box size = 24 bytes (0x00000018), type = "ftyp", major brand = "M4A "
        buf[3] = 0x18
        "ftypM4A ".toByteArray(Charsets.ISO_8859_1).copyInto(buf, 4)
    }

    private fun validId3Mp3Payload(size: Int = 64): ByteArray = ByteArray(size).also { buf ->
        "ID3".toByteArray(Charsets.ISO_8859_1).copyInto(buf, 0)
        buf[3] = 0x03 // ID3v2.3
        buf[4] = 0x00
        buf[5] = 0x00
        buf[6] = 0x00
        buf[7] = 0x00
        buf[8] = 0x00
        buf[9] = 0x20
    }

    private fun validRawMp3FramePayload(size: Int = 64): ByteArray = ByteArray(size).also { buf ->
        // MPEG-1 Layer III, 128 kbps (0x9), 44.1 kHz (0x0)
        buf[0] = 0xFF.toByte()
        buf[1] = 0xFB.toByte()
        buf[2] = 0x90.toByte()
        buf[3] = 0x00
    }

    private class ChunkedInputStream(
        private val data: ByteArray,
        private val maxChunkSize: Int,
    ) : InputStream() {
        private var pos = 0

        override fun read(): Int = if (pos < data.size) data[pos++].toInt() and 0xFF else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= data.size) return -1
            val count = minOf(len, maxChunkSize, data.size - pos)
            System.arraycopy(data, pos, b, off, count)
            pos += count
            return count
        }
    }

    private class FailingMidStreamInputStream(
        private val initialValidBytes: ByteArray,
    ) : InputStream() {
        private var returned = false

        override fun read(): Int = throw IOException("Simulated stream interruption")

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (!returned) {
                returned = true
                val n = minOf(len, initialValidBytes.size)
                System.arraycopy(initialValidBytes, 0, b, off, n)
                return n
            }
            throw IOException("Simulated read error mid-stream")
        }
    }

    // endregion
}
