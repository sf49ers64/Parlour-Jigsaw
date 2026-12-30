package com.example.ui.screens

import com.example.platform.PlatformBackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.resources.Res
import com.example.resources.action_play_again
import com.example.resources.action_save_exit
import com.example.resources.action_save_progress
import com.example.resources.cd_audio_toggle
import com.example.resources.cd_back_button
import com.example.resources.cd_edges_button
import com.example.resources.cd_ghost_button
import com.example.resources.cd_hint_button
import com.example.resources.cd_preview_button
import com.example.resources.cd_tidy_button
import com.example.engine.JigsawPuzzleState
import com.example.engine.JigsawEngine
import com.example.engine.PieceZone
import com.example.engine.TableBounds
import com.example.model.MentorId
import com.example.model.ParlorPuzzlerGuide
import com.example.ui.boards.ActiveDragSession
import com.example.ui.boards.BoardViewportMetrics
import com.example.ui.boards.FloatingDraggedPieceOverlay
import com.example.ui.boards.JigsawBoardWorkspace
import com.example.ui.boards.JigsawPieceTray
import com.example.ui.boards.clampDraggedPieceCenterRoot
import com.example.ui.boards.computeBoardMaxPan
import com.example.ui.boards.computeDraggedPieceCenterRoot
import com.example.ui.theme.*
import com.example.viewmodel.ActivePuzzleSession
import com.example.viewmodel.ParlorUiState
import com.example.viewmodel.ParlorViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveJigsawTableScreen(
    uiState: ParlorUiState,
    session: ActivePuzzleSession,
    viewModel: ParlorViewModel,
    modifier: Modifier = Modifier
) {
    val tableFinish = LocalTableFinish.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val settings = uiState.settings
    val puzzle = session.state
    val assets = session.assets

    var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var boardMetrics by remember { mutableStateOf(BoardViewportMetrics()) }
    var dragSession by remember(puzzle.puzzleId, puzzle.size.id) { mutableStateOf<ActiveDragSession?>(null) }
    var zoomScale by remember(puzzle.puzzleId, puzzle.size.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(puzzle.puzzleId, puzzle.size.id) { mutableStateOf(Offset.Zero) }

    val zoomPresets = remember(puzzle.size.id) {
        if (puzzle.size.maxDim >= 16) listOf(1f, 2f, 3.5f) else listOf(1f, 1.8f, 2.6f)
    }
    val maxBoardZoom = if (puzzle.size.maxDim >= 16) 4.5f else 3.2f
    val fingerTrayLiftPx = with(density) { 24.dp.toPx() }

    fun triggerTapHaptic() {
        if (settings.hapticsEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun finishDrag(releaseRootPos: Offset) {
        val currentDrag = dragSession ?: return
        val updatedDrag = currentDrag.copy(pointerRootPos = releaseRootPos)
        val rawCenterRoot = computeDraggedPieceCenterRoot(updatedDrag, fingerTrayLiftPx)

        val viewRect = boardMetrics.viewportRectInRoot
        val matRect = boardMetrics.matRectInViewport
        // Joined pieces never fall back to the tray by accident; they stay on the table edge instead
        val draggedNow = puzzle.pieceById(currentDrag.pieceId)
        val companions = if (draggedNow != null && draggedNow.zone == PieceZone.BOARD_LOOSE) {
            JigsawEngine.groupMembers(puzzle, draggedNow).filter { it.id != draggedNow.id }
        } else {
            emptyList()
        }
        val isJoinedGroup = companions.isNotEmpty()
        val cellPx = if (boardMetrics.isValid) {
            (matRect.width / puzzle.size.cols.toFloat()) * zoomScale
        } else {
            0f
        }
        val pieceCenterRoot = if (boardMetrics.isValid && draggedNow != null) {
            clampDraggedPieceCenterRoot(
                rawCenterRoot = rawCenterRoot,
                piece = draggedNow,
                companions = companions,
                gridCols = puzzle.size.cols,
                gridRows = puzzle.size.rows,
                cellPx = cellPx,
                viewRect = viewRect
            )
        } else {
            rawCenterRoot
        }
        // Left, right, and top are clamped inside the gold border; only dragging past the bottom
        // gold border returns a single piece to the tray.
        if (boardMetrics.isValid && (isJoinedGroup || pieceCenterRoot.y <= viewRect.bottom + 24f)) {
            // Convert root piece center cleanly through the exact viewport zoom, pan, and puzzle mat bounds
            val localX = pieceCenterRoot.x - viewRect.left
            val localY = pieceCenterRoot.y - viewRect.top
            val cx = viewRect.width / 2f
            val cy = viewRect.height / 2f
            val unscaledX = (localX - cx - panOffset.x) / zoomScale + cx
            val unscaledY = (localY - cy - panOffset.y) / zoomScale + cy
            val normX = (unscaledX - matRect.left) / matRect.width
            val normY = (unscaledY - matRect.top) / matRect.height

            triggerTapHaptic()
            viewModel.dropPieceOnBoard(currentDrag.pieceId, normX, normY)
        } else {
            // Released below the bottom gold border -> smoothly return piece to tray
            viewModel.returnPieceToTray(currentDrag.pieceId)
        }
        dragSession = null
    }

    // Tell the game how much table space surrounds the board, so pieces can be parked there
    LaunchedEffect(boardMetrics, puzzle.size.id) {
        if (!boardMetrics.isValid) return@LaunchedEffect
        val view = boardMetrics.viewportRectInRoot
        val mat = boardMetrics.matRectInViewport
        val halfX = 0.5f / puzzle.size.cols
        val halfY = 0.5f / puzzle.size.rows
        val minX = (-mat.left / mat.width + halfX).coerceAtMost(halfX)
        val maxX = ((view.width - mat.left) / mat.width - halfX).coerceAtLeast(1f - halfX)
        val minY = (-mat.top / mat.height + halfY).coerceAtMost(halfY)
        val maxY = ((view.height - mat.top) / mat.height - halfY).coerceAtLeast(1f - halfY)
        viewModel.updateTableBounds(TableBounds(minX, maxX, minY, maxY))
    }

    PlatformBackHandler {
        viewModel.exitToGallery()
    }

    val showZoomControl = !session.isLoadingPieces && assets != null && puzzle.size.maxDim >= 6 && !puzzle.isCompleted
    val isZoomed = zoomScale > 1.05f
    val isAtMaxZoom = zoomScale >= zoomPresets.last() - 0.1f
    val zoomLabel = if (!isZoomed) {
        "1×"
    } else if (kotlin.math.abs(zoomScale - zoomScale.toInt()) < 0.08f) {
        "${zoomScale.toInt()}×"
    } else {
        val tenths = kotlin.math.round(zoomScale * 10f).toInt()
        "${tenths / 10}.${tenths % 10}×"
    }

    fun cycleZoom() {
        triggerTapHaptic()
        val nextStep = zoomPresets.firstOrNull { it > zoomScale + 0.12f } ?: 1f
        zoomScale = nextStep
        if (nextStep <= 1.01f) {
            panOffset = Offset.Zero
        } else {
            val maxPan = computeBoardMaxPan(
                viewportWidth = boardMetrics.viewportRectInRoot.width,
                viewportHeight = boardMetrics.viewportRectInRoot.height,
                matWidth = boardMetrics.matRectInViewport.width,
                matHeight = boardMetrics.matRectInViewport.height,
                zoom = nextStep
            )
            panOffset = Offset(
                panOffset.x.coerceIn(-maxPan.x, maxPan.x),
                panOffset.y.coerceIn(-maxPan.y, maxPan.y)
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                overlayOriginInRoot = coords.positionInRoot()
            }
            .background(
                Brush.radialGradient(
                    colors = listOf(tableFinish.feltTop, tableFinish.feltBottom, ParlorEspresso)
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Mentor Encouragement & Quick Audio/Zoom/Options Bar
            if (settings.showMentorBanner) {
                MentorCompanionStrip(
                    mentor = settings.selectedMentorId,
                    message = uiState.mentorMessage,
                    hasHintReadyToPlace = puzzle.hintedPieceId != null && !puzzle.isCompleted,
                    audioOn = settings.musicEnabled || settings.sfxEnabled,
                    showZoomControl = showZoomControl,
                    zoomLabel = zoomLabel,
                    isZoomed = isZoomed,
                    isAtMaxZoom = isAtMaxZoom,
                    onTapMentor = {
                        triggerTapHaptic()
                        viewModel.askMentorEncouragement()
                    },
                    onMentorPlaceHint = {
                        triggerTapHaptic()
                        viewModel.requestMentorHint()
                    },
                    onToggleAudio = { viewModel.toggleAllAudioQuick() },
                    onCycleZoom = { cycleZoom() },
                    onOpenOptions = { viewModel.toggleTableOptionsSheet(true) }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${puzzle.puzzleTitle} · ${formatDurationShort(puzzle.elapsedSeconds)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = WarmSand,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val audioOn = settings.musicEnabled || settings.sfxEnabled
                        IconButton(
                            onClick = { viewModel.toggleAllAudioQuick() },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("table_audio_toggle")
                        ) {
                            Icon(
                                imageVector = if (audioOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                contentDescription = stringResource(Res.string.cd_audio_toggle),
                                tint = if (audioOn) BrassGoldBright else WarmSand.copy(alpha = 0.55f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (showZoomControl) {
                            CompactZoomButton(
                                zoomLabel = zoomLabel,
                                isZoomed = isZoomed,
                                isAtMaxZoom = isAtMaxZoom,
                                onClick = { cycleZoom() }
                            )
                        }
                        IconButton(
                            onClick = { viewModel.toggleTableOptionsSheet(true) },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("table_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Table options",
                                tint = WarmIvory,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Central Jigsaw Board Area (fills full available tabletop height & width)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                if (session.isLoadingPieces || assets == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = BrassGoldBright)
                        Text(
                            text = if (session.isResuming) {
                                "Restoring ${puzzle.totalPieces} interlocking pieces..."
                            } else {
                                "Cutting ${puzzle.totalPieces} interlocking pieces..."
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = WarmIvory
                        )
                    }
                } else {
                    JigsawBoardWorkspace(
                        state = puzzle,
                        assets = assets,
                        draggingPieceId = dragSession?.pieceId,
                        zoomScale = zoomScale,
                        maxZoom = maxBoardZoom,
                        panOffset = panOffset,
                        onZoomPanChange = { nextZoom, nextPan ->
                            zoomScale = nextZoom
                            panOffset = nextPan
                        },
                        onBoardMetricsChanged = { boardMetrics = it },
                        onStartDragLoosePiece = { id, pointerRoot, grabOffset, isPrecision, drawSize ->
                            triggerTapHaptic()
                            viewModel.onPiecePickupSfx()
                            viewModel.selectPiece(id)
                            dragSession = ActiveDragSession(
                                pieceId = id,
                                pointerRootPos = pointerRoot,
                                grabOffsetInRoot = grabOffset,
                                fromTray = false,
                                isPrecisionPointer = isPrecision,
                                initialDrawSizePx = drawSize
                            )
                        },
                        onMoveDrag = { rootPos ->
                            dragSession = dragSession?.copy(pointerRootPos = rootPos)
                        },
                        onEndDrag = { releasePos ->
                            finishDrag(releasePos)
                        },
                        onTapLoosePiece = { id ->
                            triggerTapHaptic()
                            if (puzzle.rotationEnabled) {
                                viewModel.rotatePiece(id)
                            } else {
                                viewModel.selectPiece(id)
                            }
                        },
                        onTapBoardEmpty = { nx, ny ->
                            val selId = puzzle.selectedPieceId
                            if (selId != null && !puzzle.isCompleted) {
                                triggerTapHaptic()
                                viewModel.dropPieceOnBoard(selId, nx, ny)
                            }
                        },
                        onDismissPreview = { viewModel.togglePreviewOverlay(false) }
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = puzzle.isCompleted,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        PuzzleCompletedCard(
                            puzzle = puzzle,
                            mentor = settings.selectedMentorId,
                            onShuffleAgain = { viewModel.restartActivePuzzle() },
                            onGallery = { viewModel.exitToGallery() }
                        )
                    }
                }
            }

            // Bottom Interlocking Piece Tray
            if (assets != null && !puzzle.isCompleted) {
                JigsawPieceTray(
                    state = puzzle,
                    assets = assets,
                    draggingPieceId = dragSession?.pieceId,
                    scrollToPieceId = uiState.scrollToTrayPieceId,
                    scrollNonce = uiState.trayScrollNonce,
                    onSelectOrRotateInTray = { pieceId ->
                        triggerTapHaptic()
                        if (puzzle.selectedPieceId == pieceId && puzzle.rotationEnabled) {
                            viewModel.rotatePiece(pieceId)
                        } else {
                            viewModel.selectPiece(pieceId)
                        }
                    },
                    onStartDragFromTray = { id, pointerRoot, grabOffset, isPrecision, trayDrawPx ->
                        triggerTapHaptic()
                        viewModel.onPiecePickupSfx()
                        viewModel.selectPiece(id)
                        dragSession = ActiveDragSession(
                            pieceId = id,
                            pointerRootPos = pointerRoot,
                            grabOffsetInRoot = grabOffset,
                            fromTray = true,
                            isPrecisionPointer = isPrecision,
                            initialDrawSizePx = trayDrawPx
                        )
                    },
                    onMoveDrag = { rootPos ->
                        dragSession = dragSession?.copy(pointerRootPos = rootPos)
                    },
                    onEndDrag = { releasePos ->
                        finishDrag(releasePos)
                    },
                    onRotateSelected = {
                        triggerTapHaptic()
                        viewModel.rotateSelectedPiece()
                    },
                    onClearEdgesFilter = {
                        triggerTapHaptic()
                        viewModel.toggleEdgesOnly()
                    }
                )
            }

            // Bottom Parlor Toolbar (below piece tray)
            JigsawTopToolbar(
                puzzle = puzzle,
                onBack = { viewModel.exitToGallery() },
                onTidy = {
                    triggerTapHaptic()
                    viewModel.tidyLoosePieces()
                },
                onToggleGhost = {
                    triggerTapHaptic()
                    viewModel.toggleGhostGuide()
                },
                onHint = {
                    triggerTapHaptic()
                    viewModel.requestMentorHint()
                },
                onToggleEdges = {
                    triggerTapHaptic()
                    viewModel.toggleEdgesOnly()
                },
                onTogglePreview = {
                    triggerTapHaptic()
                    viewModel.togglePreviewOverlay()
                }
            )
        }

        // Full-screen floating piece drag layer (exact overlay-local coordinate mapping!)
        val activeDrag = dragSession
        if (assets != null && activeDrag != null) {
            val draggedPiece = puzzle.pieceById(activeDrag.pieceId)
            val companions = remember(draggedPiece, puzzle.pieces) {
                if (draggedPiece == null || draggedPiece.zone != PieceZone.BOARD_LOOSE) emptyList()
                else JigsawEngine.groupMembers(puzzle, draggedPiece)
                    .filter { it.id != draggedPiece.id }
                    .mapNotNull { m -> assets.pieceBitmaps[m.id]?.let { m to it } }
            }
            FloatingDraggedPieceOverlay(
                piece = draggedPiece,
                bitmap = draggedPiece?.let { assets.pieceBitmaps[it.id] },
                companions = companions,
                gridRows = puzzle.size.rows,
                dragSession = activeDrag,
                overlayOriginInRoot = overlayOriginInRoot,
                boardMetrics = boardMetrics,
                gridCols = puzzle.size.cols,
                zoomScale = zoomScale
            )
        }
    }

    if (uiState.showGuideSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.toggleGuideSheet(false) },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Puzzler's Guide", style = MaterialTheme.typography.headlineSmall)
                ParlorPuzzlerGuide.sections.forEach { section ->
                    GuideSectionCard(section = section)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (uiState.showTableOptionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.toggleTableOptionsSheet(false) },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            QuickTableOptionsSheet(
                uiState = uiState,
                session = session,
                onSelectMentor = { viewModel.setSelectedMentor(it) },
                onToggleMusic = { viewModel.setMusicEnabled(it) },
                onToggleSfx = { viewModel.setSfxEnabled(it) },
                onSaveNow = {
                    triggerTapHaptic()
                    viewModel.saveActivePuzzleNow(showConfirmation = true)
                    viewModel.toggleTableOptionsSheet(false)
                },
                onSaveAndExit = {
                    triggerTapHaptic()
                    viewModel.saveAndExitToGallery()
                },
                onOpenGuide = {
                    viewModel.toggleTableOptionsSheet(false)
                    viewModel.toggleGuideSheet(true)
                },
                onShuffleRestart = {
                    viewModel.toggleTableOptionsSheet(false)
                    viewModel.restartActivePuzzle()
                },
                onClose = { viewModel.toggleTableOptionsSheet(false) }
            )
        }
    }
}

@Composable
private fun JigsawTopToolbar(
    puzzle: JigsawPuzzleState,
    onBack: () -> Unit,
    onTidy: () -> Unit,
    onToggleGhost: () -> Unit,
    onHint: () -> Unit,
    onToggleEdges: () -> Unit,
    onTogglePreview: () -> Unit
) {
    val hasLoose = puzzle.singleLooseBoardPieces.isNotEmpty()
    Surface(
        color = ParlorEspresso.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(Res.string.cd_back_button),
                active = false,
                onClick = onBack,
                tag = "jigsaw_back_button"
            )
            ToolbarIconButton(
                icon = Icons.Rounded.CleaningServices,
                contentDescription = stringResource(Res.string.cd_tidy_button),
                active = hasLoose,
                badgeDot = hasLoose,
                onClick = onTidy,
                tag = "jigsaw_tidy_button"
            )
            ToolbarIconButton(
                icon = Icons.Rounded.Texture,
                contentDescription = stringResource(Res.string.cd_ghost_button),
                active = puzzle.showGhostGuide,
                onClick = onToggleGhost,
                tag = "jigsaw_ghost_button"
            )

            Surface(
                color = ParlorMahogany,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.2.dp, BrassGold.copy(alpha = 0.72f)),
                modifier = Modifier.testTag("jigsaw_progress_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "${puzzle.lockedCount}/${puzzle.totalPieces}",
                        style = MaterialTheme.typography.labelLarge,
                        color = BrassGoldBright,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            ToolbarIconButton(
                icon = Icons.Rounded.TipsAndUpdates,
                contentDescription = stringResource(Res.string.cd_hint_button),
                active = puzzle.hintedPieceId != null,
                badgeDot = puzzle.hintedPieceId != null,
                onClick = onHint,
                tag = "jigsaw_hint_button"
            )
            ToolbarIconButton(
                icon = Icons.Rounded.CropFree,
                contentDescription = stringResource(Res.string.cd_edges_button),
                active = puzzle.edgesOnlyFilter,
                badgeDot = puzzle.edgesOnlyFilter,
                onClick = onToggleEdges,
                tag = "jigsaw_edges_button"
            )
            ToolbarIconButton(
                icon = if (puzzle.showPreviewOverlay) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = stringResource(Res.string.cd_preview_button),
                active = puzzle.showPreviewOverlay,
                onClick = onTogglePreview,
                tag = "jigsaw_preview_button"
            )
        }
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    badgeDot: Boolean = false,
    onClick: () -> Unit,
    tag: String
) {
    Box(contentAlignment = Alignment.Center) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) BrassGoldBright else WarmIvory,
                modifier = Modifier.size(23.dp)
            )
        }
        if (badgeDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 9.dp, end = 9.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(CrimsonVelvet)
                    .border(1.dp, WarmIvory, CircleShape)
            )
        }
    }
}

@Composable
private fun CompactZoomButton(
    zoomLabel: String,
    isZoomed: Boolean,
    isAtMaxZoom: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .widthIn(min = 38.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("board_zoom_toggle"),
        color = if (isZoomed) BrassGoldContainer.copy(alpha = 0.82f) else ParlorEspresso.copy(alpha = 0.68f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isZoomed) BrassGoldBright else BrassGold.copy(alpha = 0.48f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isAtMaxZoom) Icons.Rounded.ZoomOut else Icons.Rounded.ZoomIn,
                contentDescription = if (isZoomed) "Cycle zoom level" else "Zoom in",
                tint = if (isZoomed) BrassGoldBright else WarmIvory,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = zoomLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 11.sp
                ),
                fontWeight = FontWeight.Bold,
                color = if (isZoomed) BrassGoldBright else WarmSand,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun MentorCompanionStrip(
    mentor: MentorId,
    message: String,
    hasHintReadyToPlace: Boolean,
    audioOn: Boolean,
    showZoomControl: Boolean,
    zoomLabel: String,
    isZoomed: Boolean,
    isAtMaxZoom: Boolean,
    onTapMentor: () -> Unit,
    onMentorPlaceHint: () -> Unit,
    onToggleAudio: () -> Unit,
    onCycleZoom: () -> Unit,
    onOpenOptions: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        color = ParlorMahogany.copy(alpha = 0.92f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(mentor.portraitRes),
                contentDescription = mentor.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .border(1.8.dp, BrassGold, CircleShape)
                    .clickable(onClick = onTapMentor)
                    .testTag("mentor_portrait_button")
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onTapMentor)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = mentor.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = BrassGoldBright
                    )
                    if (hasHintReadyToPlace) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onMentorPlaceHint)
                                .testTag("mentor_auto_place_pill"),
                            color = BrassGold,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "Place It",
                                style = MaterialTheme.typography.labelSmall,
                                color = ParlorEspresso,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (message.isNotBlank()) "“$message”" else "“${mentor.greetings.first()}”",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = WarmIvory,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onToggleAudio,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("table_audio_toggle")
                ) {
                    Icon(
                        imageVector = if (audioOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        contentDescription = stringResource(Res.string.cd_audio_toggle),
                        tint = if (audioOn) BrassGoldBright else WarmSand.copy(alpha = 0.55f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (showZoomControl) {
                    CompactZoomButton(
                        zoomLabel = zoomLabel,
                        isZoomed = isZoomed,
                        isAtMaxZoom = isAtMaxZoom,
                        onClick = onCycleZoom
                    )
                }

                IconButton(
                    onClick = onOpenOptions,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("table_options_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Puzzle options",
                        tint = WarmIvory,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PuzzleCompletedCard(
    puzzle: JigsawPuzzleState,
    mentor: MentorId,
    onShuffleAgain: () -> Unit,
    onGallery: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .testTag("puzzle_completed_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ParlorMahogany.copy(alpha = 0.96f)),
        border = BorderStroke(2.dp, BrassGoldBright),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(mentor.portraitRes),
                    contentDescription = mentor.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .border(2.dp, BrassGoldBright, CircleShape)
                )
                Column {
                    Text(
                        text = "Masterpiece Complete!",
                        style = MaterialTheme.typography.headlineSmall,
                        color = WarmIvory
                    )
                    Text(
                        text = "${puzzle.totalPieces} pcs · ${formatDurationShort(puzzle.elapsedSeconds)} · ${puzzle.hintsUsed} hints",
                        style = MaterialTheme.typography.labelMedium,
                        color = BrassGoldBright
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onGallery,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("victory_gallery_button")
                ) {
                    Text("Gallery", color = WarmIvory)
                }
                Button(
                    onClick = onShuffleAgain,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("victory_shuffle_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrassGold,
                        contentColor = ParlorEspresso
                    )
                ) {
                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.action_play_again))
                }
            }
        }
    }
}

@Composable
private fun QuickTableOptionsSheet(
    uiState: ParlorUiState,
    session: ActivePuzzleSession,
    onSelectMentor: (MentorId) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onSaveNow: () -> Unit,
    onSaveAndExit: () -> Unit,
    onOpenGuide: () -> Unit,
    onShuffleRestart: () -> Unit,
    onClose: () -> Unit
) {
    val settings = uiState.settings
    val puzzle = session.state
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Puzzle Table Options", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "${puzzle.puzzleTitle} · ${puzzle.size.label} · ${if (puzzle.rotationEnabled) "Rotation On" else "Rotation Off"} · ${formatDurationShort(puzzle.elapsedSeconds)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!puzzle.isCompleted) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdded,
                            contentDescription = null,
                            tint = BrassGoldBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (session.lastSavedAtMillis != null) {
                                "Auto-saved · ${puzzle.lockedCount}/${puzzle.totalPieces} pieces seated"
                            } else {
                                "Save anytime to resume later from the Gallery"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onSaveNow,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("options_save_progress_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.action_save_progress), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onSaveAndExit,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("options_save_exit_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.action_save_exit), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Text("Parlour Audio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.musicEnabled,
                onClick = { onToggleMusic(!settings.musicEnabled) },
                modifier = Modifier.weight(1f),
                label = { Text("Music") },
                leadingIcon = {
                    Icon(
                        imageVector = if (settings.musicEnabled) Icons.Rounded.MusicNote else Icons.Rounded.MusicOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
            FilterChip(
                selected = settings.sfxEnabled,
                onClick = { onToggleSfx(!settings.sfxEnabled) },
                modifier = Modifier.weight(1f),
                label = { Text("Sound FX") },
                leadingIcon = {
                    Icon(
                        imageVector = if (settings.sfxEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }

        Text("Switch Table Mentor", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MentorId.entries.forEach { mentor ->
                FilterChip(
                    selected = settings.selectedMentorId == mentor,
                    onClick = { onSelectMentor(mentor) },
                    modifier = Modifier.weight(1f),
                    label = {
                        Text(
                            text = mentor.displayName.substringAfter(" "),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenGuide,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Guide")
            }
            OutlinedButton(
                onClick = onShuffleRestart,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Shuffle")
            }
        }

        Button(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrassGold, contentColor = ParlorEspresso)
        ) {
            Text("Back to Puzzle")
        }
        Spacer(Modifier.height(6.dp))
    }
}
