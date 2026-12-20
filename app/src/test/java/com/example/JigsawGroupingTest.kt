package com.example

import com.example.data.JigsawSaveCodec
import com.example.engine.*
import org.junit.Assert.*
import org.junit.Test

/** Table storage around the board, and pieces joining together away from their spots. */
class JigsawGroupingTest {

    // 5x5 board: one cell is 0.2 wide/tall in board coordinates
    private val cell = 0.2f
    private val wideTable = TableBounds(minX = 0.1f, maxX = 0.9f, minY = -0.6f, maxY = 1.6f)

    private fun puzzle(rotation: Boolean = false) = JigsawEngine.createPuzzle(
        puzzleId = "group_test",
        puzzleTitle = "Group Test",
        size = PuzzleSize.PIECES_25,
        rotationEnabled = rotation,
        seed = 9L
    )

    private fun JigsawPuzzleState.at(row: Int, col: Int) = pieces.first { it.row == row && it.col == col }

    private fun JigsawPuzzleState.withLoose(piece: JigsawPiece, x: Float, y: Float, rot: Int = 0): JigsawPuzzleState =
        copy(pieces = pieces.map {
            if (it.id == piece.id) it.copy(zone = PieceZone.BOARD_LOOSE, boardX = x, boardY = y, rotationSteps = rot) else it
        })

    private fun loose(outcome: PlacementOutcome): PlacementOutcome.PlacedLooseOnBoard {
        assertTrue("expected a loose placement but got $outcome", outcome is PlacementOutcome.PlacedLooseOnBoard)
        return outcome as PlacementOutcome.PlacedLooseOnBoard
    }

    @Test
    fun piecesCanRestInTheTableSpaceBelowTheBoard() {
        val state = puzzle()
        val a = state.at(2, 2)
        val out = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f, wideTable))
        assertEquals(1.3f, out.piece.boardY, 0.0001f)
        assertFalse(out.joined)

        // Past the edge of the table it is held at the edge
        val far = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 3f, wideTable))
        assertEquals(1.6f, far.piece.boardY, 0.0001f)

        // Without a table area, pieces stay on the board as before
        val onBoard = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f))
        assertTrue(onBoard.piece.boardY < 1f)
    }

    @Test
    fun matchingNeighboursJoinAwayFromTheirSpotAndMoveTogether() {
        var state = puzzle()
        val a = state.at(2, 2)
        val b = state.at(2, 3)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f, wideTable)).state

        // Dropped a little off from where it belongs next to A: it slides in and joins
        val joined = loose(JigsawEngine.dropPieceOnBoard(state, b.id, 0.5f + cell + 0.03f, 1.32f, wideTable))
        assertTrue(joined.joined)
        state = joined.state
        val a1 = state.pieceById(a.id)!!
        val b1 = state.pieceById(b.id)!!
        assertEquals(a1.group, b1.group)
        assertEquals(cell, b1.boardX - a1.boardX, 0.0001f)
        assertEquals(0f, b1.boardY - a1.boardY, 0.0001f)

        // Dragging A carries B along
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.3f, -0.3f, wideTable)).state
        val a2 = state.pieceById(a.id)!!
        val b2 = state.pieceById(b.id)!!
        assertEquals(0.3f, a2.boardX, 0.0001f)
        assertEquals(-0.3f, a2.boardY, 0.0001f)
        assertEquals(cell, b2.boardX - a2.boardX, 0.0001f)
        assertEquals(a2.boardY, b2.boardY, 0.0001f)
    }

    @Test
    fun nonNeighboursAndFarPiecesDoNotJoin() {
        var state = puzzle()
        val a = state.at(2, 2)
        val c = state.at(4, 4) // not a neighbour of A
        val b = state.at(2, 3)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f, wideTable)).state
        val notNeighbour = loose(JigsawEngine.dropPieceOnBoard(state, c.id, 0.5f + cell, 1.3f, wideTable))
        assertFalse(notNeighbour.joined)
        val tooFar = loose(JigsawEngine.dropPieceOnBoard(state, b.id, 0.5f + cell * 1.6f, 1.3f, wideTable))
        assertFalse(tooFar.joined)
    }

    @Test
    fun aJoinedGroupLocksInTogether() {
        var state = puzzle()
        val a = state.at(2, 2)
        val b = state.at(2, 3)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f, wideTable)).state
        state = loose(JigsawEngine.dropPieceOnBoard(state, b.id, 0.5f + cell, 1.3f, wideTable)).state

        val (tx, ty) = state.targetCenterNormalized(state.pieceById(a.id)!!)
        val out = JigsawEngine.dropPieceOnBoard(state, a.id, tx, ty, wideTable)
        assertTrue(out is PlacementOutcome.Snapped)
        out as PlacementOutcome.Snapped
        assertEquals(2, out.lockedCount)
        assertEquals(2, out.state.lockedCount)
        assertTrue(out.state.pieceById(b.id)!!.isLocked)
    }

    @Test
    fun turnedPiecesJoinOnlyWhenTurnedTheSameWay() {
        val base = puzzle(rotation = true)
        val a = base.at(2, 2)
        val b = base.at(2, 3) // right of A; with a quarter turn it belongs below A
        val state = base.withLoose(a, 0.5f, 1.2f, rot = 1)

        val sameTurn = state.withLoose(b, 0.2f, -0.4f, rot = 1)
        val joined = loose(JigsawEngine.dropPieceOnBoard(sameTurn, b.id, 0.5f, 1.2f + cell, wideTable))
        assertTrue(joined.joined)

        val otherTurn = state.withLoose(b, 0.2f, -0.4f, rot = 0)
        val apart = loose(JigsawEngine.dropPieceOnBoard(otherTurn, b.id, 0.5f, 1.2f + cell, wideTable))
        assertFalse(apart.joined)
    }

    @Test
    fun turningAGroupTurnsEveryPieceAroundTheTappedOne() {
        var state = puzzle(rotation = true)
        val a = state.at(2, 2)
        val b = state.at(2, 3)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.2f, wideTable)).state
        state = loose(JigsawEngine.dropPieceOnBoard(state, b.id, 0.5f + cell, 1.2f, wideTable)).state

        state = loose(JigsawEngine.rotatePieceClockwise(state, a.id, wideTable)).state
        val a1 = state.pieceById(a.id)!!
        val b1 = state.pieceById(b.id)!!
        assertEquals(1, a1.rotationSteps)
        assertEquals(1, b1.rotationSteps)
        assertEquals(a1.boardX, b1.boardX, 0.0001f)
        assertEquals(cell, b1.boardY - a1.boardY, 0.0001f)
        assertEquals(a1.group, b1.group)
    }

    @Test
    fun returningAGroupToTheTraySendsEveryPieceBackApart() {
        var state = puzzle()
        val a = state.at(2, 2)
        val b = state.at(2, 3)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f, wideTable)).state
        state = loose(JigsawEngine.dropPieceOnBoard(state, b.id, 0.5f + cell, 1.3f, wideTable)).state

        state = JigsawEngine.returnPieceToTray(state, b.id)
        assertEquals(PieceZone.TRAY, state.pieceById(a.id)!!.zone)
        assertEquals(PieceZone.TRAY, state.pieceById(b.id)!!.zone)
        assertEquals(-1, state.pieceById(a.id)!!.groupId)
        assertEquals(-1, state.pieceById(b.id)!!.groupId)
    }

    @Test
    fun groupsAreKeptInsideTheTableWhenItShrinks() {
        var state = puzzle()
        val a = state.at(2, 2)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.5f, wideTable)).state
        val smaller = TableBounds(0.1f, 0.9f, -0.2f, 1.2f)
        state = JigsawEngine.keepLooseInsideBounds(state, smaller)
        assertEquals(1.2f, state.pieceById(a.id)!!.boardY, 0.0001f)
    }

    @Test
    fun savesKeepGroupsAndOlderSavesStillLoad() {
        var state = puzzle()
        val a = state.at(2, 2)
        val b = state.at(2, 3)
        state = loose(JigsawEngine.dropPieceOnBoard(state, a.id, 0.5f, 1.3f, wideTable)).state
        state = loose(JigsawEngine.dropPieceOnBoard(state, b.id, 0.5f + cell, 1.3f, wideTable)).state

        val encoded = JigsawSaveCodec.encode(
            saveId = JigsawSaveCodec.buildSaveId("group_test", PuzzleSize.PIECES_25),
            artworkId = "group_test",
            artworkTitle = "Group Test",
            isCustomArtwork = false,
            customFilePath = null,
            state = state,
            savedAtMillis = 1L
        )
        val restored = JigsawSaveCodec.decodeSnapshot(encoded)!!.state
        assertEquals(state.pieceById(a.id)!!.group, restored.pieceById(b.id)!!.group)
        assertEquals(1.3f, restored.pieceById(a.id)!!.boardY, 0.0001f)

        // A save written before groups existed has 12 fields per piece
        val oldFormat = encoded.lines().joinToString("\n") { line ->
            if (!line.startsWith("pieces=")) line
            else "pieces=" + line.removePrefix("pieces=").split(';').joinToString(";") { it.substringBeforeLast(',') }
        }
        val old = JigsawSaveCodec.decodeSnapshot(oldFormat)!!.state
        assertEquals(25, old.totalPieces)
        assertEquals(-1, old.pieceById(b.id)!!.groupId)
    }
}
