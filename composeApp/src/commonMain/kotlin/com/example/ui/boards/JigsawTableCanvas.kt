package com.example.ui.boards

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.resources.Res
import com.example.resources.action_rotate
import com.example.resources.cd_rotate_button
import com.example.engine.JigsawBitmapSlicer
import com.example.engine.JigsawPiece
import com.example.engine.JigsawPuzzleState
import com.example.engine.PieceZone
import com.example.engine.SlicedPuzzleAssets
import com.example.ui.theme.*
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Deliberate hold duration before lifting a piece out of the bottom tray.
 * Prevents accidental grabs while sliding horizontally across the tray.
 */
private const val TRAY_HOLD_TO_DRAG_MS = 300L

/**
 * Tracks a live piece drag in root screen coordinates with pointer-type awareness
 * (S-Pen / stylus / mouse vs touch finger) and exact grab offset preservation so pieces
 * never jump or drift away from the S-Pen tip.
 */
data class ActiveDragSession(
    val pieceId: Int,
    val pointerRootPos: Offset,
    val grabOffsetInRoot: Offset,
    val fromTray: Boolean,
    val isPrecisionPointer: Boolean,
    val initialDrawSizePx: Float
)

/**
 * Exact screen-space metrics for the expanded tabletop viewport and the unzoomed puzzle mat inside it.
 * Keeping viewport bounds and mat bounds distinct allows zoomed puzzles to expand cleanly across
 * the entire tabletop frame while preserving 1:1 coordinate math for drags, snaps, and piece sizing.
 */
data class BoardViewportMetrics(
    val viewportRectInRoot: Rect = Rect.Zero,
    val matRectInViewport: Rect = Rect.Zero
) {
    val isValid: Boolean
        get() = viewportRectInRoot.width > 10f && matRectInViewport.width > 10f
}

fun computeMatRectInViewport(
    viewportWidth: Float,
    viewportHeight: Float,
    cols: Int,
    rows: Int,
    insetPx: Float
): Rect {
    if (viewportWidth <= 1f || viewportHeight <= 1f || cols <= 0 || rows <= 0) return Rect.Zero
    val availW = (viewportWidth - insetPx * 2f).coerceAtLeast(60f)
    val availH = (viewportHeight - insetPx * 2f).coerceAtLeast(60f)
    val targetAspect = cols.toFloat() / rows.toFloat()
    val matW: Float
    val matH: Float
    if (availW / availH > targetAspect) {
        matH = availH
        matW = matH * targetAspect
    } else {
        matW = availW
        matH = matW / targetAspect
    }
    val left = (viewportWidth - matW) * 0.5f
    val top = (viewportHeight - matH) * 0.5f
    return Rect(left = left, top = top, right = left + matW, bottom = top + matH)
}

fun computeBoardMaxPan(
    viewportWidth: Float,
    viewportHeight: Float,
    matWidth: Float,
    matHeight: Float,
    zoom: Float,
    edgeCushionPx: Float = 0f
): Offset {
    if (zoom <= 1.01f) return Offset.Zero
    val maxX = ((matWidth * zoom - viewportWidth) * 0.5f + edgeCushionPx).coerceAtLeast(0f)
    val maxY = ((matHeight * zoom - viewportHeight) * 0.5f + edgeCushionPx).coerceAtLeast(0f)
    return Offset(maxX, maxY)
}

/**
 * Interactive framed Jigsaw Board workspace.
 * Fills the full available parlor tabletop viewport so the puzzle sits larger at 1x
 * and expands seamlessly edge-to-edge across the full height when zoomed in.
 */
@Composable
fun JigsawBoardWorkspace(
    state: JigsawPuzzleState,
    assets: SlicedPuzzleAssets,
    draggingPieceId: Int?,
    zoomScale: Float,
    maxZoom: Float,
    panOffset: Offset,
    onZoomPanChange: (Float, Offset) -> Unit,
    onBoardMetricsChanged: (BoardViewportMetrics) -> Unit,
    onStartDragLoosePiece: (
        pieceId: Int,
        pointerRootPos: Offset,
        grabOffsetInRoot: Offset,
        isPrecisionPointer: Boolean,
        drawSizePx: Float
    ) -> Unit,
    onMoveDrag: (pointerRootPos: Offset) -> Unit,
    onEndDrag: (pointerRootPos: Offset) -> Unit,
    onTapLoosePiece: (pieceId: Int) -> Unit,
    onTapBoardEmpty: (normX: Float, normY: Float) -> Unit,
    onDismissPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tableFinish = LocalTableFinish.current
    val infiniteTransition = rememberInfiniteTransition(label = "jigsaw_board_pulse")
    val hintPulse by infiniteTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.96f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "hint_pulse"
    )
    val completedFade by animateFloatAsState(
        targetValue = if (state.isCompleted) 1f else 0f,
        animationSpec = tween(550),
        label = "completed_fade"
    )

    val matColor = Color(0xFF28201B)
    val tabletopApronColor = Color(0xFF1D1713)
    val matBorderColor = Color(0xFF6B533E)

    val density = LocalDensity.current
    val minLooseHitPx = with(density) { 20.dp.toPx() }
    val matInsetPx = with(density) { 4.dp.toPx() }
    val currentState by rememberUpdatedState(state)
    val currentDraggingId by rememberUpdatedState(draggingPieceId)
    val currentZoom by rememberUpdatedState(zoomScale)
    val currentMaxZoom by rememberUpdatedState(maxZoom)
    val currentPan by rememberUpdatedState(panOffset)
    val currentOnZoomPanChange by rememberUpdatedState(onZoomPanChange)
    val currentOnBoardMetricsChanged by rememberUpdatedState(onBoardMetricsChanged)
    val currentOnStartDragLoose by rememberUpdatedState(onStartDragLoosePiece)
    val currentOnMoveDragBoard by rememberUpdatedState(onMoveDrag)
    val currentOnEndDragBoard by rememberUpdatedState(onEndDrag)
    val currentOnTapLoose by rememberUpdatedState(onTapLoosePiece)
    val currentOnTapBoardEmpty by rememberUpdatedState(onTapBoardEmpty)
    val currentOnDismissPreview by rememberUpdatedState(onDismissPreview)
    var boardLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(state.size.id, boardLayoutCoords) {
        val coords = boardLayoutCoords
        if (coords != null && coords.isAttached) {
            val viewRect = coords.boundsInRoot()
            val matRect = computeMatRectInViewport(
                viewportWidth = viewRect.width,
                viewportHeight = viewRect.height,
                cols = state.size.cols,
                rows = state.size.rows,
                insetPx = matInsetPx
            )
            currentOnBoardMetricsChanged(BoardViewportMetrics(viewRect, matRect))
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val framePadding = 5.dp
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .shadow(14.dp, RoundedCornerShape(16.dp))
                .testTag("jigsaw_board_frame"),
            shape = RoundedCornerShape(16.dp),
            color = tableFinish.frameOuter,
            border = BorderStroke(2.dp, tableFinish.brassTrim.copy(alpha = 0.72f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(framePadding)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tabletopApronColor)
                    .border(1.dp, matBorderColor.copy(alpha = 0.65f), RoundedCornerShape(11.dp))
                    .onGloballyPositioned { coords ->
                        boardLayoutCoords = coords
                        val viewRect = coords.boundsInRoot()
                        val matRect = computeMatRectInViewport(
                            viewportWidth = viewRect.width,
                            viewportHeight = viewRect.height,
                            cols = currentState.size.cols,
                            rows = currentState.size.rows,
                            insetPx = matInsetPx
                        )
                        currentOnBoardMetricsChanged(BoardViewportMetrics(viewRect, matRect))
                    }
                    .pointerInput(state.puzzleId, state.size.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val isPrecision = down.type == PointerType.Stylus ||
                                down.type == PointerType.Eraser ||
                                down.type == PointerType.Mouse
                            val slop = if (isPrecision) viewConfiguration.touchSlop * 0.55f else viewConfiguration.touchSlop

                            fun localToRootSafe(localPos: Offset): Offset {
                                val coords = boardLayoutCoords
                                return if (coords != null && coords.isAttached) {
                                    coords.localToRoot(localPos)
                                } else {
                                    localPos
                                }
                            }

                            if (currentState.showPreviewOverlay) {
                                var moved = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if ((change.position - down.position).getDistance() > slop) {
                                        moved = true
                                    }
                                    if (!change.pressed) {
                                        if (!moved) currentOnDismissPreview()
                                        break
                                    }
                                }
                                return@awaitEachGesture
                            }

                            val viewW = size.width.toFloat().coerceAtLeast(1f)
                            val viewH = size.height.toFloat().coerceAtLeast(1f)
                            val matRect = computeMatRectInViewport(
                                viewportWidth = viewW,
                                viewportHeight = viewH,
                                cols = currentState.size.cols,
                                rows = currentState.size.rows,
                                insetPx = matInsetPx
                            )
                            val matW = matRect.width.coerceAtLeast(1f)
                            val matH = matRect.height.coerceAtLeast(1f)
                            val cellPx = matW / currentState.size.cols.toFloat()

                            fun localToNormalized(localPos: Offset, zoom: Float, pan: Offset): Offset {
                                val cx = viewW / 2f
                                val cy = viewH / 2f
                                val unscaledX = (localPos.x - cx - pan.x) / zoom + cx
                                val unscaledY = (localPos.y - cy - pan.y) / zoom + cy
                                return Offset(
                                    (unscaledX - matRect.left) / matW,
                                    (unscaledY - matRect.top) / matH
                                )
                            }

                            fun normalizedToLocal(normX: Float, normY: Float, zoom: Float, pan: Offset): Offset {
                                val cx = viewW / 2f
                                val cy = viewH / 2f
                                val rawX = matRect.left + normX * matW
                                val rawY = matRect.top + normY * matH
                                return Offset(
                                    (rawX - cx) * zoom + cx + pan.x,
                                    (rawY - cy) * zoom + cy + pan.y
                                )
                            }

                            val initialZoom = currentZoom
                            val initialPan = currentPan
                            val downNorm = localToNormalized(down.position, initialZoom, initialPan)
                            val downUnscaledX = downNorm.x * matW
                            val downUnscaledY = downNorm.y * matH
                            val hitRadiusPx = maxOf(cellPx * 0.62f, minLooseHitPx / initialZoom)
                            val hitLoose = currentState.looseBoardPieces
                                .reversed()
                                .firstOrNull { piece ->
                                    hypot(
                                        piece.boardX * matW - downUnscaledX,
                                        piece.boardY * matH - downUnscaledY
                                    ) <= hitRadiusPx
                                }

                            var draggingLoose = false
                            var panningBoard = false
                            var movedPastSlop = false
                            var pinching = false
                            var prevPinchDist = 0f
                            var prevPinchCentroid = Offset.Zero
                            var lastLocalPos = down.position
                            var lastRootPos = localToRootSafe(down.position)

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }

                                    // Two-finger pinch-to-zoom & pan across the expanded viewport
                                    if (pressed.size >= 2) {
                                        if (draggingLoose) {
                                            draggingLoose = false
                                            currentOnEndDragBoard(lastRootPos)
                                        }
                                        val p0 = pressed[0].position
                                        val p1 = pressed[1].position
                                        val dist = (p0 - p1).getDistance()
                                        val centroid = (p0 + p1) / 2f
                                        if (!pinching) {
                                            pinching = true
                                            prevPinchDist = dist
                                            prevPinchCentroid = centroid
                                        } else if (prevPinchDist > 12f && dist > 12f) {
                                            val factor = dist / prevPinchDist
                                            val oldZoom = currentZoom
                                            val nextZoom = (oldZoom * factor).coerceIn(1f, currentMaxZoom)
                                            val cx = viewW / 2f
                                            val cy = viewH / 2f
                                            val centroidDelta = centroid - prevPinchCentroid
                                            val ratio = nextZoom / oldZoom
                                            val rawPanX = (currentPan.x - (prevPinchCentroid.x - cx)) * ratio + (prevPinchCentroid.x - cx) + centroidDelta.x
                                            val rawPanY = (currentPan.y - (prevPinchCentroid.y - cy)) * ratio + (prevPinchCentroid.y - cy) + centroidDelta.y
                                            val maxPan = computeBoardMaxPan(
                                                viewportWidth = viewW,
                                                viewportHeight = viewH,
                                                matWidth = matW,
                                                matHeight = matH,
                                                zoom = nextZoom
                                            )
                                            val nextPan = if (nextZoom <= 1.01f) {
                                                Offset.Zero
                                            } else {
                                                Offset(
                                                    rawPanX.coerceIn(-maxPan.x, maxPan.x),
                                                    rawPanY.coerceIn(-maxPan.y, maxPan.y)
                                                )
                                            }
                                            currentOnZoomPanChange(nextZoom, nextPan)
                                            prevPinchDist = dist
                                            prevPinchCentroid = centroid
                                        }
                                        pressed.forEach { it.consume() }
                                        continue
                                    } else if (pinching) {
                                        if (pressed.isEmpty()) break
                                        continue
                                    }

                                    val change: PointerInputChange = event.changes.firstOrNull { it.id == down.id } ?: break
                                    val currentRoot = localToRootSafe(change.position)

                                    if (!change.pressed) {
                                        if (draggingLoose && hitLoose != null) {
                                            draggingLoose = false
                                            currentOnEndDragBoard(currentRoot)
                                        } else if (!panningBoard && !movedPastSlop) {
                                            if (hitLoose != null) {
                                                currentOnTapLoose(hitLoose.id)
                                            } else {
                                                val tapNorm = localToNormalized(change.position, currentZoom, currentPan)
                                                currentOnTapBoardEmpty(tapNorm.x, tapNorm.y)
                                            }
                                        }
                                        break
                                    }

                                    val totalDist = (change.position - down.position).getDistance()
                                    if (totalDist > slop) {
                                        movedPastSlop = true
                                    }
                                    if (hitLoose != null) {
                                        if (!draggingLoose && totalDist > slop) {
                                            draggingLoose = true
                                            // Preserve exact grab point relative to piece center so it tracks 1:1 with S-Pen/finger!
                                            val pieceLocalCenter = normalizedToLocal(
                                                hitLoose.boardX,
                                                hitLoose.boardY,
                                                currentZoom,
                                                currentPan
                                            )
                                            val pieceRootCenter = localToRootSafe(pieceLocalCenter)
                                            val downRoot = localToRootSafe(down.position)
                                            val grabOffset = pieceRootCenter - downRoot
                                            val drawSize = cellPx * currentZoom * JigsawBitmapSlicer.PIECE_OVERFLOW_SCALE
                                            currentOnStartDragLoose(
                                                hitLoose.id,
                                                currentRoot,
                                                grabOffset,
                                                isPrecision,
                                                drawSize
                                            )
                                        }
                                        if (draggingLoose) {
                                            change.consume()
                                            lastRootPos = currentRoot
                                            currentOnMoveDragBoard(currentRoot)
                                        }
                                    } else if (currentZoom > 1.01f) {
                                        if (!panningBoard && totalDist > slop) {
                                            panningBoard = true
                                        }
                                        if (panningBoard) {
                                            change.consume()
                                            val delta = change.position - lastLocalPos
                                            val maxPan = computeBoardMaxPan(
                                                viewportWidth = viewW,
                                                viewportHeight = viewH,
                                                matWidth = matW,
                                                matHeight = matH,
                                                zoom = currentZoom
                                            )
                                            val nextPan = Offset(
                                                (currentPan.x + delta.x).coerceIn(-maxPan.x, maxPan.x),
                                                (currentPan.y + delta.y).coerceIn(-maxPan.y, maxPan.y)
                                            )
                                            currentOnZoomPanChange(currentZoom, nextPan)
                                        }
                                    }
                                    lastLocalPos = change.position
                                    lastRootPos = currentRoot
                                }
                            } finally {
                                // Guarantee drag never stays stuck if gesture is interrupted (e.g., S-Pen palm rejection)
                                if (draggingLoose) {
                                    currentOnEndDragBoard(lastRootPos)
                                }
                            }
                        }
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                ) {
                    val matRect = computeMatRectInViewport(
                        viewportWidth = size.width,
                        viewportHeight = size.height,
                        cols = state.size.cols,
                        rows = state.size.rows,
                        insetPx = matInsetPx
                    )
                    val matLeft = matRect.left
                    val matTop = matRect.top
                    val boardW = matRect.width
                    val boardH = matRect.height
                    val cols = state.size.cols
                    val rows = state.size.rows
                    val cellW = boardW / cols.toFloat()
                    val cellH = boardH / rows.toFloat()
                    val pieceDrawSize = cellW * JigsawBitmapSlicer.PIECE_OVERFLOW_SCALE

                    // 0. Recessed puzzle mat surface & delicate brass boundary line
                    drawRect(
                        color = matColor,
                        topLeft = Offset(matLeft, matTop),
                        size = androidx.compose.ui.geometry.Size(boardW, boardH)
                    )
                    drawRect(
                        color = BrassGold.copy(alpha = 0.42f),
                        topLeft = Offset(matLeft, matTop),
                        size = androidx.compose.ui.geometry.Size(boardW, boardH),
                        style = Stroke(width = 1.6f / zoomScale.coerceAtLeast(1f))
                    )

                    // 1. Optional Ghost Reference Image & Soft Grid
                    if (state.showGhostGuide && !state.isCompleted) {
                        drawImage(
                            image = assets.fullPreview,
                            dstOffset = IntOffset(matLeft.roundToInt(), matTop.roundToInt()),
                            dstSize = IntSize(boardW.roundToInt(), boardH.roundToInt()),
                            alpha = 0.24f
                        )
                        val gridStroke = if (state.size.maxDim >= 16) 0.75f else 1.2f
                        val gridColor = BrassGold.copy(alpha = if (state.size.maxDim >= 16) 0.20f else 0.25f)
                        for (c in 1 until cols) {
                            val gx = matLeft + c * cellW
                            drawLine(gridColor, Offset(gx, matTop), Offset(gx, matTop + boardH), gridStroke)
                        }
                        for (r in 1 until rows) {
                            val gy = matTop + r * cellH
                            drawLine(gridColor, Offset(matLeft, gy), Offset(matLeft + boardW, gy), gridStroke)
                        }
                    } else if (!state.isCompleted) {
                        val bracketLen = maxOf(cellW * 0.35f, 16f)
                        val bracketColor = BrassGold.copy(alpha = 0.32f)
                        val inset = 8f
                        drawLine(bracketColor, Offset(matLeft + inset, matTop + inset), Offset(matLeft + inset + bracketLen, matTop + inset), 2f)
                        drawLine(bracketColor, Offset(matLeft + inset, matTop + inset), Offset(matLeft + inset, matTop + inset + bracketLen), 2f)
                        drawLine(bracketColor, Offset(matLeft + boardW - inset, matTop + inset), Offset(matLeft + boardW - inset - bracketLen, matTop + inset), 2f)
                        drawLine(bracketColor, Offset(matLeft + boardW - inset, matTop + inset), Offset(matLeft + boardW - inset, matTop + inset + bracketLen), 2f)
                        drawLine(bracketColor, Offset(matLeft + inset, matTop + boardH - inset), Offset(matLeft + inset + bracketLen, matTop + boardH - inset), 2f)
                        drawLine(bracketColor, Offset(matLeft + inset, matTop + boardH - inset), Offset(matLeft + inset, matTop + boardH - inset - bracketLen), 2f)
                        drawLine(bracketColor, Offset(matLeft + boardW - inset, matTop + boardH - inset), Offset(matLeft + boardW - inset - bracketLen, matTop + boardH - inset), 2f)
                        drawLine(bracketColor, Offset(matLeft + boardW - inset, matTop + boardH - inset), Offset(matLeft + boardW - inset, matTop + boardH - inset - bracketLen), 2f)
                    }

                    // 2. Locked pieces seated cleanly in their exact grid slots
                    for (piece in state.lockedBoardPieces) {
                        val bmp = assets.pieceBitmaps[piece.id] ?: continue
                        val cx = matLeft + (piece.col + 0.5f) * cellW
                        val cy = matTop + (piece.row + 0.5f) * cellH
                        drawCenteredPieceBitmap(
                            bitmap = bmp,
                            center = Offset(cx, cy),
                            drawSizePx = pieceDrawSize,
                            rotationDegrees = 0f
                        )
                    }

                    // Smooth seamless reveal of the completed painting when 100% solved
                    if (completedFade > 0.01f) {
                        drawImage(
                            image = assets.fullPreview,
                            dstOffset = IntOffset(matLeft.roundToInt(), matTop.roundToInt()),
                            dstSize = IntSize(boardW.roundToInt(), boardH.roundToInt()),
                            alpha = completedFade
                        )
                    }

                    // 3. Glowing Mentor Hint Target Silhouette (+ Beacon ring on 250/500-piece boards)
                    val hinted = state.hintedPieceId?.let { state.pieceById(it) }
                    if (hinted != null && !hinted.isLocked) {
                        val hx = matLeft + hinted.col * cellW
                        val hy = matTop + hinted.row * cellH
                        val path = JigsawBitmapSlicer.buildComposePiecePath(
                            edges = hinted.edges,
                            left = hx,
                            top = hy,
                            cellSize = cellW
                        )
                        drawPath(
                            path = path,
                            color = BrassGoldBright.copy(alpha = 0.28f * hintPulse)
                        )
                        drawPath(
                            path = path,
                            color = BrassGoldBright.copy(alpha = hintPulse),
                            style = Stroke(width = (cellW * 0.09f).coerceIn(2.2f, 4.0f))
                        )
                        if (state.size.maxDim >= 12) {
                            drawCircle(
                                color = BrassGoldBright.copy(alpha = 0.72f * hintPulse),
                                radius = maxOf(cellW * 1.15f, 18f),
                                center = Offset(hx + cellW * 0.5f, hy + cellH * 0.5f),
                                style = Stroke(width = 2.4f)
                            )
                        }
                    }

                    // 4. Loose pieces resting on the board workspace (excluding currently dragged piece)
                    val ringStroke = (cellW * 0.07f).coerceIn(1.8f, 4f)
                    // The dragged piece and everything joined to it are drawn by the floating overlay
                    val draggedGroup = currentDraggingId?.let { id ->
                        state.pieceById(id)?.takeIf { it.zone == PieceZone.BOARD_LOOSE }?.group
                    }
                    for (piece in state.looseBoardPieces) {
                        if (piece.id == currentDraggingId) continue
                        if (draggedGroup != null && piece.group == draggedGroup) continue
                        val bmp = assets.pieceBitmaps[piece.id] ?: continue
                        val cx = matLeft + piece.boardX * boardW
                        val cy = matTop + piece.boardY * boardH

                        drawCircle(
                            color = Color.Black.copy(alpha = 0.22f),
                            radius = cellW * 0.45f,
                            center = Offset(cx + 2.5f, cy + 4f)
                        )

                        drawCenteredPieceBitmap(
                            bitmap = bmp,
                            center = Offset(cx, cy),
                            drawSizePx = pieceDrawSize,
                            rotationDegrees = piece.rotationDegrees
                        )

                        if (piece.id == state.rotationPromptPieceId) {
                            drawCircle(
                                color = BrassGoldBright.copy(alpha = hintPulse),
                                radius = cellW * 0.58f,
                                center = Offset(cx, cy),
                                style = Stroke(width = ringStroke)
                            )
                        } else if (piece.id == state.selectedPieceId || piece.id == state.hintedPieceId) {
                            drawCircle(
                                color = BrassGold.copy(alpha = 0.85f),
                                radius = cellW * 0.55f,
                                center = Offset(cx, cy),
                                style = Stroke(width = ringStroke * 0.75f)
                            )
                        }
                    }
                }

                // 5. Full Picture Peek Overlay
                if (state.showPreviewOverlay) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ParlorEspresso.copy(alpha = 0.72f))
                            .padding(6.dp)
                            .testTag("jigsaw_preview_overlay"),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = assets.fullPreview,
                            contentDescription = state.puzzleTitle,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(10.dp),
                            color = ParlorEspresso.copy(alpha = 0.86f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BrassGold)
                        ) {
                            Text(
                                text = "Tap artwork to return to puzzle",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmIvory,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bottom horizontal velvet piece tray styled after Jigsawscapes in Parlor Classics mahogany & brass.
 * Swiping horizontally scrolls the tray; dragging upward lifts a piece directly onto the board
 * with exact pointer tracking for both fingers and S-Pen/stylus!
 */
@Composable
fun JigsawPieceTray(
    state: JigsawPuzzleState,
    assets: SlicedPuzzleAssets,
    draggingPieceId: Int?,
    scrollToPieceId: Int?,
    scrollNonce: Int,
    onSelectOrRotateInTray: (Int) -> Unit,
    onStartDragFromTray: (
        pieceId: Int,
        pointerRootPos: Offset,
        grabOffsetInRoot: Offset,
        isPrecisionPointer: Boolean,
        trayDrawSizePx: Float
    ) -> Unit,
    onMoveDrag: (pointerRootPos: Offset) -> Unit,
    onEndDrag: (pointerRootPos: Offset) -> Unit,
    onRotateSelected: () -> Unit,
    onClearEdgesFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visiblePieces = remember(state.pieces, state.trayOrder, state.edgesOnlyFilter) {
        state.visibleTrayPieces
    }
    val listState = rememberLazyListState()
    val selectedPiece = state.selectedPieceId?.let { state.pieceById(it) }
    val showRotateChip = state.rotationEnabled && selectedPiece != null && !selectedPiece.isLocked

    LaunchedEffect(scrollNonce, scrollToPieceId) {
        if (scrollToPieceId != null) {
            val idx = visiblePieces.indexOfFirst { it.id == scrollToPieceId }
            if (idx >= 0) {
                listState.animateScrollToItem((idx - 1).coerceAtLeast(0))
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ParlorEspresso.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            if (state.edgesOnlyFilter || showRotateChip) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ParlorMahogany.copy(alpha = 0.9f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (state.edgesOnlyFilter) {
                            AssistChip(
                                onClick = onClearEdgesFilter,
                                modifier = Modifier.testTag("tray_edges_active_pill"),
                                label = {
                                    Text(
                                        text = "Edges Only · ${state.remainingEdgeCount} left",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrassGoldBright,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.CropFree,
                                        contentDescription = null,
                                        tint = BrassGoldBright,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Show all pieces",
                                        tint = WarmSand,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = BrassGoldContainer.copy(alpha = 0.55f)
                                ),
                                border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.6f))
                            )
                        } else {
                            Text(
                                text = "Hold to drag, or tap board to place",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSand,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (showRotateChip) {
                        Button(
                            onClick = onRotateSelected,
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("tray_rotate_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrassGold,
                                contentColor = ParlorEspresso
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Rotate90DegreesCw,
                                contentDescription = stringResource(Res.string.cd_rotate_button),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(Res.string.action_rotate),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
                contentAlignment = Alignment.Center
            ) {
                if (visiblePieces.isEmpty()) {
                    Text(
                        text = if (state.isCompleted) {
                            "Every piece is in its home!"
                        } else if (state.edgesOnlyFilter) {
                            "All outer edge pieces are on the board."
                        } else {
                            "All remaining pieces are currently on the table."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmSand
                    )
                } else {
                    LazyRow(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("jigsaw_piece_tray"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(visiblePieces, key = { it.id }) { piece ->
                            val bitmap = assets.pieceBitmaps[piece.id]
                            if (bitmap != null) {
                                TrayPieceItem(
                                    piece = piece,
                                    bitmap = bitmap,
                                    isSelected = piece.id == state.selectedPieceId,
                                    isHinted = piece.id == state.hintedPieceId,
                                    isBeingDragged = piece.id == draggingPieceId,
                                    onTap = { onSelectOrRotateInTray(piece.id) },
                                    onStartDrag = { pointerRoot, grabOffset, isPrecision, trayDrawPx ->
                                        onStartDragFromTray(piece.id, pointerRoot, grabOffset, isPrecision, trayDrawPx)
                                    },
                                    onMoveDrag = onMoveDrag,
                                    onEndDrag = onEndDrag
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrayPieceItem(
    piece: JigsawPiece,
    bitmap: ImageBitmap,
    isSelected: Boolean,
    isHinted: Boolean,
    isBeingDragged: Boolean,
    onTap: () -> Unit,
    onStartDrag: (
        pointerRootPos: Offset,
        grabOffsetInRoot: Offset,
        isPrecisionPointer: Boolean,
        trayDrawSizePx: Float
    ) -> Unit,
    onMoveDrag: (Offset) -> Unit,
    onEndDrag: (Offset) -> Unit
) {
    val density = LocalDensity.current
    val trayImageSizePx = with(density) { 78.dp.toPx() }
    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var isHoldingToPickup by remember { mutableStateOf(false) }
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnStart by rememberUpdatedState(onStartDrag)
    val currentOnMove by rememberUpdatedState(onMoveDrag)
    val currentOnEnd by rememberUpdatedState(onEndDrag)

    val animatedRotation by animateFloatAsState(
        targetValue = piece.rotationDegrees,
        animationSpec = spring(stiffness = 500f),
        label = "tray_piece_rot"
    )
    val holdScale by animateFloatAsState(
        targetValue = if (isHoldingToPickup) 0.93f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "tray_piece_hold_scale"
    )

    val borderColor = when {
        isHinted -> BrassGoldBright
        isSelected -> EmeraldBaizeLight
        isHoldingToPickup -> BrassGold.copy(alpha = 0.7f)
        else -> Color.Transparent
    }
    val bgBrush = when {
        isHinted -> Brush.radialGradient(listOf(BrassGoldContainer.copy(alpha = 0.7f), Color.Transparent))
        isSelected -> Brush.radialGradient(listOf(EmeraldContainer.copy(alpha = 0.65f), Color.Transparent))
        else -> Brush.radialGradient(listOf(ParlorWalnutSurface.copy(alpha = 0.35f), Color.Transparent))
    }

    Box(
        modifier = Modifier
            .size(86.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .border(
                width = if (isHinted || isSelected || isHoldingToPickup) 2.dp else 0.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp)
            )
            .onGloballyPositioned { coords ->
                itemCoords = coords
            }
            .pointerInput(piece.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val isPrecision = down.type == PointerType.Stylus ||
                        down.type == PointerType.Eraser ||
                        down.type == PointerType.Mouse
                    val slop = viewConfiguration.touchSlop

                    fun localToRootSafe(localPos: Offset): Offset {
                        val coords = itemCoords
                        return if (coords != null && coords.isAttached) {
                            coords.localToRoot(localPos)
                        } else {
                            localPos
                        }
                    }

                    var decidedDrag = false
                    var cancelledToScroll = false
                    var releasedBeforeHold = false
                    var lastRootPos = localToRootSafe(down.position)
                    isHoldingToPickup = true

                    try {
                        // Phase 1: Require a deliberate press-and-hold before grabbing a piece from the tray.
                        // Moving past touchSlop before the hold completes yields immediately to LazyRow scrolling.
                        val endedBeforeHold = withTimeoutOrNull(TRAY_HOLD_TO_DRAG_MS) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    cancelledToScroll = true
                                    break
                                }
                                lastRootPos = localToRootSafe(change.position)

                                if (!change.pressed) {
                                    releasedBeforeHold = true
                                    break
                                }
                                if (change.isConsumed) {
                                    cancelledToScroll = true
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (hypot(dx, dy) > slop) {
                                    cancelledToScroll = true
                                    break
                                }
                            }
                            Unit
                        }

                        isHoldingToPickup = false

                        if (endedBeforeHold == null && !cancelledToScroll && !releasedBeforeHold) {
                            // Hold completed while still resting on this piece -> lift piece to drag!
                            decidedDrag = true
                            val itemCenterLocal = Offset(size.width / 2f, size.height / 2f)
                            val itemCenterRoot = localToRootSafe(itemCenterLocal)
                            val grabOffset = if (isPrecision) itemCenterRoot - lastRootPos else Offset.Zero
                            currentOnStart(lastRootPos, grabOffset, isPrecision, trayImageSizePx)

                            // Phase 2: Track drag until release, consuming moves so LazyRow does not scroll.
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val currentRoot = localToRootSafe(change.position)
                                if (!change.pressed) {
                                    decidedDrag = false
                                    currentOnEnd(currentRoot)
                                    break
                                }
                                change.consume()
                                lastRootPos = currentRoot
                                currentOnMove(currentRoot)
                            }
                        } else if (releasedBeforeHold && !cancelledToScroll) {
                            currentOnTap()
                        }
                    } finally {
                        isHoldingToPickup = false
                        if (decidedDrag) {
                            currentOnEnd(lastRootPos)
                        }
                    }
                }
            }
            .testTag("tray_piece_${piece.id}"),
        contentAlignment = Alignment.Center
    ) {
        if (!isBeingDragged) {
            Image(
                bitmap = bitmap,
                contentDescription = "Jigsaw piece",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .graphicsLayer {
                        rotationZ = animatedRotation
                        scaleX = holdScale
                        scaleY = holdScale
                    }
            )
        }

        if (isHinted && !isBeingDragged) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp),
                color = BrassGold,
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Rounded.TipsAndUpdates,
                    contentDescription = "Mentor hint piece",
                    tint = ParlorEspresso,
                    modifier = Modifier
                        .padding(3.dp)
                        .size(12.dp)
                )
            }
        }
    }
}

/**
 * Computes the exact visual center in root coordinates for the active drag session.
 * - S-Pen / Stylus / Mouse: ZERO artificial upward lift; exact 1:1 tracking under the nib!
 * - Touch finger lifting from bottom tray: gentle smooth lift so the fingertip doesn't hide the piece.
 * - Touch finger moving a loose board piece: preserves exact grab offset with zero jump!
 */
fun computeDraggedPieceCenterRoot(
    drag: ActiveDragSession,
    fingerTrayLiftPx: Float
): Offset {
    val liftY = if (drag.fromTray && !drag.isPrecisionPointer) fingerTrayLiftPx else 0f
    return Offset(
        x = drag.pointerRootPos.x + drag.grabOffsetInRoot.x,
        y = drag.pointerRootPos.y + drag.grabOffsetInRoot.y - liftY
    )
}

/**
 * Clamps a dragged piece (and any joined companions travelling with it) inside the left, right,
 * and top edges of the tabletop viewport ([viewRect]), while leaving the bottom edge open so
 * pieces can still be dragged cleanly across the bottom gold border to and from the piece tray.
 */
fun clampDraggedPieceCenterRoot(
    rawCenterRoot: Offset,
    piece: JigsawPiece,
    companions: List<JigsawPiece>,
    gridCols: Int,
    gridRows: Int,
    cellPx: Float,
    viewRect: Rect
): Offset {
    if (viewRect.width <= 1f || viewRect.height <= 1f || cellPx <= 0f) return rawCenterRoot

    fun rotatedEdges(p: JigsawPiece): com.example.engine.PieceEdges {
        val e = p.edges
        return when (p.rotationSteps and 3) {
            1 -> com.example.engine.PieceEdges(top = e.left, right = e.top, bottom = e.right, left = e.bottom)
            2 -> com.example.engine.PieceEdges(top = e.bottom, right = e.left, bottom = e.top, left = e.right)
            3 -> com.example.engine.PieceEdges(top = e.right, right = e.bottom, bottom = e.left, left = e.top)
            else -> e
        }
    }

    val tabReach = 0.24f
    var groupMinX = Float.POSITIVE_INFINITY
    var groupMaxX = Float.NEGATIVE_INFINITY
    var groupMinY = Float.POSITIVE_INFINITY

    fun include(p: JigsawPiece, dxPx: Float, dyPx: Float) {
        val re = rotatedEdges(p)
        val leftExt = (0.5f + if (re.left == 1) tabReach else 0f) * cellPx
        val rightExt = (0.5f + if (re.right == 1) tabReach else 0f) * cellPx
        val topExt = (0.5f + if (re.top == 1) tabReach else 0f) * cellPx
        if (dxPx - leftExt < groupMinX) groupMinX = dxPx - leftExt
        if (dxPx + rightExt > groupMaxX) groupMaxX = dxPx + rightExt
        if (dyPx - topExt < groupMinY) groupMinY = dyPx - topExt
    }

    include(piece, 0f, 0f)
    for (other in companions) {
        val dxPx = (other.boardX - piece.boardX) * gridCols * cellPx
        val dyPx = (other.boardY - piece.boardY) * gridRows * cellPx
        include(other, dxPx, dyPx)
    }

    val minCenterX = viewRect.left - groupMinX
    val maxCenterX = viewRect.right - groupMaxX
    val minCenterY = viewRect.top - groupMinY

    val clampedX = if (minCenterX > maxCenterX) {
        (minCenterX + maxCenterX) * 0.5f
    } else {
        rawCenterRoot.x.coerceIn(minCenterX, maxCenterX)
    }
    val clampedY = rawCenterRoot.y.coerceAtLeast(minCenterY)
    return Offset(clampedX, clampedY)
}

/**
 * Full-screen floating drag layer rendered above both the tray and the board.
 * Converts root coordinates directly into the overlay's local frame (zero inset drift!)
 * and smoothly scales from tray size to exact live board piece size (including zoom!).
 */
@Composable
fun FloatingDraggedPieceOverlay(
    piece: JigsawPiece?,
    bitmap: ImageBitmap?,
    /** Other pieces joined to [piece] that travel with it, with their bitmaps. */
    companions: List<Pair<JigsawPiece, ImageBitmap>> = emptyList(),
    gridRows: Int = 1,
    dragSession: ActiveDragSession?,
    overlayOriginInRoot: Offset,
    boardMetrics: BoardViewportMetrics,
    gridCols: Int,
    zoomScale: Float,
    modifier: Modifier = Modifier
) {
    if (piece == null || bitmap == null || dragSession == null) return
    val density = LocalDensity.current
    val targetFingerTrayLiftPx = with(density) { 24.dp.toPx() }

    // Smoothly ramp the finger tray lift & piece size from tray to board so there is zero visual pop
    var settled by remember(dragSession.pieceId) { mutableStateOf(false) }
    LaunchedEffect(dragSession.pieceId) { settled = true }

    val liftProgress by animateFloatAsState(
        targetValue = if (settled) 1f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "drag_lift_ramp"
    )

    val matWidthPx = boardMetrics.matRectInViewport.width
    val targetCellPx = if (matWidthPx > 10f) {
        (matWidthPx / gridCols.toFloat()) * zoomScale
    } else {
        with(density) { 64.dp.toPx() }
    }
    val targetDrawSizePx = targetCellPx * JigsawBitmapSlicer.PIECE_OVERFLOW_SCALE
    val drawSizePx = if (dragSession.fromTray) {
        dragSession.initialDrawSizePx + (targetDrawSizePx - dragSession.initialDrawSizePx) * liftProgress
    } else {
        targetDrawSizePx
    }

    val currentLiftPx = targetFingerTrayLiftPx * liftProgress
    val rawCenterRoot = computeDraggedPieceCenterRoot(dragSession, currentLiftPx)
    val cellPx = drawSizePx / JigsawBitmapSlicer.PIECE_OVERFLOW_SCALE
    val centerRoot = if (boardMetrics.isValid) {
        clampDraggedPieceCenterRoot(
            rawCenterRoot = rawCenterRoot,
            piece = piece,
            companions = companions.map { it.first },
            gridCols = gridCols,
            gridRows = gridRows,
            cellPx = cellPx,
            viewRect = boardMetrics.viewportRectInRoot
        )
    } else {
        rawCenterRoot
    }
    val centerLocal = centerRoot - overlayOriginInRoot

    Canvas(modifier = modifier.fillMaxSize()) {
        val clipLeft = if (boardMetrics.isValid) boardMetrics.viewportRectInRoot.left - overlayOriginInRoot.x else 0f
        val clipTop = if (boardMetrics.isValid) boardMetrics.viewportRectInRoot.top - overlayOriginInRoot.y else 0f
        val clipRight = if (boardMetrics.isValid) boardMetrics.viewportRectInRoot.right - overlayOriginInRoot.x else size.width
        clipRect(
            left = clipLeft,
            top = clipTop,
            right = clipRight,
            bottom = size.height
        ) {
            fun companionCenter(other: JigsawPiece) = Offset(
                centerLocal.x + (other.boardX - piece.boardX) * gridCols * cellPx,
                centerLocal.y + (other.boardY - piece.boardY) * gridRows * cellPx
            )
            for ((other, _) in companions) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.22f),
                    radius = cellPx * 0.48f,
                    center = companionCenter(other) + Offset(5f, 8f)
                )
            }
            for ((other, otherBitmap) in companions) {
                drawCenteredPieceBitmap(
                    bitmap = otherBitmap,
                    center = companionCenter(other),
                    drawSizePx = drawSizePx,
                    rotationDegrees = other.rotationDegrees
                )
            }
            drawCircle(
                color = Color.Black.copy(alpha = 0.28f),
                radius = cellPx * 0.48f,
                center = Offset(centerLocal.x + 5f, centerLocal.y + 8f)
            )
            drawCenteredPieceBitmap(
                bitmap = bitmap,
                center = centerLocal,
                drawSizePx = drawSizePx,
                rotationDegrees = piece.rotationDegrees
            )
        }
    }
}

private fun DrawScope.drawCenteredPieceBitmap(
    bitmap: ImageBitmap,
    center: Offset,
    drawSizePx: Float,
    rotationDegrees: Float
) {
    val sizeInt = drawSizePx.roundToInt().coerceAtLeast(1)
    val leftInt = (center.x - sizeInt / 2f).roundToInt()
    val topInt = (center.y - sizeInt / 2f).roundToInt()
    rotate(degrees = rotationDegrees, pivot = center) {
        drawImage(
            image = bitmap,
            dstOffset = IntOffset(leftInt, topInt),
            dstSize = IntSize(sizeInt, sizeInt)
        )
    }
}
