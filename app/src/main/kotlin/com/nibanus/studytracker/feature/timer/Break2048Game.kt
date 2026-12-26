package com.nibanus.studytracker.feature.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import com.nibanus.studytracker.core.designsystem.theme.TABULAR_NUMERALS_FEATURE
import kotlin.math.abs
import kotlin.random.Random

/**
 * Cardinal swipe direction for [Break2048Engine].
 */
enum class SwipeDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT,
}

/**
 * Immutable 4×4 Zen Break 2048 board snapshot (`grid` stored row-major, length 16).
 */
@Immutable
data class Break2048State(
    val grid: List<Int> = List(BOARD_CELL_COUNT) { 0 },
    val score: Int = 0,
    val bestTile: Int = 0,
    val isGameOver: Boolean = false,
    val moveCount: Int = 0,
) {
    init {
        require(grid.size == BOARD_CELL_COUNT) {
            "Break2048 grid must have exactly $BOARD_CELL_COUNT cells, got ${grid.size}"
        }
    }

    fun valueAt(row: Int, col: Int): Int = grid[row * BOARD_SIZE + col]

    companion object {
        const val BOARD_SIZE: Int = 4
        const val BOARD_CELL_COUNT: Int = BOARD_SIZE * BOARD_SIZE
    }
}

/**
 * Pure result of applying a single directional swipe to [Break2048State].
 */
@Immutable
data class Break2048MoveResult(
    val state: Break2048State,
    val moved: Boolean,
    val mergedCount: Int,
    val pointsEarned: Int,
)

/**
 * Pure Kotlin, zero-Android-dependency 4×4 2048 rules engine designed for deterministic JVM tests
 * and zero-jank break-time interaction.
 */
object Break2048Engine {

    private const val SIZE: Int = Break2048State.BOARD_SIZE

    /**
     * Starts a fresh 4×4 board with 2 randomly spawned tiles (`2` 90%, `4` 10%).
     */
    fun newGame(random: Random = Random.Default): Break2048State {
        val empty = List(Break2048State.BOARD_CELL_COUNT) { 0 }
        val first = spawnTile(empty, random)
        val second = spawnTile(first, random)
        return Break2048State(
            grid = second,
            score = 0,
            bestTile = second.maxOrNull() ?: 0,
            isGameOver = !canMove(second),
            moveCount = 0,
        )
    }

    /**
     * Slides and merges a single 4-element line toward index `0`.
     * Enforces standard 2048 single-merge-per-tile rules (e.g. `[2, 2, 2, 2]` -> `[4, 4, 0, 0]`,
     * `[4, 2, 2, 0]` -> `[4, 4, 0, 0]`, never double-merging in one swipe).
     */
    fun slideLine(line: List<Int>): LineSlideResult {
        require(line.size == SIZE) { "Line must have length $SIZE" }
        val nonZero = line.filter { it > 0 }
        val merged = ArrayList<Int>(SIZE)
        var points = 0
        var mergeCount = 0
        var i = 0
        while (i < nonZero.size) {
            if (i + 1 < nonZero.size && nonZero[i] == nonZero[i + 1]) {
                val combined = nonZero[i] * 2
                merged.add(combined)
                points += combined
                mergeCount++
                i += 2
            } else {
                merged.add(nonZero[i])
                i += 1
            }
        }
        while (merged.size < SIZE) {
            merged.add(0)
        }
        return LineSlideResult(
            line = merged,
            pointsEarned = points,
            mergedCount = mergeCount,
        )
    }

    /**
     * Applies [direction] to [state]. If no tiles shift or merge, returns `moved = false`
     * without spawning a new tile. Otherwise spawns 1 tile into an empty slot and updates
     * `score`, `bestTile`, and `isGameOver`.
     */
    fun move(
        state: Break2048State,
        direction: SwipeDirection,
        random: Random = Random.Default,
    ): Break2048MoveResult {
        if (state.isGameOver) {
            return Break2048MoveResult(
                state = state,
                moved = false,
                mergedCount = 0,
                pointsEarned = 0,
            )
        }

        val next = IntArray(Break2048State.BOARD_CELL_COUNT)
        var totalPoints = 0
        var totalMerges = 0

        for (i in 0 until SIZE) {
            val extracted = extractLine(state.grid, direction, i)
            val slid = slideLine(extracted)
            totalPoints += slid.pointsEarned
            totalMerges += slid.mergedCount
            writeLine(next, direction, i, slid.line)
        }

        val moved = next.indices.any { next[it] != state.grid[it] }
        if (!moved) {
            val stuck = !canMove(state.grid)
            return Break2048MoveResult(
                state = if (stuck != state.isGameOver) state.copy(isGameOver = stuck) else state,
                moved = false,
                mergedCount = 0,
                pointsEarned = 0,
            )
        }

        val afterSpawn = spawnTile(next.toList(), random)
        val nextScore = state.score + totalPoints
        val nextBest = maxOf(state.bestTile, afterSpawn.maxOrNull() ?: 0)
        val nextState = Break2048State(
            grid = afterSpawn,
            score = nextScore,
            bestTile = nextBest,
            isGameOver = !canMove(afterSpawn),
            moveCount = state.moveCount + 1,
        )
        return Break2048MoveResult(
            state = nextState,
            moved = true,
            mergedCount = totalMerges,
            pointsEarned = totalPoints,
        )
    }

    /**
     * Spawns a single new tile (`2` with 90% probability, `4` with 10%) in a random empty cell.
     * Returns [grid] unchanged when the board is completely full.
     */
    fun spawnTile(
        grid: List<Int>,
        random: Random = Random.Default,
    ): List<Int> {
        val emptyIndices = ArrayList<Int>(Break2048State.BOARD_CELL_COUNT)
        for (idx in grid.indices) {
            if (grid[idx] == 0) emptyIndices.add(idx)
        }
        if (emptyIndices.isEmpty()) return grid
        val chosenIdx = emptyIndices[random.nextInt(emptyIndices.size)]
        val newValue = if (random.nextFloat() < 0.9f) 2 else 4
        return grid.toMutableList().apply { this[chosenIdx] = newValue }
    }

    /**
     * Returns `true` if at least one empty cell or one adjacent equal pair exists.
     */
    fun canMove(grid: List<Int>): Boolean {
        if (grid.any { it == 0 }) return true
        for (r in 0 until SIZE) {
            for (c in 0 until SIZE) {
                val v = grid[r * SIZE + c]
                if (c + 1 < SIZE && grid[r * SIZE + c + 1] == v) return true
                if (r + 1 < SIZE && grid[(r + 1) * SIZE + c] == v) return true
            }
        }
        return false
    }

    private fun extractLine(grid: List<Int>, direction: SwipeDirection, index: Int): List<Int> =
        when (direction) {
            SwipeDirection.LEFT -> List(SIZE) { c -> grid[index * SIZE + c] }
            SwipeDirection.RIGHT -> List(SIZE) { c -> grid[index * SIZE + (SIZE - 1 - c)] }
            SwipeDirection.UP -> List(SIZE) { r -> grid[r * SIZE + index] }
            SwipeDirection.DOWN -> List(SIZE) { r -> grid[(SIZE - 1 - r) * SIZE + index] }
        }

    private fun writeLine(target: IntArray, direction: SwipeDirection, index: Int, line: List<Int>) {
        when (direction) {
            SwipeDirection.LEFT -> for (c in 0 until SIZE) target[index * SIZE + c] = line[c]
            SwipeDirection.RIGHT -> for (c in 0 until SIZE) target[index * SIZE + (SIZE - 1 - c)] = line[c]
            SwipeDirection.UP -> for (r in 0 until SIZE) target[r * SIZE + index] = line[r]
            SwipeDirection.DOWN -> for (r in 0 until SIZE) target[(SIZE - 1 - r) * SIZE + index] = line[r]
        }
    }

    @Immutable
    data class LineSlideResult(
        val line: List<Int>,
        val pointsEarned: Int,
        val mergedCount: Int,
    )
}

/**
 * Calm, Obsidian-styled Zen 2048 break mini-game strictly time-locked to the active break window.
 *
 * The moment [isTimeLocked] flips to `true` (break countdown reached `0` or break ended),
 * swipe input disables immediately behind a serene `"Break complete — ready to study?"` overlay.
 */
@Composable
fun Break2048Board(
    isTimeLocked: Boolean,
    subjectAccent: Color,
    subjectContainer: Color,
    subjectOnContainer: Color,
    onReturnToStudy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes
    val haptic = LocalHapticEngine.current
    val density = LocalDensity.current

    var gameState by remember { mutableStateOf(Break2048Engine.newGame()) }
    val swipeThresholdPx = with(density) { 28.dp.toPx() }

    Column(
        modifier = modifier
            .widthIn(max = 340.dp)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Compact Score + Best + Reset header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScoreBadgePill(
                    label = "SCORE",
                    value = gameState.score.toString(),
                )
                ScoreBadgePill(
                    label = "BEST",
                    value = gameState.bestTile.toString(),
                )
            }

            Row(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(shapes.chip)
                    .background(palette.raised)
                    .border(0.5.dp, palette.hairline, shapes.chip)
                    .tactilePressScale(pressedScale = 0.94f, enabled = !isTimeLocked)
                    .semantics { contentDescription = "Reset 2048 board" }
                    .clickable(enabled = !isTimeLocked, role = Role.Button) {
                        haptic.subtleTap()
                        gameState = Break2048Engine.newGame()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = if (isTimeLocked) palette.inkTertiary else palette.inkSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Reset",
                    style = typography.caption,
                    color = if (isTimeLocked) palette.inkTertiary else palette.inkSecondary,
                )
            }
        }

        // 4×4 Tactile Swipe Board
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shapes.card)
                .background(if (palette.isDark) palette.raised else palette.elevated)
                .border(0.5.dp, palette.hairline, shapes.card)
                .pointerInput(isTimeLocked) {
                    if (isTimeLocked) return@pointerInput
                    var dragX = 0f
                    var dragY = 0f
                    var handledThisGesture = false
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                            handledThisGesture = false
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            if (handledThisGesture) return@detectDragGestures
                            dragX += dragAmount.x
                            dragY += dragAmount.y
                            if (abs(dragX) >= swipeThresholdPx || abs(dragY) >= swipeThresholdPx) {
                                handledThisGesture = true
                                val dir = if (abs(dragX) >= abs(dragY)) {
                                    if (dragX > 0f) SwipeDirection.RIGHT else SwipeDirection.LEFT
                                } else {
                                    if (dragY > 0f) SwipeDirection.DOWN else SwipeDirection.UP
                                }
                                val result = Break2048Engine.move(gameState, dir)
                                gameState = result.state
                                when {
                                    !result.moved -> haptic.actionRejected()
                                    result.mergedCount > 0 -> haptic.modeDetent()
                                    else -> haptic.subtleTap()
                                }
                            }
                        },
                    )
                },
        ) {
            val boardPadding = 8.dp
            val cellGap = 7.dp
            val cellSize = ((maxWidth - boardPadding * 2 - cellGap * 3) / 4f).coerceAtLeast(40.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(boardPadding),
                verticalArrangement = Arrangement.spacedBy(cellGap),
            ) {
                for (row in 0 until Break2048State.BOARD_SIZE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(cellGap),
                    ) {
                        for (col in 0 until Break2048State.BOARD_SIZE) {
                            val value = gameState.valueAt(row, col)
                            Break2048Tile(
                                value = value,
                                subjectAccent = subjectAccent,
                                subjectContainer = subjectContainer,
                                modifier = Modifier.size(cellSize),
                            )
                        }
                    }
                }
            }

            // Strict Break Time-Lock Overlay (never doom-play past break!)
            if (isTimeLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (palette.isDark) {
                                Color.Black.copy(alpha = 0.80f)
                            } else {
                                palette.ground.copy(alpha = 0.90f)
                            },
                        )
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "Break complete — ready to study?",
                            style = typography.title,
                            color = palette.inkPrimary,
                        )
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.pill)
                                .background(subjectContainer)
                                .border(0.5.dp, subjectAccent.copy(alpha = 0.55f), shapes.pill)
                                .tactilePressScale(pressedScale = 0.95f)
                                .clickable(role = Role.Button, onClick = onReturnToStudy)
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Back to Study",
                                style = typography.label,
                                color = subjectOnContainer,
                            )
                        }
                    }
                }
            } else if (gameState.isGameOver) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (palette.isDark) {
                                Color.Black.copy(alpha = 0.72f)
                            } else {
                                palette.ground.copy(alpha = 0.86f)
                            },
                        )
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Board full · Score ${gameState.score}",
                            style = typography.title,
                            color = palette.inkPrimary,
                        )
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shapes.pill)
                                .background(palette.accent)
                                .tactilePressScale(pressedScale = 0.95f)
                                .clickable(role = Role.Button) {
                                    haptic.modeDetent()
                                    gameState = Break2048Engine.newGame()
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Play Again",
                                style = typography.label,
                                color = palette.onAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreBadgePill(
    label: String,
    value: String,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    Row(
        modifier = Modifier
            .clip(shapes.chip)
            .background(palette.raised)
            .border(0.5.dp, palette.hairline, shapes.chip)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = typography.caption,
            color = palette.inkTertiary,
        )
        Text(
            text = value,
            style = typography.label.copy(fontFeatureSettings = TABULAR_NUMERALS_FEATURE),
            color = palette.inkPrimary,
        )
    }
}

@Composable
private fun Break2048Tile(
    value: Int,
    subjectAccent: Color,
    subjectContainer: Color,
    modifier: Modifier = Modifier,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val shapes = StudyTrackerThemeTokens.shapes

    val bgColor = when (value) {
        0 -> if (palette.isDark) palette.ground.copy(alpha = 0.65f) else palette.ground.copy(alpha = 0.72f)
        2 -> if (palette.isDark) palette.elevated else palette.raised
        4 -> if (palette.isDark) palette.interactive else lerp(palette.raised, subjectContainer, 0.45f)
        8 -> lerp(subjectContainer, subjectAccent, 0.25f)
        16 -> lerp(subjectContainer, subjectAccent, 0.44f)
        32 -> lerp(subjectContainer, subjectAccent, 0.62f)
        64 -> lerp(subjectContainer, subjectAccent, 0.78f)
        128 -> subjectAccent
        256 -> lerp(subjectAccent, palette.positive, 0.30f)
        512 -> lerp(subjectAccent, palette.positive, 0.55f)
        1024 -> lerp(subjectAccent, palette.warning, 0.45f)
        else -> palette.warning
    }

    val textColor = when {
        value == 0 -> Color.Transparent
        value <= 4 -> palette.inkPrimary
        value <= 32 -> if (palette.isDark) Color.White else palette.inkPrimary
        else -> if (palette.isDark) palette.pureOledBlack else Color.White
    }

    val fontSize = when {
        value >= 1024 -> 17.sp
        value >= 128 -> 20.sp
        else -> 24.sp
    }

    Box(
        modifier = modifier
            .clip(shapes.block)
            .background(bgColor)
            .border(
                width = if (value >= 128) 1.dp else 0.5.dp,
                color = if (value >= 64) subjectAccent.copy(alpha = 0.55f) else palette.hairline,
                shape = shapes.block,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (value > 0) {
            Text(
                text = value.toString(),
                style = typography.metric.copy(
                    fontSize = fontSize,
                    lineHeight = fontSize,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TABULAR_NUMERALS_FEATURE,
                ),
                color = textColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
