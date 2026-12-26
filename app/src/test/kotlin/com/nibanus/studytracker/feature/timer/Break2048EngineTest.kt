package com.nibanus.studytracker.feature.timer

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class Break2048EngineTest {

    @Test
    fun newGame_spawnsExactlyTwoValidTilesAndIsNotGameOver() {
        val state = Break2048Engine.newGame(Random(42))
        val nonZero = state.grid.filter { it > 0 }
        assertThat(state.grid).hasSize(16)
        assertThat(nonZero).hasSize(2)
        assertThat(nonZero.all { it == 2 || it == 4 }).isTrue()
        assertThat(state.score).isEqualTo(0)
        assertThat(state.bestTile).isEqualTo(nonZero.max())
        assertThat(state.isGameOver).isFalse()
    }

    @Test
    fun slideLine_preventsDoubleMergeInSingleSwipe() {
        // [2, 2, 2, 2] -> [4, 4, 0, 0] (NOT [8, 0, 0, 0])
        val allTwos = Break2048Engine.slideLine(listOf(2, 2, 2, 2))
        assertThat(allTwos.line).containsExactly(4, 4, 0, 0).inOrder()
        assertThat(allTwos.mergedCount).isEqualTo(2)
        assertThat(allTwos.pointsEarned).isEqualTo(8)

        // [4, 2, 2, 0] -> [4, 4, 0, 0] (newly formed 4 must NOT merge with leading 4)
        val trailingPair = Break2048Engine.slideLine(listOf(4, 2, 2, 0))
        assertThat(trailingPair.line).containsExactly(4, 4, 0, 0).inOrder()
        assertThat(trailingPair.mergedCount).isEqualTo(1)
        assertThat(trailingPair.pointsEarned).isEqualTo(4)

        // [2, 2, 4, 0] -> [4, 4, 0, 0] (newly formed 4 must NOT merge with following 4)
        val leadingPair = Break2048Engine.slideLine(listOf(2, 2, 4, 0))
        assertThat(leadingPair.line).containsExactly(4, 4, 0, 0).inOrder()
        assertThat(leadingPair.mergedCount).isEqualTo(1)
        assertThat(leadingPair.pointsEarned).isEqualTo(4)

        // [2, 0, 2, 2] -> [4, 2, 0, 0] (leftmost pair merges, third 2 slides cleanly behind)
        val tripleWithGap = Break2048Engine.slideLine(listOf(2, 0, 2, 2))
        assertThat(tripleWithGap.line).containsExactly(4, 2, 0, 0).inOrder()
        assertThat(tripleWithGap.mergedCount).isEqualTo(1)
        assertThat(tripleWithGap.pointsEarned).isEqualTo(4)
    }

    @Test
    fun move_slidesAndMergesCorrectlyAcrossAllFourDirections() {
        // Test LEFT
        val leftGrid = listOf(
            0, 2, 0, 2,
            4, 4, 8, 8,
            0, 0, 0, 0,
            2, 0, 0, 0,
        )
        val leftRes = Break2048Engine.move(
            state = Break2048State(grid = leftGrid, bestTile = 8),
            direction = SwipeDirection.LEFT,
            random = Random(1),
        )
        assertThat(leftRes.moved).isTrue()
        assertThat(leftRes.mergedCount).isEqualTo(3)
        assertThat(leftRes.pointsEarned).isEqualTo(4 + 8 + 16)
        assertThat(leftRes.state.valueAt(0, 0)).isEqualTo(4)
        assertThat(leftRes.state.valueAt(1, 0)).isEqualTo(8)
        assertThat(leftRes.state.valueAt(1, 1)).isEqualTo(16)
        assertThat(leftRes.state.valueAt(3, 0)).isEqualTo(2)
        // 4 merged/retained tiles + 1 spawned tile == 5 non-zero cells
        assertThat(leftRes.state.grid.count { it > 0 }).isEqualTo(5)

        // Test RIGHT
        val rightGrid = listOf(
            2, 2, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 0,
        )
        val rightRes = Break2048Engine.move(
            state = Break2048State(grid = rightGrid, bestTile = 2),
            direction = SwipeDirection.RIGHT,
            random = Random(2),
        )
        assertThat(rightRes.moved).isTrue()
        assertThat(rightRes.state.valueAt(0, 3)).isEqualTo(4)
        assertThat(rightRes.state.score).isEqualTo(4)
        assertThat(rightRes.state.grid.count { it > 0 }).isEqualTo(2)

        // Test UP
        val upGrid = listOf(
            0, 0, 0, 0,
            4, 0, 0, 0,
            0, 0, 0, 0,
            4, 0, 0, 0,
        )
        val upRes = Break2048Engine.move(
            state = Break2048State(grid = upGrid, bestTile = 4),
            direction = SwipeDirection.UP,
            random = Random(3),
        )
        assertThat(upRes.moved).isTrue()
        assertThat(upRes.state.valueAt(0, 0)).isEqualTo(8)
        assertThat(upRes.state.score).isEqualTo(8)
        assertThat(upRes.state.bestTile).isEqualTo(8)
        assertThat(upRes.state.grid.count { it > 0 }).isEqualTo(2)

        // Test DOWN
        val downGrid = listOf(
            0, 0, 0, 8,
            0, 0, 0, 0,
            0, 0, 0, 8,
            0, 0, 0, 0,
        )
        val downRes = Break2048Engine.move(
            state = Break2048State(grid = downGrid, bestTile = 8),
            direction = SwipeDirection.DOWN,
            random = Random(4),
        )
        assertThat(downRes.moved).isTrue()
        assertThat(downRes.state.valueAt(3, 3)).isEqualTo(16)
        assertThat(downRes.state.score).isEqualTo(16)
        assertThat(downRes.state.grid.count { it > 0 }).isEqualTo(2)
    }

    @Test
    fun move_whenNoTileCanShift_returnsMovedFalseWithoutSpawningOrIncrementingScore() {
        val lockedLeft = listOf(
            2, 4, 8, 16,
            0, 0, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 0,
        )
        val initial = Break2048State(grid = lockedLeft, score = 100, bestTile = 16, moveCount = 5)
        val result = Break2048Engine.move(initial, SwipeDirection.LEFT, Random(7))

        assertThat(result.moved).isFalse()
        assertThat(result.mergedCount).isEqualTo(0)
        assertThat(result.pointsEarned).isEqualTo(0)
        assertThat(result.state).isEqualTo(initial)
    }

    @Test
    fun spawnTile_addsSingleTileIntoEmptyCell_andReturnsUnchangedWhenFull() {
        val almostFull = List(15) { 2 } + 0
        val spawned = Break2048Engine.spawnTile(almostFull, Random(11))
        assertThat(spawned[15]).isAnyOf(2, 4)
        assertThat(spawned.count { it == 0 }).isEqualTo(0)

        val unchanged = Break2048Engine.spawnTile(spawned, Random(11))
        assertThat(unchanged).isEqualTo(spawned)
    }

    @Test
    fun canMoveAndGameOver_detectsFullBoardWithAndWithoutAdjacentMerges() {
        // Checkerboard full board: zero empty cells, zero matching neighbors -> Game Over!
        val deadBoard = listOf(
            2, 4, 8, 16,
            16, 8, 4, 2,
            2, 4, 8, 16,
            16, 8, 4, 2,
        )
        assertThat(Break2048Engine.canMove(deadBoard)).isFalse()

        // Same full board, except one vertical adjacent merge (rows 2 & 3, col 3 both 16) -> still playable!
        val verticalMergeBoard = listOf(
            2, 4, 8, 16,
            16, 8, 4, 2,
            2, 4, 8, 16,
            16, 8, 4, 16,
        )
        assertThat(Break2048Engine.canMove(verticalMergeBoard)).isTrue()

        // Full board with one horizontal merge (row 0, cols 0 & 1 both 4) -> still playable!
        val horizontalMergeBoard = listOf(
            4, 4, 8, 16,
            16, 8, 4, 2,
            2, 4, 8, 16,
            16, 8, 4, 2,
        )
        assertThat(Break2048Engine.canMove(horizontalMergeBoard)).isTrue()

        // Moving into a dead state sets isGameOver = true cleanly
        val almostDead = listOf(
            0, 2, 4, 8,
            16, 8, 4, 2,
            2, 4, 8, 16,
            16, 8, 4, 2,
        )
        // Swipe LEFT shifts row 0 to [2, 4, 8, 0] and forces spawn of 4 at (0, 3) -> [2, 4, 8, 4],
        // leaving zero horizontal or vertical matching neighbors against row 1 [16, 8, 4, 2].
        val res = Break2048Engine.move(
            state = Break2048State(grid = almostDead, bestTile = 16),
            direction = SwipeDirection.LEFT,
            random = object : Random() {
                override fun nextBits(bitCount: Int): Int = 0
                override fun nextInt(until: Int): Int = 0
                override fun nextFloat(): Float = 0.95f // forces tile value 4
            },
        )
        assertThat(res.moved).isTrue()
        assertThat(res.state.valueAt(0, 3)).isEqualTo(4)
        assertThat(res.state.isGameOver).isTrue()
    }

    @Test
    fun sandMandalaGeometry_producesFiniteBoundedCoordinatesAcrossAllPatterns() {
        val radius = 200f
        for (pattern in SandMandalaPattern.entries) {
            var theta = 0f
            while (theta <= 50f) {
                val (x, y) = computeSandMandalaPoint(pattern, theta, radius)
                assertThat(x.isFinite()).isTrue()
                assertThat(y.isFinite()).isTrue()
                assertThat(kotlin.math.hypot(x.toDouble(), y.toDouble()))
                    .isAtMost(radius.toDouble() * 1.05)
                theta += 0.5f
            }
        }
    }
}
