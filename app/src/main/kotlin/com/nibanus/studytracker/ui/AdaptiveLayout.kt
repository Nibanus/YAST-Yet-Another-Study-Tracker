package com.nibanus.studytracker.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Responsive viewport width classes matching Material 3 / Android WindowSizeClass breakpoints
 * (`03-design-system-ux.md` §3.1) with zero extra runtime dependency overhead.
 */
enum class StudyWidthClass {
    /** Portrait phones & narrow multi-window (`< 600.dp`). */
    COMPACT,

    /** Landscape phones, unfolded foldables & portrait tablets (`600.dp ..< 840.dp`). */
    MEDIUM,

    /** Landscape tablets & desktop windows (`>= 840.dp`). */
    EXPANDED,
}

/**
 * Responsive viewport height classes for landscape desk-clock & split-screen hardening.
 */
enum class StudyHeightClass {
    /** Landscape phones & split-screen panes (`< 480.dp`). */
    COMPACT,

    /** Standard portrait phones & square foldables (`480.dp ..< 900.dp`). */
    MEDIUM,

    /** Tall portrait tablets & large desktop monitors (`>= 900.dp`). */
    EXPANDED,
}

/**
 * Immutable snapshot of the active viewport's adaptive layout decisions.
 */
@Immutable
data class StudyAdaptiveLayout(
    val widthClass: StudyWidthClass,
    val heightClass: StudyHeightClass,
    val maxWidth: Dp,
    val maxHeight: Dp,
) {
    /** Switches from Floating Bottom Nav Bar to Floating Start Navigation Rail at `>= 600.dp`. */
    val useNavigationRail: Boolean
        get() = widthClass != StudyWidthClass.COMPACT

    /** Tight vertical budget (`< 480.dp`) such as landscape phones or split-screen multi-window. */
    val isCompactHeight: Boolean
        get() = heightClass == StudyHeightClass.COMPACT

    /** Activates side-by-side Studio preview (44%) + 5-tab editor (56%) split view at `>= 680.dp`. */
    val isStudioSideBySide: Boolean
        get() = maxWidth >= STUDIO_SIDE_BY_SIDE_BREAKPOINT_DP.dp

    /** Maximum centered content measure for standard Operate tabs so cards never awkwardly stretch. */
    val contentMaxWidth: Dp
        get() = if (useNavigationRail) CONTENT_MAX_WIDTH_DP.dp else Dp.Unspecified

    /** Wider comfortable measure for Studio's side-by-side split view on tablets. */
    val studioContentMaxWidth: Dp
        get() = if (isStudioSideBySide) STUDIO_MAX_WIDTH_DP.dp else contentMaxWidth

    /** Maximum width for the floating Living Chronometer Capsule. */
    val capsuleMaxWidth: Dp
        get() = if (useNavigationRail) RAIL_CAPSULE_MAX_WIDTH_DP.dp else COMPACT_CAPSULE_MAX_WIDTH_DP.dp
}

const val MEDIUM_WIDTH_BREAKPOINT_DP: Float = 600f
const val EXPANDED_WIDTH_BREAKPOINT_DP: Float = 840f
const val COMPACT_HEIGHT_BREAKPOINT_DP: Float = 480f
const val EXPANDED_HEIGHT_BREAKPOINT_DP: Float = 900f
const val STUDIO_SIDE_BY_SIDE_BREAKPOINT_DP: Float = 680f
const val CONTENT_MAX_WIDTH_DP: Float = 840f
const val STUDIO_MAX_WIDTH_DP: Float = 1180f
const val COMPACT_CAPSULE_MAX_WIDTH_DP: Float = 420f
const val RAIL_CAPSULE_MAX_WIDTH_DP: Float = 460f

/**
 * Pure breakpoint resolver mapping available viewport bounds (`maxWidth`, `maxHeight`) into a
 * [StudyAdaptiveLayout].
 */
fun computeStudyAdaptiveLayout(
    maxWidth: Dp,
    maxHeight: Dp,
): StudyAdaptiveLayout {
    val widthClass = when {
        maxWidth < MEDIUM_WIDTH_BREAKPOINT_DP.dp -> StudyWidthClass.COMPACT
        maxWidth < EXPANDED_WIDTH_BREAKPOINT_DP.dp -> StudyWidthClass.MEDIUM
        else -> StudyWidthClass.EXPANDED
    }
    val heightClass = when {
        maxHeight < COMPACT_HEIGHT_BREAKPOINT_DP.dp -> StudyHeightClass.COMPACT
        maxHeight < EXPANDED_HEIGHT_BREAKPOINT_DP.dp -> StudyHeightClass.MEDIUM
        else -> StudyHeightClass.EXPANDED
    }
    return StudyAdaptiveLayout(
        widthClass = widthClass,
        heightClass = heightClass,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
    )
}

/**
 * CompositionLocal providing the root shell's [StudyAdaptiveLayout] to feature screens.
 */
val LocalStudyAdaptiveLayout = staticCompositionLocalOf {
    computeStudyAdaptiveLayout(maxWidth = 390.dp, maxHeight = 844.dp)
}
