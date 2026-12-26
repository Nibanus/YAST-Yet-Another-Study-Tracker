package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Regression suite protecting against Material3 `TextUnit.lerp` `Em` vs `Sp` crashes
 * (e.g. `OutlinedTextField` floating labels lerping `bodyLarge <-> bodySmall`).
 */
class StudyTrackerTypographyTest {

    private fun allTypographyConfigurations(): List<Pair<String, StudyTrackerTypography>> = buildList {
        add("Default" to DefaultStudyTrackerTypography)
        for (pairing in StudyTrackerTypographyPairing.entries) {
            for (slashedZero in listOf(false, true)) {
                add(
                    "${pairing.name}(slashedZero=$slashedZero)" to
                        StudyTrackerTypography.forPairing(pairing = pairing, slashedZero = slashedZero),
                )
            }
        }
    }

    private fun StudyTrackerTypography.allDesignSystemTokens(): List<Pair<String, TextStyle>> = listOf(
        "deskHeroTimer" to deskHeroTimer,
        "focusHeroTimer" to focusHeroTimer,
        "focusSecondaryTimer" to focusSecondaryTimer,
        "todayHeroTimer" to todayHeroTimer,
        "capsuleTimer" to capsuleTimer,
        "metric" to metric,
        "headline" to headline,
        "title" to title,
        "sectionLabel" to sectionLabel,
        "body" to body,
        "bodyCompact" to bodyCompact,
        "label" to label,
        "navLabel" to navLabel,
        "caption" to caption,
    )

    private fun Typography.allMaterial3Slots(): List<Pair<String, TextStyle>> = listOf(
        "displayLarge" to displayLarge,
        "displayMedium" to displayMedium,
        "displaySmall" to displaySmall,
        "headlineLarge" to headlineLarge,
        "headlineMedium" to headlineMedium,
        "headlineSmall" to headlineSmall,
        "titleLarge" to titleLarge,
        "titleMedium" to titleMedium,
        "titleSmall" to titleSmall,
        "bodyLarge" to bodyLarge,
        "bodyMedium" to bodyMedium,
        "bodySmall" to bodySmall,
        "labelLarge" to labelLarge,
        "labelMedium" to labelMedium,
        "labelSmall" to labelSmall,
    )

    private fun assertAllUnitsAreSp(contextLabel: String, style: TextStyle) {
        assertWithMessage("$contextLabel.fontSize must be Sp (not Em or Unspecified)")
            .that(style.fontSize.type)
            .isEqualTo(TextUnitType.Sp)
        assertWithMessage("$contextLabel.fontSize must be positive")
            .that(style.fontSize.value)
            .isGreaterThan(0f)

        assertWithMessage("$contextLabel.lineHeight must be Sp (not Em or Unspecified)")
            .that(style.lineHeight.type)
            .isEqualTo(TextUnitType.Sp)
        assertWithMessage("$contextLabel.lineHeight must be >= fontSize")
            .that(style.lineHeight.value)
            .isAtLeast(style.fontSize.value)

        assertWithMessage("$contextLabel.letterSpacing must be Sp (never Em or Unspecified)")
            .that(style.letterSpacing.type)
            .isEqualTo(TextUnitType.Sp)
    }

    @Test
    fun allDesignSystemAndMaterial3SlotsUseExplicitSpUnitsAcrossAllPairings() {
        for ((configName, typography) in allTypographyConfigurations()) {
            val designTokens = typography.allDesignSystemTokens()
            assertThat(designTokens).hasSize(14)
            for ((tokenName, style) in designTokens) {
                assertAllUnitsAreSp("$configName.StudyTrackerTypography.$tokenName", style)
            }

            val m3Slots = typography.toMaterial3Typography().allMaterial3Slots()
            assertThat(m3Slots).hasSize(15)
            for ((slotName, style) in m3Slots) {
                assertAllUnitsAreSp("$configName.Material3Typography.$slotName", style)
            }
        }
    }

    @Test
    fun all225Material3TypographyPairsLerpCleanlyAcrossAllPairings() {
        val m3DefaultTypography = Typography()

        for ((configName, typography) in allTypographyConfigurations()) {
            val m3 = typography.toMaterial3Typography()
            val slots = m3.allMaterial3Slots()
            assertThat(slots).hasSize(15)

            var pairCount = 0
            for ((nameA, styleA) in slots) {
                for ((nameB, styleB) in slots) {
                    val lerped = lerp(styleA, styleB, 0.5f)
                    assertWithMessage("$configName lerp($nameA, $nameB, 0.5f).fontSize")
                        .that(lerped.fontSize.type)
                        .isEqualTo(TextUnitType.Sp)
                    assertWithMessage("$configName lerp($nameA, $nameB, 0.5f).lineHeight")
                        .that(lerped.lineHeight.type)
                        .isEqualTo(TextUnitType.Sp)
                    assertWithMessage("$configName lerp($nameA, $nameB, 0.5f).letterSpacing")
                        .that(lerped.letterSpacing.type)
                        .isEqualTo(TextUnitType.Sp)
                    pairCount++
                }
            }
            assertThat(pairCount).isEqualTo(225)

            // Explicitly verify OutlinedTextField / TextField floating label interpolation
            // (`bodyLarge <-> bodySmall`) and compatibility with Material3's default Typography.
            val floatingLabelMid = lerp(m3.bodyLarge, m3.bodySmall, 0.5f)
            assertThat(floatingLabelMid.fontSize).isEqualTo(13.5.sp)
            assertThat(floatingLabelMid.lineHeight).isEqualTo(19.sp)
            assertThat(floatingLabelMid.letterSpacing).isEqualTo(0.09.sp)

            val reverseMid = lerp(m3.bodySmall, m3.bodyLarge, 0.5f)
            assertThat(reverseMid.fontSize).isEqualTo(13.5.sp)
            assertThat(reverseMid.letterSpacing).isEqualTo(0.09.sp)

            // Cross-lerp against default Material3 slots too in case any component falls back.
            for ((slotName, style) in slots) {
                val crossLerped = lerp(style, m3DefaultTypography.bodySmall, 0.5f)
                assertWithMessage("$configName cross-lerp($slotName, M3.default.bodySmall)")
                    .that(crossLerped.letterSpacing.type)
                    .isEqualTo(TextUnitType.Sp)
            }
        }
    }

    @Test
    fun allFifteenMaterial3SlotsAreExplicitlyPopulatedAndHonorPairingCharacter() {
        val m3Default = Typography()

        for (pairing in StudyTrackerTypographyPairing.entries) {
            for (slashedZero in listOf(false, true)) {
                val typography = StudyTrackerTypography.forPairing(pairing, slashedZero)
                val m3 = typography.toMaterial3Typography()
                val expectedNumFeature = if (slashedZero) {
                    TABULAR_SLASHED_ZERO_FEATURE
                } else {
                    TABULAR_NUMERALS_FEATURE
                }

                // Previously omitted slots must be explicitly mapped from StudyTrackerTypography,
                // never silently falling back to Material3 defaults.
                assertThat(m3.headlineSmall).isNotEqualTo(m3Default.headlineSmall)
                assertThat(m3.titleSmall).isNotEqualTo(m3Default.titleSmall)
                assertThat(m3.bodySmall).isNotEqualTo(m3Default.bodySmall)

                assertThat(m3.headlineSmall.fontSize).isEqualTo(20.sp)
                assertThat(m3.titleSmall.fontSize).isEqualTo(14.sp)
                assertThat(m3.bodySmall.fontSize).isEqualTo(12.sp)
                assertThat(m3.bodySmall.fontFeatureSettings).isEqualTo(expectedNumFeature)

                if (pairing == StudyTrackerTypographyPairing.EDITORIAL_SERIF) {
                    assertThat(m3.headlineMedium.fontFamily).isEqualTo(FontFamily.Serif)
                    assertThat(m3.headlineSmall.fontFamily).isEqualTo(FontFamily.Serif)
                }
            }
        }
    }
}
