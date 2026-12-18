package com.example.engine

import kotlin.math.hypot
import kotlin.random.Random

/**
 * Available classic jigsaw grid sizes, from quick 9-piece warmups up to 250 and 500-piece tables.
 * Each piece is cut as a crisp square so 90° piece rotation stays symmetrical across every size.
 */
enum class PuzzleSize(
    val id: String,
    val cols: Int,
    val rows: Int,
    val label: String,
    val subtitle: String
) {
    PIECES_9("9", 3, 3, "9 pcs", "Quick Warmup"),
    PIECES_16("16", 4, 4, "16 pcs", "Cozy Parlour"),
    PIECES_25("25", 5, 5, "25 pcs", "Classic Cut"),
    PIECES_36("36", 6, 6, "36 pcs", "Club Table"),
    PIECES_49("49", 7, 7, "49 pcs", "Artisan"),
    PIECES_64("64", 8, 8, "64 pcs", "Grandmaster"),
    PIECES_100("100", 10, 10, "100 pcs", "Heirloom"),
    PIECES_250("250", 16, 16, "256 pcs", "Master Cut"),
    PIECES_500("500", 20, 25, "500 pcs", "Grand Salon");

    val totalPieces: Int get() = cols * rows
    val maxDim: Int get() = maxOf(cols, rows)

    companion object {
        fun fromId(id: String): PuzzleSize = entries.find { it.id == id } ?: PIECES_25
    }
}

/**
 * Shape of each side of a jigsaw piece:
 * 0 = flat outer border, +1 = outward interlocking tab, -1 = inward interlocking blank.
 */
data class PieceEdges(
    val top: Int,
    val right: Int,
    val bottom: Int,
    val left: Int
)

enum class PieceZone {
    TRAY,
    BOARD_LOOSE,
    BOARD_LOCKED
}

/**
 * Represents a single jigsaw puzzle piece.
 * [boardX] and [boardY] are normalized center coordinates on the board in [0f..1f].
 * [rotationSteps] is in {0, 1, 2, 3}, representing 0°, 90°, 180°, 270° clockwise.
 */
data class JigsawPiece(
    val id: Int,
    val row: Int,
    val col: Int,
    val edges: PieceEdges,
    val zone: PieceZone = PieceZone.TRAY,
    val boardX: Float = 0.5f,
    val boardY: Float = 0.5f,
    val rotationSteps: Int = 0,
    val zIndex: Int = 0
) {
    val isEdgePiece: Boolean
        get() = edges.top == 0 || edges.right == 0 || edges.bottom == 0 || edges.left == 0

    val isCornerPiece: Boolean
        get() {
            var flats = 0
            if (edges.top == 0) flats++
            if (edges.right == 0) flats++
            if (edges.bottom == 0) flats++
            if (edges.left == 0) flats++
            return flats >= 2
        }

    val isLocked: Boolean get() = zone == PieceZone.BOARD_LOCKED
    val isUpright: Boolean get() = (rotationSteps and 3) == 0
    val rotationDegrees: Float get() = (rotationSteps and 3) * 90f
}

data class JigsawPuzzleState(
    val puzzleId: String,
    val puzzleTitle: String,
    val size: PuzzleSize,
    val rotationEnabled: Boolean,
    val pieces: List<JigsawPiece>,
    val trayOrder: List<Int>,
    val edgesOnlyFilter: Boolean = false,
    val showGhostGuide: Boolean = false,
    val showPreviewOverlay: Boolean = false,
    val selectedPieceId: Int? = null,
    val hintedPieceId: Int? = null,
    val rotationPromptPieceId: Int? = null,
    val lastSnappedPieceId: Int? = null,
    val snapStreak: Int = 0,
    val hintsUsed: Int = 0,
    val elapsedSeconds: Int = 0,
    val edgesCompletedNotified: Boolean = false,
    val halfwayNotified: Boolean = false,
    val nextZIndex: Int = 1
) {
    val totalPieces: Int get() = pieces.size
    val lockedCount: Int get() = pieces.count { it.isLocked }
    val isCompleted: Boolean get() = pieces.isNotEmpty() && lockedCount == totalPieces
    val progressFraction: Float get() = if (totalPieces == 0) 0f else lockedCount.toFloat() / totalPieces.toFloat()

    val remainingEdgeCount: Int
        get() = pieces.count { it.isEdgePiece && !it.isLocked }

    val looseBoardPieces: List<JigsawPiece>
        get() = pieces.filter { it.zone == PieceZone.BOARD_LOOSE }.sortedBy { it.zIndex }

    val lockedBoardPieces: List<JigsawPiece>
        get() = pieces.filter { it.zone == PieceZone.BOARD_LOCKED }

    val visibleTrayPieces: List<JigsawPiece>
        get() {
            val byId = pieces.associateBy { it.id }
            return trayOrder.mapNotNull { id ->
                val piece = byId[id]
                if (piece != null && piece.zone == PieceZone.TRAY && (!edgesOnlyFilter || piece.isEdgePiece)) {
                    piece
                } else null
            }
        }

    fun pieceById(id: Int): JigsawPiece? = pieces.firstOrNull { it.id == id }

    fun targetCenterNormalized(piece: JigsawPiece): Pair<Float, Float> {
        return ((piece.col + 0.5f) / size.cols.toFloat()) to ((piece.row + 0.5f) / size.rows.toFloat())
    }
}

sealed interface PlacementOutcome {
    data class Snapped(
        val state: JigsawPuzzleState,
        val piece: JigsawPiece,
        val justFinishedEdges: Boolean,
        val justReachedHalfway: Boolean,
        val justCompletedPuzzle: Boolean
    ) : PlacementOutcome

    data class NeedsRotationAtSlot(
        val state: JigsawPuzzleState,
        val piece: JigsawPiece
    ) : PlacementOutcome

    data class PlacedLooseOnBoard(
        val state: JigsawPuzzleState,
        val piece: JigsawPiece
    ) : PlacementOutcome

    data class ReturnedToTray(
        val state: JigsawPuzzleState,
        val piece: JigsawPiece
    ) : PlacementOutcome
}

object JigsawEngine {

    /**
     * Generates a freshly cut and shuffled jigsaw puzzle with perfectly interlocking
     * interior tabs (+1) and blanks (-1), and flat outer edges (0).
     */
    fun createPuzzle(
        puzzleId: String,
        puzzleTitle: String,
        size: PuzzleSize,
        rotationEnabled: Boolean,
        seed: Long = System.currentTimeMillis()
    ): JigsawPuzzleState {
        val rng = Random(seed)
        val cols = size.cols
        val rows = size.rows

        val horizTabs = Array(rows - 1) { IntArray(cols) { if (rng.nextBoolean()) 1 else -1 } }
        val vertTabs = Array(rows) { IntArray(cols - 1) { if (rng.nextBoolean()) 1 else -1 } }

        val pieces = ArrayList<JigsawPiece>(cols * rows)
        var id = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val top = if (r == 0) 0 else -horizTabs[r - 1][c]
                val bottom = if (r == rows - 1) 0 else horizTabs[r][c]
                val left = if (c == 0) 0 else -vertTabs[r][c - 1]
                val right = if (c == cols - 1) 0 else vertTabs[r][c]
                val initialRot = if (rotationEnabled) rng.nextInt(4) else 0

                pieces.add(
                    JigsawPiece(
                        id = id,
                        row = r,
                        col = c,
                        edges = PieceEdges(top = top, right = right, bottom = bottom, left = left),
                        zone = PieceZone.TRAY,
                        boardX = (c + 0.5f) / cols.toFloat(),
                        boardY = (r + 0.5f) / rows.toFloat(),
                        rotationSteps = initialRot,
                        zIndex = 0
                    )
                )
                id++
            }
        }

        val shuffledTray = pieces.map { it.id }.shuffled(rng)
        return JigsawPuzzleState(
            puzzleId = puzzleId,
            puzzleTitle = puzzleTitle,
            size = size,
            rotationEnabled = rotationEnabled,
            pieces = pieces,
            trayOrder = shuffledTray
        )
    }

    /**
     * Drops a piece at normalized board coordinates ([normX], [normY]).
     * Snaps into place when within magnetic range and upright; if rotated over its home slot,
     * parks there and prompts the user to rotate it.
     */
    fun dropPieceOnBoard(
        state: JigsawPuzzleState,
        pieceId: Int,
        normX: Float,
        normY: Float
    ): PlacementOutcome {
        val piece = state.pieceById(pieceId) ?: return PlacementOutcome.ReturnedToTray(
            state,
            state.pieces.first()
        )
        if (piece.isLocked) {
            return PlacementOutcome.PlacedLooseOnBoard(state, piece)
        }

        val cols = state.size.cols.toFloat()
        val rows = state.size.rows.toFloat()
        val minMarginX = (0.25f / cols).coerceAtMost(0.03f)
        val minMarginY = (0.25f / rows).coerceAtMost(0.03f)
        val clampedX = normX.coerceIn(minMarginX, 1f - minMarginX)
        val clampedY = normY.coerceIn(minMarginY, 1f - minMarginY)
        val (targetX, targetY) = state.targetCenterNormalized(piece)
        val snapThresholdCells = if (state.size.maxDim >= 16) 0.52f else 0.44f
        val distCells = hypot((clampedX - targetX) * cols, (clampedY - targetY) * rows)

        if (distCells <= snapThresholdCells) {
            if (piece.isUpright || !state.rotationEnabled) {
                return lockPieceInPlace(state, pieceId, incrementStreak = true)
            } else {
                val parked = piece.copy(
                    zone = PieceZone.BOARD_LOOSE,
                    boardX = targetX,
                    boardY = targetY,
                    zIndex = state.nextZIndex
                )
                val updated = state.copy(
                    pieces = state.pieces.map { if (it.id == pieceId) parked else it },
                    selectedPieceId = pieceId,
                    rotationPromptPieceId = pieceId,
                    nextZIndex = state.nextZIndex + 1
                )
                return PlacementOutcome.NeedsRotationAtSlot(updated, parked)
            }
        }

        val loose = piece.copy(
            zone = PieceZone.BOARD_LOOSE,
            boardX = clampedX,
            boardY = clampedY,
            zIndex = state.nextZIndex
        )
        val updated = state.copy(
            pieces = state.pieces.map { if (it.id == pieceId) loose else it },
            selectedPieceId = pieceId,
            rotationPromptPieceId = null,
            nextZIndex = state.nextZIndex + 1
        )
        return PlacementOutcome.PlacedLooseOnBoard(updated, loose)
    }

    /**
     * Rotates an unplaced piece 90° clockwise. If it is parked over its home slot on the board
     * and rotates upright (0°), it automatically locks into place!
     */
    fun rotatePieceClockwise(
        state: JigsawPuzzleState,
        pieceId: Int
    ): PlacementOutcome {
        val piece = state.pieceById(pieceId) ?: return PlacementOutcome.ReturnedToTray(
            state,
            state.pieces.first()
        )
        if (piece.isLocked) return PlacementOutcome.PlacedLooseOnBoard(state, piece)

        val nextRot = (piece.rotationSteps + 1) and 3
        val rotated = piece.copy(
            rotationSteps = nextRot,
            zIndex = if (piece.zone == PieceZone.BOARD_LOOSE) state.nextZIndex else piece.zIndex
        )
        val intermediate = state.copy(
            pieces = state.pieces.map { if (it.id == pieceId) rotated else it },
            selectedPieceId = pieceId,
            rotationPromptPieceId = if (nextRot == 0) null else state.rotationPromptPieceId,
            nextZIndex = if (piece.zone == PieceZone.BOARD_LOOSE) state.nextZIndex + 1 else state.nextZIndex
        )

        if (rotated.zone == PieceZone.BOARD_LOOSE && rotated.isUpright) {
            val (tx, ty) = intermediate.targetCenterNormalized(rotated)
            val snapThresholdCells = if (intermediate.size.maxDim >= 16) 0.52f else 0.44f
            val distCells = hypot(
                (rotated.boardX - tx) * intermediate.size.cols.toFloat(),
                (rotated.boardY - ty) * intermediate.size.rows.toFloat()
            )
            if (distCells <= snapThresholdCells) {
                return lockPieceInPlace(intermediate, pieceId, incrementStreak = true)
            }
        }

        return if (rotated.zone == PieceZone.TRAY) {
            PlacementOutcome.ReturnedToTray(intermediate, rotated)
        } else {
            PlacementOutcome.PlacedLooseOnBoard(intermediate, rotated)
        }
    }

    /**
     * Returns a loose piece back into the bottom tray.
     */
    fun returnPieceToTray(state: JigsawPuzzleState, pieceId: Int): JigsawPuzzleState {
        val piece = state.pieceById(pieceId) ?: return state
        if (piece.isLocked) return state
        val returned = piece.copy(zone = PieceZone.TRAY, zIndex = 0)
        return state.copy(
            pieces = state.pieces.map { if (it.id == pieceId) returned else it },
            selectedPieceId = if (state.selectedPieceId == pieceId) null else state.selectedPieceId,
            rotationPromptPieceId = if (state.rotationPromptPieceId == pieceId) null else state.rotationPromptPieceId
        )
    }

    /**
     * Sweeps all loose unplaced pieces from the board workspace neatly back into the tray.
     */
    fun tidyLoosePiecesToTray(state: JigsawPuzzleState): Pair<JigsawPuzzleState, Int> {
        val looseCount = state.pieces.count { it.zone == PieceZone.BOARD_LOOSE }
        if (looseCount == 0) return state to 0
        val tidied = state.pieces.map { piece ->
            if (piece.zone == PieceZone.BOARD_LOOSE) {
                piece.copy(zone = PieceZone.TRAY, zIndex = 0)
            } else piece
        }
        return state.copy(
            pieces = tidied,
            selectedPieceId = null,
            rotationPromptPieceId = null
        ) to looseCount
    }

    /**
     * Chooses the smartest next unplaced piece for the Mentor Hint system.
     * Respects Outer Edges Only mode, prefers unplaced corners early, then pieces adjacent to locked pieces.
     */
    fun chooseHintPiece(state: JigsawPuzzleState): JigsawPiece? {
        val unplaced = state.pieces.filter { !it.isLocked }
        if (unplaced.isEmpty()) return null

        val candidates = if (state.edgesOnlyFilter) {
            val unplacedEdges = unplaced.filter { it.isEdgePiece }
            if (unplacedEdges.isNotEmpty()) unplacedEdges else unplaced
        } else {
            unplaced
        }

        val lockedCoords = state.pieces
            .filter { it.isLocked }
            .map { it.row to it.col }
            .toSet()

        val unplacedCorners = candidates.filter { it.isCornerPiece }
        if (unplacedCorners.isNotEmpty() && lockedCoords.size < 4) {
            return unplacedCorners.first()
        }

        val adjacentToLocked = candidates.filter { p ->
            (p.row - 1 to p.col) in lockedCoords ||
                (p.row + 1 to p.col) in lockedCoords ||
                (p.row to p.col - 1) in lockedCoords ||
                (p.row to p.col + 1) in lockedCoords
        }
        if (adjacentToLocked.isNotEmpty()) {
            return adjacentToLocked.firstOrNull { it.isEdgePiece } ?: adjacentToLocked.first()
        }

        return candidates.firstOrNull { it.isCornerPiece }
            ?: candidates.firstOrNull { it.isEdgePiece }
            ?: candidates.first()
    }

    /**
     * Locks a piece cleanly into its exact target position.
     */
    fun lockPieceInPlace(
        state: JigsawPuzzleState,
        pieceId: Int,
        incrementStreak: Boolean
    ): PlacementOutcome.Snapped {
        val piece = state.pieceById(pieceId) ?: error("Unknown pieceId $pieceId")
        val (tx, ty) = state.targetCenterNormalized(piece)
        val locked = piece.copy(
            zone = PieceZone.BOARD_LOCKED,
            boardX = tx,
            boardY = ty,
            rotationSteps = 0,
            zIndex = 0
        )

        val newPieces = state.pieces.map { if (it.id == pieceId) locked else it }
        val newLockedCount = newPieces.count { it.isLocked }
        val remainingEdges = newPieces.count { it.isEdgePiece && !it.isLocked }
        val justFinishedEdges = !state.edgesCompletedNotified && remainingEdges == 0
        val justReachedHalfway = !state.halfwayNotified && newLockedCount * 2 >= newPieces.size && newLockedCount < newPieces.size
        val justCompletedPuzzle = newLockedCount == newPieces.size
        val nextEdgesFilter = if (remainingEdges == 0) false else state.edgesOnlyFilter

        val updated = state.copy(
            pieces = newPieces,
            edgesOnlyFilter = nextEdgesFilter,
            selectedPieceId = if (state.selectedPieceId == pieceId) null else state.selectedPieceId,
            hintedPieceId = if (state.hintedPieceId == pieceId) null else state.hintedPieceId,
            rotationPromptPieceId = if (state.rotationPromptPieceId == pieceId) null else state.rotationPromptPieceId,
            lastSnappedPieceId = pieceId,
            snapStreak = if (incrementStreak) state.snapStreak + 1 else state.snapStreak,
            edgesCompletedNotified = state.edgesCompletedNotified || justFinishedEdges,
            halfwayNotified = state.halfwayNotified || justReachedHalfway
        )
        return PlacementOutcome.Snapped(
            state = updated,
            piece = locked,
            justFinishedEdges = justFinishedEdges,
            justReachedHalfway = justReachedHalfway,
            justCompletedPuzzle = justCompletedPuzzle
        )
    }
}
