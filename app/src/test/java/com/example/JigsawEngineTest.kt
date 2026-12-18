package com.example

import com.example.engine.*
import org.junit.Assert.*
import org.junit.Test

class JigsawEngineTest {

    @Test
    fun interlockingEdgesMatchNeighborsAndBordersAreFlat() {
        val state = JigsawEngine.createPuzzle(
            puzzleId = "test_puzzle",
            puzzleTitle = "Test",
            size = PuzzleSize.PIECES_25,
            rotationEnabled = true,
            seed = 42L
        )
        assertEquals(25, state.totalPieces)
        assertEquals(16, state.remainingEdgeCount) // 5x5 outer perimeter = 16 pieces
        assertEquals(4, state.pieces.count { it.isCornerPiece })

        val byCoord = state.pieces.associateBy { it.row to it.col }
        val cols = state.size.cols
        val rows = state.size.rows
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val p = byCoord[r to c]!!
                if (r == 0) assertEquals(0, p.edges.top)
                if (r == rows - 1) assertEquals(0, p.edges.bottom)
                if (c == 0) assertEquals(0, p.edges.left)
                if (c == cols - 1) assertEquals(0, p.edges.right)

                if (c + 1 < cols) {
                    val rightNeighbor = byCoord[r to c + 1]!!
                    assertEquals(p.edges.right, -rightNeighbor.edges.left)
                    assertNotEquals(0, p.edges.right)
                }
                if (r + 1 < rows) {
                    val bottomNeighbor = byCoord[r + 1 to c]!!
                    assertEquals(p.edges.bottom, -bottomNeighbor.edges.top)
                    assertNotEquals(0, p.edges.bottom)
                }
            }
        }
    }

    @Test
    fun large250And500PieceGridsInterlockAndSnapCornersCleanly() {
        val state250 = JigsawEngine.createPuzzle(
            puzzleId = "p250",
            puzzleTitle = "250 Test",
            size = PuzzleSize.PIECES_250,
            rotationEnabled = false,
            seed = 101L
        )
        assertEquals(256, state250.totalPieces)
        assertEquals(60, state250.remainingEdgeCount) // 2*(16+16) - 4 = 60
        assertEquals(4, state250.pieces.count { it.isCornerPiece })

        val state500 = JigsawEngine.createPuzzle(
            puzzleId = "p500",
            puzzleTitle = "500 Test",
            size = PuzzleSize.PIECES_500,
            rotationEnabled = false,
            seed = 202L
        )
        assertEquals(500, state500.totalPieces)
        assertEquals(20, state500.size.cols)
        assertEquals(25, state500.size.rows)
        assertEquals(86, state500.remainingEdgeCount) // 2*(20+25) - 4 = 86
        assertEquals(4, state500.pieces.count { it.isCornerPiece })

        // Verify all neighbors interlock across the 20x25 rectangular grid
        val byCoord = state500.pieces.associateBy { it.row to it.col }
        for (r in 0 until 25) {
            for (c in 0 until 20) {
                val p = byCoord[r to c]!!
                if (c + 1 < 20) assertEquals(p.edges.right, -byCoord[r to c + 1]!!.edges.left)
                if (r + 1 < 25) assertEquals(p.edges.bottom, -byCoord[r + 1 to c]!!.edges.top)
            }
        }

        // Verify top-left and bottom-right corners snap cleanly without border clamping drift
        val topLeft = byCoord[0 to 0]!!
        val (tlx, tly) = state500.targetCenterNormalized(topLeft)
        val tlOutcome = JigsawEngine.dropPieceOnBoard(state500, topLeft.id, tlx, tly)
        assertTrue(tlOutcome is PlacementOutcome.Snapped)

        val bottomRight = byCoord[24 to 19]!!
        val (brx, bry) = state500.targetCenterNormalized(bottomRight)
        val brOutcome = JigsawEngine.dropPieceOnBoard((tlOutcome as PlacementOutcome.Snapped).state, bottomRight.id, brx, bry)
        assertTrue(brOutcome is PlacementOutcome.Snapped)
        assertEquals(2, (brOutcome as PlacementOutcome.Snapped).state.lockedCount)
    }

    @Test
    fun rotationPreventsSnapUntilUprightThenAutoSnaps() {
        val base = JigsawEngine.createPuzzle(
            puzzleId = "rot_test",
            puzzleTitle = "Rot",
            size = PuzzleSize.PIECES_9,
            rotationEnabled = true,
            seed = 1L
        )
        // Force piece 0 to be rotated 270 degrees (3 steps -> one tap makes it upright)
        val p0 = base.pieces.first().copy(rotationSteps = 3)
        val state = base.copy(pieces = listOf(p0) + base.pieces.drop(1))
        val (tx, ty) = state.targetCenterNormalized(p0)

        val dropOutcome = JigsawEngine.dropPieceOnBoard(state, p0.id, tx, ty)
        assertTrue(dropOutcome is PlacementOutcome.NeedsRotationAtSlot)
        val parkedState = (dropOutcome as PlacementOutcome.NeedsRotationAtSlot).state
        assertEquals(PieceZone.BOARD_LOOSE, parkedState.pieceById(p0.id)?.zone)

        val rotOutcome = JigsawEngine.rotatePieceClockwise(parkedState, p0.id)
        assertTrue(rotOutcome is PlacementOutcome.Snapped)
        val snappedState = (rotOutcome as PlacementOutcome.Snapped).state
        assertTrue(snappedState.pieceById(p0.id)!!.isLocked)
        assertEquals(1, snappedState.lockedCount)
    }

    @Test
    fun edgesOnlyFilterAndTidyWorkCleanly() {
        var state = JigsawEngine.createPuzzle(
            puzzleId = "edges_test",
            puzzleTitle = "Edges",
            size = PuzzleSize.PIECES_16,
            rotationEnabled = false,
            seed = 7L
        )
        assertEquals(16, state.visibleTrayPieces.size)

        state = state.copy(edgesOnlyFilter = true)
        assertEquals(12, state.visibleTrayPieces.size)
        assertTrue(state.visibleTrayPieces.all { it.isEdgePiece })

        // Park a piece loose on board and sweep it back
        val piece = state.pieces.first()
        val looseRes = JigsawEngine.dropPieceOnBoard(state, piece.id, 0.9f, 0.9f)
        val looseState = when (looseRes) {
            is PlacementOutcome.PlacedLooseOnBoard -> looseRes.state
            else -> fail("Expected loose placement") as JigsawPuzzleState
        }
        assertEquals(1, looseState.looseBoardPieces.size)

        val (tidied, moved) = JigsawEngine.tidyLoosePiecesToTray(looseState)
        assertEquals(1, moved)
        assertEquals(0, tidied.looseBoardPieces.size)
    }

    @Test
    fun mentorHintPrefersCornersAndCompletesPuzzle() {
        var state = JigsawEngine.createPuzzle(
            puzzleId = "hint_test",
            puzzleTitle = "Hint",
            size = PuzzleSize.PIECES_9,
            rotationEnabled = false,
            seed = 11L
        )
        val firstHint = JigsawEngine.chooseHintPiece(state)
        assertNotNull(firstHint)
        assertTrue(firstHint!!.isCornerPiece)

        for (piece in state.pieces) {
            val res = JigsawEngine.lockPieceInPlace(state, piece.id, incrementStreak = true)
            state = res.state
        }
        assertTrue(state.isCompleted)
        assertEquals(9, state.lockedCount)
        assertNull(JigsawEngine.chooseHintPiece(state))
    }

    @Test
    fun saveCodecRoundTrips500PiecePuzzleState() {
        var state = JigsawEngine.createPuzzle(
            puzzleId = "alpine_express",
            puzzleTitle = "Alpine Steam Express",
            size = PuzzleSize.PIECES_500,
            rotationEnabled = true,
            seed = 777L
        )
        // Lock 3 pieces and park 1 loose rotated piece on the board
        for (id in 0..2) {
            state = JigsawEngine.lockPieceInPlace(state, id, incrementStreak = true).state
        }
        val loosePiece = state.pieceById(10)!!.copy(
            zone = PieceZone.BOARD_LOOSE,
            boardX = 0.42f,
            boardY = 0.63f,
            rotationSteps = 2,
            zIndex = 5
        )
        state = state.copy(
            pieces = state.pieces.map { if (it.id == 10) loosePiece else it },
            edgesOnlyFilter = true,
            showGhostGuide = true,
            hintsUsed = 4,
            elapsedSeconds = 815,
            snapStreak = 3,
            nextZIndex = 6
        )

        val saveId = com.example.data.JigsawSaveCodec.buildSaveId("alpine_express", PuzzleSize.PIECES_500)
        val encoded = com.example.data.JigsawSaveCodec.encode(
            saveId = saveId,
            artworkId = "alpine_express",
            artworkTitle = "Alpine Steam Express",
            isCustomArtwork = false,
            customFilePath = null,
            state = state,
            savedAtMillis = 1734192000000L
        )

        val summary = com.example.data.JigsawSaveCodec.decodeSummary(encoded)
        assertNotNull(summary)
        assertEquals(saveId, summary!!.saveId)
        assertEquals(3, summary.lockedCount)
        assertEquals(500, summary.totalPieces)
        assertEquals(815, summary.elapsedSeconds)

        val snapshot = com.example.data.JigsawSaveCodec.decodeSnapshot(encoded)
        assertNotNull(snapshot)
        val restored = snapshot!!.state
        assertEquals(500, restored.totalPieces)
        assertEquals(3, restored.lockedCount)
        assertEquals(true, restored.edgesOnlyFilter)
        assertEquals(true, restored.showGhostGuide)
        assertEquals(4, restored.hintsUsed)
        assertEquals(815, restored.elapsedSeconds)
        assertEquals(state.trayOrder, restored.trayOrder)

        val restoredLoose = restored.pieceById(10)!!
        assertEquals(PieceZone.BOARD_LOOSE, restoredLoose.zone)
        assertEquals(0.42f, restoredLoose.boardX, 0.0001f)
        assertEquals(0.63f, restoredLoose.boardY, 0.0001f)
        assertEquals(2, restoredLoose.rotationSteps)
        assertEquals(5, restoredLoose.zIndex)
        assertEquals(state.pieceById(10)!!.edges, restoredLoose.edges)
    }
}
