package com.nibanus.studytracker.core.model.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThemeCodecTest {

    @Test
    fun jsonRoundTrip_preservesAllSixStarterThemes() {
        for (theme in StarterThemes.all) {
            val json = ThemeCodec.encodeJson(theme, pretty = true)
            val decoded = ThemeCodec.decodeJson(json)
            assertThat(decoded).isInstanceOf(ThemeDecodeResult.Success::class.java)
            val restored = (decoded as ThemeDecodeResult.Success).theme
            assertThat(restored).isEqualTo(theme)
            assertThat(decoded.warnings).isEmpty()
        }
    }

    @Test
    fun mot1ShareCodeRoundTrip_isCompactAndLossless() {
        for (theme in StarterThemes.all) {
            val code = ThemeCodec.encodeShareCode(theme)
            assertThat(code).startsWith(ThemeCodec.SHARE_CODE_PREFIX)
            assertThat(code.length).isAtMost(560)
            assertThat(code.length).isAtLeast(150)

            // Verify resilient handling of accidental chat line breaks & spaces
            val wrappedCode = "  " + code.chunked(48).joinToString("\n") + "  "
            val decoded = ThemeCodec.decodeShareCode(wrappedCode)
            assertThat(decoded).isInstanceOf(ThemeDecodeResult.Success::class.java)
            val restored = (decoded as ThemeDecodeResult.Success).theme
            assertThat(restored).isEqualTo(theme.copy(isBuiltIn = false))
        }
    }

    @Test
    fun decodeJson_clampsExcessiveBlurRadiusAndNormalizesSubjectSlots() {
        val raw = ThemeCodec.encodeJson(StarterThemes.ObsidianStudio, pretty = false)
            .replace("\"blurRadiusDp\":18.0", "\"blurRadiusDp\":48.5")

        val result = ThemeCodec.decodeJson(raw)
        assertThat(result).isInstanceOf(ThemeDecodeResult.Success::class.java)
        val success = result as ThemeDecodeResult.Success
        assertThat(success.theme.blurRadiusDp).isEqualTo(20f)
        assertThat(success.warnings).isNotEmpty()

        val tooFewSlots = StarterThemes.AlabasterPaper.copy(
            blurRadiusDp = -10f,
            subjectSlotsHex = listOf("#2563EB", "#047857"),
        )
        val sanitized = ThemeCodec.sanitize(tooFewSlots)
        assertThat(sanitized.blurRadiusDp).isEqualTo(0f)
        assertThat(sanitized.subjectSlotsHex).hasSize(12)
    }

    @Test
    fun decodeRejectsMalformedOversizedUnsupportedAndCorruptPayloads() {
        // 1. Bad prefix
        assertThat(ThemeCodec.decodeShareCode("MOT2:abcdef"))
            .isInstanceOf(ThemeDecodeResult.Failure::class.java)

        // 2. Tampered checksum / bit-flipped share code
        val validCode = ThemeCodec.encodeShareCode(StarterThemes.MidnightLibrary)
        val lastChar = validCode.last()
        val flippedChar = if (lastChar == 'A') 'B' else 'A'
        val tamperedCode = validCode.dropLast(1) + flippedChar
        assertThat(ThemeCodec.decodeShareCode(tamperedCode))
            .isInstanceOf(ThemeDecodeResult.Failure::class.java)

        // 3. Unsupported schemaVersion
        val futureSchemaJson = ThemeCodec.encodeJson(StarterThemes.KyotoWashi, pretty = false)
            .replace("\"schemaVersion\":1", "\"schemaVersion\":99")
        val futureResult = ThemeCodec.decodeJson(futureSchemaJson)
        assertThat(futureResult).isInstanceOf(ThemeDecodeResult.Failure::class.java)
        assertThat((futureResult as ThemeDecodeResult.Failure).reason).contains("schemaVersion")

        // 4. Oversized JSON > 32 KB
        val hugeJson = "{\"padding\":\"" + "a".repeat(ThemeCodec.MAX_JSON_BYTES + 100) + "\"}"
        assertThat(ThemeCodec.decodeJson(hugeJson))
            .isInstanceOf(ThemeDecodeResult.Failure::class.java)

        // 5. Invalid hex value
        val badHexJson = ThemeCodec.encodeJson(StarterThemes.Braun1968, pretty = false)
            .replace("#AD3E00", "not-a-color")
        assertThat(ThemeCodec.decodeJson(badHexJson))
            .isInstanceOf(ThemeDecodeResult.Failure::class.java)

        // 6. Empty input
        assertThat(ThemeCodec.decodeJson("   ")).isInstanceOf(ThemeDecodeResult.Failure::class.java)
        assertThat(ThemeCodec.decodeShareCode("   ")).isInstanceOf(ThemeDecodeResult.Failure::class.java)
    }
}
