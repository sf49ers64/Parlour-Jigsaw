package com.example.engine

import com.example.platform.currentTimeMillis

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
 * [boardX] and [boardY] are normalized center coordinates relative to the board: [0f..1f] is the
 * board itself, values outside it are the table space around the board where pieces can be parked.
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
    val zIndex: Int = 0,
    /** Loose pieces joined together share a group number; -1 means the piece is on its own. */
    val groupId: Int = -1
) {
    /** The group this piece belongs to (its own id when it is on its own). */
    val group: Int get() = if (groupId < 0) id else groupId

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

    /** Loose pieces on the board that are NOT joined to any neighbour (single pieces only). */
    val singleLooseBoardPieces: List<JigsawPiece>
        get() {
            val loose = looseBoardPieces
            if (loose.isEmpty()) return emptyList()
            val groupCounts = loose.groupingBy { it.group }.eachCount()
            return loose.filter { (groupCounts[it.group] ?: 0) == 1 }
        }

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
        /** How many pieces locked in (more than one when a joined group goes in together). */
        val lockedCount: Int = 1,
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
        val piece: JigsawPiece,
        /** True when the drop joined this piece (or its group) onto matching neighbours. */
        val joined: Boolean = false
    ) : PlacementOutcome

    data class ReturnedToTray(
        val state: JigsawPuzzleState,
        val piece: JigsawPiece
    ) : PlacementOutcome
}

/**
 * Where loose pieces may rest, in board-normalized coordinates (see [JigsawPiece.boardX]).
 * The table screen passes the whole visible table area so pieces can be parked around the board.
 */
data class TableBounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)

object JigsawEngine {

    /** How close (in cells) two matching neighbours must be dropped to join together. */
    const val JOIN_THRESHOLD_CELLS = 0.34f

    /** Default resting area: the board itself, with a small margin. */
    fun boardBounds(state: JigsawPuzzleState): TableBounds {
        val mx = (0.25f / state.size.cols).coerceAtMost(0.03f)
        val my = (0.25f / state.size.rows).coerceAtMost(0.03f)
        return TableBounds(mx, 1f - mx, my, 1f - my)
    }

    private fun snapThresholdCells(state: JigsawPuzzleState): Float =
        if (state.size.maxDim >= 16) 0.52f else 0.44f

    /** All loose pieces that move together with [piece] (just the piece itself if it isn't loose). */
    fun groupMembers(state: JigsawPuzzleState, piece: JigsawPiece): List<JigsawPiece> =
        if (piece.zone != PieceZone.BOARD_LOOSE) listOf(piece)
        else state.pieces.filter { it.zone == PieceZone.BOARD_LOOSE && it.group == piece.group }

    /** Grid offset (dc, dr) turned clockwise [rot] quarter turns, in cells (screen y points down). */
    private fun rotateCells(dc: Float, dr: Float, rot: Int): Pair<Float, Float> {
        var x = dc
        var y = dr
        repeat(rot and 3) { val nx = -y; val ny = x; x = nx; y = ny }
        return x to y
    }

    private fun distanceToTargetCells(state: JigsawPuzzleState, p: JigsawPiece): Float {
        val (tx, ty) = state.targetCenterNormalized(p)
        return hypot((p.boardX - tx) * state.size.cols, (p.boardY - ty) * state.size.rows)
    }

    /** Shift a set of pieces by (dx, dy), limited so every one stays inside [bounds]. */
    private fun clampedShift(members: List<JigsawPiece>, dx: Float, dy: Float, bounds: TableBounds): Pair<Float, Float> {
        fun clampAxis(d: Float, lo: Float, hi: Float): Float = if (lo > hi) (lo + hi) / 2f else d.coerceIn(lo, hi)
        val cdx = clampAxis(dx, bounds.minX - members.minOf { it.boardX }, bounds.maxX - members.maxOf { it.boardX })
        val cdy = clampAxis(dy, bounds.minY - members.minOf { it.boardY }, bounds.maxY - members.maxOf { it.boardY })
        return cdx to cdy
    }

    /**
     * Joins the group [groupId] to any matching loose neighbours that lie where they belong relative
     * to it (same turn, within [JOIN_THRESHOLD_CELLS]). The moving group slides the last bit so the
     * pieces line up exactly, then both share one group. Repeats until nothing more joins.
     */
    private fun joinNeighbours(state: JigsawPuzzleState, groupId: Int): Pair<JigsawPuzzleState, Boolean> {
        var current = state
        var gid = groupId
        var joinedAny = false
        val cols = state.size.cols
        val rows = state.size.rows
        while (true) {
            val byCell = current.pieces.associateBy { it.row * cols + it.col }
            val members = current.pieces.filter { it.zone == PieceZone.BOARD_LOOSE && it.group == gid }
            if (members.isEmpty()) break
            var match: Triple<JigsawPiece, Float, Float>? = null   // (neighbour, shiftX, shiftY)
            search@ for (m in members) {
                for ((dc, dr) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val r = m.row + dr
                    val c = m.col + dc
                    if (r !in 0 until rows || c !in 0 until cols) continue
                    val q = byCell[r * cols + c] ?: continue
                    if (q.zone != PieceZone.BOARD_LOOSE || q.group == gid) continue
                    if ((q.rotationSteps and 3) != (m.rotationSteps and 3)) continue
                    val (ox, oy) = rotateCells(dc.toFloat(), dr.toFloat(), m.rotationSteps)
                    val ex = m.boardX + ox / cols
                    val ey = m.boardY + oy / rows
                    val dist = hypot((q.boardX - ex) * cols, (q.boardY - ey) * rows)
                    if (dist <= JOIN_THRESHOLD_CELLS) {
                        match = Triple(q, q.boardX - ex, q.boardY - ey)
                        break@search
                    }
                }
            }
            val (q, sx, sy) = match ?: break
            val target = q.group
            val z = maxOf(current.pieces.filter { it.group == target && it.zone == PieceZone.BOARD_LOOSE }.maxOf { it.zIndex }, members.maxOf { it.zIndex })
            current = current.copy(pieces = current.pieces.map { p ->
                when {
                    p.zone == PieceZone.BOARD_LOOSE && p.group == gid ->
                        p.copy(boardX = p.boardX + sx, boardY = p.boardY + sy, groupId = target, zIndex = z)
                    p.zone == PieceZone.BOARD_LOOSE && p.group == target -> p.copy(groupId = target, zIndex = z)
                    else -> p
                }
            })
            gid = target
            joinedAny = true
        }
        return current to joinedAny
    }

    /** Moves any loose group that lies outside [bounds] back inside (e.g. after the screen size changes). */
    fun keepLooseInsideBounds(state: JigsawPuzzleState, bounds: TableBounds): JigsawPuzzleState {
        var current = state
        val groups = state.pieces.filter { it.zone == PieceZone.BOARD_LOOSE }.groupBy { it.group }
        for ((g, members) in groups) {
            val (dx, dy) = clampedShift(members, 0f, 0f, bounds)
            if (dx == 0f && dy == 0f) continue
            current = current.copy(pieces = current.pieces.map { p ->
                if (p.zone == PieceZone.BOARD_LOOSE && p.group == g) p.copy(boardX = p.boardX + dx, boardY = p.boardY + dy) else p
            })
        }
        return current
    }


    /**
     * Generates a freshly cut and shuffled jigsaw puzzle with perfectly interlocking
     * interior tabs (+1) and blanks (-1), and flat outer edges (0).
     */
    fun createPuzzle(
        puzzleId: String,
        puzzleTitle: String,
        size: PuzzleSize,
        rotationEnabled: Boolean,
        seed: Long = currentTimeMillis()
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
     * Drops a piece (and the group it belongs to) so the piece's centre lands at ([normX], [normY]).
     * Upright pieces near their home spot lock in (with their whole group). A turned piece near home
     * parks there and asks to be rotated. Otherwise it rests on the table inside [bounds] and joins
     * any matching neighbours lying where they belong.
     */
    fun dropPieceOnBoard(
        state: JigsawPuzzleState,
        pieceId: Int,
        normX: Float,
        normY: Float,
        bounds: TableBounds = boardBounds(state)
    ): PlacementOutcome {
        val piece = state.pieceById(pieceId) ?: return PlacementOutcome.ReturnedToTray(
            state,
            state.pieces.first()
        )
        if (piece.isLocked) {
            return PlacementOutcome.PlacedLooseOnBoard(state, piece)
        }

        // Pieces coming from the tray start on their own at the drop point
        val start = if (piece.zone == PieceZone.BOARD_LOOSE) piece else piece.copy(boardX = normX, boardY = normY, groupId = -1)
        val members = if (piece.zone == PieceZone.BOARD_LOOSE) groupMembers(state, piece) else listOf(start)
        val (dx, dy) = clampedShift(members, normX - start.boardX, normY - start.boardY, bounds)
        val gid = start.group
        val z = state.nextZIndex
        val memberIds = members.map { it.id }.toSet()
        val moved = state.copy(
            pieces = state.pieces.map { p ->
                if (p.id in memberIds) {
                    val base = if (p.id == pieceId) start else p
                    base.copy(zone = PieceZone.BOARD_LOOSE, boardX = base.boardX + dx, boardY = base.boardY + dy, zIndex = z)
                } else p
            },
            nextZIndex = z + 1
        )
        val movedPiece = moved.pieceById(pieceId)!!

        if (distanceToTargetCells(moved, movedPiece) <= snapThresholdCells(moved)) {
            if (movedPiece.isUpright || !moved.rotationEnabled) {
                return lockPieceInPlace(moved, pieceId, incrementStreak = true)
            }
            // Turned the wrong way over its home spot: park the group so this piece sits exactly on it
            val (tx, ty) = moved.targetCenterNormalized(movedPiece)
            val sx = tx - movedPiece.boardX
            val sy = ty - movedPiece.boardY
            val parkedState = moved.copy(
                pieces = moved.pieces.map { p ->
                    if (p.id in memberIds) p.copy(boardX = p.boardX + sx, boardY = p.boardY + sy) else p
                },
                selectedPieceId = pieceId,
                rotationPromptPieceId = pieceId
            )
            return PlacementOutcome.NeedsRotationAtSlot(parkedState, parkedState.pieceById(pieceId)!!)
        }

        val (joinedState, joined) = joinNeighbours(moved, gid)
        val updated = joinedState.copy(
            selectedPieceId = pieceId,
            rotationPromptPieceId = null
        )
        val finalPiece = updated.pieceById(pieceId)!!
        // A join can slide the group onto its home spot
        if (joined && (finalPiece.isUpright || !updated.rotationEnabled) &&
            distanceToTargetCells(updated, finalPiece) <= snapThresholdCells(updated)
        ) {
            return lockPieceInPlace(updated, pieceId, incrementStreak = true)
        }
        return PlacementOutcome.PlacedLooseOnBoard(updated, finalPiece, joined)
    }

    /**
     * Rotates an unplaced piece 90° clockwise. If it is parked over its home slot on the board
     * and rotates upright (0°), it automatically locks into place!
     */
    fun rotatePieceClockwise(
        state: JigsawPuzzleState,
        pieceId: Int,
        bounds: TableBounds = boardBounds(state)
    ): PlacementOutcome {
        val piece = state.pieceById(pieceId) ?: return PlacementOutcome.ReturnedToTray(
            state,
            state.pieces.first()
        )
        if (piece.isLocked) return PlacementOutcome.PlacedLooseOnBoard(state, piece)

        val isLoose = piece.zone == PieceZone.BOARD_LOOSE
        val members = groupMembers(state, piece)
        val memberIds = members.map { it.id }.toSet()
        val cols = state.size.cols
        val rows = state.size.rows
        // Turn every member a quarter turn clockwise around the tapped piece
        var turned = members.map { m ->
            val (ox, oy) = rotateCells((m.boardX - piece.boardX) * cols, (m.boardY - piece.boardY) * rows, 1)
            m.copy(
                rotationSteps = (m.rotationSteps + 1) and 3,
                boardX = if (isLoose) piece.boardX + ox / cols else m.boardX,
                boardY = if (isLoose) piece.boardY + oy / rows else m.boardY,
                zIndex = if (isLoose) state.nextZIndex else m.zIndex
            )
        }
        if (isLoose && turned.size > 1) {
            val (dx, dy) = clampedShift(turned, 0f, 0f, bounds)
            turned = turned.map { it.copy(boardX = it.boardX + dx, boardY = it.boardY + dy) }
        }
        val byId = turned.associateBy { it.id }
        val rotated = byId.getValue(pieceId)
        val nextRot = rotated.rotationSteps
        val intermediate = state.copy(
            pieces = state.pieces.map { if (it.id in memberIds) byId.getValue(it.id) else it },
            selectedPieceId = pieceId,
            rotationPromptPieceId = if (nextRot == 0) null else state.rotationPromptPieceId,
            nextZIndex = if (isLoose) state.nextZIndex + 1 else state.nextZIndex
        )

        if (isLoose && rotated.isUpright &&
            distanceToTargetCells(intermediate, rotated) <= snapThresholdCells(intermediate)
        ) {
            return lockPieceInPlace(intermediate, pieceId, incrementStreak = true)
        }
        if (isLoose) {
            // Turning can line a group up with neighbours it now matches
            val (joinedState, joined) = joinNeighbours(intermediate, rotated.group)
            val finalPiece = joinedState.pieceById(pieceId)!!
            if (joined && finalPiece.isUpright &&
                distanceToTargetCells(joinedState, finalPiece) <= snapThresholdCells(joinedState)
            ) {
                return lockPieceInPlace(joinedState, pieceId, incrementStreak = true)
            }
            return PlacementOutcome.PlacedLooseOnBoard(joinedState, finalPiece, joined)
        }
        return PlacementOutcome.ReturnedToTray(intermediate, rotated)
    }

    /**
     * Returns a loose piece back into the bottom tray.
     */
    fun returnPieceToTray(state: JigsawPuzzleState, pieceId: Int): JigsawPuzzleState {
        val piece = state.pieceById(pieceId) ?: return state
        if (piece.isLocked) return state
        val memberIds = groupMembers(state, piece).map { it.id }.toSet()
        return state.copy(
            pieces = state.pieces.map { if (it.id in memberIds) it.copy(zone = PieceZone.TRAY, zIndex = 0, groupId = -1) else it },
            selectedPieceId = if (state.selectedPieceId == pieceId) null else state.selectedPieceId,
            rotationPromptPieceId = if (state.rotationPromptPieceId == pieceId) null else state.rotationPromptPieceId
        )
    }

    /**
     * Sweeps only single (unconnected) loose pieces from the board workspace neatly back into the
     * tray, leaving any connected loose groups untouched on the table.
     */
    fun tidyLoosePiecesToTray(state: JigsawPuzzleState): Pair<JigsawPuzzleState, Int> {
        val singleIds = state.singleLooseBoardPieces.map { it.id }.toSet()
        if (singleIds.isEmpty()) return state to 0
        val tidied = state.pieces.map { piece ->
            if (piece.id in singleIds) {
                piece.copy(zone = PieceZone.TRAY, zIndex = 0, groupId = -1)
            } else piece
        }
        return state.copy(
            pieces = tidied,
            selectedPieceId = if (state.selectedPieceId in singleIds) null else state.selectedPieceId,
            rotationPromptPieceId = if (state.rotationPromptPieceId in singleIds) null else state.rotationPromptPieceId
        ) to singleIds.size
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
        // A piece locks in together with every piece joined to it (they all belong in place)
        val memberIds = groupMembers(state, piece).map { it.id }.toSet()
        fun lockOne(p: JigsawPiece): JigsawPiece {
            val (tx, ty) = state.targetCenterNormalized(p)
            return p.copy(zone = PieceZone.BOARD_LOCKED, boardX = tx, boardY = ty, rotationSteps = 0, zIndex = 0, groupId = -1)
        }
        val locked = lockOne(piece)

        val newPieces = state.pieces.map { if (it.id in memberIds) lockOne(it) else it }
        val newLockedCount = newPieces.count { it.isLocked }
        val remainingEdges = newPieces.count { it.isEdgePiece && !it.isLocked }
        val justFinishedEdges = !state.edgesCompletedNotified && remainingEdges == 0
        val justReachedHalfway = !state.halfwayNotified && newLockedCount * 2 >= newPieces.size && newLockedCount < newPieces.size
        val justCompletedPuzzle = newLockedCount == newPieces.size
        val nextEdgesFilter = if (remainingEdges == 0) false else state.edgesOnlyFilter

        val updated = state.copy(
            pieces = newPieces,
            edgesOnlyFilter = nextEdgesFilter,
            selectedPieceId = if (state.selectedPieceId in memberIds) null else state.selectedPieceId,
            hintedPieceId = if (state.hintedPieceId in memberIds) null else state.hintedPieceId,
            rotationPromptPieceId = if (state.rotationPromptPieceId in memberIds) null else state.rotationPromptPieceId,
            lastSnappedPieceId = pieceId,
            snapStreak = if (incrementStreak) state.snapStreak + 1 else state.snapStreak,
            edgesCompletedNotified = state.edgesCompletedNotified || justFinishedEdges,
            halfwayNotified = state.halfwayNotified || justReachedHalfway
        )
        return PlacementOutcome.Snapped(
            state = updated,
            piece = locked,
            lockedCount = memberIds.size,
            justFinishedEdges = justFinishedEdges,
            justReachedHalfway = justReachedHalfway,
            justCompletedPuzzle = justCompletedPuzzle
        )
    }
}
