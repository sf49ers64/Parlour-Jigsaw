package com.example.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.AndroidPhotoImporter
import com.example.engine.JigsawPuzzleState
import com.example.engine.PuzzleSize
import com.example.model.CustomPuzzle
import com.example.model.MentorId
import com.example.model.PuzzleArtwork
import com.example.platform.PickedPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

private val Context.parlorDataStore: DataStore<Preferences> by preferencesDataStore(name = "parlor_settings")

class ParlorPreferencesRepository(private val context: Context) : ParlorStorage {
    private object Keys {
        val TABLE_FINISH = stringPreferencesKey("table_finish_id")
        val SELECTED_MENTOR = stringPreferencesKey("selected_rival_id")
        val DEFAULT_PUZZLE_SIZE = stringPreferencesKey("default_puzzle_size")
        val ROTATION_ENABLED = booleanPreferencesKey("rotation_enabled")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val MUSIC_ENABLED = booleanPreferencesKey("music_enabled")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val SHOW_MENTOR_BANNER = booleanPreferencesKey("show_banter")
        val EXPERT_MODE = booleanPreferencesKey("expert_mode_enabled")
        val COMPLETED_PUZZLES_COUNT = intPreferencesKey("completed_puzzles_count")
        val TOTAL_PIECES_PLACED = intPreferencesKey("total_pieces_placed")
        val FASTEST_SOLVE_SECONDS = intPreferencesKey("fastest_solve_seconds")
        val COMPLETED_ARTWORK_IDS = stringSetPreferencesKey("completed_artwork_ids")
    }

    override val settingsFlow: Flow<ParlorSettings> = context.parlorDataStore.data.map { prefs ->
        ParlorSettings(
            tableFinishId = prefs[Keys.TABLE_FINISH] ?: "emerald",
            selectedMentorId = MentorId.fromId(prefs[Keys.SELECTED_MENTOR] ?: MentorId.DUCHESS.id),
            defaultPuzzleSize = PuzzleSize.fromId(prefs[Keys.DEFAULT_PUZZLE_SIZE] ?: PuzzleSize.PIECES_25.id),
            rotationEnabled = prefs[Keys.ROTATION_ENABLED] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            sfxEnabled = prefs[Keys.SFX_ENABLED] ?: true,
            musicEnabled = prefs[Keys.MUSIC_ENABLED] ?: true,
            musicVolume = prefs[Keys.MUSIC_VOLUME] ?: 0.45f,
            showMentorBanner = prefs[Keys.SHOW_MENTOR_BANNER] ?: true,
            expertModeEnabled = prefs[Keys.EXPERT_MODE] ?: false,
            completedPuzzlesCount = prefs[Keys.COMPLETED_PUZZLES_COUNT] ?: 0,
            totalPiecesPlaced = prefs[Keys.TOTAL_PIECES_PLACED] ?: 0,
            fastestSolveSeconds = prefs[Keys.FASTEST_SOLVE_SECONDS] ?: 0,
            completedArtworkIds = prefs[Keys.COMPLETED_ARTWORK_IDS] ?: emptySet()
        )
    }

    override suspend fun setTableFinish(finishId: String) {
        context.parlorDataStore.edit { it[Keys.TABLE_FINISH] = finishId }
    }

    override suspend fun setSelectedMentor(mentor: MentorId) {
        context.parlorDataStore.edit { it[Keys.SELECTED_MENTOR] = mentor.id }
    }

    override suspend fun setDefaultPuzzleSize(size: PuzzleSize) {
        context.parlorDataStore.edit { it[Keys.DEFAULT_PUZZLE_SIZE] = size.id }
    }

    override suspend fun setRotationEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.ROTATION_ENABLED] = enabled }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    override suspend fun setSfxEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.SFX_ENABLED] = enabled }
    }

    override suspend fun setMusicEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.MUSIC_ENABLED] = enabled }
    }

    override suspend fun setMusicVolume(volume: Float) {
        context.parlorDataStore.edit { it[Keys.MUSIC_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    override suspend fun setShowMentorBanner(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.SHOW_MENTOR_BANNER] = enabled }
    }

    override suspend fun setExpertModeEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.EXPERT_MODE] = enabled }
    }

    override suspend fun recordPiecePlaced(count: Int) {
        context.parlorDataStore.edit { prefs ->
            prefs[Keys.TOTAL_PIECES_PLACED] = (prefs[Keys.TOTAL_PIECES_PLACED] ?: 0) + count
        }
    }

    override suspend fun recordPuzzleCompleted(artworkId: String, elapsedSeconds: Int) {
        context.parlorDataStore.edit { prefs ->
            prefs[Keys.COMPLETED_PUZZLES_COUNT] = (prefs[Keys.COMPLETED_PUZZLES_COUNT] ?: 0) + 1
            val currentFastest = prefs[Keys.FASTEST_SOLVE_SECONDS] ?: 0
            if (elapsedSeconds > 0 && (currentFastest == 0 || elapsedSeconds < currentFastest)) {
                prefs[Keys.FASTEST_SOLVE_SECONDS] = elapsedSeconds
            }
            val prevIds = prefs[Keys.COMPLETED_ARTWORK_IDS] ?: emptySet()
            prefs[Keys.COMPLETED_ARTWORK_IDS] = prevIds + artworkId
        }
    }

    private fun customPuzzlesDir(): File {
        val dir = File(context.filesDir, "custom_puzzles")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    override suspend fun loadCustomPuzzles(): List<CustomPuzzle> = withContext(Dispatchers.IO) {
        val files = customPuzzlesDir()
            .listFiles { f -> f.isFile && f.extension.equals("jpg", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

        files.mapIndexed { idx, file ->
            val id = file.nameWithoutExtension
            val num = files.size - idx
            CustomPuzzle(
                id = id,
                title = "Custom Photo #$num",
                filePath = file.absolutePath,
                addedAtMillis = file.lastModified()
            )
        }
    }

    override suspend fun importCustomPhoto(picked: PickedPhoto): CustomPuzzle? = withContext(Dispatchers.IO) {
        val uriString = picked.androidUriString ?: return@withContext null
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        val now = System.currentTimeMillis()
        val id = "custom_$now"
        val destFile = File(customPuzzlesDir(), "$id.jpg")
        val saved = AndroidPhotoImporter.decodeAndSaveCustomPhoto(context, uri, destFile.absolutePath)
        if (!saved) {
            if (destFile.exists()) destFile.delete()
            return@withContext null
        }
        val count = customPuzzlesDir().listFiles { f -> f.isFile && f.extension.equals("jpg", ignoreCase = true) }?.size ?: 1
        CustomPuzzle(
            id = id,
            title = "Custom Photo #$count",
            filePath = destFile.absolutePath,
            addedAtMillis = now
        )
    }

    override suspend fun deleteCustomPhoto(puzzle: CustomPuzzle) = withContext(Dispatchers.IO) {
        runCatching { File(puzzle.filePath).delete() }
        deleteSavedPuzzlesForArtwork(puzzle.id)
    }

    override suspend fun customArtworkExists(storageRef: String): Boolean = withContext(Dispatchers.IO) {
        storageRef.isNotBlank() && File(storageRef).exists()
    }

    private fun savedPuzzlesDir(): File {
        val dir = File(context.filesDir, "saved_puzzles")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun saveFileFor(saveId: String): File {
        val safeName = saveId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(savedPuzzlesDir(), "$safeName.psave")
    }

    override suspend fun savePuzzleSession(
        saveId: String,
        artwork: PuzzleArtwork,
        state: JigsawPuzzleState,
        savedAtMillis: Long
    ): SavedPuzzleSummary = withContext(Dispatchers.IO) {
        val isCustom = artwork is CustomPuzzle
        val customPath = (artwork as? CustomPuzzle)?.filePath
        val encoded = JigsawSaveCodec.encode(
            saveId = saveId,
            artworkId = artwork.id,
            artworkTitle = artwork.title,
            isCustomArtwork = isCustom,
            customFilePath = customPath,
            state = state,
            savedAtMillis = savedAtMillis
        )
        val target = saveFileFor(saveId)
        val temp = File(savedPuzzlesDir(), "${target.name}.tmp")
        runCatching {
            temp.writeText(encoded, Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.writeText(encoded, Charsets.UTF_8)
                temp.delete()
            }
        }.onFailure {
            runCatching { temp.delete() }
            target.writeText(encoded, Charsets.UTF_8)
        }
        SavedPuzzleSummary(
            saveId = saveId,
            artworkId = artwork.id,
            artworkTitle = artwork.title,
            isCustomArtwork = isCustom,
            customFilePath = customPath,
            size = state.size,
            rotationEnabled = state.rotationEnabled,
            lockedCount = state.lockedCount,
            totalPieces = state.totalPieces,
            elapsedSeconds = state.elapsedSeconds,
            savedAtMillis = savedAtMillis
        )
    }

    override suspend fun loadSavedPuzzleSummaries(): List<SavedPuzzleSummary> = withContext(Dispatchers.IO) {
        val files = savedPuzzlesDir()
            .listFiles { f -> f.isFile && f.extension.equals("psave", ignoreCase = true) }
            .orEmpty()
        files.mapNotNull { file ->
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@mapNotNull null
            val summary = JigsawSaveCodec.decodeSummary(raw) ?: return@mapNotNull null
            if (summary.isCustomArtwork) {
                val path = summary.customFilePath
                if (path.isNullOrBlank() || !File(path).exists()) {
                    runCatching { file.delete() }
                    return@mapNotNull null
                }
            }
            if (summary.lockedCount >= summary.totalPieces && summary.totalPieces > 0) {
                runCatching { file.delete() }
                return@mapNotNull null
            }
            summary
        }.sortedByDescending { it.savedAtMillis }
    }

    override suspend fun loadSavedPuzzle(saveId: String): SavedPuzzleSnapshot? = withContext(Dispatchers.IO) {
        val file = saveFileFor(saveId)
        if (!file.exists()) return@withContext null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@withContext null
        JigsawSaveCodec.decodeSnapshot(raw)
    }

    override suspend fun deleteSavedPuzzle(saveId: String) = withContext(Dispatchers.IO) {
        runCatching { saveFileFor(saveId).delete() }
        Unit
    }

    override suspend fun deleteSavedPuzzlesForArtwork(artworkId: String) = withContext(Dispatchers.IO) {
        val files = savedPuzzlesDir()
            .listFiles { f -> f.isFile && f.extension.equals("psave", ignoreCase = true) }
            .orEmpty()
        files.forEach { file ->
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
            val summary = JigsawSaveCodec.decodeSummary(raw)
            if (summary?.artworkId == artworkId) {
                runCatching { file.delete() }
            }
        }
    }
}
