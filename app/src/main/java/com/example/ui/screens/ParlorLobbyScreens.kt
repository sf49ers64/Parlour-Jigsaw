package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.ParlorMusicTrack
import com.example.data.SavedPuzzleSummary
import com.example.engine.PuzzleSize
import com.example.model.*
import com.example.ui.components.CuratedPuzzleCard
import com.example.ui.components.CustomPuzzleCard
import com.example.ui.components.ParlorHeroBanner
import com.example.ui.components.PuzzleSetupSheetContent
import com.example.ui.components.SavedPuzzleCard
import com.example.ui.theme.*
import com.example.viewmodel.ParlorUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParlorGalleryScreen(
    uiState: ParlorUiState,
    onOpenPuzzleSetup: (PuzzleArtwork) -> Unit,
    onDismissPuzzleSetup: () -> Unit,
    onStartPuzzle: (PuzzleArtwork, PuzzleSize, Boolean) -> Unit,
    onResumePuzzle: () -> Unit,
    onResumeSavedPuzzle: (SavedPuzzleSummary) -> Unit,
    onDeleteSavedPuzzle: (String) -> Unit,
    onImportPhotoUri: (Uri) -> Unit,
    onDeleteCustomPhoto: (CustomPuzzle) -> Unit,
    onSelectDefaultSize: (PuzzleSize) -> Unit,
    onToggleRotation: (Boolean) -> Unit,
    onSelectMentor: (MentorId) -> Unit,
    onOpenMentors: () -> Unit,
    onClearImportError: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Zero-permission Android Photo Picker (Google Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onImportPhotoUri(uri)
            }
        }
    )

    fun launchPhotoPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    val filteredCuratedPuzzles = remember(selectedCategory) {
        if (selectedCategory == null) CuratedPuzzles.all
        else CuratedPuzzles.all.filter { it.category == selectedCategory }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = if (maxWidth >= 680.dp) 3 else 2
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(span = { GridItemSpan(columns) }) {
                ParlorHeroBanner(
                    selectedMentor = uiState.settings.selectedMentorId,
                    activeSession = uiState.activeSession,
                    latestSaved = uiState.savedPuzzles.firstOrNull(),
                    completedCount = uiState.settings.completedPuzzlesCount,
                    onPrimaryAction = {
                        val active = uiState.activeSession
                        if ((active != null && !active.state.isCompleted) || uiState.savedPuzzles.isNotEmpty()) {
                            onResumePuzzle()
                        } else {
                            val fav = CuratedPuzzles.byId(uiState.settings.selectedMentorId.favoritePuzzleId)
                                ?: CuratedPuzzles.all.first()
                            onOpenPuzzleSetup(fav)
                        }
                    },
                    onImportPhoto = { launchPhotoPicker() },
                    onChangeMentor = onOpenMentors
                )
            }

            // Saved In-Progress Puzzles Shelf
            if (uiState.savedPuzzles.isNotEmpty()) {
                item(span = { GridItemSpan(columns) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.saved_puzzles_heading),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${uiState.savedPuzzles.size} In Progress",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(uiState.savedPuzzles, key = { it.saveId }) { saved ->
                                SavedPuzzleCard(
                                    saved = saved,
                                    customThumbnail = if (saved.isCustomArtwork) uiState.customThumbnails[saved.artworkId] else null,
                                    onResume = { onResumeSavedPuzzle(saved) },
                                    onDelete = { onDeleteSavedPuzzle(saved.saveId) }
                                )
                            }
                        }
                    }
                }
            }

            // Quick Size & Rotation Bar
            item(span = { GridItemSpan(columns) }) {
                QuickPuzzlePreferencesStrip(
                    selectedSize = uiState.settings.defaultPuzzleSize,
                    rotationEnabled = uiState.settings.rotationEnabled,
                    onSelectSize = onSelectDefaultSize,
                    onToggleRotation = onToggleRotation
                )
            }

            // Import Custom Photo Card
            item(span = { GridItemSpan(columns) }) {
                ImportCustomPhotoCard(
                    isImporting = uiState.isImportingPhoto,
                    importError = uiState.importError,
                    onImportClick = { launchPhotoPicker() },
                    onDismissError = onClearImportError
                )
            }

            // User's Custom Imported Photos Row
            if (uiState.customPuzzles.isNotEmpty()) {
                item(span = { GridItemSpan(columns) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.custom_photos_heading),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${uiState.customPuzzles.size} Saved",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(uiState.customPuzzles, key = { it.id }) { custom ->
                                CustomPuzzleCard(
                                    puzzle = custom,
                                    thumbnail = uiState.customThumbnails[custom.id],
                                    isCompleted = custom.id in uiState.settings.completedArtworkIds,
                                    onSelect = { onOpenPuzzleSetup(custom) },
                                    onDelete = { onDeleteCustomPhoto(custom) }
                                )
                            }
                        }
                    }
                }
            }

            // Curated Collection Header & Category Filter Strip
            item(span = { GridItemSpan(columns) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.choose_puzzle_heading),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (selectedCategory == null) {
                                "${CuratedPuzzles.all.size} Artworks"
                            } else {
                                "${filteredCuratedPuzzles.size} of ${CuratedPuzzles.all.size}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        item(key = "category_all") {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                modifier = Modifier.testTag("gallery_category_chip_all"),
                                label = {
                                    Text(
                                        text = "All (${CuratedPuzzles.all.size})",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                        items(CuratedPuzzles.categories, key = { it }) { category ->
                            val count = remember(category) {
                                CuratedPuzzles.all.count { it.category == category }
                            }
                            val tagSlug = category.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = {
                                    selectedCategory = if (selectedCategory == category) null else category
                                },
                                modifier = Modifier.testTag("gallery_category_chip_$tagSlug"),
                                label = {
                                    Text(
                                        text = "$category ($count)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                }
            }

            items(filteredCuratedPuzzles, key = { it.id }) { puzzle ->
                CuratedPuzzleCard(
                    puzzle = puzzle,
                    isCompleted = puzzle.id in uiState.settings.completedArtworkIds,
                    onSelect = { onOpenPuzzleSetup(puzzle) }
                )
            }

            item(span = { GridItemSpan(columns) }) {
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    val setupArtwork = uiState.pendingSetupArtwork
    if (setupArtwork != null) {
        ModalBottomSheet(
            onDismissRequest = onDismissPuzzleSetup,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PuzzleSetupSheetContent(
                artwork = setupArtwork,
                customThumbnail = if (setupArtwork is CustomPuzzle) uiState.customThumbnails[setupArtwork.id] else null,
                initialSize = uiState.settings.defaultPuzzleSize,
                initialRotation = uiState.settings.rotationEnabled,
                selectedMentor = uiState.settings.selectedMentorId,
                savedPuzzlesForArtwork = uiState.savedPuzzles.filter { it.artworkId == setupArtwork.id },
                onResumeSaved = onResumeSavedPuzzle,
                onSelectMentor = onSelectMentor,
                onStartPuzzle = { size, rotation ->
                    onStartPuzzle(setupArtwork, size, rotation)
                },
                onDismiss = onDismissPuzzleSetup
            )
        }
    }
}

@Composable
private fun QuickPuzzlePreferencesStrip(
    selectedSize: PuzzleSize,
    rotationEnabled: Boolean,
    onSelectSize: (PuzzleSize) -> Unit,
    onToggleRotation: (Boolean) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Default Cut Size",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = rotationEnabled,
                    onClick = { onToggleRotation(!rotationEnabled) },
                    modifier = Modifier.testTag("gallery_rotation_chip"),
                    label = {
                        Text(
                            text = if (rotationEnabled) "Rotation On" else "Rotation Off",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Rotate90DegreesCw,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(PuzzleSize.entries, key = { it.id }) { size ->
                    FilterChip(
                        selected = size == selectedSize,
                        onClick = { onSelectSize(size) },
                        modifier = Modifier.testTag("gallery_size_chip_${size.id}"),
                        label = {
                            Text(
                                text = size.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportCustomPhotoCard(
    isImporting: Boolean,
    importError: String?,
    onImportClick: () -> Unit,
    onDismissError: () -> Unit
) {
    val tableFinish = LocalTableFinish.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isImporting, onClick = onImportClick)
            .testTag("import_custom_photo_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.2.dp, tableFinish.brassTrim.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = BrassGoldContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = BrassGoldBright
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.action_import_photo),
                                tint = BrassGoldBright,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Create from Your Own Picture",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Pick any photo from your gallery and slice it into 9 to 500 interlocking pieces.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            if (importError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDismissError() }
                ) {
                    Text(
                        text = importError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MentorsGalleryScreen(
    uiState: ParlorUiState,
    onSelectMentor: (MentorId) -> Unit,
    onStartWithMentor: (MentorId) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.choose_mentor_heading),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Choose a familiar parlour companion to join your table with smart hints and warm encouragement.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(MentorId.entries, key = { it.id }) { mentor ->
            val isSelected = uiState.settings.selectedMentorId == mentor
            val favoritePuzzle = CuratedPuzzles.byId(mentor.favoritePuzzleId)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectMentor(mentor) }
                    .testTag("mentor_card_${mentor.id}"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh
                    else MaterialTheme.colorScheme.surfaceContainer
                ),
                border = BorderStroke(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(mentor.portraitRes),
                            contentDescription = mentor.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(2.dp, BrassGold, RoundedCornerShape(18.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = mentor.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Active mentor",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${mentor.title} · ${mentor.specialty}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = mentor.bio,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "“${mentor.greetings.first()}”",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Favorite: ${favoritePuzzle?.title ?: "Sunflower Cottage"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = { onStartWithMentor(mentor) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("puzzle_with_mentor_${mentor.id}")
                        ) {
                            Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Puzzle Together")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PuzzlerGuideScreen(
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "The Puzzler's Guide",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Master rotation, border sorting, custom photo puzzles, and your parlour mentors.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(ParlorPuzzlerGuide.sections) { section ->
            GuideSectionCard(section = section)
        }

        item {
            Button(
                onClick = onOpenGallery,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("guide_browse_gallery_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrassGold,
                    contentColor = ParlorEspresso
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.GridView, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Browse Puzzle Gallery")
            }
        }
    }
}

@Composable
fun GuideSectionCard(section: GuideSection) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = section.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = section.tip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@Composable
fun TableSettingsScreen(
    uiState: ParlorUiState,
    onToggleDarkMode: (Boolean) -> Unit,
    onSelectFinish: (String) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onSelectMusicTrack: (ParlorMusicTrack) -> Unit,
    onChangeMusicVolume: (Float) -> Unit,
    onToggleRotationDefault: (Boolean) -> Unit,
    onToggleMentorBanner: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.table_customization),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Tailor the baize cloth, room lighting, and parlour audio comforts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Text(
                text = "Baize Tabletop Cloth",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AllTableFinishes.chunked(2).forEach { rowFinishes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowFinishes.forEach { finish ->
                            val selected = finish.id == settings.tableFinishId
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectFinish(finish.id) }
                                    .testTag("table_finish_${finish.id}"),
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .background(Brush.linearGradient(listOf(finish.feltTop, finish.feltBottom))),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "Selected finish",
                                                tint = BrassGoldBright,
                                                modifier = Modifier
                                                    .padding(10.dp)
                                                    .size(22.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = finish.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = finish.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Parlour Sound & Music",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    SettingsToggleRow(
                        title = "Tabletop Sound Effects",
                        subtitle = "Wooden clicks, crisp piece snaps, mentor chimes & fanfare",
                        checked = settings.sfxEnabled,
                        onCheckedChange = onToggleSfx,
                        tag = "toggle_sfx"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsToggleRow(
                        title = "Parlour Background Music",
                        subtitle = "Cozy looping chamber piano & parlour swing",
                        checked = settings.musicEnabled,
                        onCheckedChange = onToggleMusic,
                        tag = "toggle_music"
                    )
                    if (settings.musicEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ParlorMusicTrack.entries.forEach { track ->
                                    FilterChip(
                                        selected = settings.musicTrack == track,
                                        onClick = { onSelectMusicTrack(track) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("music_track_${track.id}"),
                                        label = { Text(track.displayName) }
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VolumeDown,
                                    contentDescription = "Lower music volume",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Slider(
                                    value = settings.musicVolume,
                                    onValueChange = onChangeMusicVolume,
                                    valueRange = 0.1f..0.9f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("music_volume_slider")
                                )
                                Icon(
                                    imageVector = Icons.Rounded.VolumeUp,
                                    contentDescription = "Raise music volume",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    SettingsToggleRow(
                        title = "Evening Parlour Lighting",
                        subtitle = "Warm dark mahogany & brass lamp atmosphere",
                        checked = settings.darkParlorMode,
                        onCheckedChange = onToggleDarkMode,
                        tag = "toggle_dark_parlor"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsToggleRow(
                        title = "Tactile Piece Haptics",
                        subtitle = "Subtle wooden tap feedback when rotating & snapping pieces",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = onToggleHaptics,
                        tag = "toggle_haptics"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsToggleRow(
                        title = "Piece Rotation by Default",
                        subtitle = "Start new puzzles with pieces rotated in 90° steps",
                        checked = settings.rotationEnabled,
                        onCheckedChange = onToggleRotationDefault,
                        tag = "toggle_default_rotation"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingsToggleRow(
                        title = "Mentor Encouragement Strip",
                        subtitle = "Show your parlour mentor's commentary & tips at the table",
                        checked = settings.showMentorBanner,
                        onCheckedChange = onToggleMentorBanner,
                        tag = "toggle_mentor_banner"
                    )
                }
            }
        }

        item {
            EveningPuzzleLedgerCard(uiState = uiState)
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(tag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun EveningPuzzleLedgerCard(uiState: ParlorUiState) {
    val s = uiState.settings
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.session_ledger),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LedgerStatPill("Solved", s.completedPuzzlesCount.toString(), EmeraldBaizeLight, Modifier.weight(1f))
                LedgerStatPill("Pieces", s.totalPiecesPlaced.toString(), BrassGoldBright, Modifier.weight(1f))
                LedgerStatPill(
                    "Fastest",
                    if (s.fastestSolveSeconds > 0) formatDurationShort(s.fastestSolveSeconds) else "—",
                    WarmIvory,
                    Modifier.weight(1f)
                )
            }
            if (s.completedPuzzlesCount == 0) {
                Text(
                    text = "Complete your first jigsaw puzzle to record your parlour ledger milestones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LedgerStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.6f),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

fun formatDurationShort(totalSeconds: Int): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return "%d:%02d".format(mins, secs)
}
