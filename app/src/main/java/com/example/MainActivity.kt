package com.example

import com.example.ui.theme.BrassGold
import com.example.ui.theme.BrassGoldBright
import com.example.ui.theme.BrassGoldContainer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.CustomPuzzle
import com.example.ui.components.PuzzleSetupSheetContent
import com.example.ui.screens.*
import com.example.ui.theme.AllTableFinishes
import com.example.ui.theme.EmeraldBaizeTable
import com.example.ui.theme.ParlorClassicsTheme
import com.example.viewmodel.ParlorTab
import com.example.viewmodel.ParlorViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ParlorJigsawApp()
        }
    }
}

private data class ParlorNavItem(
    val tab: ParlorTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val parlorNavItems = listOf(
    ParlorNavItem(ParlorTab.GALLERY, R.string.tab_gallery, Icons.Rounded.GridView, Icons.Outlined.GridView),
    ParlorNavItem(ParlorTab.MENTORS, R.string.tab_mentors, Icons.Rounded.Face, Icons.Outlined.Face),
    ParlorNavItem(ParlorTab.GUIDE, R.string.tab_guide, Icons.Rounded.MenuBook, Icons.Outlined.MenuBook),
    ParlorNavItem(ParlorTab.TABLE, R.string.tab_settings, Icons.Rounded.Tune, Icons.Outlined.Tune)
)

@Composable
fun ParlorJigsawApp(
    viewModel: ParlorViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val finish = AllTableFinishes.find { it.id == uiState.settings.tableFinishId } ?: EmeraldBaizeTable
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onAppForegroundChanged(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.onAppForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    ParlorClassicsTheme(
        tableFinish = finish
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            AnimatedContent(
                targetState = uiState.isOnPuzzleTable && uiState.activeSession != null,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "parlor_root_transition"
            ) { onTable ->
                val session = uiState.activeSession
                if (onTable && session != null) {
                    ActiveJigsawTableScreen(
                        uiState = uiState,
                        session = session,
                        viewModel = viewModel
                    )
                } else {
                    ParlorHallScaffold(viewModel = viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParlorHallScaffold(
    viewModel: ParlorViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        if (useNavRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Spacer(Modifier.height(12.dp))
                    parlorNavItems.forEach { item ->
                        val selected = uiState.selectedTab == item.tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(item.tab) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = stringResource(item.labelRes)
                                )
                            },
                            label = { Text(stringResource(item.labelRes)) },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = BrassGoldContainer,
                                selectedIconColor = BrassGoldBright,
                                selectedTextColor = BrassGold
                            ),
                            modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                        )
                    }
                }
                ParlorTabBody(
                    viewModel = viewModel,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            var bottomBarVisible by remember { mutableStateOf(true) }

            LaunchedEffect(uiState.selectedTab) {
                bottomBarVisible = true
            }

            val scrollHideConnection = remember {
                var accumulatedDy = 0f
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        val dy = available.y
                        if (dy < -1f) {
                            accumulatedDy = if (accumulatedDy < 0f) accumulatedDy + dy else dy
                            if (accumulatedDy < -18f) {
                                bottomBarVisible = false
                            }
                        } else if (dy > 1f) {
                            accumulatedDy = if (accumulatedDy > 0f) accumulatedDy + dy else dy
                            if (accumulatedDy > 18f) {
                                bottomBarVisible = true
                            }
                        }
                        return Offset.Zero
                    }
                }
            }

            val navBarBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollHideConnection)
            ) {
                ParlorTabBody(
                    viewModel = viewModel,
                    extraBottomPadding = 84.dp + navBarBottomInset,
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                )

                AnimatedVisibility(
                    visible = bottomBarVisible,
                    enter = slideInVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ) { it } + fadeIn(),
                    exit = slideOutVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ) { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        parlorNavItems.forEach { item ->
                            val selected = uiState.selectedTab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = BrassGoldContainer,
                                    selectedIconColor = BrassGoldBright,
                                    selectedTextColor = BrassGold
                                ),
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    }

    val setupArtwork = uiState.pendingSetupArtwork
    if (setupArtwork != null) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.dismissPuzzleSetup() },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PuzzleSetupSheetContent(
                artwork = setupArtwork,
                customThumbnail = if (setupArtwork is CustomPuzzle) uiState.customThumbnails[setupArtwork.id] else null,
                initialSize = uiState.settings.defaultPuzzleSize,
                initialRotation = uiState.settings.rotationEnabled,
                selectedMentor = uiState.settings.selectedMentorId,
                savedPuzzlesForArtwork = uiState.savedPuzzles.filter { it.artworkId == setupArtwork.id },
                onResumeSaved = { viewModel.resumeSavedPuzzle(it) },
                onSelectMentor = { viewModel.setSelectedMentor(it) },
                onStartPuzzle = { size, rotation ->
                    viewModel.startPuzzle(setupArtwork, size, rotation)
                },
                onDismiss = { viewModel.dismissPuzzleSetup() }
            )
        }
    }
}

@Composable
private fun ParlorTabBody(
    viewModel: ParlorViewModel,
    extraBottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AnimatedContent(
        targetState = uiState.selectedTab,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        modifier = modifier,
        label = "parlor_tab_transition"
    ) { tab ->
        when (tab) {
            ParlorTab.GALLERY -> ParlorGalleryScreen(
                extraBottomPadding = extraBottomPadding,
                uiState = uiState,
                onOpenPuzzleSetup = { viewModel.openPuzzleSetup(it) },
                onResumeSavedPuzzle = { viewModel.resumeSavedPuzzle(it) },
                onDeleteSavedPuzzle = { viewModel.deleteSavedPuzzle(it) },
                onImportPhotoUri = { viewModel.importCustomPhoto(it) },
                onDeleteCustomPhoto = { viewModel.deleteCustomPhoto(it) },
                onOpenMentors = { viewModel.selectTab(ParlorTab.MENTORS) },
                onClearImportError = { viewModel.clearImportError() }
            )
            ParlorTab.MENTORS -> MentorsGalleryScreen(
                extraBottomPadding = extraBottomPadding,
                uiState = uiState,
                onSelectMentor = { viewModel.setSelectedMentor(it) },
                onStartWithMentor = { viewModel.startPuzzleWithMentor(it) }
            )
            ParlorTab.GUIDE -> PuzzlerGuideScreen(
                extraBottomPadding = extraBottomPadding,
                onOpenGallery = { viewModel.selectTab(ParlorTab.GALLERY) }
            )
            ParlorTab.TABLE -> TableSettingsScreen(
                extraBottomPadding = extraBottomPadding,
                uiState = uiState,
                onSelectFinish = { viewModel.setTableFinish(it) },
                onToggleHaptics = { viewModel.setHapticsEnabled(it) },
                onToggleSfx = { viewModel.setSfxEnabled(it) },
                onToggleMusic = { viewModel.setMusicEnabled(it) },
                onChangeMusicVolume = { viewModel.setMusicVolume(it) },
                onToggleRotationDefault = { viewModel.setRotationEnabled(it) },
                onToggleMentorBanner = { viewModel.setShowMentorBanner(it) },
                onInstallExpansionPack = { viewModel.installExpansionPack(it) },
                onRemoveExpansionPack = { viewModel.removeExpansionPack(it) },
                onDismissPackMessage = { viewModel.clearPackMessage() }
            )
        }
    }
}
