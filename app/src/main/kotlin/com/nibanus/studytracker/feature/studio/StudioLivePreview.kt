package com.nibanus.studytracker.feature.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.components.ConicalActivityRing
import com.nibanus.studytracker.core.designsystem.components.FrostedSurface
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.RollingTabularText
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.LocalPrefersReducedMotion
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerTheme
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DynamicColorMode
import com.nibanus.studytracker.core.model.TimerFaceId
import com.nibanus.studytracker.core.model.UserPreferences
import com.nibanus.studytracker.core.model.theme.ThemeContrastAudit
import com.nibanus.studytracker.core.model.theme.ThemeSpecV1
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

private val PREVIEW_PAGE_LABELS = listOf("Today", "Focus", "Insights")

/**
 * Serene Apple-calm Studio top bar:
 * - Left: calm `"Studio"` title.
 * - Right (idle: `!hasUnsavedChanges && !canUndo`): **ONLY ONE clean Backup & Export icon**
 *   (zero disabled Undo/Redo buttons, zero static `"Saved"` border pill).
 * - Right (editing: `hasUnsavedChanges || canUndo`): smoothly reveals `Undo` + crisp accent
 *   `Apply` pill alongside Backup & Export.
 */
@Composable
fun StudioTopToolbar(
    canUndo: Boolean,
    hasUnsavedChanges: Boolean,
    onUndo: () -> Unit,
    onOpenPortability: () -> Unit,
    onApplyClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val spacing = StudyTrackerThemeTokens.spacing
    val haptic = LocalHapticEngine.current

    val horizontalMargin = spacing.screenHorizontal.coerceAtLeast(22.dp)
    val showEditActions = hasUnsavedChanges || canUndo

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(
                start = horizontalMargin,
                end = horizontalMargin,
                top = 8.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "Studio",
            style = typography.headline,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AnimatedVisibility(
                visible = showEditActions && canUndo,
                enter = fadeIn(tween(180, easing = StudyTrackerMotion.DecelerateEasing)) +
                    expandHorizontally(tween(180, easing = StudyTrackerMotion.DecelerateEasing)),
                exit = fadeOut(tween(140, easing = StudyTrackerMotion.DecelerateEasing)) +
                    shrinkHorizontally(tween(140, easing = StudyTrackerMotion.DecelerateEasing)),
            ) {
                IconButton(
                    onClick = {
                        haptic.subtleTap()
                        onUndo()
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo theme change",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            IconButton(
                onClick = {
                    haptic.subtleTap()
                    onOpenPortability()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = "Backup and export data",
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(21.dp),
                )
            }

            AnimatedVisibility(
                visible = showEditActions,
                enter = fadeIn(tween(180, easing = StudyTrackerMotion.DecelerateEasing)) +
                    expandHorizontally(tween(180, easing = StudyTrackerMotion.DecelerateEasing)),
                exit = fadeOut(tween(140, easing = StudyTrackerMotion.DecelerateEasing)) +
                    shrinkHorizontally(tween(140, easing = StudyTrackerMotion.DecelerateEasing)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(2.dp))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 38.dp)
                            .clip(shapes.pill)
                            .background(palette.accent)
                            .tactilePressScale(pressedScale = 0.95f)
                            .semantics {
                                contentDescription = "Apply theme changes"
                            }
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Apply theme changes",
                            ) {
                                haptic.modeDetent()
                                onApplyClick()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Apply",
                            style = typography.label,
                            color = palette.onAccent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Calm Live Interactive Preview Stage:
 *
 * Hosts a crisp `144.dp` swipeable 3-card [HorizontalPager] (`Today` | `Focus` | `Insights`)
 * rendered inside a scoped [StudyTrackerTheme] driven directly from [draftSpec] (or
 * [committedSpec] while holding `"Hold to compare"`), paired with quiet centered page dots.
 *
 * Technical contrast ratios stay completely hidden when WCAG AA passes; an amber
 * `"Low contrast · Fix"` pill appears ONLY when `!contrastAudit.passesAll`.
 */
@Composable
fun StudioLivePreviewStage(
    draftSpec: ThemeSpecV1,
    committedSpec: ThemeSpecV1,
    contrastAudit: ThemeContrastAudit,
    hasUnsavedChanges: Boolean,
    preferences: UserPreferences,
    onAutoFixContrast: () -> Unit,
    modifier: Modifier = Modifier,
    pagerHeight: Dp = Dp.Unspecified,
) {
    val outerPalette = StudyTrackerThemeTokens.palette
    val outerTypography = StudyTrackerThemeTokens.typography
    val outerShapes = StudyTrackerThemeTokens.shapes
    val spacing = StudyTrackerThemeTokens.spacing
    val reduceTransparency = StudyTrackerThemeTokens.reduceTransparency
    val density = LocalDensity.current

    val horizontalMargin = spacing.screenHorizontal.coerceAtLeast(22.dp)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { PREVIEW_PAGE_LABELS.size })
    var isComparingOriginal by remember { mutableStateOf(false) }

    val activeSpec = if (isComparingOriginal) committedSpec else draftSpec
    val activePalette = remember(activeSpec) { activeSpec.toStudyTrackerPalette() }
    val activeSubjectSlots = remember(activeSpec) { activeSpec.toSubjectColorSlots() }
    // Keep miniature device-mockup cards cleanly proportioned at 1.3x–1.5x system font scale.
    val previewCardDensity = remember(density) {
        Density(density = density.density, fontScale = density.fontScale.coerceAtMost(1.15f))
    }
    val isCompactCard = pagerHeight.isSpecified && pagerHeight < 176.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer()
            .padding(horizontal = horizontalMargin),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Scoped live theme pager — NEVER reads pagerState.currentPage here so swiping
        // preview cards never recomposes StudyTrackerTheme or MaterialTheme mid-fling!
        val pagerContainerModifier = if (pagerHeight.isSpecified) {
            Modifier
                .fillMaxWidth()
                .height(pagerHeight)
        } else {
            Modifier
                .fillMaxWidth()
                .weight(1f)
        }

        Box(modifier = pagerContainerModifier) {
            CompositionLocalProvider(LocalDensity provides previewCardDensity) {
                StudyTrackerTheme(
                    darkTheme = activeSpec.isDark,
                    oledTrueBlack = activeSpec.oledTrueBlack && activeSpec.isDark,
                    dynamicColor = activeSpec.dynamicColorMode != DynamicColorMode.OFF,
                    reduceTransparency = preferences.reduceTransparency,
                    paletteOverride = activePalette,
                    cornerStyle = activeSpec.cornerStyle.toDesignSystem(),
                    density = activeSpec.density.toDesignSystem(),
                    typographyPairing = activeSpec.typographyPairing.toDesignSystem(),
                    blurRadiusDp = activeSpec.effectiveBlurRadiusDp,
                    customSubjectPalette = activeSubjectSlots,
                    hapticsEnabled = preferences.hapticsEnabled,
                ) {
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 2,
                        contentPadding = PaddingValues(horizontal = 0.dp),
                        pageSpacing = 12.dp,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        when (page) {
                            0 -> MiniTodayPreviewCard(
                                spec = activeSpec,
                                reduceTransparency = preferences.reduceTransparency,
                                isCompactCard = isCompactCard,
                            )
                            1 -> MiniFocusPreviewCard(
                                spec = activeSpec,
                                preferences = preferences,
                                isCompactCard = isCompactCard,
                            )
                            else -> MiniInsightsPreviewCard(
                                isCompactCard = isCompactCard,
                            )
                        }
                    }
                }
            }

            // Floating calm indicator while holding "Hold to compare"
            androidx.compose.animation.AnimatedVisibility(
                visible = isComparingOriginal,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(outerShapes.pill)
                        .background(
                            if (reduceTransparency) {
                                outerPalette.interactive
                            } else {
                                outerPalette.interactive.copy(alpha = 0.94f)
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Original · ${committedSpec.name}",
                        style = outerTypography.caption,
                        color = outerPalette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Isolated footer strip: quiet centered dots + contextual compare / low-contrast cues ONLY.
        StudioPreviewFooterStrip(
            pagerState = pagerState,
            hasUnsavedChanges = hasUnsavedChanges,
            isComparingOriginal = isComparingOriginal,
            onComparingChanged = { isComparingOriginal = it },
            contrastAudit = contrastAudit,
            onAutoFixContrast = onAutoFixContrast,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioPreviewFooterStrip(
    pagerState: PagerState,
    hasUnsavedChanges: Boolean,
    isComparingOriginal: Boolean,
    onComparingChanged: (Boolean) -> Unit,
    contrastAudit: ThemeContrastAudit,
    onAutoFixContrast: () -> Unit,
) {
    val outerPalette = StudyTrackerThemeTokens.palette
    val outerTypography = StudyTrackerThemeTokens.typography
    val outerShapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val showLowContrastPill = !contrastAudit.passesAll

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // 1. Quiet centered page dots (isolated leaf reading pagerState.currentPage)
        PreviewPageDotsIndicator(pagerState = pagerState)

        // 2. Subtle "Hold to compare" text cue ONLY when the user has unsaved edits
        if (hasUnsavedChanges) {
            Box(
                modifier = Modifier
                    .heightIn(min = 28.dp)
                    .clip(outerShapes.pill)
                    .semantics {
                        contentDescription = "Hold to compare with saved theme"
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onComparingChanged(true)
                                haptic.subtleTap()
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    onComparingChanged(false)
                                }
                            },
                        )
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isComparingOriginal) "Showing original" else "Hold to compare",
                    style = outerTypography.caption,
                    color = if (isComparingOriginal) outerPalette.accent else outerPalette.inkTertiary,
                    maxLines = 1,
                )
            }
        }

        // 3. Amber "Low contrast · Fix" pill ONLY when contrast fails WCAG AA
        if (showLowContrastPill) {
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 28.dp)
                    .clip(outerShapes.pill)
                    .background(outerPalette.warning.copy(alpha = 0.16f))
                    .tactilePressScale(pressedScale = 0.95f)
                    .semantics { contentDescription = "Low contrast, tap to auto-fix" }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Auto-fix low contrast",
                    ) {
                        haptic.modeDetent()
                        onAutoFixContrast()
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = outerPalette.warning,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "Low contrast · Fix",
                    style = outerTypography.caption,
                    color = outerPalette.warning,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PreviewPageDotsIndicator(
    pagerState: PagerState,
) {
    val outerPalette = StudyTrackerThemeTokens.palette
    val reducedMotion = LocalPrefersReducedMotion.current
    val haptic = LocalHapticEngine.current
    val scope = rememberCoroutineScope()
    val currentPage = pagerState.currentPage

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PREVIEW_PAGE_LABELS.forEachIndexed { index, label ->
            val isSelected = currentPage == index
            val dotWidth = if (isSelected) 16.dp else 5.dp
            Box(
                modifier = Modifier
                    .heightIn(min = 24.dp)
                    .clip(CircleShape)
                    .semantics {
                        selected = isSelected
                        contentDescription = "Preview $label card"
                    }
                    .clickable(
                        role = Role.Tab,
                        onClickLabel = "Show $label preview",
                    ) {
                        haptic.subtleTap()
                        scope.launch {
                            if (reducedMotion) {
                                pagerState.scrollToPage(index)
                            } else {
                                pagerState.animateScrollToPage(index)
                            }
                        }
                    }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .height(5.dp)
                        .width(dotWidth)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) outerPalette.accent else outerPalette.inkTertiary.copy(alpha = 0.35f),
                        ),
                )
            }
        }
    }
}

/**
 * Preview Card 1 (`Today`): Mini hero total (`tnum`), mini [ConicalActivityRing],
 * OKLCH subject preview row(s), and a zero-offscreen Satin Glass miniature capsule.
 */
@Composable
private fun MiniTodayPreviewCard(
    spec: ThemeSpecV1,
    reduceTransparency: Boolean,
    isCompactCard: Boolean,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val slot0 = StudyTrackerThemeTokens.subjectColorFor(0)
    val slot1 = StudyTrackerThemeTokens.subjectColorFor(1)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer()
            .clip(shapes.card)
            .background(palette.ground)
            .border(0.5.dp, palette.hairline, shapes.card),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = if (isCompactCard) 10.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompactCard) 6.dp else 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = spec.name,
                        style = typography.caption,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    RollingTabularText(
                        textProvider = { "04:32:18" },
                        style = typography.todayHeroTimer.copy(
                            fontSize = if (isCompactCard) 22.sp else 26.sp,
                            lineHeight = if (isCompactCard) 26.sp else 30.sp,
                        ),
                        color = palette.inkPrimary,
                        dimTrailingSeconds = true,
                    )
                }

                ConicalActivityRing(
                    progress = 0.78f,
                    size = if (isCompactCard) 34.dp else 38.dp,
                    strokeWidth = 3.5.dp,
                    startColor = palette.accent,
                    animateOnEntry = false,
                ) {
                    Text(
                        text = "78%",
                        style = typography.caption.copy(fontSize = 9.sp),
                        color = palette.inkSecondary,
                    )
                }
            }

            // Miniature tonal inset subject card (no outer border)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shapes.control)
                    .background(palette.raised)
                    .padding(horizontal = 10.dp, vertical = if (isCompactCard) 5.dp else 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                MiniSubjectRow(
                    name = "Algorithms",
                    duration = "02:18:10",
                    dotColor = slot0.accent,
                )
                if (!isCompactCard) {
                    HairlineDivider()
                    MiniSubjectRow(
                        name = "Organic Chem",
                        duration = "01:44:08",
                        dotColor = slot1.accent,
                    )
                }
            }
        }

        // Miniature Floating Chronometer Capsule (Satin Translucent Glass, zero offscreen haze/shadow)
        FrostedSurface(
            hazeState = null,
            shape = shapes.capsule,
            blurRadius = spec.effectiveBlurRadiusDp.dp,
            reduceTransparency = reduceTransparency,
            ambientGlowColor = slot0.glow,
            shadowElevation = 0.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (isCompactCard) 8.dp else 10.dp)
                .height(if (isCompactCard) 32.dp else 38.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(slot0.accent),
                    )
                    Text(
                        text = "Algorithms",
                        style = typography.label.copy(fontSize = 11.sp),
                        color = palette.inkPrimary,
                        maxLines = 1,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "00:42:18",
                        style = typography.capsuleTimer.copy(fontSize = 12.sp),
                        color = palette.inkPrimary,
                    )
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(palette.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = palette.onAccent,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniSubjectRow(
    name: String,
    duration: String,
    dotColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = name,
                style = typography.bodyCompact,
                color = palette.inkPrimary,
                maxLines = 1,
            )
        }
        Text(
            text = duration,
            style = typography.bodyCompact.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE),
            color = palette.inkSecondary,
            maxLines = 1,
        )
    }
}

/**
 * Preview Card 2 (`Focus`): Live miniature active Focus stage reflecting the selected
 * [TimerFaceId] (*Swiss Minimalist*, *Chronometer Ring*, *Mechanical Split-Flap*,
 * *Calm OLED Dim*) + live OLED Dim controls.
 */
@Composable
private fun MiniFocusPreviewCard(
    spec: ThemeSpecV1,
    preferences: UserPreferences,
    isCompactCard: Boolean,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val slot0 = StudyTrackerThemeTokens.subjectColorFor(0)
    val activeFace = spec.defaultTimerFace

    val isCalmOled = activeFace == TimerFaceId.CALM_OLED_DIM
    val stageBackground = if (isCalmOled) palette.pureOledBlack else palette.ground
    val heroClockSize = if (isCompactCard) 32.sp else 40.sp
    val heroClockLine = if (isCompactCard) 36.sp else 44.sp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer()
            .clip(shapes.card)
            .background(stageBackground)
            .border(0.5.dp, palette.hairline, shapes.card)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        when (activeFace) {
            TimerFaceId.SWISS_MINIMALIST -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isCompactCard) 4.dp else 6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(shapes.pill)
                            .background(slot0.container)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(slot0.accent),
                        )
                        Text(
                            text = "Algorithms · Swiss",
                            style = typography.caption,
                            color = slot0.onContainer,
                        )
                    }

                    RollingTabularText(
                        textProvider = { "01:14:28" },
                        style = typography.focusHeroTimer.copy(
                            fontSize = heroClockSize,
                            lineHeight = heroClockLine,
                        ),
                        color = palette.inkPrimary,
                        dimTrailingSeconds = true,
                    )

                    Text(
                        text = "Today 04:32:18",
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(palette.interactive),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(palette.accent),
                    )
                }
            }

            TimerFaceId.CHRONOMETER_RING -> {
                val bezelSize = if (isCompactCard) 104.dp else 124.dp
                val ringSize = if (isCompactCard) 86.dp else 104.dp
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center,
                ) {
                    // Subtle 60-tick horology bezel cached with drawWithCache
                    Box(
                        modifier = Modifier
                            .size(bezelSize)
                            .drawWithCache {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val outerR = size.minDimension / 2f
                                val majorLen = 5.dp.toPx()
                                val minorLen = 2.5.dp.toPx()
                                val majorStroke = 1.5.dp.toPx()
                                val minorStroke = 0.8.dp.toPx()
                                val activeMajor = palette.accent.copy(alpha = 0.9f)
                                val activeMinor = palette.accent.copy(alpha = 0.45f)
                                val idleColor = palette.inkTertiary.copy(alpha = 0.28f)
                                val starts = Array(60) { i ->
                                    val angleRad = ((i * 6f) - 90f) * (PI / 180.0)
                                    val innerR = outerR - if (i % 5 == 0) majorLen else minorLen
                                    Offset(
                                        cx + (innerR * cos(angleRad)).toFloat(),
                                        cy + (innerR * sin(angleRad)).toFloat(),
                                    )
                                }
                                val ends = Array(60) { i ->
                                    val angleRad = ((i * 6f) - 90f) * (PI / 180.0)
                                    Offset(
                                        cx + (outerR * cos(angleRad)).toFloat(),
                                        cy + (outerR * sin(angleRad)).toFloat(),
                                    )
                                }
                                onDrawBehind {
                                    for (i in 0 until 60) {
                                        val isMajor = i % 5 == 0
                                        val active = i <= 40
                                        drawLine(
                                            color = if (active) {
                                                if (isMajor) activeMajor else activeMinor
                                            } else {
                                                idleColor
                                            },
                                            start = starts[i],
                                            end = ends[i],
                                            strokeWidth = if (isMajor) majorStroke else minorStroke,
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                }
                            },
                    )

                    ConicalActivityRing(
                        progress = 0.68f,
                        size = ringSize,
                        strokeWidth = 5.5.dp,
                        startColor = palette.accent,
                        animateOnEntry = false,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "42:18",
                                style = typography.focusSecondaryTimer.copy(
                                    fontSize = if (isCompactCard) 18.sp else 22.sp,
                                    fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                                ),
                                color = palette.inkPrimary,
                            )
                            Text(
                                text = "Chrono",
                                style = typography.caption.copy(fontSize = 9.sp),
                                color = palette.inkTertiary,
                            )
                        }
                    }
                }
            }

            TimerFaceId.CALM_OLED_DIM -> {
                val lum = preferences.oledDimLuminance.coerceIn(0.15f, 0.45f)
                val baseInk = if (preferences.oledDimNightAmber) Color(0xFFFFA54F) else Color.White
                val dimInk = baseInk.copy(alpha = lum)
                val clockText = if (preferences.oledDimHideSeconds) "01:14" else "01:14:28"

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isCompactCard) 5.dp else 8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(slot0.accent.copy(alpha = (lum + 0.15f).coerceAtMost(0.75f))),
                    )
                    Text(
                        text = clockText,
                        style = typography.focusHeroTimer.copy(
                            fontSize = heroClockSize,
                            lineHeight = heroClockLine,
                            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                        ),
                        color = dimInk,
                    )
                    Text(
                        text = "OLED Dim · ${(lum * 100f).roundToInt()}%${if (preferences.oledDimNightAmber) " · Amber" else ""}",
                        style = typography.caption.copy(fontSize = 10.sp),
                        color = dimInk.copy(alpha = (lum * 0.9f).coerceAtLeast(0.18f)),
                    )
                }
            }

            TimerFaceId.MECHANICAL_SPLIT_FLAP -> {
                val cardWidth = if (isCompactCard) 46.dp else 56.dp
                val cardHeight = if (isCompactCard) 42.dp else 50.dp
                val digitSize = if (isCompactCard) 20.sp else 24.sp
                val splitColor = palette.ground.copy(alpha = 0.88f)
                val upperTone = if (palette.isDark) palette.interactive else palette.raised
                val lowerTone = if (palette.isDark) palette.elevated else palette.interactive
                val flapBrush = remember(upperTone, lowerTone) {
                    Brush.verticalGradient(
                        0.0f to upperTone,
                        0.49f to upperTone,
                        0.51f to lowerTone,
                        1.0f to lowerTone,
                    )
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isCompactCard) 6.dp else 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(shapes.pill)
                            .background(slot0.container)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(slot0.accent),
                        )
                        Text(
                            text = "Algorithms · Split-Flap",
                            style = typography.caption,
                            color = slot0.onContainer,
                            maxLines = 1,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        listOf("01" to false, "14" to false, "28" to true).forEachIndexed { idx, (digits, isSeconds) ->
                            if (idx > 0) {
                                Text(
                                    text = ":",
                                    style = typography.focusSecondaryTimer.copy(
                                        fontSize = digitSize,
                                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                                    ),
                                    color = palette.inkTertiary,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = cardWidth, height = cardHeight)
                                    .clip(shapes.control)
                                    .background(flapBrush)
                                    .drawWithContent {
                                        drawContent()
                                        val midY = size.height * 0.5f
                                        drawLine(
                                            color = splitColor,
                                            start = Offset(0f, midY),
                                            end = Offset(size.width, midY),
                                            strokeWidth = 1.4.dp.toPx(),
                                        )
                                        val notchH = 4.dp.toPx()
                                        val notchW = 2.dp.toPx()
                                        drawRect(
                                            color = palette.hairline,
                                            topLeft = Offset(0f, midY - notchH / 2f),
                                            size = Size(notchW, notchH),
                                        )
                                        drawRect(
                                            color = palette.hairline,
                                            topLeft = Offset(size.width - notchW, midY - notchH / 2f),
                                            size = Size(notchW, notchH),
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = digits,
                                    style = typography.focusHeroTimer.copy(
                                        fontSize = digitSize,
                                        lineHeight = digitSize,
                                        fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                                    ),
                                    color = if (isSeconds) palette.inkSecondary else palette.inkPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        text = "Today 04:32:18",
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                }
            }

            TimerFaceId.EDITORIAL_VERTICAL -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "01:14:28",
                        style = typography.focusHeroTimer.copy(
                            fontSize = 36.sp,
                            fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                        ),
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "Editorial",
                        style = typography.caption,
                        color = palette.inkTertiary,
                    )
                }
            }
        }
    }
}

/**
 * Preview Card 3 (`Insights`): Mini analytic bar chart + 5-tier heatmap strip tinted with
 * the draft's 12-slot OKLCH palette so chart legibility is verified live.
 */
@Composable
private fun MiniInsightsPreviewCard(
    isCompactCard: Boolean,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val subjectSlots = StudyTrackerThemeTokens.subjectPalette

    val barHeights = remember { listOf(0.55f, 0.82f, 0.64f, 0.95f, 0.72f, 0.45f, 0.88f) }
    val heatTiers = remember {
        listOf(
            listOf(0, 1, 2, 4, 3, 2, 1, 3, 4, 4, 2, 3),
            listOf(1, 2, 3, 2, 0, 1, 3, 4, 2, 3, 4, 3),
            listOf(2, 0, 1, 3, 4, 3, 2, 1, 3, 2, 4, 4),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer()
            .clip(shapes.card)
            .background(palette.ground)
            .border(0.5.dp, palette.hairline, shapes.card)
            .padding(horizontal = 16.dp, vertical = if (isCompactCard) 10.dp else 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "This week",
                    style = typography.caption,
                    color = palette.inkTertiary,
                )
                Text(
                    text = "34h 18m",
                    style = typography.metric.copy(
                        fontSize = if (isCompactCard) 18.sp else 20.sp,
                        lineHeight = if (isCompactCard) 22.sp else 24.sp,
                    ),
                    color = palette.inkPrimary,
                )
            }
            Box(
                modifier = Modifier
                    .clip(shapes.pill)
                    .background(palette.positive.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "+10.4%",
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.positive,
                )
            }
        }

        // Stacked bar chart tinted with draft's OKLCH slots
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompactCard) 40.dp else 54.dp),
        ) {
            val count = barHeights.size
            val gapPx = 7.dp.toPx()
            val barWidth = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(4f)
            val cornerPx = (shapes.tileCornerDp.toPx() * 0.7f).coerceIn(2f, barWidth / 2f)

            val goalY = size.height * 0.25f
            drawLine(
                color = palette.inkTertiary.copy(alpha = 0.35f),
                start = Offset(0f, goalY),
                end = Offset(size.width, goalY),
                strokeWidth = 0.8.dp.toPx(),
            )

            barHeights.forEachIndexed { idx, frac ->
                val x = idx * (barWidth + gapPx)
                val totalH = (size.height * frac).coerceAtLeast(6f)
                val topY = size.height - totalH
                val slotA = subjectSlots[idx % subjectSlots.size].accent
                val slotB = subjectSlots[(idx + 2) % subjectSlots.size].accent
                val bottomH = totalH * 0.56f
                val topH = (totalH - bottomH - 1.5.dp.toPx()).coerceAtLeast(2f)

                drawStudySquircle(
                    color = slotA,
                    topLeft = Offset(x, size.height - bottomH),
                    size = Size(barWidth, bottomH),
                    topLeftCornerPx = cornerPx * 0.5f,
                    topRightCornerPx = cornerPx * 0.5f,
                    bottomLeftCornerPx = cornerPx * 0.4f,
                    bottomRightCornerPx = cornerPx * 0.4f,
                )
                drawStudySquircle(
                    color = slotB,
                    topLeft = Offset(x, topY),
                    size = Size(barWidth, topH),
                    topLeftCornerPx = cornerPx,
                    topRightCornerPx = cornerPx,
                    bottomLeftCornerPx = cornerPx * 0.3f,
                    bottomRightCornerPx = cornerPx * 0.3f,
                )
            }
        }

        // 5-tier OKLCH heatmap strip
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompactCard) 22.dp else 30.dp),
        ) {
            val rows = heatTiers.size
            val cols = heatTiers[0].size
            val gap = 3.dp.toPx()
            val cellW = ((size.width - gap * (cols - 1)) / cols).coerceAtLeast(2f)
            val cellH = ((size.height - gap * (rows - 1)) / rows).coerceAtLeast(2f)
            val corner = (shapes.tileCornerDp.toPx() * 0.38f).coerceIn(1.5f, cellH / 2f)

            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val tier = heatTiers[r][c]
                    val fillColor = when (tier) {
                        0 -> palette.raised
                        1 -> palette.accent.copy(alpha = 0.25f)
                        2 -> palette.accent.copy(alpha = 0.48f)
                        3 -> palette.accent.copy(alpha = 0.72f)
                        else -> palette.accent
                    }
                    drawStudySquircle(
                        color = fillColor,
                        topLeft = Offset(c * (cellW + gap), r * (cellH + gap)),
                        size = Size(cellW, cellH),
                        topLeftCornerPx = corner,
                    )
                }
            }
        }
    }
}
