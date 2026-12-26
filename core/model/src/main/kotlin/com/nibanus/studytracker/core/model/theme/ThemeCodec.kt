package com.nibanus.studytracker.core.model.theme

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Result of decoding a `.mottheme.json` file or `MOT1:` compact share code.
 */
sealed interface ThemeDecodeResult {
    data class Success(
        val theme: ThemeSpecV1,
        val warnings: List<String> = emptyList(),
    ) : ThemeDecodeResult

    data class Failure(
        val reason: String,
    ) : ThemeDecodeResult
}

/**
 * Strict, sandboxed codec for `.mottheme.json` files and compact `MOT1:` deflate + Base64URL
 * text share codes (`docs/plan/04-analytics-themes.md` §2.2.7).
 *
 * Security & stability guardrails:
 * - Max decoded JSON size: `32 KB` (bounded inflate prevents zip-bomb attacks)
 * - Strictly rejects unknown `schemaVersion > 1` or malformed hex values
 * - Hard-clamps `blurRadiusDp` to `0f..20f`
 * - Enforces exactly `12` validated subject color slots
 * - Includes version byte (`0x01`) + CRC32 checksum inside `MOT1:` payloads
 */
object ThemeCodec {

    const val SHARE_CODE_PREFIX: String = "MOT1:"
    const val SHARE_CODE_BINARY_VERSION: Byte = 0x01
    const val MAX_JSON_BYTES: Int = 32 * 1024
    const val MAX_SHARE_CODE_CHARS: Int = 4_096
    const val MAX_NAME_LENGTH: Int = 48
    const val MAX_AUTHOR_LENGTH: Int = 48
    const val MAX_ID_LENGTH: Int = 64

    private const val HEADER_BYTE_COUNT: Int = 5 // 1 byte version + 4 bytes CRC32

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val minifiedJsonWithDefaults = Json {
        prettyPrint = false
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val compactJson = Json {
        prettyPrint = false
        encodeDefaults = false
        ignoreUnknownKeys = true
    }

    private val decodeJsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = false
        coerceInputValues = false
    }

    private val base64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val base64UrlDecoder = Base64.getUrlDecoder()

    /**
     * Normalizes & clamps a [ThemeSpecV1] in-place (blur `0..20dp`, canonical uppercase hex,
     * exactly 12 subject slots, bounded metadata strings).
     */
    fun sanitize(spec: ThemeSpecV1): ThemeSpecV1 {
        val fallbackSlots = if (spec.isDark) {
            StarterThemes.DEFAULT_DARK_SUBJECT_SLOTS
        } else {
            StarterThemes.DEFAULT_LIGHT_SUBJECT_SLOTS
        }

        val normalizedSlots = List(ThemeSpecV1.REQUIRED_SUBJECT_SLOT_COUNT) { idx ->
            val raw = spec.subjectSlotsHex.getOrNull(idx)
            raw?.let { OklchContrastSolver.normalizeOpaqueHex(it) } ?: fallbackSlots[idx]
        }

        val cleanId = spec.id.trim().take(MAX_ID_LENGTH).ifEmpty { "custom_theme" }
        val cleanName = spec.name.trim().take(MAX_NAME_LENGTH).ifEmpty { "Custom Theme" }
        val cleanAuthor = spec.author.trim().take(MAX_AUTHOR_LENGTH).ifEmpty { "Custom" }

        fun cleanHex(hex: String, fallback: String): String =
            OklchContrastSolver.normalizeOpaqueHex(hex) ?: fallback

        val base = if (spec.isDark) StarterThemes.ObsidianStudio else StarterThemes.AlabasterPaper

        return spec.copy(
            schemaVersion = ThemeSpecV1.CURRENT_SCHEMA_VERSION,
            id = cleanId,
            name = cleanName,
            author = cleanAuthor,
            surfaceCanvasHex = cleanHex(spec.surfaceCanvasHex, base.surfaceCanvasHex),
            surfaceRaisedHex = cleanHex(spec.surfaceRaisedHex, base.surfaceRaisedHex),
            surfaceElevatedHex = cleanHex(spec.surfaceElevatedHex, base.surfaceElevatedHex),
            surfaceInteractiveHex = cleanHex(spec.surfaceInteractiveHex, base.surfaceInteractiveHex),
            inkPrimaryHex = cleanHex(spec.inkPrimaryHex, base.inkPrimaryHex),
            inkSecondaryHex = cleanHex(spec.inkSecondaryHex, base.inkSecondaryHex),
            inkTertiaryHex = cleanHex(spec.inkTertiaryHex, base.inkTertiaryHex),
            accentHex = cleanHex(spec.accentHex, base.accentHex),
            onAccentHex = cleanHex(spec.onAccentHex, base.onAccentHex),
            blurRadiusDp = spec.blurRadiusDp.takeIf { it.isFinite() }
                ?.coerceIn(ThemeSpecV1.MIN_BLUR_RADIUS_DP, ThemeSpecV1.MAX_BLUR_RADIUS_DP)
                ?: 0f,
            subjectSlotsHex = normalizedSlots,
            positiveHex = cleanHex(spec.positiveHex, base.positiveHex),
            warningHex = cleanHex(spec.warningHex, base.warningHex),
            dangerHex = cleanHex(spec.dangerHex, base.dangerHex),
        )
    }

    // -------------------------------------------------------------------------
    // .mottheme.json Codec
    // -------------------------------------------------------------------------

    /** Serializes [spec] into canonical `.mottheme.json` after sanitization. */
    fun encodeJson(spec: ThemeSpecV1, pretty: Boolean = true): String {
        val clean = sanitize(spec)
        return if (pretty) {
            prettyJson.encodeToString(clean)
        } else {
            minifiedJsonWithDefaults.encodeToString(clean)
        }
    }

    /**
     * Strictly parses and validates a `.mottheme.json` payload.
     * Rejects oversized, malformed, unsupported schema version, or invalid-hex payloads cleanly.
     */
    fun decodeJson(rawJson: String): ThemeDecodeResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ThemeDecodeResult.Failure("Theme JSON is empty.")
        }
        val utf8Bytes = trimmed.toByteArray(StandardCharsets.UTF_8)
        if (utf8Bytes.size > MAX_JSON_BYTES) {
            return ThemeDecodeResult.Failure(
                "Theme payload exceeds maximum allowed size (${MAX_JSON_BYTES / 1024} KB).",
            )
        }

        val parsed = try {
            decodeJsonParser.decodeFromString<ThemeSpecV1>(trimmed)
        } catch (e: Exception) {
            return ThemeDecodeResult.Failure("Invalid theme JSON format: ${e.message ?: "parse error"}")
        }

        if (parsed.schemaVersion != ThemeSpecV1.CURRENT_SCHEMA_VERSION) {
            return ThemeDecodeResult.Failure(
                "Unsupported theme schemaVersion ${parsed.schemaVersion} (expected ${ThemeSpecV1.CURRENT_SCHEMA_VERSION}).",
            )
        }

        if (parsed.id.isBlank()) {
            return ThemeDecodeResult.Failure("Theme id must not be blank.")
        }
        if (parsed.name.isBlank()) {
            return ThemeDecodeResult.Failure("Theme name must not be blank.")
        }

        val hexFields = listOf(
            "surfaceCanvasHex" to parsed.surfaceCanvasHex,
            "surfaceRaisedHex" to parsed.surfaceRaisedHex,
            "surfaceElevatedHex" to parsed.surfaceElevatedHex,
            "surfaceInteractiveHex" to parsed.surfaceInteractiveHex,
            "inkPrimaryHex" to parsed.inkPrimaryHex,
            "inkSecondaryHex" to parsed.inkSecondaryHex,
            "inkTertiaryHex" to parsed.inkTertiaryHex,
            "accentHex" to parsed.accentHex,
            "onAccentHex" to parsed.onAccentHex,
            "positiveHex" to parsed.positiveHex,
            "warningHex" to parsed.warningHex,
            "dangerHex" to parsed.dangerHex,
        )
        for ((fieldName, value) in hexFields) {
            if (!OklchContrastSolver.isValidHex(value)) {
                return ThemeDecodeResult.Failure("Invalid hex color for $fieldName: '$value'.")
            }
        }

        if (parsed.subjectSlotsHex.isEmpty()) {
            return ThemeDecodeResult.Failure("Theme must define subject color slots.")
        }
        for ((idx, slotHex) in parsed.subjectSlotsHex.withIndex()) {
            if (!OklchContrastSolver.isValidHex(slotHex)) {
                return ThemeDecodeResult.Failure("Invalid hex color for subjectSlotsHex[$idx]: '$slotHex'.")
            }
        }

        val warnings = mutableListOf<String>()
        if (!parsed.blurRadiusDp.isFinite() ||
            parsed.blurRadiusDp < ThemeSpecV1.MIN_BLUR_RADIUS_DP ||
            parsed.blurRadiusDp > ThemeSpecV1.MAX_BLUR_RADIUS_DP
        ) {
            warnings.add(
                "Blur radius ${parsed.blurRadiusDp}dp clamped to ${ThemeSpecV1.MIN_BLUR_RADIUS_DP.toInt()}..${ThemeSpecV1.MAX_BLUR_RADIUS_DP.toInt()}dp.",
            )
        }
        if (parsed.subjectSlotsHex.size != ThemeSpecV1.REQUIRED_SUBJECT_SLOT_COUNT) {
            warnings.add(
                "Subject slot count (${parsed.subjectSlotsHex.size}) normalized to ${ThemeSpecV1.REQUIRED_SUBJECT_SLOT_COUNT} slots.",
            )
        }

        return ThemeDecodeResult.Success(
            theme = sanitize(parsed),
            warnings = warnings,
        )
    }

    // -------------------------------------------------------------------------
    // Compact MOT1: Share Code Codec (DEFLATE + CRC32 + Base64URL)
    // -------------------------------------------------------------------------

    /**
     * Encodes [spec] into a compact copy-pasteable `MOT1:` share code (~320–520 ASCII chars).
     *
     * Binary layout before Base64URL:
     * `[0x01 version (1B)] [CRC32 of canonical UTF-8 JSON (4B BE)] [raw DEFLATE payload]`
     */
    fun encodeShareCode(spec: ThemeSpecV1): String {
        val clean = sanitize(spec).copy(isBuiltIn = false)
        val jsonBytes = compactJson.encodeToString(clean).toByteArray(StandardCharsets.UTF_8)
        val crc = computeCrc32(jsonBytes)
        val compressed = rawDeflate(jsonBytes)

        val packet = ByteBuffer.allocate(HEADER_BYTE_COUNT + compressed.size)
            .put(SHARE_CODE_BINARY_VERSION)
            .putInt(crc.toInt())
            .put(compressed)
            .array()

        return SHARE_CODE_PREFIX + base64UrlEncoder.encodeToString(packet)
    }

    /**
     * Decodes and verifies a `MOT1:` compact share code with bounded inflation and CRC32 check.
     */
    fun decodeShareCode(rawCode: String): ThemeDecodeResult {
        // Strip surrounding and accidental chat-wrap whitespace cleanly.
        val normalized = rawCode.filterNot { it.isWhitespace() }
        if (normalized.isEmpty()) {
            return ThemeDecodeResult.Failure("Share code is empty.")
        }
        if (normalized.length > MAX_SHARE_CODE_CHARS) {
            return ThemeDecodeResult.Failure("Share code exceeds maximum allowed length.")
        }
        if (!normalized.startsWith(SHARE_CODE_PREFIX)) {
            return ThemeDecodeResult.Failure("Share code must start with '$SHARE_CODE_PREFIX'.")
        }

        val body = normalized.substring(SHARE_CODE_PREFIX.length)
        if (body.isEmpty()) {
            return ThemeDecodeResult.Failure("Share code payload is empty.")
        }

        val packet = try {
            base64UrlDecoder.decode(body)
        } catch (e: IllegalArgumentException) {
            return ThemeDecodeResult.Failure("Malformed Base64URL share code.")
        }

        if (packet.size <= HEADER_BYTE_COUNT) {
            return ThemeDecodeResult.Failure("Share code packet is truncated.")
        }

        val version = packet[0]
        if (version != SHARE_CODE_BINARY_VERSION) {
            return ThemeDecodeResult.Failure(
                "Unsupported share code version $version (expected $SHARE_CODE_BINARY_VERSION).",
            )
        }

        val expectedCrc = ByteBuffer.wrap(packet, 1, 4).int.toLong() and 0xFFFF_FFFFL
        val inflated = rawInflateBounded(
            compressed = packet,
            offset = HEADER_BYTE_COUNT,
            length = packet.size - HEADER_BYTE_COUNT,
            maxBytes = MAX_JSON_BYTES,
        ) ?: return ThemeDecodeResult.Failure("Corrupt or oversized compressed theme payload.")

        val actualCrc = computeCrc32(inflated)
        if (actualCrc != expectedCrc) {
            return ThemeDecodeResult.Failure("Share code checksum mismatch (corrupted or incomplete code).")
        }

        val jsonText = String(inflated, StandardCharsets.UTF_8)
        return decodeJson(jsonText)
    }

    private fun computeCrc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    private fun rawDeflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, /* nowrap = */ true)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val buffer = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                if (count > 0) {
                    out.write(buffer, 0, count)
                } else if (deflater.needsInput()) {
                    break
                }
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun rawInflateBounded(
        compressed: ByteArray,
        offset: Int,
        length: Int,
        maxBytes: Int,
    ): ByteArray? {
        val inflater = Inflater(/* nowrap = */ true)
        return try {
            inflater.setInput(compressed, offset, length)
            val out = ByteArrayOutputStream(minOf(length * 3, maxBytes))
            val buffer = ByteArray(1024)
            var total = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    total += count
                    if (total > maxBytes) return null
                    out.write(buffer, 0, count)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    return null
                }
            }
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }
}
