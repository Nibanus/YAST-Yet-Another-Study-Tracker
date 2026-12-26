package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens aligned with docs/plan/03-design-system-ux.md §2.2
 * and docs/plan/04-analytics-themes.md §2.5.
 */
@Immutable
data class StudyTrackerColors(
    val surfaceGround: Color,
    val surfaceLevel1: Color,
    val surfaceLevel2: Color,
    val surfaceLevel3: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val borderHairline: Color,
    val borderSpecular: Color,
    val accentPrimary: Color,
    val accentContainer: Color,
    val stateActive: Color,
    val statePaused: Color,
    val stateDestructive: Color,
    val scrimModal: Color,
    val isDark: Boolean,
)

/**
 * Default Dark starter palette: Obsidian Studio (#090A0D scrolling ground to avoid OLED black-smear).
 */
val ObsidianStudioColors = StudyTrackerColors(
    surfaceGround = Color(0xFF090A0D),
    surfaceLevel1 = Color(0xFF12141A),
    surfaceLevel2 = Color(0xFF1A1D26),
    surfaceLevel3 = Color(0xFF232734),
    inkPrimary = Color(0xFFF3F5F8),
    inkSecondary = Color(0xFF99A2B3),
    inkTertiary = Color(0xFF6E778A),
    borderHairline = Color(0x14FFFFFF),
    borderSpecular = Color(0x26FFFFFF),
    accentPrimary = Color(0xFF5E9EFF),
    accentContainer = Color(0x295E9EFF),
    stateActive = Color(0xFF34D399),
    statePaused = Color(0xFFFBBF24),
    stateDestructive = Color(0xFFF87171),
    scrimModal = Color(0x9E000000),
    isDark = true,
)

/**
 * Default Light starter palette: Alabaster Paper (#F7F6F3 warm daylight ground).
 */
val AlabasterPaperColors = StudyTrackerColors(
    surfaceGround = Color(0xFFF7F6F3),
    surfaceLevel1 = Color(0xFFFFFFFF),
    surfaceLevel2 = Color(0xFFEEECE7),
    surfaceLevel3 = Color(0xFFFFFFFF),
    inkPrimary = Color(0xFF111318),
    inkSecondary = Color(0xFF525B6C),
    inkTertiary = Color(0xFF6E7787),
    borderHairline = Color(0x14111318),
    borderSpecular = Color(0xD9FFFFFF),
    accentPrimary = Color(0xFF2563EB),
    accentContainer = Color(0x1A2563EB),
    stateActive = Color(0xFF059669),
    statePaused = Color(0xFFD97706),
    stateDestructive = Color(0xFFDC2626),
    scrimModal = Color(0x61111318),
    isDark = false,
)
