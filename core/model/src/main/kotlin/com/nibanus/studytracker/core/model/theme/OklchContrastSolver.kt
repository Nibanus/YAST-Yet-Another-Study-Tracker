package com.nibanus.studytracker.core.model.theme

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Linear/gamma sRGB color components in `[0.0, 1.0]`. */
data class RgbColor(
    val r: Double,
    val g: Double,
    val b: Double,
)

/** Perceptual OKLCH color coordinates (`l` in `[0, 1]`, `c >= 0`, `h` in `[0, 360)`). */
data class OklchColor(
    val l: Double,
    val c: Double,
    val h: Double,
)

/**
 * Surface-aware WCAG 2.1 AA subject color hex quartet derived from a single base slot hex.
 */
data class ResolvedSubjectColorHex(
    /** Timeline block, chart bar, and progress ring fill (`>= 3.0:1` vs canvas & raised). */
    val fillHex: String,
    /** Text/icon placed directly inside solid [fillHex] bars (`>= 4.5:1` vs [fillHex]). */
    val onFillHex: String,
    /** Colored subject title/metric label on canvas & raised surfaces (`>= 4.5:1`). */
    val labelHex: String,
)

/** Single failing contrast check reported by [OklchContrastSolver.auditTheme]. */
data class ThemeContrastIssue(
    val tokenName: String,
    val foregroundHex: String,
    val backgroundHex: String,
    val actualRatio: Double,
    val requiredRatio: Double,
)

/** Complete WCAG 2.1 AA contrast audit result for a [ThemeSpecV1]. */
data class ThemeContrastAudit(
    val passesAll: Boolean,
    val primaryTextRatio: Double,
    val secondaryTextRatio: Double,
    val tertiaryTextRatio: Double,
    val accentOnRaisedRatio: Double,
    val onAccentRatio: Double,
    val worstSubjectFillRatio: Double,
    val issues: List<ThemeContrastIssue>,
)

/**
 * Pure-JVM OKLab / OKLCH <-> linear sRGB <-> hex color math & deterministic WCAG 2.1 AA contrast
 * solver (`docs/plan/04-analytics-themes.md` §2.2.4 & §2.4).
 *
 * Preserves perceptual hue and pleasant chroma while binary-searching OKLCH lightness `L` to
 * guarantee `>= 4.5:1` for text tokens and `>= 3.0:1` for interactive fills & 12 subject slots.
 */
object OklchContrastSolver {

    const val WCAG_AA_TEXT_RATIO: Double = 4.5
    const val WCAG_AA_LARGE_OR_FILL_RATIO: Double = 3.0
    const val WCAG_AAA_TEXT_RATIO: Double = 7.0

    private const val BINARY_SEARCH_STEPS: Int = 22
    private const val GAMUT_SEARCH_STEPS: Int = 18
    private const val DARK_INK_FALLBACK: String = "#0B0D12"
    private const val LIGHT_INK_FALLBACK: String = "#FFFFFF"

    private val HEX_6_OR_8_REGEX = Regex("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")

    // -------------------------------------------------------------------------
    // Hex <-> sRGB <-> OKLCH Conversions
    // -------------------------------------------------------------------------

    /** Returns `true` if [hex] is a valid `#RRGGBB` or `#AARRGGBB` color string. */
    fun isValidHex(hex: String): Boolean = HEX_6_OR_8_REGEX.matches(hex.trim())

    /**
     * Parses `#RRGGBB` or `#AARRGGBB` to a normalized opaque `#RRGGBB` uppercase hex string,
     * returning `null` on invalid input.
     */
    fun normalizeOpaqueHex(hex: String): String? {
        val rgb = parseHexToRgb(hex) ?: return null
        return rgbToHex(rgb)
    }

    /** Parses `#RRGGBB` or `#AARRGGBB` into gamma-encoded sRGB `[0.0, 1.0]` channels (ignoring alpha). */
    fun parseHexToRgb(hex: String): RgbColor? {
        val trimmed = hex.trim()
        if (!HEX_6_OR_8_REGEX.matches(trimmed)) return null
        val digits = trimmed.substring(1)
        val rgbDigits = if (digits.length == 8) digits.substring(2) else digits
        val r = rgbDigits.substring(0, 2).toInt(16) / 255.0
        val g = rgbDigits.substring(2, 4).toInt(16) / 255.0
        val b = rgbDigits.substring(4, 6).toInt(16) / 255.0
        return RgbColor(r, g, b)
    }

    /** Formats a gamma-encoded [RgbColor] into canonical uppercase `#RRGGBB`. */
    fun rgbToHex(rgb: RgbColor): String {
        val r = (rgb.r.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        val g = (rgb.g.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        val b = (rgb.b.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    /** Converts sRGB `[0, 1]` channel to linear sRGB (IEC 61966-2-1). */
    fun srgbToLinear(channel: Double): Double {
        val c = channel.coerceIn(0.0, 1.0)
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** Converts linear sRGB `[0, 1]` channel to gamma-encoded sRGB (IEC 61966-2-1). */
    fun linearToSrgb(channel: Double): Double {
        val c = channel.coerceIn(0.0, 1.0)
        return if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
    }

    /** Converts gamma-encoded [RgbColor] to perceptual [OklchColor] via Björn Ottosson's OKLab matrices. */
    fun rgbToOklch(rgb: RgbColor): OklchColor {
        val lr = srgbToLinear(rgb.r)
        val lg = srgbToLinear(rgb.g)
        val lb = srgbToLinear(rgb.b)

        val l = 0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb
        val m = 0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb
        val s = 0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb

        val lCube = cbrt(l)
        val mCube = cbrt(m)
        val sCube = cbrt(s)

        val okL = 0.2104542553 * lCube + 0.7936177850 * mCube - 0.0040720468 * sCube
        val okA = 1.9779984951 * lCube - 2.4285922050 * mCube + 0.4505937099 * sCube
        val okB = 0.0259040371 * lCube + 0.7827717662 * mCube - 0.8086757660 * sCube

        val chroma = sqrt(okA * okA + okB * okB)
        var hue = Math.toDegrees(atan2(okB, okA))
        if (hue < 0.0) hue += 360.0
        if (chroma < 1e-7) hue = 0.0

        return OklchColor(
            l = okL.coerceIn(0.0, 1.0),
            c = chroma.coerceAtLeast(0.0),
            h = hue % 360.0,
        )
    }

    /**
     * Converts [OklchColor] to gamut-mapped sRGB [RgbColor].
     * If the exact `(L, C, H)` point falls outside the sRGB cube, smoothly reduces chroma via
     * binary search while preserving exact lightness `L` and hue `H`.
     */
    fun oklchToRgb(oklch: OklchColor): RgbColor {
        val targetL = oklch.l.coerceIn(0.0, 1.0)
        if (targetL <= 0.0) return RgbColor(0.0, 0.0, 0.0)
        if (targetL >= 1.0) return RgbColor(1.0, 1.0, 1.0)

        val hRad = Math.toRadians(oklch.h)
        val cosH = cos(hRad)
        val sinH = sin(hRad)
        val maxC = oklch.c.coerceAtLeast(0.0)

        val rawLinear = oklchToLinearRgbUnclamped(targetL, maxC, cosH, sinH)
        if (isInLinearGamut(rawLinear)) {
            return RgbColor(
                r = linearToSrgb(rawLinear.r),
                g = linearToSrgb(rawLinear.g),
                b = linearToSrgb(rawLinear.b),
            )
        }

        // Binary-search chroma down into the sRGB gamut at fixed (L, H).
        var lo = 0.0
        var hi = maxC
        var best = oklchToLinearRgbUnclamped(targetL, 0.0, cosH, sinH)
        for (step in 0 until GAMUT_SEARCH_STEPS) {
            val mid = (lo + hi) * 0.5
            val candidate = oklchToLinearRgbUnclamped(targetL, mid, cosH, sinH)
            if (isInLinearGamut(candidate)) {
                best = candidate
                lo = mid
            } else {
                hi = mid
            }
        }
        return RgbColor(
            r = linearToSrgb(best.r),
            g = linearToSrgb(best.g),
            b = linearToSrgb(best.b),
        )
    }

    private fun oklchToLinearRgbUnclamped(l: Double, c: Double, cosH: Double, sinH: Double): RgbColor {
        val a = c * cosH
        val b = c * sinH

        val lCube = l + 0.3963377774 * a + 0.2158037573 * b
        val mCube = l - 0.1055613458 * a - 0.0638541728 * b
        val sCube = l - 0.0894841775 * a - 1.2914855480 * b

        val lLin = lCube * lCube * lCube
        val mLin = mCube * mCube * mCube
        val sLin = sCube * sCube * sCube

        val r = +4.0767416621 * lLin - 3.3077115913 * mLin + 0.2309699292 * sLin
        val g = -1.2684380046 * lLin + 2.6097574011 * mLin - 0.3413193965 * sLin
        val bl = -0.0041960863 * lLin - 0.7034186147 * mLin + 1.7076147010 * sLin
        return RgbColor(r, g, bl)
    }

    private fun isInLinearGamut(rgb: RgbColor): Boolean =
        rgb.r in -1e-6..1.000001 && rgb.g in -1e-6..1.000001 && rgb.b in -1e-6..1.000001

    // -------------------------------------------------------------------------
    // WCAG 2.1 Luminance & Contrast Ratio
    // -------------------------------------------------------------------------

    /** Computes exact WCAG 2.1 relative luminance in `[0.0, 1.0]`. */
    fun relativeLuminance(rgb: RgbColor): Double {
        val r = srgbToLinear(rgb.r)
        val g = srgbToLinear(rgb.g)
        val b = srgbToLinear(rgb.b)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Computes exact WCAG 2.1 relative luminance for a hex string (throws if invalid). */
    fun relativeLuminance(hex: String): Double {
        val rgb = requireNotNull(parseHexToRgb(hex)) { "Invalid hex color: $hex" }
        return relativeLuminance(rgb)
    }

    /** Computes exact WCAG 2.1 contrast ratio in `[1.0, 21.0]`. */
    fun contrastRatio(fg: RgbColor, bg: RgbColor): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** Computes exact WCAG 2.1 contrast ratio between two hex colors in `[1.0, 21.0]`. */
    fun contrastRatio(fgHex: String, bgHex: String): Double {
        val fg = requireNotNull(parseHexToRgb(fgHex)) { "Invalid foreground hex: $fgHex" }
        val bg = requireNotNull(parseHexToRgb(bgHex)) { "Invalid background hex: $bgHex" }
        return contrastRatio(fg, bg)
    }

    // -------------------------------------------------------------------------
    // Binary-Search OKLCH Contrast Clamping
    // -------------------------------------------------------------------------

    /**
     * Adjusts [fgHex] minimally in OKLCH lightness (preserving hue & chroma) so its WCAG 2.1
     * contrast ratio against [bgHex] is strictly `>= minRatio`.
     *
     * Returns normalized [fgHex] untouched if it already passes [minRatio].
     */
    fun ensureContrast(
        fgHex: String,
        bgHex: String,
        minRatio: Double = WCAG_AA_TEXT_RATIO,
        preferLighter: Boolean? = null,
    ): String = ensureContrastAgainstSurfaces(
        fgHex = fgHex,
        bgHexes = listOf(bgHex),
        minRatio = minRatio,
        preferLighter = preferLighter,
    )

    /**
     * Adjusts [fgHex] minimally in OKLCH lightness so its WCAG 2.1 contrast ratio against EVERY
     * background surface in [bgHexes] is strictly `>= minRatio`.
     */
    fun ensureContrastAgainstSurfaces(
        fgHex: String,
        bgHexes: List<String>,
        minRatio: Double = WCAG_AA_TEXT_RATIO,
        preferLighter: Boolean? = null,
    ): String {
        val fgRgb = parseHexToRgb(fgHex) ?: RgbColor(1.0, 1.0, 1.0)
        val bgRgbs = bgHexes.mapNotNull(::parseHexToRgb)
        if (bgRgbs.isEmpty()) return rgbToHex(fgRgb)

        val currentMin = minContrastAcross(fgRgb, bgRgbs)
        if (currentMin >= minRatio) return rgbToHex(fgRgb)

        val baseOklch = rgbToOklch(fgRgb)
        val avgBgLum = bgRgbs.map(::relativeLuminance).average()
        val goLighterFirst = preferLighter ?: (avgBgLum < 0.18)

        // Try preferred lightness direction first, then opposite direction if unreachable.
        val firstAttempt = searchLightnessDirection(
            base = baseOklch,
            bgRgbs = bgRgbs,
            minRatio = minRatio,
            goLighter = goLighterFirst,
        )
        if (firstAttempt != null) return firstAttempt

        val secondAttempt = searchLightnessDirection(
            base = baseOklch,
            bgRgbs = bgRgbs,
            minRatio = minRatio,
            goLighter = !goLighterFirst,
        )
        if (secondAttempt != null) return secondAttempt

        // Fallback: choose pure white or near-black whichever yields higher minimum contrast.
        val whiteRgb = RgbColor(1.0, 1.0, 1.0)
        val blackRgb = RgbColor(0.0, 0.0, 0.0)
        return if (minContrastAcross(whiteRgb, bgRgbs) >= minContrastAcross(blackRgb, bgRgbs)) {
            "#FFFFFF"
        } else {
            "#000000"
        }
    }

    private fun searchLightnessDirection(
        base: OklchColor,
        bgRgbs: List<RgbColor>,
        minRatio: Double,
        goLighter: Boolean,
    ): String? {
        // Test the extreme endpoint in this direction first (allowing chroma reduction to 0 at extreme L).
        val extremeRgb = if (goLighter) RgbColor(1.0, 1.0, 1.0) else RgbColor(0.0, 0.0, 0.0)
        if (minContrastAcross(extremeRgb, bgRgbs) < minRatio) {
            return null
        }

        // Phase 1: Binary search lightness L keeping base chroma intact (with gamut clamping).
        var lo = if (goLighter) base.l else 0.0
        var hi = if (goLighter) 1.0 else base.l
        var bestHex: String? = null

        // Check endpoint with base chroma first
        val endpointL = if (goLighter) 1.0 else 0.0
        val endpointCandidate = oklchToRgb(base.copy(l = endpointL))
        if (minContrastAcross(endpointCandidate, bgRgbs) >= minRatio) {
            for (step in 0 until BINARY_SEARCH_STEPS) {
                val mid = (lo + hi) * 0.5
                val candRgb = oklchToRgb(base.copy(l = mid))
                val quantHex = rgbToHex(candRgb)
                val quantRgb = parseHexToRgb(quantHex)!!
                if (minContrastAcross(quantRgb, bgRgbs) >= minRatio) {
                    bestHex = quantHex
                    if (goLighter) hi = mid else lo = mid
                } else {
                    if (goLighter) lo = mid else hi = mid
                }
            }
            if (bestHex != null) return bestHex
        }

        // Phase 2: If extreme L with gamut-mapped chroma still fell short due to quantization,
        // binary-search chroma down at extreme L to reach minRatio cleanly.
        var cLo = 0.0
        var cHi = base.c
        val targetExtremeL = if (goLighter) 0.99 else 0.01
        for (step in 0 until GAMUT_SEARCH_STEPS) {
            val midC = (cLo + cHi) * 0.5
            val candRgb = oklchToRgb(OklchColor(l = targetExtremeL, c = midC, h = base.h))
            val quantHex = rgbToHex(candRgb)
            val quantRgb = parseHexToRgb(quantHex)!!
            if (minContrastAcross(quantRgb, bgRgbs) >= minRatio) {
                bestHex = quantHex
                cLo = midC
            } else {
                cHi = midC
            }
        }
        return bestHex ?: rgbToHex(extremeRgb)
    }

    private fun minContrastAcross(fg: RgbColor, bgs: List<RgbColor>): Double {
        var worst = Double.POSITIVE_INFINITY
        for (bg in bgs) {
            val cr = contrastRatio(fg, bg)
            if (cr < worst) worst = cr
        }
        return worst
    }

    /**
     * Picks the highest-contrast crisp foreground (`onAccent` / `onFill`) for [bgHex], guaranteeing
     * `>= 4.5:1` against any valid hex background.
     */
    fun bestOnColor(
        bgHex: String,
        darkCandidateHex: String = DARK_INK_FALLBACK,
        lightCandidateHex: String = LIGHT_INK_FALLBACK,
    ): String {
        val bg = parseHexToRgb(bgHex) ?: return LIGHT_INK_FALLBACK
        val dark = parseHexToRgb(darkCandidateHex) ?: RgbColor(0.0, 0.0, 0.0)
        val light = parseHexToRgb(lightCandidateHex) ?: RgbColor(1.0, 1.0, 1.0)
        val crDark = contrastRatio(dark, bg)
        val crLight = contrastRatio(light, bg)
        if (crLight >= WCAG_AA_TEXT_RATIO && crLight >= crDark) return rgbToHex(light)
        if (crDark >= WCAG_AA_TEXT_RATIO) return rgbToHex(dark)
        // Mathematical guarantee: for every sRGB color, max(CR(#FFF, bg), CR(#000, bg)) >= sqrt(21) ≈ 4.583 > 4.5.
        val crPureWhite = contrastRatio(RgbColor(1.0, 1.0, 1.0), bg)
        val crPureBlack = contrastRatio(RgbColor(0.0, 0.0, 0.0), bg)
        return if (crPureWhite >= crPureBlack) "#FFFFFF" else "#000000"
    }

    /**
     * Resolves a subject's 3 WCAG-safe surface-aware colors (`fillHex >= 3.0`, `onFillHex >= 4.5`,
     * `labelHex >= 4.5`) against `[surfaceCanvasHex, surfaceRaisedHex]`.
     */
    fun resolveSubjectColors(
        slotHex: String,
        surfaceCanvasHex: String,
        surfaceRaisedHex: String,
        isDark: Boolean,
    ): ResolvedSubjectColorHex {
        val surfaces = listOf(surfaceCanvasHex, surfaceRaisedHex)
        val fill = ensureContrastAgainstSurfaces(
            fgHex = slotHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_LARGE_OR_FILL_RATIO,
            preferLighter = isDark,
        )
        val onFill = bestOnColor(fill)
        val label = ensureContrastAgainstSurfaces(
            fgHex = slotHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_TEXT_RATIO,
            preferLighter = isDark,
        )
        return ResolvedSubjectColorHex(
            fillHex = fill,
            onFillHex = onFill,
            labelHex = label,
        )
    }

    // -------------------------------------------------------------------------
    // Theme Audit & 1-Tap Auto-Fix Contrast
    // -------------------------------------------------------------------------

    /**
     * Runs a complete deterministic WCAG 2.1 AA contrast audit over [spec]:
     * - `inkPrimary`, `inkSecondary`, `inkTertiary` >= `4.5:1` vs both `effectiveCanvasHex` & `surfaceRaisedHex`
     * - `accentHex` >= `3.0:1` vs both `effectiveCanvasHex` & `surfaceRaisedHex`
     * - `onAccentHex` >= `4.5:1` vs `accentHex`
     * - All 12 `subjectSlotsHex` >= `3.0:1` vs both `effectiveCanvasHex` & `surfaceRaisedHex`
     */
    fun auditTheme(spec: ThemeSpecV1): ThemeContrastAudit {
        val canvas = spec.effectiveCanvasHex
        val raised = spec.surfaceRaisedHex
        val issues = mutableListOf<ThemeContrastIssue>()

        fun checkPair(name: String, fg: String, bg: String, required: Double): Double {
            val cr = runCatching { contrastRatio(fg, bg) }.getOrDefault(1.0)
            if (cr + 1e-6 < required) {
                issues.add(
                    ThemeContrastIssue(
                        tokenName = name,
                        foregroundHex = fg,
                        backgroundHex = bg,
                        actualRatio = cr,
                        requiredRatio = required,
                    ),
                )
            }
            return cr
        }

        val primaryOnCanvas = checkPair("inkPrimary/canvas", spec.inkPrimaryHex, canvas, WCAG_AA_TEXT_RATIO)
        val primaryOnRaised = checkPair("inkPrimary/raised", spec.inkPrimaryHex, raised, WCAG_AA_TEXT_RATIO)

        val secondaryOnCanvas = checkPair("inkSecondary/canvas", spec.inkSecondaryHex, canvas, WCAG_AA_TEXT_RATIO)
        val secondaryOnRaised = checkPair("inkSecondary/raised", spec.inkSecondaryHex, raised, WCAG_AA_TEXT_RATIO)

        val tertiaryOnCanvas = checkPair("inkTertiary/canvas", spec.inkTertiaryHex, canvas, WCAG_AA_TEXT_RATIO)
        val tertiaryOnRaised = checkPair("inkTertiary/raised", spec.inkTertiaryHex, raised, WCAG_AA_TEXT_RATIO)

        val accentOnCanvas = checkPair("accent/canvas", spec.accentHex, canvas, WCAG_AA_LARGE_OR_FILL_RATIO)
        val accentOnRaised = checkPair("accent/raised", spec.accentHex, raised, WCAG_AA_LARGE_OR_FILL_RATIO)
        val onAccentRatio = checkPair("onAccent/accent", spec.onAccentHex, spec.accentHex, WCAG_AA_TEXT_RATIO)

        var worstSubject = Double.POSITIVE_INFINITY
        spec.subjectSlotsHex.forEachIndexed { idx, slotHex ->
            val crCanvas = checkPair("subjectSlot[$idx]/canvas", slotHex, canvas, WCAG_AA_LARGE_OR_FILL_RATIO)
            val crRaised = checkPair("subjectSlot[$idx]/raised", slotHex, raised, WCAG_AA_LARGE_OR_FILL_RATIO)
            worstSubject = min(worstSubject, min(crCanvas, crRaised))
        }
        if (worstSubject == Double.POSITIVE_INFINITY) worstSubject = 1.0

        return ThemeContrastAudit(
            passesAll = issues.isEmpty(),
            primaryTextRatio = min(primaryOnCanvas, primaryOnRaised),
            secondaryTextRatio = min(secondaryOnCanvas, secondaryOnRaised),
            tertiaryTextRatio = min(tertiaryOnCanvas, tertiaryOnRaised),
            accentOnRaisedRatio = min(accentOnCanvas, accentOnRaised),
            onAccentRatio = onAccentRatio,
            worstSubjectFillRatio = worstSubject,
            issues = issues,
        )
    }

    /**
     * 1-tap deterministic WCAG 2.1 AA auto-fix (`04-analytics-themes.md` §2.4):
     * Minimally shifts OKLCH lightness of failing text, accent, `onAccent`, and subject slot tokens
     * while preserving surface aesthetics and chosen hues so [auditTheme] passes `100%`.
     */
    fun autoFixContrast(spec: ThemeSpecV1): ThemeSpecV1 {
        val canvas = spec.effectiveCanvasHex
        val raised = spec.surfaceRaisedHex
        val surfaces = listOf(canvas, raised)

        val fixedPrimary = ensureContrastAgainstSurfaces(
            fgHex = spec.inkPrimaryHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_TEXT_RATIO,
            preferLighter = spec.isDark,
        )
        val fixedSecondary = ensureContrastAgainstSurfaces(
            fgHex = spec.inkSecondaryHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_TEXT_RATIO,
            preferLighter = spec.isDark,
        )
        val fixedTertiary = ensureContrastAgainstSurfaces(
            fgHex = spec.inkTertiaryHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_TEXT_RATIO,
            preferLighter = spec.isDark,
        )
        val fixedAccent = ensureContrastAgainstSurfaces(
            fgHex = spec.accentHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_LARGE_OR_FILL_RATIO,
            preferLighter = spec.isDark,
        )
        val fixedOnAccent = if (
            runCatching { contrastRatio(spec.onAccentHex, fixedAccent) }.getOrDefault(1.0) >= WCAG_AA_TEXT_RATIO
        ) {
            normalizeOpaqueHex(spec.onAccentHex) ?: bestOnColor(fixedAccent)
        } else {
            bestOnColor(fixedAccent)
        }

        val fixedSlots = spec.subjectSlotsHex.map { slotHex ->
            ensureContrastAgainstSurfaces(
                fgHex = slotHex,
                bgHexes = surfaces,
                minRatio = WCAG_AA_LARGE_OR_FILL_RATIO,
                preferLighter = spec.isDark,
            )
        }

        val fixedPositive = ensureContrastAgainstSurfaces(
            fgHex = spec.positiveHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_LARGE_OR_FILL_RATIO,
            preferLighter = spec.isDark,
        )
        val fixedWarning = ensureContrastAgainstSurfaces(
            fgHex = spec.warningHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_LARGE_OR_FILL_RATIO,
            preferLighter = spec.isDark,
        )
        val fixedDanger = ensureContrastAgainstSurfaces(
            fgHex = spec.dangerHex,
            bgHexes = surfaces,
            minRatio = WCAG_AA_LARGE_OR_FILL_RATIO,
            preferLighter = spec.isDark,
        )

        return spec.copy(
            inkPrimaryHex = fixedPrimary,
            inkSecondaryHex = fixedSecondary,
            inkTertiaryHex = fixedTertiary,
            accentHex = fixedAccent,
            onAccentHex = fixedOnAccent,
            blurRadiusDp = spec.effectiveBlurRadiusDp,
            subjectSlotsHex = fixedSlots,
            positiveHex = fixedPositive,
            warningHex = fixedWarning,
            dangerHex = fixedDanger,
        )
    }

    /** Formats a contrast ratio cleanly for UI badges (e.g., `"12.8:1 AAA"`, `"5.1:1 AA"`, `"3.2:1 Low"`). */
    fun formatContrastBadge(ratio: Double): String {
        val grade = when {
            ratio >= WCAG_AAA_TEXT_RATIO -> "AAA"
            ratio >= WCAG_AA_TEXT_RATIO -> "AA"
            ratio >= WCAG_AA_LARGE_OR_FILL_RATIO -> "AA Large"
            else -> "Low"
        }
        return String.format(Locale.US, "%.1f:1 %s", abs(ratio), grade)
    }
}
