package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class SubjectPaletteTest {

    @Test
    fun palettesExposeExactlyTwelveDistinctSlotsForDarkAndLight() {
        assertThat(DarkSubjectPalette).hasSize(SUBJECT_COLOR_SLOT_COUNT)
        assertThat(LightSubjectPalette).hasSize(SUBJECT_COLOR_SLOT_COUNT)
        assertThat(SUBJECT_COLOR_SLOT_COUNT).isEqualTo(12)

        for (index in 0 until SUBJECT_COLOR_SLOT_COUNT) {
            val dark = subjectColorForSlot(index, isDark = true)
            val light = subjectColorForSlot(index, isDark = false)
            assertThat(dark.index).isEqualTo(index)
            assertThat(light.index).isEqualTo(index)
            assertThat(dark.name).isEqualTo(light.name)
            assertThat(dark.accent).isNotEqualTo(light.accent)
            assertThat(dark.onContainer).isNotEqualTo(light.onContainer)
        }
    }

    @Test
    fun subjectColorForSlot_wrapsPositiveNegativeAndBoundaryIndicesSafely() {
        assertThat(normalizeSubjectSlotIndex(0)).isEqualTo(0)
        assertThat(normalizeSubjectSlotIndex(11)).isEqualTo(11)
        assertThat(normalizeSubjectSlotIndex(12)).isEqualTo(0)
        assertThat(normalizeSubjectSlotIndex(25)).isEqualTo(1)
        assertThat(normalizeSubjectSlotIndex(-1)).isEqualTo(11)
        assertThat(normalizeSubjectSlotIndex(-12)).isEqualTo(0)
        assertThat(normalizeSubjectSlotIndex(-13)).isEqualTo(11)

        val minWrapped = normalizeSubjectSlotIndex(Int.MIN_VALUE)
        val maxWrapped = normalizeSubjectSlotIndex(Int.MAX_VALUE)
        assertThat(minWrapped).isIn(0..11)
        assertThat(maxWrapped).isIn(0..11)

        assertThat(subjectColorForSlot(12, isDark = true)).isEqualTo(DarkSubjectPalette[0])
        assertThat(subjectColorForSlot(-1, isDark = false)).isEqualTo(LightSubjectPalette[11])
        assertThat(subjectColorForSlot(Int.MIN_VALUE, isDark = true)).isEqualTo(DarkSubjectPalette[minWrapped])
    }

    @Test
    fun allTwelveDarkAndLightSubjectSlotsPassWcagAaContrast() {
        val darkBackgrounds = listOf(
            "ObsidianStudio.ground" to ObsidianStudioPalette.ground,
            "ObsidianStudio.raised" to ObsidianStudioPalette.raised,
            "ObsidianStudio.elevated" to ObsidianStudioPalette.elevated,
            "ObsidianPureOled.ground" to ObsidianPureOledPalette.ground,
        )
        for (slot in DarkSubjectPalette) {
            for ((bgName, bg) in darkBackgrounds) {
                val accentCr = wcagContrastRatio(slot.accent, bg)
                assertWithMessage("Dark slot ${slot.index} (${slot.name}) accent on $bgName")
                    .that(accentCr)
                    .isAtLeast(4.5)

                val containerSurface = slot.container.compositeOverOpaque(bg)
                val onContainerCr = wcagContrastRatio(slot.onContainer, containerSurface)
                assertWithMessage("Dark slot ${slot.index} (${slot.name}) onContainer over $bgName container")
                    .that(onContainerCr)
                    .isAtLeast(4.5)
            }
        }

        val lightBackgrounds = listOf(
            "AlabasterPaper.ground" to AlabasterPaperPalette.ground,
            "AlabasterPaper.raised" to AlabasterPaperPalette.raised,
            "AlabasterPaper.elevated" to AlabasterPaperPalette.elevated,
        )
        for (slot in LightSubjectPalette) {
            for ((bgName, bg) in lightBackgrounds) {
                val accentCr = wcagContrastRatio(slot.accent, bg)
                assertWithMessage("Light slot ${slot.index} (${slot.name}) accent on $bgName")
                    .that(accentCr)
                    .isAtLeast(4.5)

                val containerSurface = slot.container.compositeOverOpaque(bg)
                val onContainerCr = wcagContrastRatio(slot.onContainer, containerSurface)
                assertWithMessage("Light slot ${slot.index} (${slot.name}) onContainer over $bgName container")
                    .that(onContainerCr)
                    .isAtLeast(4.5)
            }
        }
    }

    @Test
    fun allStarterPalettesPassCoreWcagAaInkContrast() {
        val palettes = listOf(
            "ObsidianStudio" to ObsidianStudioPalette,
            "ObsidianPureOled" to ObsidianPureOledPalette,
            "AlabasterPaper" to AlabasterPaperPalette,
            "KyotoWashi" to KyotoWashiPalette,
            "Braun1968Light" to Braun1968LightPalette,
            "Braun1968Dark" to Braun1968DarkPalette,
            "MidnightLibrary" to MidnightLibraryPalette,
            "NordicFrostDark" to NordicFrostDarkPalette,
            "NordicFrostLight" to NordicFrostLightPalette,
        )

        for ((name, palette) in palettes) {
            assertWithMessage("$name inkPrimary on ground")
                .that(wcagContrastRatio(palette.inkPrimary, palette.ground))
                .isAtLeast(12.0)
            assertWithMessage("$name inkSecondary on ground")
                .that(wcagContrastRatio(palette.inkSecondary, palette.ground))
                .isAtLeast(5.5)
            assertWithMessage("$name inkTertiary on ground")
                .that(wcagContrastRatio(palette.inkTertiary, palette.ground))
                .isAtLeast(4.5)
            assertWithMessage("$name accent on ground")
                .that(wcagContrastRatio(palette.accent, palette.ground))
                .isAtLeast(4.5)
            assertWithMessage("$name onAccent on accent")
                .that(wcagContrastRatio(palette.onAccent, palette.accent))
                .isAtLeast(4.5)
        }
    }

    @Test
    fun luxuryTonalElevationAndWhisperHairlinesPreserveSereneDepth() {
        // Obsidian Studio: monotonic tonal lift ground < raised < elevated < interactive
        assertThat(ObsidianStudioPalette.ground).isEqualTo(Color(0xFF090A0D))
        assertThat(ObsidianStudioPalette.raised).isEqualTo(Color(0xFF13161D))
        assertThat(ObsidianStudioPalette.elevated).isEqualTo(Color(0xFF1B1F29))
        assertThat(ObsidianStudioPalette.interactive).isEqualTo(Color(0xFF242936))
        assertThat(ObsidianStudioPalette.hairline.alpha).isWithin(0.001f).of(0.055f)
        assertThat(ObsidianStudioPalette.specularTopEdge.alpha).isWithin(0.001f).of(0.11f)

        assertThat(ObsidianStudioPalette.ground.wcagRelativeLuminance())
            .isLessThan(ObsidianStudioPalette.raised.wcagRelativeLuminance())
        assertThat(ObsidianStudioPalette.raised.wcagRelativeLuminance())
            .isLessThan(ObsidianStudioPalette.elevated.wcagRelativeLuminance())
        assertThat(ObsidianStudioPalette.elevated.wcagRelativeLuminance())
            .isLessThan(ObsidianStudioPalette.interactive.wcagRelativeLuminance())

        // Core ink remains WCAG AA legible on elevated dark surfaces too.
        assertThat(wcagContrastRatio(ObsidianStudioPalette.inkPrimary, ObsidianStudioPalette.raised))
            .isAtLeast(12.0)
        assertThat(wcagContrastRatio(ObsidianStudioPalette.inkSecondary, ObsidianStudioPalette.elevated))
            .isAtLeast(4.5)
        assertThat(wcagContrastRatio(ObsidianStudioPalette.inkPrimary, ObsidianStudioPalette.interactive))
            .isAtLeast(12.0)

        // Alabaster Paper: warm museum stock ground beneath pure white raised/elevated surfaces.
        assertThat(AlabasterPaperPalette.ground).isEqualTo(Color(0xFFF5F4F0))
        assertThat(AlabasterPaperPalette.raised).isEqualTo(Color(0xFFFFFFFF))
        assertThat(AlabasterPaperPalette.elevated).isEqualTo(Color(0xFFFFFFFF))
        assertThat(AlabasterPaperPalette.hairline.alpha).isWithin(0.001f).of(0.055f)
        assertThat(AlabasterPaperPalette.ground.wcagRelativeLuminance())
            .isLessThan(AlabasterPaperPalette.raised.wcagRelativeLuminance())
    }

    @Test
    fun typographyEnforcesTabularNumeralsOnAllTimersAndMetrics() {
        val t = DefaultStudyTrackerTypography
        val tabularStyles = listOf(
            "deskHeroTimer" to t.deskHeroTimer,
            "focusHeroTimer" to t.focusHeroTimer,
            "focusSecondaryTimer" to t.focusSecondaryTimer,
            "todayHeroTimer" to t.todayHeroTimer,
            "capsuleTimer" to t.capsuleTimer,
            "metric" to t.metric,
            "bodyCompact" to t.bodyCompact,
            "caption" to t.caption,
        )
        for ((name, style) in tabularStyles) {
            assertWithMessage("$name must enforce tnum, lnum")
                .that(style.fontFeatureSettings)
                .isEqualTo(TABULAR_NUMERALS_FEATURE)
        }
    }
}
