package com.nibanus.studytracker.core.designsystem.theme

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
