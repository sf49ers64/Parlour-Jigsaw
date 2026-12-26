@file:OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)

package com.example.engine

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.data.WebCustomPhotoStore
import kotlinx.coroutines.yield
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import kotlin.math.roundToInt

actual object JigsawPlatformSlicer {

    actual suspend fun sliceFromCurated(
        drawableRes: DrawableResource,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets {
        val bytes = getDrawableResourceBytes(getSystemResourceEnvironment(), drawableRes)
        val raw = bytes.decodeToImageBitmap()
        val (masterW, masterH) = JigsawBitmapSlicer.computeMasterDimensions(state.size)
        val cropped = centerCropToSize(raw, masterW, masterH)
        return sliceMasterBitmap(cropped, state)
    }

    actual suspend fun sliceFromCustom(
        storageRef: String,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets {
        val bytes = WebCustomPhotoStore.getBytes(storageRef)
            ?: error("Unable to find custom puzzle image $storageRef")
        val raw = bytes.decodeToImageBitmap()
        val (masterW, masterH) = JigsawBitmapSlicer.computeMasterDimensions(state.size)
        val cropped = centerCropToSize(raw, masterW, masterH)
        return sliceMasterBitmap(cropped, state)
    }

    actual suspend fun loadCustomThumbnail(
        storageRef: String,
        targetSizePx: Int
    ): ImageBitmap? {
        val bytes = WebCustomPhotoStore.getBytes(storageRef) ?: return null
        return runCatching {
            val raw = bytes.decodeToImageBitmap()
            centerCropToSize(raw, targetSizePx, targetSizePx)
        }.getOrNull()
    }

    private fun centerCropToSize(
        source: ImageBitmap,
        targetWidth: Int,
        targetHeight: Int
    ): ImageBitmap {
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
        val srcCropW = cropW.roundToInt().coerceIn(1, source.width - srcLeft)
        val srcCropH = cropH.roundToInt().coerceIn(1, source.height - srcTop)

        val out = ImageBitmap(targetWidth, targetHeight)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            isAntiAlias = true
            filterQuality = FilterQuality.Medium
        }
        canvas.drawImageRect(
            image = source,
            srcOffset = IntOffset(srcLeft, srcTop),
            srcSize = IntSize(srcCropW, srcCropH),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(targetWidth, targetHeight),
            paint = paint
        )
        return out
    }

    private suspend fun sliceMasterBitmap(
        master: ImageBitmap,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets {
        val cols = state.size.cols
        val cellPx = master.width.toFloat() / cols.toFloat()
        val marginPx = cellPx * JigsawBitmapSlicer.TAB_MARGIN_RATIO
        val pieceCanvasPx = (cellPx * JigsawBitmapSlicer.PIECE_OVERFLOW_SCALE).roundToInt().coerceAtLeast(24)

        val imgPaint = Paint().apply {
            isAntiAlias = true
            filterQuality = FilterQuality.Medium
        }
        val highlightPaint = Paint().apply {
            isAntiAlias = true
            style = PaintingStyle.Stroke
            color = Color(red = 255 / 255f, green = 248 / 255f, blue = 232 / 255f, alpha = 115 / 255f)
            strokeWidth = (cellPx * 0.026f).coerceIn(1.2f, 4.2f)
            strokeJoin = StrokeJoin.Round
        }
        val rimShadowPaint = Paint().apply {
            isAntiAlias = true
            style = PaintingStyle.Stroke
            color = Color(red = 26 / 255f, green = 16 / 255f, blue = 10 / 255f, alpha = 130 / 255f)
            strokeWidth = (cellPx * 0.022f).coerceIn(1.1f, 3.6f)
            strokeJoin = StrokeJoin.Round
        }

        val map = HashMap<Int, ImageBitmap>(state.pieces.size)

        state.pieces.forEachIndexed { idx, piece ->
            val outBmp = ImageBitmap(pieceCanvasPx, pieceCanvasPx)
            val canvas = Canvas(outBmp)
            val path = JigsawBitmapSlicer.buildComposePiecePath(
                edges = piece.edges,
                left = marginPx,
                top = marginPx,
                cellSize = cellPx
            )

            canvas.save()
            canvas.clipPath(path)
            val drawLeft = marginPx - piece.col * cellPx
            val drawTop = marginPx - piece.row * cellPx
            canvas.drawImage(master, Offset(drawLeft, drawTop), imgPaint)

            canvas.save()
            canvas.translate(1.2f, 1.2f)
            canvas.drawPath(path, highlightPaint)
            canvas.restore()
            canvas.restore()

            canvas.drawPath(path, rimShadowPaint)
            map[piece.id] = outBmp

            // Yield periodically on large puzzles so the browser stays responsive
            if (idx > 0 && idx % 24 == 0) {
                yield()
            }
        }

        return SlicedPuzzleAssets(
            fullPreview = master,
            pieceBitmaps = map
        )
    }
}
