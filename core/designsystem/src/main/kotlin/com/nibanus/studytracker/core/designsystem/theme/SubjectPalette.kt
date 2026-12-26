package com.nibanus.studytracker.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Total number of curated OKLCH-balanced subject color slots (`0..11`). */
const val SUBJECT_COLOR_SLOT_COUNT: Int = 12

/**
 * Surface-aware semantic colors for one Subject Color Slot.
 *
 * Every slot is balanced in OKLCH perceptual space to keep 24h timelines, charts,
 * and subject rows visually calm while guaranteeing WCAG 2.1 AA contrast (`>= 4.5:1`)
 * for [onContainer] and [accent] text/indicators against both dark and light surfaces.
 */
@Immutable
data class SubjectColorSlot(
    val index: Int,
    val name: String,
    /** Primary dot, timeline fill, chart bar, and progress ring hue. */
    val accent: Color,
    /** Subtle pill badge and active subject row tint container. */
    val container: Color,
    /** High-legibility foreground text/icon color on [container] and card surfaces (WCAG AA). */
    val onContainer: Color,
    /** Subtle ambient glow tint for the Living Chronometer Capsule & active ring highlight. */
    val glow: Color,
)

/**
 * 12 OKLCH-balanced subject slots calibrated for dark surfaces (`#090A0D` / `#111318` / `#000000`).
 * Perceptual lightness L ≈ 0.72–0.76, chroma C ≈ 0.13–0.15 — luminous without neon halation.
 */
val DarkSubjectPalette: List<SubjectColorSlot> = listOf(
    SubjectColorSlot(
        index = 0,
        name = "Cobalt",
        accent = Color(0xFF6BA3FF),
        container = Color(0x296BA3FF),
        onContainer = Color(0xFF9BC2FF),
        glow = Color(0x476BA3FF),
    ),
    SubjectColorSlot(
        index = 1,
        name = "Emerald",
        accent = Color(0xFF4FD1A5),
        container = Color(0x294FD1A5),
        onContainer = Color(0xFF86E5C4),
        glow = Color(0x474FD1A5),
    ),
    SubjectColorSlot(
        index = 2,
        name = "Amber",
        accent = Color(0xFFF4B860),
        container = Color(0x29F4B860),
        onContainer = Color(0xFFFAD192),
        glow = Color(0x47F4B860),
    ),
    SubjectColorSlot(
        index = 3,
        name = "Coral",
        accent = Color(0xFFF28482),
        container = Color(0x29F28482),
        onContainer = Color(0xFFF8AEAC),
        glow = Color(0x47F28482),
    ),
    SubjectColorSlot(
        index = 4,
        name = "Violet",
        accent = Color(0xFFA992FA),
        container = Color(0x29A992FA),
        onContainer = Color(0xFFC8B8FC),
        glow = Color(0x47A992FA),
    ),
    SubjectColorSlot(
        index = 5,
        name = "Teal",
        accent = Color(0xFF56C2D6),
        container = Color(0x2956C2D6),
        onContainer = Color(0xFF8AD8E6),
        glow = Color(0x4756C2D6),
    ),
    SubjectColorSlot(
        index = 6,
        name = "Rose",
        accent = Color(0xFFE88BB5),
        container = Color(0x29E88BB5),
        onContainer = Color(0xFFF3B3D0),
        glow = Color(0x47E88BB5),
    ),
    SubjectColorSlot(
        index = 7,
        name = "Sage",
        accent = Color(0xFF92C97D),
        container = Color(0x2992C97D),
        onContainer = Color(0xFFB5DEA5),
        glow = Color(0x4792C97D),
    ),
    SubjectColorSlot(
        index = 8,
        name = "Terracotta",
        accent = Color(0xFFE69B75),
        container = Color(0x29E69B75),
        onContainer = Color(0xFFF1BC9F),
        glow = Color(0x47E69B75),
    ),
    SubjectColorSlot(
        index = 9,
        name = "Indigo",
        accent = Color(0xFF8393F5),
        container = Color(0x298393F5),
        onContainer = Color(0xFFADB8F9),
        glow = Color(0x478393F5),
    ),
    SubjectColorSlot(
        index = 10,
        name = "Ochre",
        accent = Color(0xFFD9C066),
        container = Color(0x29D9C066),
        onContainer = Color(0xFFE9D796),
        glow = Color(0x47D9C066),
    ),
    SubjectColorSlot(
        index = 11,
        name = "Slate",
        accent = Color(0xFF94A3B8),
        container = Color(0x2994A3B8),
        onContainer = Color(0xFFBAC6D6),
        glow = Color(0x4794A3B8),
    ),
)

/**
 * 12 OKLCH-balanced mineral pigment slots calibrated for light daylight surfaces (`#FFFFFF` / `#F7F6F3`).
 * Every slot's [accent] and [onContainer] satisfy WCAG 2.1 AA (`>= 4.5:1`) on daylight paper.
 */
val LightSubjectPalette: List<SubjectColorSlot> = listOf(
    SubjectColorSlot(
        index = 0,
        name = "Cobalt",
        accent = Color(0xFF2563EB),
        container = Color(0x1A2563EB),
        onContainer = Color(0xFF1D4ED8),
        glow = Color(0x332563EB),
    ),
    SubjectColorSlot(
        index = 1,
        name = "Emerald",
        accent = Color(0xFF047857),
        container = Color(0x1A047857),
        onContainer = Color(0xFF065F46),
        glow = Color(0x33047857),
    ),
    SubjectColorSlot(
        index = 2,
        name = "Amber",
        accent = Color(0xFFB45309),
        container = Color(0x1AB45309),
        onContainer = Color(0xFF92400E),
        glow = Color(0x33B45309),
    ),
    SubjectColorSlot(
        index = 3,
        name = "Coral",
        accent = Color(0xFFC81E1E),
        container = Color(0x1AC81E1E),
        onContainer = Color(0xFFA61B1B),
        glow = Color(0x33C81E1E),
    ),
    SubjectColorSlot(
        index = 4,
        name = "Violet",
        accent = Color(0xFF6D28D9),
        container = Color(0x1A6D28D9),
        onContainer = Color(0xFF5B21B6),
        glow = Color(0x336D28D9),
    ),
    SubjectColorSlot(
        index = 5,
        name = "Teal",
        accent = Color(0xFF0E7490),
        container = Color(0x1A0E7490),
        onContainer = Color(0xFF155E75),
        glow = Color(0x330E7490),
    ),
    SubjectColorSlot(
        index = 6,
        name = "Rose",
        accent = Color(0xFFBE185D),
        container = Color(0x1ABE185D),
        onContainer = Color(0xFF9D174D),
        glow = Color(0x33BE185D),
    ),
    SubjectColorSlot(
        index = 7,
        name = "Sage",
        accent = Color(0xFF3F6212),
        container = Color(0x1A3F6212),
        onContainer = Color(0xFF365314),
        glow = Color(0x333F6212),
    ),
    SubjectColorSlot(
        index = 8,
        name = "Terracotta",
        accent = Color(0xFFB83B0A),
        container = Color(0x1AB83B0A),
        onContainer = Color(0xFF9A3412),
        glow = Color(0x33B83B0A),
    ),
    SubjectColorSlot(
        index = 9,
        name = "Indigo",
        accent = Color(0xFF4338CA),
        container = Color(0x1A4338CA),
        onContainer = Color(0xFF3730A3),
        glow = Color(0x334338CA),
    ),
    SubjectColorSlot(
        index = 10,
        name = "Ochre",
        accent = Color(0xFF854D0E),
        container = Color(0x1A854D0E),
        onContainer = Color(0xFF713F12),
        glow = Color(0x33854D0E),
    ),
    SubjectColorSlot(
        index = 11,
        name = "Slate",
        accent = Color(0xFF475569),
        container = Color(0x1A475569),
        onContainer = Color(0xFF334155),
        glow = Color(0x33475569),
    ),
)

/**
 * Wraps any arbitrary integer [slotIndex] safely into `0 until SUBJECT_COLOR_SLOT_COUNT`,
 * including negative values and [Int.MIN_VALUE].
 */
fun normalizeSubjectSlotIndex(slotIndex: Int): Int =
    Math.floorMod(slotIndex, SUBJECT_COLOR_SLOT_COUNT)

/**
 * Resolves the WCAG AA [SubjectColorSlot] for [slotIndex] on dark or light surfaces
 * with safe modulo wrapping across the 12 curated OKLCH slots.
 */
fun subjectColorForSlot(slotIndex: Int, isDark: Boolean): SubjectColorSlot {
    val normalized = normalizeSubjectSlotIndex(slotIndex)
    return if (isDark) DarkSubjectPalette[normalized] else LightSubjectPalette[normalized]
}

/**
 * Computes WCAG 2.1 relative luminance for an sRGB [Color] in `[0.0, 1.0]`.
 */
fun Color.wcagRelativeLuminance(): Double {
    fun linearize(channel: Float): Double =
        if (channel <= 0.04045f) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
    return 0.2126 * linearize(red) + 0.7152 * linearize(green) + 0.0722 * linearize(blue)
}

/**
 * Alpha-composites a potentially translucent foreground [Color] over an opaque [background].
 */
fun Color.compositeOverOpaque(background: Color): Color {
    val a = alpha.coerceIn(0f, 1f)
    val inv = 1f - a
    return Color(
        red = red * a + background.red * inv,
        green = green * a + background.green * inv,
        blue = blue * a + background.blue * inv,
        alpha = 1f,
    )
}

/**
 * Computes exact WCAG 2.1 contrast ratio between [foreground] and opaque [background] (`1.0..21.0`).
 */
fun wcagContrastRatio(foreground: Color, background: Color): Double {
    val fgOpaque = if (foreground.alpha < 1f) foreground.compositeOverOpaque(background) else foreground
    val l1 = fgOpaque.wcagRelativeLuminance()
    val l2 = background.wcagRelativeLuminance()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}
