package com.example.engine

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import org.jetbrains.compose.resources.DrawableResource

/**
 * Sliced graphical assets for an active jigsaw session:
 * - [fullPreview]: cropped master artwork for preview overlay, ghost guide, and victory frame.
 * - [pieceBitmaps]: die-cut interlocking piece images keyed by [JigsawPiece.id], padded by
 *   [JigsawBitmapSlicer.TAB_MARGIN_RATIO] on all 4 sides so protruding tabs never clip and
 *   centered rotation is exact.
 */
data class SlicedPuzzleAssets(
    val fullPreview: ImageBitmap,
    val pieceBitmaps: Map<Int, ImageBitmap>
)

object JigsawBitmapSlicer {

    const val TAB_MARGIN_RATIO: Float = 0.28f
    const val PIECE_OVERFLOW_SCALE: Float = 1f + 2f * TAB_MARGIN_RATIO
    const val MASTER_SIZE_PX: Int = 1080

    /**
     * Picks exact integer-multiple master dimensions so every cell is a crisp square while
     * keeping total heap usage light (~15-24 MB) even for 250 and 500-piece puzzles.
     */
    fun computeMasterDimensions(size: PuzzleSize): Pair<Int, Int> {
        val cellPx = when {
            size.totalPieces >= 400 -> 58
            size.totalPieces >= 200 -> 68
            else -> (MASTER_SIZE_PX / size.maxDim).coerceAtLeast(96)
        }
        return (cellPx * size.cols) to (cellPx * size.rows)
    }

    fun buildComposePiecePath(
        edges: PieceEdges,
        left: Float,
        top: Float,
        cellSize: Float
    ): Path {
        val right = left + cellSize
        val bottom = top + cellSize
        val p = Path()
        p.moveTo(left, top)
        appendComposeEdge(p, left, top, right, top, edges.top)
        appendComposeEdge(p, right, top, right, bottom, edges.right)
        appendComposeEdge(p, right, bottom, left, bottom, edges.bottom)
        appendComposeEdge(p, left, bottom, left, top, edges.left)
        p.close()
        return p
    }

    private fun appendComposeEdge(
        path: Path,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        sign: Int
    ) {
        if (sign == 0) {
            path.lineTo(x1, y1)
            return
        }
        val dx = x1 - x0
        val dy = y1 - y0
        val nx = dy * sign
        val ny = -dx * sign

        fun px(t: Float, n: Float) = x0 + dx * t + nx * n
        fun py(t: Float, n: Float) = y0 + dy * t + ny * n

        path.cubicTo(
            px(0.28f, 0.00f), py(0.28f, 0.00f),
            px(0.39f, -0.035f), py(0.39f, -0.035f),
            px(0.37f, 0.06f), py(0.37f, 0.06f)
        )
        path.cubicTo(
            px(0.33f, 0.17f), py(0.33f, 0.17f),
            px(0.40f, 0.24f), py(0.40f, 0.24f),
            px(0.50f, 0.24f), py(0.50f, 0.24f)
        )
        path.cubicTo(
            px(0.60f, 0.24f), py(0.60f, 0.24f),
            px(0.67f, 0.17f), py(0.67f, 0.17f),
            px(0.63f, 0.06f), py(0.63f, 0.06f)
        )
        path.cubicTo(
            px(0.61f, -0.035f), py(0.61f, -0.035f),
            px(0.72f, 0.00f), py(0.72f, 0.00f),
            x1, y1
        )
    }
}

expect object JigsawPlatformSlicer {
    suspend fun sliceFromCurated(drawableRes: DrawableResource, state: JigsawPuzzleState): SlicedPuzzleAssets
    suspend fun sliceFromCustom(storageRef: String, state: JigsawPuzzleState): SlicedPuzzleAssets
    suspend fun loadCustomThumbnail(storageRef: String, targetSizePx: Int = 380): ImageBitmap?
}
