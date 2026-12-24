package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Sliced graphical assets for an active jigsaw session:
 * - [fullPreview]: square master artwork for preview overlay, ghost guide, and victory frame.
 * - [pieceBitmaps]: die-cut interlocking piece images keyed by [JigsawPiece.id], padded by
 *   [TAB_MARGIN_RATIO] on all 4 sides so protruding tabs never clip and centered rotation is exact.
 */
data class SlicedPuzzleAssets(
    val fullPreview: ImageBitmap,
    val pieceBitmaps: Map<Int, ImageBitmap>
)

object JigsawBitmapSlicer {

    const val TAB_MARGIN_RATIO: Float = 0.28f
    const val PIECE_OVERFLOW_SCALE: Float = 1f + 2f * TAB_MARGIN_RATIO
    private const val MASTER_SIZE_PX = 1080

    fun sliceFromDrawable(
        context: Context,
        @DrawableRes drawableRes: Int,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val raw = BitmapFactory.decodeResource(context.resources, drawableRes, opts)
            ?: error("Unable to decode drawable resource $drawableRes")
        val (masterW, masterH) = computeMasterDimensions(state.size)
        val cropped = centerCropToSize(raw, masterW, masterH)
        if (cropped !== raw) raw.recycle()
        return sliceMasterBitmap(cropped, state)
    }

    fun sliceFromFilePath(
        filePath: String,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets {
        val raw = BitmapFactory.decodeFile(filePath)
            ?: error("Unable to decode custom puzzle image at $filePath")
        val (masterW, masterH) = computeMasterDimensions(state.size)
        val cropped = centerCropToSize(raw, masterW, masterH)
        if (cropped !== raw) raw.recycle()
        return sliceMasterBitmap(cropped, state)
    }

    /**
     * Decodes a user-selected photo URI (from Android Photo Picker), respects EXIF orientation
     * on API 28+, center-crops to a square, and saves a crisp JPEG into internal app storage.
     */
    fun decodeAndSaveCustomPhoto(
        context: Context,
        uri: Uri,
        destFilePath: String
    ): Boolean {
        val raw: Bitmap = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.isMutableRequired = false
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > 2048) {
                        val scale = 2048f / maxDim.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).roundToInt().coerceAtLeast(1),
                            (info.size.height * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: return false
            }
        } catch (_: Throwable) {
            return false
        }
        return saveSquare(raw, destFilePath)
    }

    /**
     * Decodes an image held in memory (e.g. read out of an expansion pack zip), crops it square and
     * saves it like an imported photo. Returns false if the bytes aren't a readable picture.
     */
    fun decodeAndSaveImageBytes(bytes: ByteArray, destFilePath: String): Boolean {
        val raw: Bitmap = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.isMutableRequired = false
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > 2048) {
                        val scale = 2048f / maxDim.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).roundToInt().coerceAtLeast(1),
                            (info.size.height * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return false
            }
        } catch (_: Throwable) {
            return false
        }
        return saveSquare(raw, destFilePath)
    }

    private fun saveSquare(raw: Bitmap, destFilePath: String): Boolean {
        val square = centerCropSquare(raw, MASTER_SIZE_PX)
        if (square !== raw) raw.recycle()
        return try {
            java.io.File(destFilePath).outputStream().use { out ->
                square.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            square.recycle()
            true
        } catch (_: Throwable) {
            square.recycle()
            false
        }
    }

    fun loadThumbnail(filePath: String, targetSizePx: Int = 380): ImageBitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, bounds)
            val minSide = min(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (minSide / (sample * 2) >= targetSizePx) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(filePath, decodeOpts) ?: return null
            bmp.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Picks exact integer-multiple master dimensions so every cell is a crisp square while
     * keeping total heap usage light (~15-24 MB) even for 250 and 500-piece puzzles.
     */
    private fun computeMasterDimensions(size: PuzzleSize): Pair<Int, Int> {
        val cellPx = when {
            size.totalPieces >= 400 -> 58 // 20x25 -> 1160x1450 master, 90px piece bitmaps (~16 MB)
            size.totalPieces >= 200 -> 68 // 16x16 -> 1088x1088 master, 106px piece bitmaps (~11 MB)
            else -> (MASTER_SIZE_PX / size.maxDim).coerceAtLeast(96)
        }
        return (cellPx * size.cols) to (cellPx * size.rows)
    }

    private fun sliceMasterBitmap(
        master: Bitmap,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets {
        val cols = state.size.cols
        val cellPx = master.width.toFloat() / cols.toFloat()
        val marginPx = cellPx * TAB_MARGIN_RATIO
        val pieceCanvasPx = (cellPx * PIECE_OVERFLOW_SCALE).roundToInt().coerceAtLeast(24)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(115, 255, 248, 232)
            strokeWidth = (cellPx * 0.026f).coerceIn(1.2f, 4.2f)
            strokeJoin = Paint.Join.ROUND
        }
        val rimShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(130, 26, 16, 10)
            strokeWidth = (cellPx * 0.022f).coerceIn(1.1f, 3.6f)
            strokeJoin = Paint.Join.ROUND
        }

        val map = HashMap<Int, ImageBitmap>(state.pieces.size)

        for (piece in state.pieces) {
            val outBmp = Bitmap.createBitmap(pieceCanvasPx, pieceCanvasPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outBmp)

            val path = buildAndroidPiecePath(
                edges = piece.edges,
                left = marginPx,
                top = marginPx,
                cellSize = cellPx
            )

            canvas.save()
            canvas.clipPath(path)
            val drawLeft = marginPx - piece.col * cellPx
            val drawTop = marginPx - piece.row * cellPx
            canvas.drawBitmap(master, drawLeft, drawTop, imgPaint)

            canvas.save()
            canvas.translate(1.2f, 1.2f)
            canvas.drawPath(path, highlightPaint)
            canvas.restore()
            canvas.restore()

            canvas.drawPath(path, rimShadowPaint)

            map[piece.id] = outBmp.asImageBitmap()
        }

        return SlicedPuzzleAssets(
            fullPreview = master.asImageBitmap(),
            pieceBitmaps = map
        )
    }

    private fun centerCropSquare(source: Bitmap, targetSize: Int): Bitmap =
        centerCropToSize(source, targetSize, targetSize)

    private fun centerCropToSize(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()
        val targetAspect = targetWidth.toFloat() / targetHeight.toFloat()
        val srcAspect = srcW / srcH

        val cropW: Float
        val cropH: Float
        if (srcAspect > targetAspect) {
            cropH = srcH
            cropW = srcH * targetAspect
        } else {
            cropW = srcW
            cropH = srcW / targetAspect
        }
        val srcLeft = ((srcW - cropW) / 2f).roundToInt().coerceAtLeast(0)
        val srcTop = ((srcH - cropH) / 2f).roundToInt().coerceAtLeast(0)
        val srcRight = (srcLeft + cropW.roundToInt()).coerceAtMost(source.width)
        val srcBottom = (srcTop + cropH.roundToInt()).coerceAtMost(source.height)

        val out = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(
            source,
            Rect(srcLeft, srcTop, srcRight, srcBottom),
            Rect(0, 0, targetWidth, targetHeight),
            paint
        )
        return out
    }

    fun buildAndroidPiecePath(
        edges: PieceEdges,
        left: Float,
        top: Float,
        cellSize: Float
    ): Path {
        val right = left + cellSize
        val bottom = top + cellSize
        val p = Path()
        p.moveTo(left, top)
        appendAndroidEdge(p, left, top, right, top, edges.top)
        appendAndroidEdge(p, right, top, right, bottom, edges.right)
        appendAndroidEdge(p, right, bottom, left, bottom, edges.bottom)
        appendAndroidEdge(p, left, bottom, left, top, edges.left)
        p.close()
        return p
    }

    fun buildComposePiecePath(
        edges: PieceEdges,
        left: Float,
        top: Float,
        cellSize: Float
    ): androidx.compose.ui.graphics.Path {
        val right = left + cellSize
        val bottom = top + cellSize
        val p = androidx.compose.ui.graphics.Path()
        p.moveTo(left, top)
        appendComposeEdge(p, left, top, right, top, edges.top)
        appendComposeEdge(p, right, top, right, bottom, edges.right)
        appendComposeEdge(p, right, bottom, left, bottom, edges.bottom)
        appendComposeEdge(p, left, bottom, left, top, edges.left)
        p.close()
        return p
    }

    private fun appendAndroidEdge(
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

    private fun appendComposeEdge(
        path: androidx.compose.ui.graphics.Path,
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
