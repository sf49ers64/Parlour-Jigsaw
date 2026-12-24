package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ParlorMusicScene
import com.example.audio.ParlorSfx
import com.example.audio.ParlorSoundEngine
import com.example.data.JigsawSaveCodec
import com.example.data.ParlorPreferencesRepository
import com.example.data.ParlorSettings
import com.example.data.SavedPuzzleSummary
import com.example.engine.JigsawBitmapSlicer
import com.example.engine.JigsawEngine
import com.example.data.ExpansionPackStore
import com.example.model.ExpansionPack
import com.example.engine.TableBounds
import com.example.engine.JigsawPuzzleState
import com.example.engine.PlacementOutcome
import com.example.engine.PuzzleSize
import com.example.engine.SlicedPuzzleAssets
import com.example.model.CuratedPuzzle
import com.example.model.CuratedPuzzles
import com.example.model.CustomPuzzle
import com.example.model.MentorId
import com.example.model.PuzzleArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class ParlorTab { GALLERY, MENTORS, GUIDE, TABLE }

data class ActivePuzzleSession(
    val saveId: String,
    val artwork: PuzzleArtwork,
    val state: JigsawPuzzleState,
    val assets: SlicedPuzzleAssets? = null,
    val isLoadingPieces: Boolean = true,
    val isResuming: Boolean = false,
    val completionRecorded: Boolean = false,
    val lastSavedAtMillis: Long? = null
)

data class ParlorUiState(
    val settings: ParlorSettings = ParlorSettings(),
    val selectedTab: ParlorTab = ParlorTab.GALLERY,
    val customPuzzles: List<CustomPuzzle> = emptyList(),
    val customThumbnails: Map<String, ImageBitmap> = emptyMap(),
    /** Installed expansion packs, shown in the Parlour Collection. */
    val expansionPacks: List<ExpansionPack> = emptyList(),
    val isInstallingPack: Boolean = false,
    /** Result of the last pack install or removal, shown on the Table page. */
    val packMessage: String? = null,
    val savedPuzzles: List<SavedPuzzleSummary> = emptyList(),
    val isImportingPhoto: Boolean = false,
    val importError: String? = null,
    val pendingSetupArtwork: PuzzleArtwork? = null,
    val activeSession: ActivePuzzleSession? = null,
    val isOnPuzzleTable: Boolean = false,
    val mentorMessage: String = "",
    val showGuideSheet: Boolean = false,
    val showTableOptionsSheet: Boolean = false,
    val scrollToTrayPieceId: Int? = null,
    val trayScrollNonce: Int = 0
)

class ParlorViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val preferencesRepository = ParlorPreferencesRepository(appContext)
    private val soundEngine = ParlorSoundEngine(appContext)
    private val expansionPackStore = ExpansionPackStore(appContext)

    private val _uiState = MutableStateFlow(ParlorUiState())
    val uiState: StateFlow<ParlorUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var slicingJob: Job? = null
    private var autoSaveJob: Job? = null
    private val saveMutex = Mutex()

    init {
        viewModelScope.launch {
            preferencesRepository.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
                soundEngine.updateSettings(
                    sfxEnabled = settings.sfxEnabled,
                    musicEnabled = settings.musicEnabled,
                    volume = settings.musicVolume
                )
            }
        }
        // Overture on the menus; gameplay songs while a puzzle is on the table
        viewModelScope.launch {
            _uiState
                .map { it.isOnPuzzleTable && it.activeSession != null }
                .distinctUntilChanged()
                .collect { atTable ->
                    soundEngine.setScene(
                        if (atTable) ParlorMusicScene.GAMEPLAY else ParlorMusicScene.MAIN_MENU,
                        pickFreshGameplayTrack = atTable
                    )
                }
        }
        refreshCustomPuzzles()
        refreshExpansionPacks()
        refreshSavedPuzzles()
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        slicingJob?.cancel()
        autoSaveJob?.cancel()
        soundEngine.release()
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        soundEngine.onForegroundChanged(inForeground)
        if (inForeground) {
            if (_uiState.value.isOnPuzzleTable) startTimerIfActive()
        } else {
            // Stop the clock while the app is backgrounded so idle time isn't counted
            timerJob?.cancel()
            persistActiveSessionIfEligible(forceSave = false)
        }
    }

    fun selectTab(tab: ParlorTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    // --- SETTINGS ---

    fun setTableFinish(finishId: String) {
        viewModelScope.launch { preferencesRepository.setTableFinish(finishId) }
    }

    fun setSelectedMentor(mentor: MentorId) {
        viewModelScope.launch { preferencesRepository.setSelectedMentor(mentor) }
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(selectedMentorId = mentor),
                mentorMessage = if (state.isOnPuzzleTable) mentor.greetings.random() else state.mentorMessage
            )
        }
    }

    fun setRotationEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setRotationEnabled(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setHapticsEnabled(enabled) }
    }

    fun setSfxEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSfxEnabled(enabled)
            if (enabled) soundEngine.playSfx(ParlorSfx.PIECE_TAP)
        }
    }

    fun setMusicEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setMusicEnabled(enabled) }
    }

    fun setMusicVolume(volume: Float) {
        viewModelScope.launch { preferencesRepository.setMusicVolume(volume) }
    }

    fun toggleAllAudioQuick() {
        val current = _uiState.value.settings
        val anyOn = current.musicEnabled || current.sfxEnabled
        viewModelScope.launch {
            preferencesRepository.setMusicEnabled(!anyOn)
            preferencesRepository.setSfxEnabled(!anyOn)
        }
    }

    fun setShowMentorBanner(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowMentorBanner(enabled) }
    }

    fun toggleGuideSheet(show: Boolean) {
        _uiState.update { it.copy(showGuideSheet = show) }
    }

    fun toggleTableOptionsSheet(show: Boolean) {
        _uiState.update { it.copy(showTableOptionsSheet = show) }
    }

    fun clearImportError() {
        _uiState.update { it.copy(importError = null) }
    }

    // --- EXPANSION PACKS ---

    fun refreshExpansionPacks() {
        viewModelScope.launch {
            val packs = expansionPackStore.loadPacks()
            _uiState.update { it.copy(expansionPacks = packs) }
        }
    }

    fun installExpansionPack(uri: Uri) {
        if (_uiState.value.isInstallingPack) return
        viewModelScope.launch {
            _uiState.update { it.copy(isInstallingPack = true, packMessage = null) }
            val result = expansionPackStore.install(uri)
            val packs = expansionPackStore.loadPacks()
            val message = when (result) {
                is ExpansionPackStore.InstallResult.Installed -> {
                    soundEngine.playSfx(ParlorSfx.CROWN_OR_BONUS)
                    val count = result.pack.pictures.size
                    buildString {
                        append(if (result.replaced) "Updated " else "Installed ")
                        append("\"").append(result.pack.name).append("\": ")
                        append(count).append(if (count == 1) " picture" else " pictures")
                        append(" added to the Parlour Collection.")
                        if (result.skipped > 0) {
                            append(" Skipped ").append(result.skipped)
                            append(if (result.skipped == 1) " file that wasn't a picture." else " files that weren't pictures.")
                        }
                    }
                }
                is ExpansionPackStore.InstallResult.Failed -> result.message
            }
            _uiState.update { it.copy(expansionPacks = packs, isInstallingPack = false, packMessage = message) }
        }
    }

    fun removeExpansionPack(pack: ExpansionPack) {
        viewModelScope.launch {
            expansionPackStore.remove(pack)
            pack.pictures.forEach { preferencesRepository.deleteSavedPuzzlesForArtwork(it.id) }
            val packs = expansionPackStore.loadPacks()
            val updatedSaves = preferencesRepository.loadSavedPuzzleSummaries()
            val removedIds = pack.pictures.map { it.id }.toSet()
            _uiState.update { state ->
                val clearActive = state.activeSession?.artwork?.id in removedIds
                state.copy(
                    expansionPacks = packs,
                    savedPuzzles = updatedSaves,
                    activeSession = if (clearActive) null else state.activeSession,
                    isOnPuzzleTable = if (clearActive) false else state.isOnPuzzleTable,
                    packMessage = "Removed \"${pack.name}\"."
                )
            }
        }
    }

    fun clearPackMessage() {
        _uiState.update { it.copy(packMessage = null) }
    }

    // --- CUSTOM PHOTO IMPORT ---

    fun refreshCustomPuzzles() {
        viewModelScope.launch {
            val loaded = preferencesRepository.loadCustomPuzzles()
            val thumbs = withContext(Dispatchers.IO) {
                loaded.mapNotNull { puzzle ->
                    JigsawBitmapSlicer.loadThumbnail(puzzle.filePath)?.let { puzzle.id to it }
                }.toMap()
            }
            _uiState.update { it.copy(customPuzzles = loaded, customThumbnails = thumbs) }
        }
    }

    fun importCustomPhoto(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingPhoto = true, importError = null) }
            val imported = preferencesRepository.importCustomPhoto(uri)
            if (imported != null) {
                val thumb = withContext(Dispatchers.IO) {
                    JigsawBitmapSlicer.loadThumbnail(imported.filePath)
                }
                val updatedList = preferencesRepository.loadCustomPuzzles()
                soundEngine.playSfx(ParlorSfx.CROWN_OR_BONUS)
                _uiState.update { state ->
                    state.copy(
                        customPuzzles = updatedList,
                        customThumbnails = if (thumb != null) state.customThumbnails + (imported.id to thumb) else state.customThumbnails,
                        isImportingPhoto = false,
                        pendingSetupArtwork = imported
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isImportingPhoto = false,
                        importError = "Could not load that image. Please try another photo."
                    )
                }
            }
        }
    }

    fun deleteCustomPhoto(puzzle: CustomPuzzle) {
        viewModelScope.launch {
            preferencesRepository.deleteCustomPhoto(puzzle)
            val updatedList = preferencesRepository.loadCustomPuzzles()
            val updatedSaves = preferencesRepository.loadSavedPuzzleSummaries()
            _uiState.update { state ->
                val clearActive = state.activeSession?.artwork?.id == puzzle.id
                state.copy(
                    customPuzzles = updatedList,
                    customThumbnails = state.customThumbnails - puzzle.id,
                    savedPuzzles = updatedSaves,
                    activeSession = if (clearActive) null else state.activeSession,
                    isOnPuzzleTable = if (clearActive) false else state.isOnPuzzleTable
                )
            }
        }
    }

    // --- SAVED PUZZLES & RESUME ---

    fun refreshSavedPuzzles() {
        viewModelScope.launch {
            val saves = preferencesRepository.loadSavedPuzzleSummaries()
            _uiState.update { it.copy(savedPuzzles = saves) }
        }
    }

    fun saveActivePuzzleNow(showConfirmation: Boolean = true) {
        val session = _uiState.value.activeSession ?: return
        if (session.state.isCompleted || session.isLoadingPieces) return
        autoSaveJob?.cancel()
        viewModelScope.launch {
            val savedSummary = saveMutex.withLock { preferencesRepository.savePuzzleSession(
                saveId = session.saveId,
                artwork = session.artwork,
                state = session.state
            ) }
            val refreshed = preferencesRepository.loadSavedPuzzleSummaries()
            if (showConfirmation) {
                soundEngine.playSfx(ParlorSfx.HINT_CHIME)
            }
            _uiState.update { state ->
                val active = state.activeSession
                state.copy(
                    savedPuzzles = refreshed,
                    activeSession = if (active?.saveId == session.saveId) {
                        active.copy(lastSavedAtMillis = savedSummary.savedAtMillis)
                    } else active,
                    mentorMessage = if (showConfirmation) {
                        "Progress saved safely to your parlour folio (${session.state.lockedCount}/${session.state.totalPieces} pcs)!"
                    } else state.mentorMessage
                )
            }
        }
    }

    fun saveAndExitToGallery() {
        val session = _uiState.value.activeSession
        timerJob?.cancel()
        autoSaveJob?.cancel()
        if (session != null && !session.state.isCompleted && !session.isLoadingPieces) {
            soundEngine.playSfx(ParlorSfx.PIECE_TAP)
            viewModelScope.launch {
                val savedSummary = saveMutex.withLock { preferencesRepository.savePuzzleSession(
                    saveId = session.saveId,
                    artwork = session.artwork,
                    state = session.state
                ) }
                val refreshed = preferencesRepository.loadSavedPuzzleSummaries()
                _uiState.update { state ->
                    val active = state.activeSession
                    state.copy(
                        savedPuzzles = refreshed,
                        activeSession = if (active?.saveId == session.saveId) {
                            active.copy(lastSavedAtMillis = savedSummary.savedAtMillis)
                        } else active
                    )
                }
            }
        }
        _uiState.update {
            it.copy(
                isOnPuzzleTable = false,
                showGuideSheet = false,
                showTableOptionsSheet = false
            )
        }
    }

    fun resumeSavedPuzzle(summary: SavedPuzzleSummary) {
        val ui = _uiState.value
        val active = ui.activeSession
        if (active != null && active.saveId == summary.saveId && !active.state.isCompleted && active.assets != null) {
            _uiState.update {
                it.copy(
                    pendingSetupArtwork = null,
                    isOnPuzzleTable = true,
                    showGuideSheet = false,
                    showTableOptionsSheet = false
                )
            }
            startTimerIfActive()
            return
        }

        timerJob?.cancel()
        slicingJob?.cancel()
        autoSaveJob?.cancel()

        viewModelScope.launch {
            val snapshot = preferencesRepository.loadSavedPuzzle(summary.saveId)
            if (snapshot == null) {
                preferencesRepository.deleteSavedPuzzle(summary.saveId)
                refreshSavedPuzzles()
                return@launch
            }

            val artwork: PuzzleArtwork? = if (summary.isCustomArtwork) {
                val existing = _uiState.value.customPuzzles.find { it.id == summary.artworkId }
                    ?: _uiState.value.expansionPacks.flatMap { it.pictures }.find { it.id == summary.artworkId }
                if (existing != null) {
                    existing
                } else {
                    val path = summary.customFilePath
                    if (!path.isNullOrBlank() && java.io.File(path).exists()) {
                        CustomPuzzle(
                            id = summary.artworkId,
                            title = summary.artworkTitle,
                            filePath = path,
                            addedAtMillis = summary.savedAtMillis
                        )
                    } else null
                }
            } else {
                CuratedPuzzles.byId(summary.artworkId)
            }

            if (artwork == null) {
                preferencesRepository.deleteSavedPuzzle(summary.saveId)
                refreshSavedPuzzles()
                return@launch
            }

            val restoredState = snapshot.state
            soundEngine.playSfx(ParlorSfx.PIECE_TAP)
            _uiState.update {
                it.copy(
                    pendingSetupArtwork = null,
                    activeSession = ActivePuzzleSession(
                        saveId = summary.saveId,
                        artwork = artwork,
                        state = restoredState,
                        assets = null,
                        isLoadingPieces = true,
                        isResuming = true,
                        completionRecorded = false,
                        lastSavedAtMillis = summary.savedAtMillis
                    ),
                    isOnPuzzleTable = true,
                    mentorMessage = "Welcome back! ${restoredState.lockedCount} of ${restoredState.totalPieces} pieces already seated—right where you left off!",
                    showGuideSheet = false,
                    showTableOptionsSheet = false
                )
            }

            slicingJob = viewModelScope.launch {
                val sliced = sliceArtworkSafely(artwork, restoredState)
                if (sliced == null) {
                    handleSliceFailure(summary.saveId)
                    return@launch
                }
                _uiState.update { state ->
                    val current = state.activeSession ?: return@update state
                    if (current.saveId != summary.saveId) return@update state
                    state.copy(
                        activeSession = current.copy(
                            assets = sliced,
                            isLoadingPieces = false,
                            isResuming = false
                        )
                    )
                }
                startTimerIfActive()
            }
        }
    }

    fun deleteSavedPuzzle(saveId: String) {
        viewModelScope.launch {
            preferencesRepository.deleteSavedPuzzle(saveId)
            val refreshed = preferencesRepository.loadSavedPuzzleSummaries()
            _uiState.update { state ->
                val clearActive = !state.isOnPuzzleTable && state.activeSession?.saveId == saveId
                state.copy(
                    savedPuzzles = refreshed,
                    activeSession = if (clearActive) null else state.activeSession
                )
            }
        }
    }

    private fun scheduleAutoSave(immediate: Boolean = false) {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            if (!immediate) delay(350L)
            persistActiveSessionNow(forceSave = false)
        }
    }

    private fun persistActiveSessionIfEligible(forceSave: Boolean) {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            persistActiveSessionNow(forceSave = forceSave)
        }
    }

    private suspend fun persistActiveSessionNow(forceSave: Boolean) {
        val session = _uiState.value.activeSession ?: return
        if (session.isLoadingPieces || session.state.isCompleted) return
        val hasProgress = session.state.lockedCount > 0 ||
            session.state.looseBoardPieces.isNotEmpty() ||
            session.state.elapsedSeconds >= 3 ||
            session.lastSavedAtMillis != null
        if (!forceSave && !hasProgress) return

        val savedSummary = saveMutex.withLock { preferencesRepository.savePuzzleSession(
            saveId = session.saveId,
            artwork = session.artwork,
            state = session.state
        ) }
        val refreshed = preferencesRepository.loadSavedPuzzleSummaries()
        _uiState.update { state ->
            val active = state.activeSession
            state.copy(
                savedPuzzles = refreshed,
                activeSession = if (active?.saveId == session.saveId) {
                    active.copy(lastSavedAtMillis = savedSummary.savedAtMillis)
                } else active
            )
        }
    }

    // --- PUZZLE SETUP & LIFECYCLE ---

    fun openPuzzleSetup(artwork: PuzzleArtwork) {
        _uiState.update { it.copy(pendingSetupArtwork = artwork) }
    }

    fun dismissPuzzleSetup() {
        _uiState.update { it.copy(pendingSetupArtwork = null) }
    }

    fun startPuzzleWithMentor(mentor: MentorId) {
        setSelectedMentor(mentor)
        val favorite = CuratedPuzzles.byId(mentor.favoritePuzzleId) ?: CuratedPuzzles.all.first()
        openPuzzleSetup(favorite)
    }

    fun startPuzzle(
        artwork: PuzzleArtwork,
        size: PuzzleSize = _uiState.value.settings.defaultPuzzleSize,
        rotationEnabled: Boolean = _uiState.value.settings.rotationEnabled
    ) {
        timerJob?.cancel()
        slicingJob?.cancel()
        autoSaveJob?.cancel()

        val saveId = JigsawSaveCodec.buildSaveId(artwork.id, size)
        viewModelScope.launch {
            preferencesRepository.setDefaultPuzzleSize(size)
            preferencesRepository.setRotationEnabled(rotationEnabled)
            preferencesRepository.deleteSavedPuzzle(saveId)
            val refreshed = preferencesRepository.loadSavedPuzzleSummaries()
            _uiState.update { it.copy(savedPuzzles = refreshed) }
        }

        val initialState = JigsawEngine.createPuzzle(
            puzzleId = artwork.id,
            puzzleTitle = artwork.title,
            size = size,
            rotationEnabled = rotationEnabled
        )
        val mentor = _uiState.value.settings.selectedMentorId

        soundEngine.playSfx(ParlorSfx.PIECE_TAP)
        _uiState.update {
            it.copy(
                pendingSetupArtwork = null,
                activeSession = ActivePuzzleSession(
                    saveId = saveId,
                    artwork = artwork,
                    state = initialState,
                    assets = null,
                    isLoadingPieces = true,
                    isResuming = false,
                    completionRecorded = false,
                    lastSavedAtMillis = null
                ),
                isOnPuzzleTable = true,
                mentorMessage = mentor.greetings.random(),
                showGuideSheet = false,
                showTableOptionsSheet = false
            )
        }

        slicingJob = viewModelScope.launch {
            val sliced = sliceArtworkSafely(artwork, initialState)
            if (sliced == null) {
                handleSliceFailure(saveId)
                return@launch
            }
            _uiState.update { state ->
                val session = state.activeSession ?: return@update state
                if (session.saveId != saveId) return@update state
                state.copy(
                    activeSession = session.copy(
                        assets = sliced,
                        isLoadingPieces = false
                    )
                )
            }
            startTimerIfActive()
        }
    }

    fun restartActivePuzzle() {
        val session = _uiState.value.activeSession ?: return
        startPuzzle(
            artwork = session.artwork,
            size = session.state.size,
            rotationEnabled = session.state.rotationEnabled
        )
    }

    fun exitToGallery() {
        timerJob?.cancel()
        persistActiveSessionIfEligible(forceSave = false)
        _uiState.update {
            it.copy(
                isOnPuzzleTable = false,
                showGuideSheet = false,
                showTableOptionsSheet = false
            )
        }
    }

    // --- JIGSAW TABLE INTERACTIONS ---

    fun selectPiece(pieceId: Int?) {
        val session = _uiState.value.activeSession ?: return
        if (session.state.isCompleted) return
        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(
                activeSession = active.copy(
                    state = active.state.copy(selectedPieceId = pieceId)
                )
            )
        }
    }

    fun onPiecePickupSfx() {
        soundEngine.playSfx(ParlorSfx.PIECE_PICKUP)
    }

    /** The table area around the board where loose pieces may rest (set by the table screen). */
    private var tableBounds: TableBounds? = null

    fun updateTableBounds(bounds: TableBounds) {
        if (bounds == tableBounds) return
        tableBounds = bounds
        val session = _uiState.value.activeSession ?: return
        val kept = JigsawEngine.keepLooseInsideBounds(session.state, bounds)
        if (kept != session.state) {
            _uiState.update { s ->
                val active = s.activeSession ?: return@update s
                s.copy(activeSession = active.copy(state = JigsawEngine.keepLooseInsideBounds(active.state, bounds)))
            }
            scheduleAutoSave()
        }
    }

    private fun boundsFor(state: JigsawPuzzleState): TableBounds = tableBounds ?: JigsawEngine.boardBounds(state)

    fun dropPieceOnBoard(pieceId: Int, normX: Float, normY: Float) {
        val session = _uiState.value.activeSession ?: return
        if (session.state.isCompleted) return
        val outcome = JigsawEngine.dropPieceOnBoard(session.state, pieceId, normX, normY, boundsFor(session.state))
        applyPlacementOutcome(outcome)
    }

    fun returnPieceToTray(pieceId: Int) {
        val session = _uiState.value.activeSession ?: return
        val next = JigsawEngine.returnPieceToTray(session.state, pieceId)
        soundEngine.playSfx(ParlorSfx.PIECE_BRUSH)
        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(activeSession = active.copy(state = next))
        }
        scheduleAutoSave()
    }

    fun rotatePiece(pieceId: Int) {
        val session = _uiState.value.activeSession ?: return
        if (session.state.isCompleted) return
        val outcome = JigsawEngine.rotatePieceClockwise(session.state, pieceId, boundsFor(session.state))
        if (outcome !is PlacementOutcome.Snapped) {
            soundEngine.playSfx(ParlorSfx.PIECE_TAP)
        }
        applyPlacementOutcome(outcome)
    }

    fun rotateSelectedPiece() {
        val selectedId = _uiState.value.activeSession?.state?.selectedPieceId ?: return
        rotatePiece(selectedId)
    }

    fun toggleEdgesOnly() {
        val session = _uiState.value.activeSession ?: return
        if (session.state.isCompleted) return
        val currentlyOn = session.state.edgesOnlyFilter
        val remainingEdges = session.state.remainingEdgeCount
        val mentor = _uiState.value.settings.selectedMentorId

        if (!currentlyOn && remainingEdges == 0) {
            soundEngine.playSfx(ParlorSfx.HINT_CHIME)
            _uiState.update {
                it.copy(mentorMessage = "Every outer edge piece is already locked in place!")
            }
            return
        }

        val nextOn = !currentlyOn
        soundEngine.playSfx(ParlorSfx.PIECE_TAP)
        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(
                activeSession = active.copy(
                    state = active.state.copy(edgesOnlyFilter = nextOn)
                ),
                mentorMessage = if (nextOn) {
                    "Showing outer edges only ($remainingEdges border pieces left)."
                } else {
                    "Showing all remaining pieces in your tray."
                }
            )
        }
    }

    fun toggleGhostGuide() {
        val session = _uiState.value.activeSession ?: return
        soundEngine.playSfx(ParlorSfx.PIECE_TAP)
        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(
                activeSession = active.copy(
                    state = active.state.copy(showGhostGuide = !active.state.showGhostGuide)
                )
            )
        }
    }

    fun togglePreviewOverlay(show: Boolean? = null) {
        val session = _uiState.value.activeSession ?: return
        val nextShow = show ?: !session.state.showPreviewOverlay
        if (nextShow != session.state.showPreviewOverlay) {
            soundEngine.playSfx(ParlorSfx.PIECE_TAP)
        }
        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(
                activeSession = active.copy(
                    state = active.state.copy(showPreviewOverlay = nextShow)
                )
            )
        }
    }

    fun tidyLoosePieces() {
        val session = _uiState.value.activeSession ?: return
        val (tidied, movedCount) = JigsawEngine.tidyLoosePiecesToTray(session.state)
        val mentor = _uiState.value.settings.selectedMentorId
        soundEngine.playSfx(if (movedCount > 0) ParlorSfx.PIECE_BRUSH else ParlorSfx.PIECE_TAP)
        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(
                activeSession = active.copy(state = tidied),
                mentorMessage = if (movedCount > 0) mentor.tidyLines.random() else "The baize table is already neat and tidy!"
            )
        }
        if (movedCount > 0) scheduleAutoSave()
    }

    /**
     * Two-step Mentor Hint:
     * - First tap highlights a smart piece (in the tray or on the board) and glows its target silhouette.
     * - Second tap while the same piece is already highlighted gently rotates & snaps it into place!
     */
    fun requestMentorHint() {
        val ui = _uiState.value
        val session = ui.activeSession ?: return
        val puzzle = session.state
        if (puzzle.isCompleted) return
        val mentor = ui.settings.selectedMentorId

        val existingHintId = puzzle.hintedPieceId
        val existingHintPiece = existingHintId?.let { puzzle.pieceById(it) }
        if (existingHintPiece != null && !existingHintPiece.isLocked) {
            // Second tap: mentor kindly seats the hinted piece into place
            val placedOutcome = JigsawEngine.lockPieceInPlace(
                state = puzzle.copy(hintsUsed = puzzle.hintsUsed + 1),
                pieceId = existingHintPiece.id,
                incrementStreak = false
            )
            applyPlacementOutcome(placedOutcome, overrideMentorMessage = mentor.mentorPlacedLines.random())
            return
        }

        val candidate = JigsawEngine.chooseHintPiece(puzzle) ?: return
        soundEngine.playSfx(ParlorSfx.HINT_CHIME)
        val tip = when {
            candidate.isCornerPiece -> mentor.hintCornerLines.random()
            candidate.isEdgePiece -> mentor.hintEdgeLines.random()
            else -> mentor.hintInteriorLines.random()
        }

        _uiState.update { s ->
            val active = s.activeSession ?: return@update s
            s.copy(
                activeSession = active.copy(
                    state = active.state.copy(
                        hintedPieceId = candidate.id,
                        selectedPieceId = candidate.id,
                        hintsUsed = active.state.hintsUsed + 1
                    )
                ),
                mentorMessage = tip,
                scrollToTrayPieceId = candidate.id,
                trayScrollNonce = s.trayScrollNonce + 1
            )
        }
    }

    fun askMentorEncouragement() {
        val ui = _uiState.value
        val session = ui.activeSession ?: return
        val mentor = ui.settings.selectedMentorId
        val puzzle = session.state
        soundEngine.playSfx(ParlorSfx.HINT_CHIME)
        val msg = when {
            puzzle.isCompleted -> mentor.victoryCheers.random()
            puzzle.remainingEdgeCount == 0 -> mentor.edgesCompleteCheers.random()
            puzzle.progressFraction >= 0.5f -> mentor.halfwayCheers.random()
            else -> mentor.greetings.random()
        }
        _uiState.update { it.copy(mentorMessage = msg) }
    }

    private fun applyPlacementOutcome(
        outcome: PlacementOutcome,
        overrideMentorMessage: String? = null
    ) {
        val mentor = _uiState.value.settings.selectedMentorId
        when (outcome) {
            is PlacementOutcome.Snapped -> {
                viewModelScope.launch { preferencesRepository.recordPiecePlaced(outcome.lockedCount) }
                val sfx = when {
                    outcome.justCompletedPuzzle -> ParlorSfx.VICTORY_FANFARE
                    outcome.justFinishedEdges || outcome.justReachedHalfway || (outcome.state.snapStreak > 0 && outcome.state.snapStreak % 4 == 0) ->
                        ParlorSfx.CROWN_OR_BONUS
                    else -> ParlorSfx.PIECE_SNAP
                }
                soundEngine.playSfx(sfx)

                val message = overrideMentorMessage ?: when {
                    outcome.justCompletedPuzzle -> mentor.victoryCheers.random()
                    outcome.justFinishedEdges -> mentor.edgesCompleteCheers.random()
                    outcome.justReachedHalfway -> mentor.halfwayCheers.random()
                    outcome.state.snapStreak >= 3 && outcome.state.snapStreak % 3 == 0 -> mentor.streakCheers.random()
                    outcome.state.lockedCount == 1 || outcome.state.lockedCount % 3 == 0 -> mentor.snapCheers.random()
                    else -> null
                }

                if (outcome.justCompletedPuzzle) {
                    timerJob?.cancel()
                    autoSaveJob?.cancel()
                    val session = _uiState.value.activeSession
                    if (session != null && !session.completionRecorded) {
                        viewModelScope.launch {
                            preferencesRepository.recordPuzzleCompleted(
                                artworkId = session.artwork.id,
                                elapsedSeconds = outcome.state.elapsedSeconds
                            )
                            preferencesRepository.deleteSavedPuzzle(session.saveId)
                            val refreshed = preferencesRepository.loadSavedPuzzleSummaries()
                            _uiState.update { it.copy(savedPuzzles = refreshed) }
                        }
                    }
                }

                _uiState.update { s ->
                    val active = s.activeSession ?: return@update s
                    s.copy(
                        activeSession = active.copy(
                            state = outcome.state,
                            completionRecorded = active.completionRecorded || outcome.justCompletedPuzzle
                        ),
                        mentorMessage = message ?: s.mentorMessage
                    )
                }
                if (!outcome.justCompletedPuzzle) {
                    scheduleAutoSave(immediate = true)
                }
            }

            is PlacementOutcome.NeedsRotationAtSlot -> {
                soundEngine.playSfx(ParlorSfx.PIECE_TAP)
                _uiState.update { s ->
                    val active = s.activeSession ?: return@update s
                    s.copy(
                        activeSession = active.copy(state = outcome.state),
                        mentorMessage = mentor.rotationNudges.random()
                    )
                }
                scheduleAutoSave()
            }

            is PlacementOutcome.PlacedLooseOnBoard -> {
                // Pieces joining together click like a snap; a plain drop is a soft tap
                soundEngine.playSfx(if (outcome.joined) ParlorSfx.PIECE_SNAP else ParlorSfx.PIECE_TAP)
                _uiState.update { s ->
                    val active = s.activeSession ?: return@update s
                    s.copy(activeSession = active.copy(state = outcome.state))
                }
                scheduleAutoSave()
            }

            is PlacementOutcome.ReturnedToTray -> {
                _uiState.update { s ->
                    val active = s.activeSession ?: return@update s
                    s.copy(activeSession = active.copy(state = outcome.state))
                }
                scheduleAutoSave()
            }
        }
    }

    /** Cuts the piece bitmaps off the main thread; returns null instead of crashing on a bad/missing image or OOM. */
    private suspend fun sliceArtworkSafely(
        artwork: PuzzleArtwork,
        state: JigsawPuzzleState
    ): SlicedPuzzleAssets? = withContext(Dispatchers.Default) {
        try {
            when (artwork) {
                is CuratedPuzzle -> JigsawBitmapSlicer.sliceFromDrawable(appContext, artwork.drawableRes, state)
                is CustomPuzzle -> JigsawBitmapSlicer.sliceFromFilePath(artwork.filePath, state)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun handleSliceFailure(saveId: String) {
        _uiState.update { state ->
            val current = state.activeSession ?: return@update state
            if (current.saveId != saveId) return@update state
            state.copy(
                activeSession = null,
                isOnPuzzleTable = false,
                importError = "Couldn't prepare that puzzle's pieces. Try a smaller piece count or another picture."
            )
        }
    }

    private fun startTimerIfActive() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val ui = _uiState.value
                val session = ui.activeSession ?: break
                if (!ui.isOnPuzzleTable || session.state.isCompleted || session.isLoadingPieces) continue
                _uiState.update { s ->
                    val active = s.activeSession ?: return@update s
                    if (active.state.isCompleted) return@update s
                    s.copy(
                        activeSession = active.copy(
                            state = active.state.copy(elapsedSeconds = active.state.elapsedSeconds + 1)
                        )
                    )
                }
            }
        }
    }
}
