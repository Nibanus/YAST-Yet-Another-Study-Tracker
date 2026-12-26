package com.nibanus.studytracker.core.model.theme

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class OklchContrastSolverTest {

    @Test
    fun contrastRatio_matchesWcagReferenceVectors() {
        assertThat(OklchContrastSolver.contrastRatio("#FFFFFF", "#000000")).isWithin(0.01).of(21.0)
        assertThat(OklchContrastSolver.contrastRatio("#000000", "#FFFFFF")).isWithin(0.01).of(21.0)
        assertThat(OklchContrastSolver.contrastRatio("#5E8BFF", "#5E8BFF")).isWithin(0.001).of(1.0)
        // Standard WCAG midpoint gray #767676 vs white is ~4.54:1
        assertThat(OklchContrastSolver.contrastRatio("#767676", "#FFFFFF")).isAtLeast(4.5)
    }

    @Test
    fun oklchRoundTrip_preservesSrgbColorsWithin1ByteTolerance() {
        val samples = listOf("#090A0D", "#F7F6F3", "#5E8BFF", "#34D399", "#E85D04", "#D99B43", "#38BDF8")
        for (hex in samples) {
            val rgb = OklchContrastSolver.parseHexToRgb(hex)!!
            val oklch = OklchContrastSolver.rgbToOklch(rgb)
            val back = OklchContrastSolver.oklchToRgb(oklch)
            assertThat(back.r).isWithin(0.01).of(rgb.r)
            assertThat(back.g).isWithin(0.01).of(rgb.g)
            assertThat(back.b).isWithin(0.01).of(rgb.b)
        }
    }

    @Test
    fun allSixCuratedStarterThemes_passStrictWcagAaAuditOutOfTheBox() {
        assertThat(StarterThemes.all).hasSize(6)
        assertThat(StarterThemes.ObsidianStudio.surfaceCanvasHex).isEqualTo("#090A0D")
        assertThat(StarterThemes.ObsidianStudio.oledTrueBlack).isFalse()
        assertThat(StarterThemes.ObsidianStudio.blurRadiusDp).isEqualTo(18f)
        assertThat(StarterThemes.AlabasterPaper.surfaceCanvasHex).isEqualTo("#F7F6F3")
        assertThat(StarterThemes.AlabasterPaper.blurRadiusDp).isEqualTo(18f)
        assertThat(StarterThemes.NordicFrost.blurRadiusDp).isEqualTo(20f)

        for (theme in StarterThemes.all) {
            assertThat(theme.subjectSlotsHex).hasSize(12)
            assertThat(theme.blurRadiusDp).isIn(com.google.common.collect.Range.closed(0f, 20f))

            val audit = OklchContrastSolver.auditTheme(theme)
            assertThat(audit.issues).isEmpty()
            assertThat(audit.passesAll).isTrue()
            assertThat(audit.primaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.secondaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.tertiaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.accentOnRaisedRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
            assertThat(audit.onAccentRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.worstSubjectFillRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)

            // Dark starter themes must also pass WCAG AA with OLED True Black toggled ON!
            if (theme.isDark) {
                val oledAudit = OklchContrastSolver.auditTheme(theme.copy(oledTrueBlack = true))
                assertThat(oledAudit.issues).isEmpty()
                assertThat(oledAudit.passesAll).isTrue()
            }
        }
    }

    @Test
    fun fuzzTest_50RandomAccentsAndDarkLightSurfaces_autoFixGuarantees100PercentWcagAa() {
        val rng = Random(20261226)
        fun randomHex(minChannel: Int, maxChannel: Int): String {
            val r = rng.nextInt(minChannel, maxChannel + 1)
            val g = rng.nextInt(minChannel, maxChannel + 1)
            val b = rng.nextInt(minChannel, maxChannel + 1)
            return String.format("#%02X%02X%02X", r, g, b)
        }

        repeat(50) { idx ->
            val isDark = idx % 2 == 0
            val canvasHex = if (isDark) randomHex(0, 28) else randomHex(228, 255)
            val raisedHex = if (isDark) randomHex(10, 42) else randomHex(236, 255)
            val brokenTheme = (if (isDark) StarterThemes.ObsidianStudio else StarterThemes.AlabasterPaper).copy(
                id = "fuzz_$idx",
                name = "Fuzz Theme $idx",
                isDark = isDark,
                surfaceCanvasHex = canvasHex,
                surfaceRaisedHex = raisedHex,
                // Intentionally terrible low-contrast random text, accent, and 12 subject slots
                inkPrimaryHex = randomHex(0, 255),
                inkSecondaryHex = randomHex(0, 255),
                inkTertiaryHex = randomHex(0, 255),
                accentHex = randomHex(0, 255),
                onAccentHex = randomHex(0, 255),
                subjectSlotsHex = List(12) { randomHex(0, 255) },
            )

            val fixed = OklchContrastSolver.autoFixContrast(brokenTheme)
            val audit = OklchContrastSolver.auditTheme(fixed)

            assertThat(audit.issues).isEmpty()
            assertThat(audit.passesAll).isTrue()
            assertThat(audit.primaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.secondaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.tertiaryTextRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.accentOnRaisedRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
            assertThat(audit.onAccentRatio).isAtLeast(OklchContrastSolver.WCAG_AA_TEXT_RATIO)
            assertThat(audit.worstSubjectFillRatio).isAtLeast(OklchContrastSolver.WCAG_AA_LARGE_OR_FILL_RATIO)
        }
    }

    @Test
    fun resolveSubjectColors_guaranteesFillOnFillAndLabelContrastOnDarkAndLight() {
        val extremeInputs = listOf("#0A0E2A", "#E6F7FF", "#FFEB3B", "#1A1A1A", "#F5F5F5")
        for (slot in extremeInputs) {
            val darkResolved = OklchContrastSolver.resolveSubjectColors(
                slotHex = slot,
                surfaceCanvasHex = "#090A0D",
                surfaceRaisedHex = "#111318",
                isDark = true,
            )
            assertThat(OklchContrastSolver.contrastRatio(darkResolved.fillHex, "#111318")).isAtLeast(3.0)
            assertThat(OklchContrastSolver.contrastRatio(darkResolved.onFillHex, darkResolved.fillHex)).isAtLeast(4.5)
            assertThat(OklchContrastSolver.contrastRatio(darkResolved.labelHex, "#111318")).isAtLeast(4.5)

            val lightResolved = OklchContrastSolver.resolveSubjectColors(
                slotHex = slot,
                surfaceCanvasHex = "#F7F6F3",
                surfaceRaisedHex = "#FFFFFF",
                isDark = false,
            )
            assertThat(OklchContrastSolver.contrastRatio(lightResolved.fillHex, "#FFFFFF")).isAtLeast(3.0)
            assertThat(OklchContrastSolver.contrastRatio(lightResolved.onFillHex, lightResolved.fillHex)).isAtLeast(4.5)
            assertThat(OklchContrastSolver.contrastRatio(lightResolved.labelHex, "#FFFFFF")).isAtLeast(4.5)
        }
    }
}
