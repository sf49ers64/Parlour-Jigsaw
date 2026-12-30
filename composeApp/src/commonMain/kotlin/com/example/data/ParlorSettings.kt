package com.example.data

import com.example.engine.JigsawPuzzleState
import com.example.engine.PuzzleSize
import com.example.model.CustomPuzzle
import com.example.model.ExpansionPack
import com.example.model.MentorId
import com.example.model.PuzzleArtwork
import com.example.platform.PickedExpansionZip
import com.example.platform.PickedPhoto
import com.example.platform.currentTimeMillis
import kotlinx.coroutines.flow.Flow

data class ParlorSettings(
    val tableFinishId: String = "emerald",
    val selectedMentorId: MentorId = MentorId.DUCHESS,
    val defaultPuzzleSize: PuzzleSize = PuzzleSize.PIECES_25,
    val rotationEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicEnabled: Boolean = true,
    val musicVolume: Float = 0.45f,
    val showMentorBanner: Boolean = true,
    val expertModeEnabled: Boolean = false,
    val completedPuzzlesCount: Int = 0,
    val totalPiecesPlaced: Int = 0,
    val fastestSolveSeconds: Int = 0,
    val completedArtworkIds: Set<String> = emptySet()
)

sealed interface ExpansionPackInstallResult {
    data class Installed(val pack: ExpansionPack, val skipped: Int, val replaced: Boolean) : ExpansionPackInstallResult
    data class Failed(val message: String) : ExpansionPackInstallResult
}

interface ExpansionPackRepository {
    suspend fun loadPacks(): List<ExpansionPack>
    suspend fun install(picked: PickedExpansionZip): ExpansionPackInstallResult
    suspend fun remove(pack: ExpansionPack)
}

object NoOpExpansionPackRepository : ExpansionPackRepository {
    override suspend fun loadPacks(): List<ExpansionPack> = emptyList()
    override suspend fun install(picked: PickedExpansionZip): ExpansionPackInstallResult =
        ExpansionPackInstallResult.Failed("Expansion pack ZIPs are supported in the Android app.")
    override suspend fun remove(pack: ExpansionPack) = Unit
}

interface ParlorStorage {
    val settingsFlow: Flow<ParlorSettings>
    suspend fun setTableFinish(finishId: String)
    suspend fun setSelectedMentor(mentor: MentorId)
    suspend fun setDefaultPuzzleSize(size: PuzzleSize)
    suspend fun setRotationEnabled(enabled: Boolean)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setSfxEnabled(enabled: Boolean)
    suspend fun setMusicEnabled(enabled: Boolean)
    suspend fun setMusicVolume(volume: Float)
    suspend fun setShowMentorBanner(enabled: Boolean)
    suspend fun setExpertModeEnabled(enabled: Boolean)
    suspend fun recordPiecePlaced(count: Int = 1)
    suspend fun recordPuzzleCompleted(artworkId: String, elapsedSeconds: Int)

    suspend fun loadCustomPuzzles(): List<CustomPuzzle>
    suspend fun importCustomPhoto(picked: PickedPhoto): CustomPuzzle?
    suspend fun deleteCustomPhoto(puzzle: CustomPuzzle)
    suspend fun customArtworkExists(storageRef: String): Boolean

    suspend fun savePuzzleSession(
        saveId: String,
        artwork: PuzzleArtwork,
        state: JigsawPuzzleState,
        savedAtMillis: Long = currentTimeMillis()
    ): SavedPuzzleSummary

    suspend fun loadSavedPuzzleSummaries(): List<SavedPuzzleSummary>
    suspend fun loadSavedPuzzle(saveId: String): SavedPuzzleSnapshot?
    suspend fun deleteSavedPuzzle(saveId: String)
    suspend fun deleteSavedPuzzlesForArtwork(artworkId: String)
}
