package com.nibanus.studytracker.feature.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.nibanus.studytracker.core.designsystem.components.ConicalActivityRing
import com.nibanus.studytracker.core.designsystem.components.EmptyStateMotif
import com.nibanus.studytracker.core.designsystem.components.GeometricEmptyState
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.components.RollingTabularText
import com.nibanus.studytracker.core.designsystem.components.SegmentedPillBar
import com.nibanus.studytracker.core.designsystem.components.VerticalHairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.StudyTrackerMotion
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.drawStudySquircle
import com.nibanus.studytracker.core.model.DurationFormatter
import com.nibanus.studytracker.core.model.StudyDayKey
import com.nibanus.studytracker.core.model.analytics.AnalyticsPeriod
import com.nibanus.studytracker.core.model.analytics.ChronicleDayRow
import com.nibanus.studytracker.core.model.analytics.ChronicleMetricMode
import com.nibanus.studytracker.core.model.analytics.DDayPaceReadout
import com.nibanus.studytracker.core.model.analytics.FocusQualityMetrics
import com.nibanus.studytracker.core.model.analytics.HeatmapMode
import com.nibanus.studytracker.core.model.analytics.MomentumMetrics
import com.nibanus.studytracker.core.model.analytics.PeriodBreakdown
import com.nibanus.studytracker.core.model.analytics.SubjectShare
import com.nibanus.studytracker.feature.timer.DailyCheckInSheet
import com.nibanus.studytracker.ui.formatSpokenDuration
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Phase 3 Advanced Deterministic Analytics Hub (`Insights` tab).
 *
 * Preserves the exact public signature called by `MainShell.kt` (`uiState`, `bottomContentPadding`,
 * `modifier`) while binding cleanly to the activity-scoped [InsightsViewModel].
 */
@Composable
fun InsightsScreen(
    uiState: InsightsUiState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    viewModel: InsightsViewModel = hiltViewModel(),
) {
    InsightsScreenContent(
        uiState = uiState,
        bottomContentPadding = bottomContentPadding,
        onSelectViewMode = viewModel::selectViewMode,
        onSelectPeriod = viewModel::selectPeriod,
        onPreviousPeriod = viewModel::previousPeriod,
        onNextPeriod = viewModel::nextPeriod,
        onJumpToToday = viewModel::jumpToToday,
        onSelectSubject = viewModel::selectSubject,
        onToggleSubject = viewModel::toggleSubjectFilter,
        onSetHeatmapMode = viewModel::setHeatmapMode,
        onSelectChronicleMode = viewModel::selectChronicleMode,
        onPreviousChronicleMonth = viewModel::previousChronicleMonth,
        onNextChronicleMonth = viewModel::nextChronicleMonth,
        onJumpToCurrentChronicleMonth = viewModel::jumpToCurrentChronicleMonth,
        onSaveChronicleCheckIn = viewModel::saveChronicleDayCheckIn,
        onDeleteChronicleCheckIn = viewModel::deleteChronicleDayCheckIn,
        modifier = modifier,
    )
}

@Composable
internal fun InsightsScreenContent(
    uiState: InsightsUiState,
    bottomContentPadding: Dp,
    onSelectViewMode: (InsightsViewMode) -> Unit,
    onSelectPeriod: (AnalyticsPeriod) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onJumpToToday: () -> Unit,
    onSelectSubject: (String?) -> Unit,
    onToggleSubject: (String) -> Unit,
    onSetHeatmapMode: (HeatmapMode) -> Unit,
    onSelectChronicleMode: (ChronicleMetricMode) -> Unit,
    onPreviousChronicleMonth: () -> Unit,
    onNextChronicleMonth: () -> Unit,
    onJumpToCurrentChronicleMonth: () -> Unit,
    onSaveChronicleCheckIn: (
        dayKey: StudyDayKey,
        energyLevel: Int?,
        sleepHoursTenths: Int?,
        bedtimeMinutes: Int?,
        wakeTimeMinutes: Int?,
        note: String?,
    ) -> Unit,
    onDeleteChronicleCheckIn: (StudyDayKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val spacing = StudyTrackerThemeTokens.spacing

    // Resolve active tint color: selected subject's OKLCH slot, or active theme accent for All.
    val activeAccentColor = if (uiState.selectedSubjectColorSlot != null) {
        StudyTrackerThemeTokens.subjectColorFor(uiState.selectedSubjectColorSlot).accent
    } else {
        palette.accent
    }

    val breakdown = uiState.periodBreakdown
    val momentum = uiState.momentum
    val focusQuality = uiState.focusQuality
    val heatmap = uiState.heatmap
    val contextCorrelation = uiState.contextCorrelation
    val overviewHorizontalMargin = spacing.screenHorizontal.coerceAtLeast(22.dp)
    val chronicleCardHorizontalMargin = 16.dp

    var selectedChronicleDayKeyValue by rememberSaveable { mutableStateOf<Int?>(null) }
    val selectedChronicleDay = if (uiState.viewMode == InsightsViewMode.CHRONICLE) {
        selectedChronicleDayKeyValue?.let { keyVal ->
            uiState.chronicleReport?.days?.firstOrNull { it.dayKey.value == keyVal }
        }
    } else {
        null
    }

    val showJumpToCurrentChip = when (uiState.viewMode) {
        InsightsViewMode.OVERVIEW -> !uiState.isViewingCurrentPeriod
        InsightsViewMode.CHRONICLE -> uiState.canNavigateNextChronicleMonth
    }
    val onJumpToCurrent: () -> Unit = when (uiState.viewMode) {
        InsightsViewMode.OVERVIEW -> onJumpToToday
        InsightsViewMode.CHRONICLE -> onJumpToCurrentChronicleMonth
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 20.dp,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // 1. Airy Header + Overview|Chronicle Toggle + Mode-Specific Controls
        item(key = "insights_header_controls") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = overviewHorizontalMargin)
                    .padding(bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Insights",
                        style = typography.headline,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    AnimatedVisibility(
                        visible = showJumpToCurrentChip,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150)),
                    ) {
                        TodayJumpChip(onClick = onJumpToCurrent)
                    }
                }

                SegmentedPillBar(
                    options = InsightsViewMode.entries,
                    selectedOption = uiState.viewMode,
                    onOptionSelected = { mode ->
                        if (mode != InsightsViewMode.CHRONICLE) {
                            selectedChronicleDayKeyValue = null
                        }
                        onSelectViewMode(mode)
                    },
                    labelProvider = ::viewModeDisplayLabel,
                )

                when (uiState.viewMode) {
                    InsightsViewMode.OVERVIEW -> {
                        SegmentedPillBar(
                            options = AnalyticsPeriod.entries,
                            selectedOption = uiState.selectedPeriod,
                            onOptionSelected = onSelectPeriod,
                            labelProvider = ::periodDisplayLabel,
                        )

                        RangeStepperRow(
                            rangeLabel = uiState.rangeLabel,
                            canNavigateNext = uiState.canNavigateNext,
                            onPrevious = onPreviousPeriod,
                            onNext = onNextPeriod,
                        )

                        if (uiState.filterSubjects.isNotEmpty()) {
                            SubjectFilterStrip(
                                subjects = uiState.filterSubjects,
                                selectedSubjectId = uiState.selectedSubjectId,
                                onSelectSubject = onSelectSubject,
                            )
                        }
                    }

                    InsightsViewMode.CHRONICLE -> {
                        RangeStepperRow(
                            rangeLabel = uiState.chronicleMonthLabel,
                            canNavigateNext = uiState.canNavigateNextChronicleMonth,
                            onPrevious = onPreviousChronicleMonth,
                            onNext = onNextChronicleMonth,
                        )

                        SegmentedPillBar(
                            options = ChronicleMetricMode.entries,
                            selectedOption = uiState.chronicleMode,
                            onOptionSelected = onSelectChronicleMode,
                            labelProvider = ::chronicleModeDisplayLabel,
                        )

                        if (uiState.chronicleMode == ChronicleMetricMode.STUDY &&
                            uiState.filterSubjects.isNotEmpty()
                        ) {
                            SubjectFilterStrip(
                                subjects = uiState.filterSubjects,
                                selectedSubjectId = uiState.selectedSubjectId,
                                onSelectSubject = onSelectSubject,
                            )
                        }
                    }
                }
            }
        }

        if (uiState.viewMode == InsightsViewMode.CHRONICLE) {
            val report = uiState.chronicleReport
            if (report != null) {
                item(key = "insights_monthly_chronicle") {
                    MonthlyChronicleCard(
                        report = report,
                        activeAccentColor = activeAccentColor,
                        selectedDayKey = selectedChronicleDay?.dayKey,
                        onDayClick = { dayRow ->
                            selectedChronicleDayKeyValue = dayRow.dayKey.value
                        },
                        modifier = Modifier.padding(horizontal = chronicleCardHorizontalMargin),
                    )
                }
            }
        } else {
            // 2. Empty state when zero study telemetry exists in the selected range
            if (uiState.isLoaded && !uiState.hasAnyStudyInPeriod) {
                item(key = "insights_empty_period") {
                    InsightsCardSurface(
                        modifier = Modifier.padding(horizontal = overviewHorizontalMargin),
                    ) {
                        val emptyHeadline = if (uiState.selectedSubjectName != null) {
                            "No ${uiState.selectedSubjectName} sessions"
                        } else {
                            "No study sessions in ${uiState.rangeLabel}"
                        }
                        val emptySupporting = if (uiState.selectedSubjectName != null) {
                            "No sessions recorded for ${uiState.selectedSubjectName} during this ${periodLowerName(uiState.selectedPeriod)}."
                        } else {
                            "Complete a session on Today to populate deterministic rollups, focus-quality quantiles, and rolling trends."
                        }
                        GeometricEmptyState(
                            headline = emptyHeadline,
                            supportingText = emptySupporting,
                            motif = EmptyStateMotif.INSIGHTS_SPARK,
                            actionLabel = if (uiState.selectedSubjectId != null) {
                                "Show All Subjects"
                            } else if (!uiState.isViewingCurrentPeriod) {
                                "Jump to Today"
                            } else {
                                null
                            },
                            onActionClick = if (uiState.selectedSubjectId != null) {
                                { onSelectSubject(null) }
                            } else if (!uiState.isViewingCurrentPeriod) {
                                onJumpToToday
                            } else {
                                null
                            },
                            accentColor = activeAccentColor,
                        )
                    }
                }
            }

            // 3. Apple-Fitness Hero Summary Card (ConicalActivityRing 144.dp + Weekly Consistency + Forgiving Streak)
            if (breakdown != null && uiState.hasAnyStudyInPeriod) {
                item(key = "insights_hero_card") {
                    Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                        HeroSummaryCard(
                            breakdown = breakdown,
                            momentum = momentum,
                            forgivingGraceDaysPerWeek = uiState.forgivingGraceDaysPerWeek,
                            period = uiState.selectedPeriod,
                            goalProgress = uiState.goalProgress,
                            periodGoalMs = uiState.periodGoalMs,
                            accentColor = activeAccentColor,
                        )
                    }
                }

                // 4. Interactive Study Trend & Rolling Momentum Card
                item(key = "insights_trend_card") {
                    Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                        StudyTrendAndMomentumCard(
                            breakdown = breakdown,
                            momentum = momentum,
                            period = uiState.selectedPeriod,
                            dailyGoalMs = uiState.dailyGoalMs,
                            seriesSma7Ms = uiState.seriesSma7Ms,
                            accentColor = activeAccentColor,
                        )
                    }
                }

                // 5. Subject Breakdown Card (Multi-segment G2 bar + Hamilton exact-100% rows + 1-tap filter)
                if (breakdown.subjectBreakdown.isNotEmpty()) {
                    item(key = "insights_subject_breakdown") {
                        Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                            SubjectBreakdownCard(
                                shares = breakdown.subjectBreakdown,
                                selectedSubjectId = uiState.selectedSubjectId,
                                onToggleSubject = onToggleSubject,
                                onClearFilter = { onSelectSubject(null) },
                            )
                        }
                    }
                }
            }

            // 6. Living Session Mosaic Card (up to 60 recent completed sessions in subject OKLCH hues)
            if (uiState.mosaicTiles.isNotEmpty()) {
                item(key = "insights_session_mosaic") {
                    Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                        SessionMosaicCard(
                            tiles = uiState.mosaicTiles,
                            subjectNameById = uiState.subjectNameById,
                            subjectColorSlotById = uiState.subjectColorSlotById,
                        )
                    }
                }
            }

            // 7. Personal Sleep / Energy & Focus Feel Pattern Card (100% deterministic, zero AI)
            if (uiState.isLoaded && contextCorrelation != null) {
                item(key = "insights_context_correlation") {
                    Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                        ContextCorrelationCard(
                            summary = contextCorrelation,
                            accentColor = activeAccentColor,
                        )
                    }
                }
            }

            // 8. Contribution Calendar Heatmap (16-week / 112-day subject-filterable matrix)
            if (heatmap != null && (uiState.hasAnyHistoricalStudy || heatmap.restDaysCount > 0)) {
                item(key = "insights_heatmap_card") {
                    InsightsCardSurface(
                        modifier = Modifier.padding(horizontal = overviewHorizontalMargin),
                    ) {
                        ContributionHeatmapCanvas(
                            heatmap = heatmap,
                            mode = uiState.heatmapMode,
                            onModeChange = onSetHeatmapMode,
                            tintColor = activeAccentColor,
                        )
                    }
                }
            }

            // 9. Focus Quality 2x2 Editorial Grid
            if (focusQuality != null && uiState.hasAnyStudyInPeriod) {
                item(key = "insights_focus_quality") {
                    Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                        FocusQualityGridCard(
                            focusQuality = focusQuality,
                            accentColor = activeAccentColor,
                        )
                    }
                }
            }

            // 10. D-Day Daily Pace Cards (shown whenever active D-Day goals have target hours)
            if (uiState.dDayPaceReadouts.isNotEmpty()) {
                item(key = "insights_dday_header") {
                    Text(
                        text = "D-Day Daily Pace",
                        style = typography.title,
                        color = palette.inkPrimary,
                        modifier = Modifier
                            .padding(horizontal = overviewHorizontalMargin)
                            .padding(top = 4.dp),
                    )
                }
                items(
                    items = uiState.dDayPaceReadouts,
                    key = { readout -> "dday_${readout.goalId}" },
                ) { readout ->
                    Box(modifier = Modifier.padding(horizontal = overviewHorizontalMargin)) {
                        DDayPaceCard(readout = readout)
                    }
                }
            }
        }

        // Subtle spacing guard at list bottom
        item(key = "insights_bottom_spacer") {
            Spacer(modifier = Modifier.height(4.dp))
        }
    }

    // Monthly Chronicle Day Check-In Sheet
    if (selectedChronicleDay != null) {
        val dayKey = selectedChronicleDay.dayKey
        DailyCheckInSheet(
            todayKey = dayKey,
            existingCheckIn = uiState.chronicleCheckInsByDay[dayKey],
            contextSummary = formatChronicleDayContextSummary(selectedChronicleDay),
            defaultIncludeSleep = uiState.chronicleMode == ChronicleMetricMode.SLEEP,
            onDismiss = { selectedChronicleDayKeyValue = null },
            onSave = { energy, sleep, bedtime, wake, note ->
                onSaveChronicleCheckIn(dayKey, energy, sleep, bedtime, wake, note)
            },
            onClear = {
                onDeleteChronicleCheckIn(dayKey)
            },
        )
    }
}

/**
 * Pure luxury tonal elevation card (`palette.raised`, ZERO harsh outer border, crisp `22.dp`
 * inner padding, ZERO backdrop blur).
 */
@Composable
private fun InsightsCardSurface(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(22.dp),
    content: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val shapes = StudyTrackerThemeTokens.shapes

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shapes.card)
            .background(palette.raised, shapes.card)
            .padding(contentPadding),
    ) {
        content()
    }
}

@Composable
private fun TodayJumpChip(onClick: () -> Unit) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 36.dp)
            .tactilePressScale(interactionSource = interactionSource)
            .clip(shapes.pill)
            .background(palette.accentContainer, shapes.pill)
            .semantics { contentDescription = "Jump to current period" }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Jump to current period",
                onClick = {
                    haptic.modeDetent()
                    onClick()
                },
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Today",
            style = typography.label,
            color = palette.accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun RangeStepperRow(
    rangeLabel: String,
    canNavigateNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperIconButton(
            contentDesc = "Previous period",
            enabled = true,
            onClick = {
                haptic.modeDetent()
                onPrevious()
            },
            shape = shapes.control,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = null,
                tint = palette.inkPrimary,
                modifier = Modifier.size(22.dp),
            )
        }

        Text(
            text = rangeLabel,
            style = typography.sectionLabel.copy(fontFeatureSettings = "tnum, lnum"),
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )

        StepperIconButton(
            contentDesc = "Next period",
            enabled = canNavigateNext,
            onClick = {
                if (canNavigateNext) {
                    haptic.modeDetent()
                    onNext()
                }
            },
            shape = shapes.control,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (canNavigateNext) palette.inkPrimary else palette.inkTertiary.copy(alpha = 0.40f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun StepperIconButton(
    contentDesc: String,
    enabled: Boolean,
    onClick: () -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
    icon: @Composable () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(48.dp)
            .tactilePressScale(enabled = enabled, interactionSource = interactionSource)
            .clip(shape)
            .background(if (enabled) palette.raised else Color.Transparent, shape)
            .semantics { contentDescription = contentDesc }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

@Composable
private fun SubjectFilterStrip(
    subjects: List<InsightsFilterSubject>,
    selectedSubjectId: String?,
    onSelectSubject: (String?) -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val haptic = LocalHapticEngine.current

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "filter_all") {
            SubjectFilterChip(
                label = "All",
                dotColor = null,
                accentColor = palette.accent,
                isSelected = selectedSubjectId == null,
                onClick = {
                    if (selectedSubjectId != null) {
                        haptic.subtleTap()
                        onSelectSubject(null)
                    }
                },
            )
        }
        items(
            items = subjects,
            key = { it.id },
        ) { subject ->
            val slot = StudyTrackerThemeTokens.subjectColorFor(subject.colorSlotIndex)
            val isSelected = selectedSubjectId == subject.id
            SubjectFilterChip(
                label = subject.name,
                dotColor = slot.accent,
                accentColor = slot.accent,
                isSelected = isSelected,
                onClick = {
                    haptic.subtleTap()
                    onSelectSubject(if (isSelected) null else subject.id)
                },
            )
        }
    }
}

@Composable
private fun SubjectFilterChip(
    label: String,
    dotColor: Color?,
    accentColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val interactionSource = remember { MutableInteractionSource() }

    val bgColor by animateColorAsState(
        targetValue = if (isSelected) accentColor.copy(alpha = if (palette.isDark) 0.22f else 0.14f) else palette.raised,
        animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
        label = "subjectChipBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) palette.inkPrimary else palette.inkSecondary,
        animationSpec = tween(160, easing = StudyTrackerMotion.DecelerateEasing),
        label = "subjectChipText",
    )

    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 38.dp)
            .tactilePressScale(interactionSource = interactionSource)
            .clip(shapes.chip)
            .background(bgColor, shapes.chip)
            .semantics { selected = isSelected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClickLabel = if (isSelected) "Clear $label filter" else "Filter insights by $label",
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor, CircleShape),
            )
        }
        Text(
            text = label,
            style = typography.label,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Pure formatting helpers for guilt-free Weekly Consistency & Forgiving Streak hero badges.
 */
internal fun formatWeeklyConsistencyLabel(momentum: MomentumMetrics): String {
    val pct = (momentum.weeklyConsistencyRatio * 100f).roundToInt().coerceIn(0, 100)
    return "${momentum.weeklyActiveDays}/${momentum.weeklyTargetDays} days · $pct% this week"
}

internal fun formatForgivingStreakLabel(momentum: MomentumMetrics): String =
    "${momentum.forgivingStreakDays}d forgiving streak"

internal fun formatGraceRemainingLabel(
    graceDaysPerWeek: Int,
    graceDaysUsedThisWeek: Int,
): String? {
    if (graceDaysPerWeek <= 0) return null
    val graceLeft = (graceDaysPerWeek - graceDaysUsedThisWeek).coerceAtLeast(0)
    return when {
        graceLeft == 1 -> "1 grace day left this week"
        graceLeft > 1 -> "$graceLeft grace days left this week"
        else -> "Grace day used this week"
    }
}

/**
 * Apple-Fitness Hero Summary Card:
 * `144.dp` [ConicalActivityRing] (>100% overlap drop-shadow) + [RollingTabularText] total duration,
 * period delta badge, guilt-free Weekly Consistency %, Forgiving Streak + grace day badge,
 * and `tnum` Daily Avg / Active Days / Sessions.
 */
@Composable
private fun HeroSummaryCard(
    breakdown: PeriodBreakdown,
    momentum: MomentumMetrics?,
    forgivingGraceDaysPerWeek: Int,
    period: AnalyticsPeriod,
    goalProgress: Float,
    periodGoalMs: Long,
    accentColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val density = LocalDensity.current

    val goalPercent = (goalProgress * 100f).roundToInt()
    val totalFormatted = remember(breakdown.totalActiveMs) {
        DurationFormatter.formatCompact(breakdown.totalActiveMs)
    }
    val endRingColor = remember(accentColor, palette.isDark) {
        lerp(accentColor, Color.White, if (palette.isDark) 0.28f else 0.18f)
    }
    val clampedRingDensity = remember(density) {
        Density(density = density.density, fontScale = density.fontScale.coerceAtMost(1.20f))
    }
    val ringSummary = "Period goal ring: $goalPercent percent complete, " +
        "${formatSpokenDuration(breakdown.totalActiveMs, includeSeconds = false)} of " +
        formatSpokenDuration(periodGoalMs, includeSeconds = false)

    InsightsCardSurface {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackHeroVertically = density.fontScale >= 1.35f && maxWidth < 360.dp

                val ringComposable: @Composable () -> Unit = {
                    ConicalActivityRing(
                        progress = goalProgress,
                        size = if (stackHeroVertically) 132.dp else 144.dp,
                        strokeWidth = 14.dp,
                        startColor = accentColor,
                        endColor = endRingColor,
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            contentDescription = ringSummary
                        },
                    ) {
                        CompositionLocalProvider(LocalDensity provides clampedRingDensity) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "$goalPercent%",
                                    style = typography.metric.copy(fontSize = 24.sp),
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    text = "of ${DurationFormatter.formatCompact(periodGoalMs)}",
                                    style = typography.caption,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                val summaryColumn: @Composable (Modifier) -> Unit = { colModifier ->
                    Column(
                        modifier = colModifier,
                        horizontalAlignment = if (stackHeroVertically) Alignment.CenterHorizontally else Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "${periodDisplayLabel(period)} total",
                            style = typography.label,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        RollingTabularText(
                            textProvider = { totalFormatted },
                            style = typography.metric,
                            color = palette.inkPrimary,
                            autoSizeMinFontSize = 20.sp,
                        )

                        // Prior-period delta pill (calm positive green or neutral inkSecondary — zero guilt red).
                        if (breakdown.priorPeriodActiveMs > 0L) {
                            val deltaSigned = DurationFormatter.formatSignedDelta(breakdown.deltaMs)
                            val pctText = breakdown.deltaPercent?.let { pct ->
                                val rounded = pct.roundToInt()
                                if (rounded > 0) " · +$rounded%" else " · $rounded%"
                            } ?: ""
                            val isPositive = breakdown.deltaMs >= 0L
                            Text(
                                text = "$deltaSigned$pctText vs prev",
                                style = typography.caption,
                                color = if (isPositive) palette.positive else palette.inkSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Guilt-free Weekly Consistency % + Forgiving Streak + subtle grace badge
                        if (momentum != null) {
                            Column(
                                horizontalAlignment = if (stackHeroVertically) Alignment.CenterHorizontally else Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(shapes.chip)
                                        .background(palette.elevated, shapes.chip)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (momentum.weeklyActiveDays > 0) palette.positive else palette.inkTertiary,
                                                CircleShape,
                                            ),
                                    )
                                    Text(
                                        text = formatWeeklyConsistencyLabel(momentum),
                                        style = typography.caption.copy(fontFeatureSettings = "tnum, lnum"),
                                        color = palette.inkPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                val graceBadge = formatGraceRemainingLabel(
                                    graceDaysPerWeek = forgivingGraceDaysPerWeek,
                                    graceDaysUsedThisWeek = momentum.graceDaysUsedThisWeek,
                                )
                                Text(
                                    text = formatForgivingStreakLabel(momentum),
                                    style = typography.caption.copy(fontFeatureSettings = "tnum, lnum"),
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (graceBadge != null) {
                                    Text(
                                        text = graceBadge,
                                        style = typography.caption,
                                        color = palette.inkTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (stackHeroVertically) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        ringComposable()
                        summaryColumn(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ringComposable()
                        summaryColumn(Modifier.weight(1f))
                    }
                }
            }

            HairlineDivider()

            // 3-column tabular KPI strip (IntrinsicSize.Min prevents clipping at 1.5x font scale)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HeroKpiColumn(
                    label = if (period == AnalyticsPeriod.DAY) "Longest Block" else "Daily Avg",
                    value = if (period == AnalyticsPeriod.DAY) {
                        DurationFormatter.formatCompact(breakdown.longestUninterruptedMs)
                    } else {
                        DurationFormatter.formatCompact(breakdown.dailyAverageMs)
                    },
                    modifier = Modifier.weight(1f),
                )
                VerticalHairlineDivider(topIndent = 4.dp, bottomIndent = 4.dp)
                HeroKpiColumn(
                    label = "Active Days",
                    value = "${breakdown.activeDays}/${breakdown.totalDaysInRange}",
                    modifier = Modifier.weight(1f),
                )
                VerticalHairlineDivider(topIndent = 4.dp, bottomIndent = 4.dp)
                HeroKpiColumn(
                    label = "Sessions",
                    value = "${breakdown.totalSessions}",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroKpiColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = typography.capsuleTimer,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = typography.caption,
            color = palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Interactive Study Trend & Momentum Card:
 * [StudyTrendChartCanvas] + compact `SMA_7`, `SMA_30`, Momentum Ratio (`1.14×`), and `CR_30` pills.
 */
@Composable
private fun StudyTrendAndMomentumCard(
    breakdown: PeriodBreakdown,
    momentum: MomentumMetrics?,
    period: AnalyticsPeriod,
    dailyGoalMs: Long,
    seriesSma7Ms: List<Long>,
    accentColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val showSmaLegend = (period == AnalyticsPeriod.WEEK || period == AnalyticsPeriod.MONTH) &&
        seriesSma7Ms.any { it > 0L }

    InsightsCardSurface {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Study Trend",
                    style = typography.title,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (showSmaLegend) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 12.dp, height = 2.5.dp)
                                .clip(CircleShape)
                                .background(palette.positive),
                        )
                        Text(
                            text = "7d SMA",
                            style = typography.caption,
                            color = palette.inkSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            StudyTrendChartCanvas(
                buckets = breakdown.series,
                period = period,
                dailyGoalMs = dailyGoalMs,
                dailyAverageMs = breakdown.dailyAverageMs,
                accentColor = accentColor,
                seriesSma7Ms = seriesSma7Ms,
                showSma7Curve = showSmaLegend,
            )

            if (momentum != null) {
                HairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MomentumStatPill(
                        label = "SMA 7d",
                        value = DurationFormatter.formatCompact(momentum.sma7Ms),
                        modifier = Modifier.weight(1f),
                    )
                    MomentumStatPill(
                        label = "SMA 30d",
                        value = DurationFormatter.formatCompact(momentum.sma30Ms),
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val ratio = momentum.momentumRatio
                    val ratioText = ratio?.let { r ->
                        String.format(Locale.US, "%.2f×", r)
                    } ?: "—"
                    val ratioColor = when {
                        ratio == null -> palette.inkSecondary
                        ratio >= 1.0f -> palette.positive
                        else -> palette.inkPrimary
                    }
                    MomentumStatPill(
                        label = "Momentum",
                        value = ratioText,
                        valueColor = ratioColor,
                        modifier = Modifier.weight(1f),
                    )
                    val crPct = (momentum.consistencyRate30 * 100f).roundToInt().coerceIn(0, 100)
                    MomentumStatPill(
                        label = "CR 30d",
                        value = "$crPct%",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MomentumStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = StudyTrackerThemeTokens.palette.inkPrimary,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = modifier
            .clip(shapes.chip)
            .background(palette.elevated, shapes.chip)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = typography.caption,
            color = palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = typography.label.copy(fontFeatureSettings = "tnum, lnum"),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Subject Breakdown Card:
 * Multi-segment G2 squircle distribution bar + ranked subject rows with exact-100% Hamilton
 * percentages, durations, drift pp, and 1-tap row filter!
 */
@Composable
private fun SubjectBreakdownCard(
    shares: List<SubjectShare>,
    selectedSubjectId: String?,
    onToggleSubject: (String) -> Unit,
    onClearFilter: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current

    val segmentColors = shares.map { share ->
        StudyTrackerThemeTokens.subjectColorFor(share.colorSlotIndex).accent
    }

    val distributionSummary = remember(shares) {
        val topParts = shares.take(3).joinToString(", ") { "${it.subjectName} ${it.sharePercent} percent" }
        "Subject distribution across ${shares.size} ${if (shares.size == 1) "subject" else "subjects"}: $topParts"
    }

    InsightsCardSurface {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Subject Breakdown",
                    style = typography.title,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (selectedSubjectId != null) {
                    val interactionSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(shapes.pill)
                            .background(palette.elevated, shapes.pill)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "Clear subject filter",
                                onClick = {
                                    haptic.subtleTap()
                                    onClearFilter()
                                },
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Clear filter",
                            style = typography.caption,
                            color = palette.inkSecondary,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            // Multi-segment G2 squircle proportional distribution bar
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .semantics { contentDescription = distributionSummary },
            ) {
                val gapPx = 2.dp.toPx()
                val visibleCount = shares.size
                val totalGap = gapPx * (visibleCount - 1).coerceAtLeast(0)
                val usableWidth = (size.width - totalGap).coerceAtLeast(1f)
                val cornerPx = size.height / 2f
                var cursorX = 0f

                for (i in shares.indices) {
                    val fraction = shares[i].shareFraction.coerceIn(0f, 1f)
                    val segWidth = if (i == shares.lastIndex) {
                        (size.width - cursorX).coerceAtLeast(3.dp.toPx())
                    } else {
                        (usableWidth * fraction).coerceAtLeast(3.dp.toPx())
                    }
                    val clampedW = segWidth.coerceAtMost((size.width - cursorX).coerceAtLeast(0f))
                    if (clampedW > 0f) {
                        drawStudySquircle(
                            color = segmentColors[i],
                            topLeft = Offset(cursorX, 0f),
                            size = Size(clampedW, size.height),
                            topLeftCornerPx = cornerPx.coerceAtMost(clampedW / 2f),
                        )
                    }
                    cursorX += clampedW + gapPx
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                shares.forEachIndexed { index, share ->
                    val colorSlot = StudyTrackerThemeTokens.subjectColorFor(share.colorSlotIndex)
                    val isSelected = selectedSubjectId == share.subjectId
                    SubjectBreakdownRow(
                        share = share,
                        accentColor = colorSlot.accent,
                        isSelected = isSelected,
                        onClick = {
                            haptic.subtleTap()
                            onToggleSubject(share.subjectId)
                        },
                    )
                    if (index < shares.lastIndex) {
                        HairlineDivider(startIndent = 20.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectBreakdownRow(
    share: SubjectShare,
    accentColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val interactionSource = remember { MutableInteractionSource() }

    val rowBg by animateColorAsState(
        targetValue = if (isSelected) accentColor.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = tween(150, easing = StudyTrackerMotion.DecelerateEasing),
        label = "breakdownRowBg",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(shapes.chip)
            .background(rowBg, shapes.chip)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = if (isSelected) "Clear ${share.subjectName} filter" else "Filter insights by ${share.subjectName}",
                onClick = onClick,
            )
            .padding(vertical = 12.dp, horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor, CircleShape),
            )
            Text(
                text = share.subjectName,
                style = typography.sectionLabel,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = DurationFormatter.formatCompact(share.activeMs),
                style = typography.capsuleTimer,
                color = palette.inkPrimary,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = "${share.sharePercent}%",
                style = typography.bodyCompact,
                color = palette.inkSecondary,
                maxLines = 1,
                softWrap = false,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sessionLabel = if (share.sessionCount == 1) "1 session" else "${share.sessionCount} sessions"
            Text(
                text = sessionLabel,
                style = typography.caption,
                color = palette.inkTertiary,
            )

            val drift = share.driftTenthsPp
            if (drift != null && drift != 0) {
                val sign = if (drift > 0) "+" else "-"
                val formattedPp = String.format(Locale.US, "%s%.1fpp", sign, abs(drift) / 10.0)
                Text(
                    text = formattedPp,
                    style = typography.caption,
                    color = if (drift > 0) palette.positive else palette.inkTertiary,
                )
            }
        }
    }
}

/**
 * Focus Quality 2×2 Editorial Grid inside a single hairline-divided G2 squircle card
 * (zero nested cards!):
 * - Median Block (w/ P90 subtitle)
 * - Longest Uninterrupted
 * - Deep Work (`>=25m` / `>=45m`)
 * - Pauses / hr + `<10m` Fragmentation indicator
 */
@Composable
private fun FocusQualityGridCard(
    focusQuality: FocusQualityMetrics,
    accentColor: Color,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography

    val dwr25Pct = (focusQuality.deepWorkRatio25m * 100f).roundToInt().coerceIn(0, 100)
    val dwr45Pct = (focusQuality.deepWorkRatio45m * 100f).roundToInt().coerceIn(0, 100)
    val frag10Pct = (focusQuality.microFragmentationRatio * 100f).roundToInt().coerceIn(0, 100)
    val pausesPerHrText = focusQuality.pausesPerHour?.let { rate ->
        String.format(Locale.US, "%.1f /hr", rate)
    } ?: "—"

    InsightsCardSurface {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = "Focus Quality",
                style = typography.title,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Row 1: Median Block | Longest Uninterrupted (IntrinsicSize.Min prevents 1.5x clipping)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = 68.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FocusQualityCell(
                    label = "Median Block",
                    primaryValue = DurationFormatter.formatCompact(focusQuality.medianBlockMs),
                    secondaryText = "P90 · ${DurationFormatter.formatCompact(focusQuality.p90BlockMs)}",
                    modifier = Modifier.weight(1f),
                )
                VerticalHairlineDivider(topIndent = 4.dp, bottomIndent = 4.dp)
                FocusQualityCell(
                    label = "Longest Uninterrupted",
                    primaryValue = DurationFormatter.formatCompact(focusQuality.longestUninterruptedMs),
                    secondaryText = "${focusQuality.totalSessions} sessions",
                    modifier = Modifier.weight(1f),
                )
            }

            HairlineDivider()

            // Row 2: Deep Work (>=25m / >=45m) | Pauses/hr + <10m Fragmentation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = 72.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Deep Work",
                        style = typography.caption,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$dwr25Pct% ≥25m",
                        style = typography.sectionLabel.copy(fontFeatureSettings = "tnum, lnum"),
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Micro proportional deep-work bar
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .semantics {
                                contentDescription = "Deep work ratio: $dwr25Pct percent at least 25 minutes, $dwr45Pct percent at least 45 minutes"
                            },
                    ) {
                        val corner = size.height / 2f
                        drawStudySquircle(
                            color = palette.elevated,
                            size = size,
                            topLeftCornerPx = corner,
                        )
                        val fill25 = size.width * focusQuality.deepWorkRatio25m.coerceIn(0f, 1f)
                        if (fill25 > 0f) {
                            drawStudySquircle(
                                color = accentColor.copy(alpha = 0.55f),
                                size = Size(fill25, size.height),
                                topLeftCornerPx = corner,
                            )
                        }
                        val fill45 = size.width * focusQuality.deepWorkRatio45m.coerceIn(0f, 1f)
                        if (fill45 > 0f) {
                            drawStudySquircle(
                                color = accentColor,
                                size = Size(fill45, size.height),
                                topLeftCornerPx = corner,
                            )
                        }
                    }
                    Text(
                        text = "$dwr45Pct% ≥45m",
                        style = typography.caption,
                        color = palette.inkSecondary,
                        maxLines = 1,
                    )
                }

                VerticalHairlineDivider(topIndent = 4.dp, bottomIndent = 4.dp)

                FocusQualityCell(
                    label = "Pauses / hr",
                    primaryValue = pausesPerHrText,
                    secondaryText = "<10m frag · $frag10Pct%",
                    secondaryColor = if (frag10Pct >= 25) palette.warning else palette.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FocusQualityCell(
    label: String,
    primaryValue: String,
    secondaryText: String,
    modifier: Modifier = Modifier,
    secondaryColor: Color = StudyTrackerThemeTokens.palette.inkSecondary,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            style = typography.caption,
            color = palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = primaryValue,
            style = typography.sectionLabel.copy(fontFeatureSettings = "tnum, lnum"),
            color = palette.inkPrimary,
            maxLines = 1,
        )
        Text(
            text = secondaryText,
            style = typography.caption,
            color = secondaryColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Deterministic D-Day Daily Pace Card:
 * Progress bar, completed vs remaining hours, required daily pace vs 7d rolling pace,
 * and crisp signed delta (`+0.4h/d ahead` / `-0.3h/d behind`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DDayPaceCard(readout: DDayPaceReadout) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val wrapHeader = LocalDensity.current.fontScale >= 1.3f

    val countdownLabel = when {
        readout.daysLeft > 0 -> "D-${readout.daysLeft}"
        readout.daysLeft == 0 -> "D-Day"
        else -> "D+${-readout.daysLeft}"
    }
    val statusTint = if (readout.isOnTrack) palette.positive else palette.warning
    val statusContainer = statusTint.copy(alpha = if (palette.isDark) 0.16f else 0.12f)
    val progressPct = (readout.progressFraction * 100f).roundToInt().coerceIn(0, 100)

    InsightsCardSurface {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (wrapHeader) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(palette.accentContainer, shapes.chip)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = countdownLabel,
                            style = typography.caption,
                            color = palette.accent,
                            maxLines = 1,
                        )
                    }

                    Text(
                        text = readout.title,
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Box(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(statusContainer, shapes.chip)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = readout.formattedPaceDelta,
                            style = typography.caption,
                            color = statusTint,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(palette.accentContainer, shapes.chip)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = countdownLabel,
                            style = typography.caption,
                            color = palette.accent,
                            maxLines = 1,
                        )
                    }

                    Text(
                        text = readout.title,
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    Box(
                        modifier = Modifier
                            .clip(shapes.chip)
                            .background(statusContainer, shapes.chip)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = readout.formattedPaceDelta,
                            style = typography.caption,
                            color = statusTint,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Progress bar
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .semantics {
                        contentDescription = "${readout.title} progress: $progressPct percent of target hours completed"
                    },
            ) {
                val corner = size.height / 2f
                drawStudySquircle(
                    color = palette.elevated,
                    size = size,
                    topLeftCornerPx = corner,
                )
                val fillW = (size.width * readout.progressFraction.coerceIn(0f, 1f))
                if (fillW > 0f) {
                    drawStudySquircle(
                        color = statusTint,
                        size = Size(fillW.coerceAtLeast(4.dp.toPx()).coerceAtMost(size.width), size.height),
                        topLeftCornerPx = corner,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = String.format(
                        Locale.US,
                        "%.1fh / %.0fh completed",
                        readout.completedHours,
                        readout.targetTotalHours,
                    ),
                    style = typography.bodyCompact,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = String.format(Locale.US, "%.1fh left", readout.remainingHours),
                    style = typography.caption,
                    color = palette.inkSecondary,
                    maxLines = 1,
                )
            }

            HairlineDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = 42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HeroKpiColumn(
                    label = "Need (${readout.remainingStudyDays}d)",
                    value = String.format(Locale.US, "%.1fh/d", readout.requiredDailyHours),
                    modifier = Modifier.weight(1f),
                )
                VerticalHairlineDivider(topIndent = 4.dp, bottomIndent = 4.dp)
                HeroKpiColumn(
                    label = "7d Rolling Pace",
                    value = String.format(Locale.US, "%.1fh/d", readout.rolling7dDailyHours),
                    modifier = Modifier.weight(1f),
                )
                VerticalHairlineDivider(topIndent = 4.dp, bottomIndent = 4.dp)
                HeroKpiColumn(
                    label = "14d Avg",
                    value = String.format(Locale.US, "%.1fh/d", readout.rolling14dDailyHours),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun viewModeDisplayLabel(mode: InsightsViewMode): String = when (mode) {
    InsightsViewMode.OVERVIEW -> "Overview"
    InsightsViewMode.CHRONICLE -> "Chronicle"
}

private fun chronicleModeDisplayLabel(mode: ChronicleMetricMode): String = when (mode) {
    ChronicleMetricMode.STUDY -> "Study"
    ChronicleMetricMode.SLEEP -> "Sleep"
}

internal fun formatChronicleDayContextSummary(row: ChronicleDayRow): String? {
    val parts = ArrayList<String>(4)
    if (row.studyDurationMs > 0L) {
        parts += "Studied ${DurationFormatter.formatCompact(row.studyDurationMs, showSecondsUnderMinute = false)}"
    }
    if (row.totalActiveHabitsCount > 0 && row.completedHabitsCount > 0) {
        parts += "${row.completedHabitsCount}/${row.totalActiveHabitsCount} habits"
    }
    if (row.isRestDay) {
        parts += "Rest day"
    }
    if (row.dDayTitle != null) {
        parts += "D-Day · ${row.dDayTitle}"
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun periodDisplayLabel(period: AnalyticsPeriod): String = when (period) {
    AnalyticsPeriod.DAY -> "Day"
    AnalyticsPeriod.WEEK -> "Week"
    AnalyticsPeriod.MONTH -> "Month"
    AnalyticsPeriod.YEAR -> "Year"
}

private fun periodLowerName(period: AnalyticsPeriod): String = when (period) {
    AnalyticsPeriod.DAY -> "day"
    AnalyticsPeriod.WEEK -> "week"
    AnalyticsPeriod.MONTH -> "month"
    AnalyticsPeriod.YEAR -> "year"
}
