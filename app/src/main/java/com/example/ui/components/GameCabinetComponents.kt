package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SavedPuzzleSummary
import com.example.engine.PuzzleSize
import com.example.model.CuratedPuzzle
import com.example.model.CuratedPuzzles
import com.example.model.CustomPuzzle
import com.example.model.MentorId
import com.example.model.PuzzleArtwork
import com.example.ui.theme.*
import com.example.viewmodel.ActivePuzzleSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object CuratedThumbnailCache {
    private val cache = LruCache<Int, ImageBitmap>(64)

    fun get(@DrawableRes resId: Int): ImageBitmap? = cache.get(resId)

    fun put(@DrawableRes resId: Int, bitmap: ImageBitmap) {
        cache.put(resId, bitmap)
    }
}

@Composable
private fun CuratedThumbnailImage(
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bitmap by remember(drawableRes) { mutableStateOf(CuratedThumbnailCache.get(drawableRes)) }

    LaunchedEffect(drawableRes) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                val opts = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeResource(context.resources, drawableRes, opts)
                val maxSide = maxOf(opts.outWidth, opts.outHeight)
                var sample = 1
                while (maxSide / (sample * 2) >= 320) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                }
                BitmapFactory.decodeResource(context.resources, drawableRes, decodeOpts)
                    ?.asImageBitmap()
            }
            if (loaded != null) {
                CuratedThumbnailCache.put(drawableRes, loaded)
                bitmap = loaded
            }
        }
    }

    val currentBitmap = bitmap
    if (currentBitmap != null) {
        Image(
            bitmap = currentBitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = contentDescription,
                tint = BrassGold.copy(alpha = 0.45f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun ParlorHeroBanner(
    selectedMentor: MentorId,
    activeSession: ActivePuzzleSession?,
    latestSaved: SavedPuzzleSummary?,
    completedCount: Int,
    onPrimaryAction: () -> Unit,
    onImportPhoto: () -> Unit,
    onChangeMentor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tableFinish = LocalTableFinish.current
    val hasInProgress = activeSession != null && !activeSession.state.isCompleted
    val hasResumable = hasInProgress || latestSaved != null

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("parlor_hero_banner"),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.2.dp, tableFinish.brassTrim.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(228.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_parlor_hero_1797222826661),
                contentDescription = stringResource(R.string.cd_hero_banner),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xAA140E0B),
                                Color(0x66140E0B),
                                Color(0xEE150F0C)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = tableFinish.feltBottom.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, tableFinish.brassTrim.copy(alpha = 0.72f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Extension,
                                contentDescription = null,
                                tint = BrassGoldBright,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "PARLOR JIGSAW EDITION",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmIvory,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (completedCount > 0) {
                        Surface(
                            color = Color(0xCC241914),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    tint = BrassGoldBright,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "$completedCount Solved",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrassGoldBright
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = WarmIvory
                        )
                        Text(
                            text = when {
                                hasInProgress && activeSession != null ->
                                    "In progress: ${activeSession.artwork.title} (${activeSession.state.lockedCount}/${activeSession.state.totalPieces} pcs)"
                                latestSaved != null ->
                                    "Saved: ${latestSaved.artworkTitle} (${latestSaved.lockedCount}/${latestSaved.totalPieces} pcs)"
                                else ->
                                    "Mentor at your table: ${selectedMentor.displayName}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmSand,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onPrimaryAction,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("hero_primary_play_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrassGold,
                                contentColor = ParlorEspresso
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (hasResumable) "Resume Puzzle" else "Quick Puzzle",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onImportPhoto)
                                .testTag("hero_import_photo_chip"),
                            color = Color(0xCC241914),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = stringResource(R.string.action_import_photo),
                                    tint = BrassGoldBright,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Photo",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = WarmIvory
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onChangeMentor)
                                .testTag("hero_change_mentor_chip"),
                            color = Color(0xCC241914),
                            shape = CircleShape,
                            border = BorderStroke(1.5.dp, BrassGold)
                        ) {
                            Image(
                                painter = painterResource(selectedMentor.portraitRes),
                                contentDescription = stringResource(R.string.cd_mentor_portrait),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CuratedPuzzleCard(
    puzzle: CuratedPuzzle,
    isCompleted: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tableFinish = LocalTableFinish.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("puzzle_card_${puzzle.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        1.4.dp,
                        tableFinish.brassTrim.copy(alpha = 0.55f),
                        RoundedCornerShape(14.dp)
                    )
            ) {
                CuratedThumbnailImage(
                    drawableRes = puzzle.drawableRes,
                    contentDescription = puzzle.title,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle bottom vignette for mentor emblem readability
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xBA140E0B))
                            )
                        )
                )

                // Recommended mentor portrait badge
                Image(
                    painter = painterResource(puzzle.recommendedMentor.portraitRes),
                    contentDescription = "Recommended by ${puzzle.recommendedMentor.displayName}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, BrassGoldBright, CircleShape)
                )

                if (isCompleted) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        color = EmeraldBaizeDeep.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, BrassGoldBright)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Completed",
                                tint = EmeraldBaizeLight,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Solved",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmIvory
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = puzzle.category.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = puzzle.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = puzzle.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CustomPuzzleCard(
    puzzle: CustomPuzzle,
    thumbnail: ImageBitmap?,
    isCompleted: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .width(156.dp)
            .clickable(onClick = onSelect)
            .testTag("custom_puzzle_card_${puzzle.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, BrassGold.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = puzzle.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ParlorEspresso.copy(alpha = 0.78f))
                        .testTag("delete_custom_${puzzle.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_delete_custom_photo),
                        tint = WarmIvory,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (isCompleted) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp),
                        color = EmeraldBaizeDeep.copy(alpha = 0.9f),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Solved",
                            tint = EmeraldBaizeLight,
                            modifier = Modifier
                                .padding(3.dp)
                                .size(14.dp)
                        )
                    }
                }
            }

            Text(
                text = puzzle.title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SavedPuzzleCard(
    saved: SavedPuzzleSummary,
    customThumbnail: ImageBitmap?,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val curatedDrawable = remember(saved.artworkId, saved.isCustomArtwork) {
        if (!saved.isCustomArtwork) CuratedPuzzles.byId(saved.artworkId)?.drawableRes else null
    }
    val percent = (saved.progressFraction * 100f).toInt().coerceIn(0, 99)
    val elapsedMins = saved.elapsedSeconds / 60
    val elapsedSecs = saved.elapsedSeconds % 60
    val elapsedFormatted = "%d:%02d".format(elapsedMins, elapsedSecs)

    Card(
        modifier = modifier
            .width(178.dp)
            .clickable(onClick = onResume)
            .testTag("saved_puzzle_card_${saved.saveId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.4.dp, BrassGold.copy(alpha = 0.62f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.15f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                when {
                    curatedDrawable != null -> CuratedThumbnailImage(
                        drawableRes = curatedDrawable,
                        contentDescription = saved.artworkTitle,
                        modifier = Modifier.fillMaxSize()
                    )
                    customThumbnail != null -> Image(
                        bitmap = customThumbnail,
                        contentDescription = saved.artworkTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = BrassGoldBright,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD8140E0B))
                            )
                        )
                )

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ParlorEspresso.copy(alpha = 0.80f))
                        .testTag("delete_saved_${saved.saveId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_delete_saved_puzzle),
                        tint = WarmIvory,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${saved.lockedCount}/${saved.totalPieces}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrassGoldBright,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmIvory
                        )
                    }
                    LinearProgressIndicator(
                        progress = { saved.progressFraction.coerceAtLeast(0.03f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(50)),
                        color = BrassGoldBright,
                        trackColor = WarmIvory.copy(alpha = 0.25f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = saved.artworkTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${saved.size.label} · $elapsedFormatted",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = "Resume saved puzzle",
                        tint = BrassGoldBright,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PuzzleSetupSheetContent(
    artwork: PuzzleArtwork,
    customThumbnail: ImageBitmap?,
    initialSize: PuzzleSize,
    initialRotation: Boolean,
    selectedMentor: MentorId,
    savedPuzzlesForArtwork: List<SavedPuzzleSummary> = emptyList(),
    onResumeSaved: (SavedPuzzleSummary) -> Unit = {},
    onSelectMentor: (MentorId) -> Unit,
    onStartPuzzle: (PuzzleSize, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var chosenSize by remember(artwork.id) { mutableStateOf(initialSize) }
    var rotationOn by remember(artwork.id) { mutableStateOf(initialRotation) }
    val matchingSave = remember(savedPuzzlesForArtwork, chosenSize) {
        savedPuzzlesForArtwork.firstOrNull { it.size == chosenSize }
            ?: savedPuzzlesForArtwork.firstOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Artwork Preview with live grid overlay showing piece count cut
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(2.dp, BrassGold, RoundedCornerShape(16.dp))
            ) {
                when (artwork) {
                    is CuratedPuzzle -> CuratedThumbnailImage(
                        drawableRes = artwork.drawableRes,
                        contentDescription = artwork.title,
                        modifier = Modifier.fillMaxSize()
                    )
                    is CustomPuzzle -> if (customThumbnail != null) {
                        Image(
                            bitmap = customThumbnail,
                            contentDescription = artwork.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null)
                        }
                    }
                }
                // Live cut-grid preview lines
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cols = chosenSize.cols
                    val rows = chosenSize.rows
                    val stepW = size.width / cols
                    val stepH = size.height / rows
                    val strokeW = if (chosenSize.maxDim >= 16) 0.65f else 1.2f
                    val lineAlpha = if (chosenSize.maxDim >= 16) 0.38f else 0.55f
                    for (c in 1 until cols) {
                        drawLine(
                            color = Color.White.copy(alpha = lineAlpha),
                            start = Offset(c * stepW, 0f),
                            end = Offset(c * stepW, size.height),
                            strokeWidth = strokeW
                        )
                    }
                    for (r in 1 until rows) {
                        drawLine(
                            color = Color.White.copy(alpha = lineAlpha),
                            start = Offset(0f, r * stepH),
                            end = Offset(size.width, r * stepH),
                            strokeWidth = strokeW
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = artwork.category.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = artwork.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${chosenSize.totalPieces} interlocking pieces (${chosenSize.cols}×${chosenSize.rows})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Puzzle Size Selector
        val sizeListState = rememberLazyListState()
        LaunchedEffect(artwork.id) {
            val idx = PuzzleSize.entries.indexOf(chosenSize)
            if (idx > 0) sizeListState.scrollToItem((idx - 1).coerceAtLeast(0))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Select Puzzle Size",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            LazyRow(
                state = sizeListState,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(PuzzleSize.entries, key = { it.id }) { size ->
                    val selected = size == chosenSize
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { chosenSize = size }
                            .testTag("setup_size_${size.id}"),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = size.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = size.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Piece Rotation Toggle
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { rotationOn = !rotationOn }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("setup_rotation_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Rotate90DegreesCw,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Rotate Pieces",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pieces start turned at 90° angles—tap to spin upright",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = rotationOn,
                    onCheckedChange = { rotationOn = it }
                )
            }
        }

        // Mentor Selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Table Mentor",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MentorId.entries.forEach { mentor ->
                    val selected = mentor == selectedMentor
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectMentor(mentor) }
                            .testTag("setup_mentor_${mentor.id}"),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Image(
                                painter = painterResource(mentor.portraitRes),
                                contentDescription = mentor.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .border(
                                        1.5.dp,
                                        if (selected) BrassGoldBright else MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    )
                            )
                            Text(
                                text = mentor.displayName.substringAfter(" "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (matchingSave != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onResumeSaved(matchingSave) }
                    .testTag("setup_resume_saved_banner"),
                color = EmeraldContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.4.dp, BrassGold)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdded,
                            contentDescription = null,
                            tint = BrassGoldBright
                        )
                        Column {
                            Text(
                                text = "Resume Saved Game",
                                style = MaterialTheme.typography.titleSmall,
                                color = WarmIvory
                            )
                            Text(
                                text = "${matchingSave.size.label} · ${matchingSave.lockedCount}/${matchingSave.totalPieces} pieces placed",
                                style = MaterialTheme.typography.bodySmall,
                                color = WarmSand
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Resume saved puzzle",
                        tint = BrassGoldBright
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .weight(0.4f)
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = { onStartPuzzle(chosenSize, rotationOn) },
                modifier = Modifier
                    .weight(0.6f)
                    .heightIn(min = 50.dp)
                    .testTag("setup_begin_puzzle_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrassGold,
                    contentColor = ParlorEspresso
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (matchingSave != null && matchingSave.size == chosenSize) "Start Fresh" else stringResource(R.string.action_play_now),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
