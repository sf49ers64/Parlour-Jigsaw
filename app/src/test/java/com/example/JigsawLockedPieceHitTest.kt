package com.example

import com.example.engine.JigsawEngine
import com.example.engine.PuzzleSize
import com.example.ui.boards.isPointOverLockedPiece
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JigsawLockedPieceHitTest {

    @Test
    fun `detects locked piece cells and ignores empty cells and surrounding felt`() {
        val initial = JigsawEngine.createPuzzle(
            puzzleId = "lock_hit_test",
            puzzleTitle = "Lock Hit",
            size = PuzzleSize.PIECES_9,
            rotationEnabled = false,
            seed = 42L
        )
        val topLeft = initial.pieces.first { it.row == 0 && it.col == 0 }
        val lockedState = JigsawEngine.lockPieceInPlace(initial, topLeft.id, incrementStreak = false).state

        // Center of locked cell (0, 0) on a 3x3 board
        assertTrue(isPointOverLockedPiece(lockedState, 1f / 6f, 1f / 6f))
        // Empty adjacent cell (0, 1)
        assertFalse(isPointOverLockedPiece(lockedState, 3f / 6f, 1f / 6f))
        // Outside the mat on the surrounding table felt
        assertFalse(isPointOverLockedPiece(lockedState, -0.1f, 0.2f))
        assertFalse(isPointOverLockedPiece(lockedState, 1.05f, 0.2f))
    }
}
