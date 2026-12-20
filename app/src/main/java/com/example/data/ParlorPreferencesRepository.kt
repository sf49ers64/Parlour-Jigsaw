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
import com.example.audio.ParlorMusicTrack
import com.example.engine.JigsawBitmapSlicer
import com.example.engine.JigsawPuzzleState
import com.example.engine.PuzzleSize
import com.example.model.CustomPuzzle
import com.example.model.MentorId
import com.example.model.PuzzleArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

private val Context.parlorDataStore: DataStore<Preferences> by preferencesDataStore(name = "parlor_settings")

data class ParlorSettings(
    val darkParlorMode: Boolean = true,
    val tableFinishId: String = "emerald",
    val selectedMentorId: MentorId = MentorId.DUCHESS,
    val defaultPuzzleSize: PuzzleSize = PuzzleSize.PIECES_25,
    val rotationEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicEnabled: Boolean = true,
    val musicTrack: ParlorMusicTrack = ParlorMusicTrack.EVENING_WALTZ,
    val musicShuffleEnabled: Boolean = true,
    val musicVolume: Float = 0.45f,
    val showMentorBanner: Boolean = true,
    val completedPuzzlesCount: Int = 0,
    val totalPiecesPlaced: Int = 0,
    val fastestSolveSeconds: Int = 0,
    val completedArtworkIds: Set<String> = emptySet()
)

class ParlorPreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_PARLOR = booleanPreferencesKey("dark_parlor_mode")
        val TABLE_FINISH = stringPreferencesKey("table_finish_id")
        val SELECTED_MENTOR = stringPreferencesKey("selected_rival_id")
        val DEFAULT_PUZZLE_SIZE = stringPreferencesKey("default_puzzle_size")
        val ROTATION_ENABLED = booleanPreferencesKey("rotation_enabled")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val SFX_ENABLED = booleanPreferencesKey("sfx_enabled")
        val MUSIC_ENABLED = booleanPreferencesKey("music_enabled")
        val MUSIC_TRACK = stringPreferencesKey("music_track")
        val MUSIC_SHUFFLE = booleanPreferencesKey("music_shuffle")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val SHOW_MENTOR_BANNER = booleanPreferencesKey("show_banter")
        val COMPLETED_PUZZLES_COUNT = intPreferencesKey("completed_puzzles_count")
        val TOTAL_PIECES_PLACED = intPreferencesKey("total_pieces_placed")
        val FASTEST_SOLVE_SECONDS = intPreferencesKey("fastest_solve_seconds")
        val COMPLETED_ARTWORK_IDS = stringSetPreferencesKey("completed_artwork_ids")
    }

    val settingsFlow: Flow<ParlorSettings> = context.parlorDataStore.data.map { prefs ->
        ParlorSettings(
            darkParlorMode = prefs[Keys.DARK_PARLOR] ?: true,
            tableFinishId = prefs[Keys.TABLE_FINISH] ?: "emerald",
            selectedMentorId = MentorId.fromId(prefs[Keys.SELECTED_MENTOR] ?: MentorId.DUCHESS.id),
            defaultPuzzleSize = PuzzleSize.fromId(prefs[Keys.DEFAULT_PUZZLE_SIZE] ?: PuzzleSize.PIECES_25.id),
            rotationEnabled = prefs[Keys.ROTATION_ENABLED] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            sfxEnabled = prefs[Keys.SFX_ENABLED] ?: true,
            musicEnabled = prefs[Keys.MUSIC_ENABLED] ?: true,
            musicTrack = ParlorMusicTrack.fromId(prefs[Keys.MUSIC_TRACK] ?: ParlorMusicTrack.EVENING_WALTZ.id),
            musicShuffleEnabled = prefs[Keys.MUSIC_SHUFFLE] ?: true,
            musicVolume = prefs[Keys.MUSIC_VOLUME] ?: 0.45f,
            showMentorBanner = prefs[Keys.SHOW_MENTOR_BANNER] ?: true,
            completedPuzzlesCount = prefs[Keys.COMPLETED_PUZZLES_COUNT] ?: 0,
            totalPiecesPlaced = prefs[Keys.TOTAL_PIECES_PLACED] ?: 0,
            fastestSolveSeconds = prefs[Keys.FASTEST_SOLVE_SECONDS] ?: 0,
            completedArtworkIds = prefs[Keys.COMPLETED_ARTWORK_IDS] ?: emptySet()
        )
    }

    suspend fun setDarkParlorMode(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.DARK_PARLOR] = enabled }
    }

    suspend fun setTableFinish(finishId: String) {
        context.parlorDataStore.edit { it[Keys.TABLE_FINISH] = finishId }
    }

    suspend fun setSelectedMentor(mentor: MentorId) {
        context.parlorDataStore.edit { it[Keys.SELECTED_MENTOR] = mentor.id }
    }

    suspend fun setDefaultPuzzleSize(size: PuzzleSize) {
        context.parlorDataStore.edit { it[Keys.DEFAULT_PUZZLE_SIZE] = size.id }
    }

    suspend fun setRotationEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.ROTATION_ENABLED] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setSfxEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.SFX_ENABLED] = enabled }
    }

    suspend fun setMusicEnabled(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.MUSIC_ENABLED] = enabled }
    }

    /** Pins one gameplay song (turns shuffle off). */
    suspend fun setMusicTrack(track: ParlorMusicTrack) {
        context.parlorDataStore.edit {
            it[Keys.MUSIC_TRACK] = track.id
            it[Keys.MUSIC_SHUFFLE] = false
        }
    }

    suspend fun setMusicShuffle(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.MUSIC_SHUFFLE] = enabled }
    }

    suspend fun setMusicVolume(volume: Float) {
        context.parlorDataStore.edit { it[Keys.MUSIC_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setShowMentorBanner(enabled: Boolean) {
        context.parlorDataStore.edit { it[Keys.SHOW_MENTOR_BANNER] = enabled }
    }

    suspend fun recordPiecePlaced() {
        context.parlorDataStore.edit { prefs ->
            prefs[Keys.TOTAL_PIECES_PLACED] = (prefs[Keys.TOTAL_PIECES_PLACED] ?: 0) + 1
        }
    }

    suspend fun recordPuzzleCompleted(artworkId: String, elapsedSeconds: Int) {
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

    // --- CUSTOM IMPORTED PHOTOS (INTERNAL APP STORAGE, ZERO PERMISSIONS) ---

    private fun customPuzzlesDir(): File {
        val dir = File(context.filesDir, "custom_puzzles")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun loadCustomPuzzles(): List<CustomPuzzle> = withContext(Dispatchers.IO) {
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

    suspend fun importCustomPhoto(uri: Uri): CustomPuzzle? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val id = "custom_$now"
        val destFile = File(customPuzzlesDir(), "$id.jpg")
        val saved = JigsawBitmapSlicer.decodeAndSaveCustomPhoto(context, uri, destFile.absolutePath)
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

    suspend fun deleteCustomPhoto(puzzle: CustomPuzzle) = withContext(Dispatchers.IO) {
        runCatching { File(puzzle.filePath).delete() }
        deleteSavedPuzzlesForArtwork(puzzle.id)
    }

    // --- SAVED IN-PROGRESS JIGSAW PUZZLES (INTERNAL ATOMIC STORAGE) ---

    private fun savedPuzzlesDir(): File {
        val dir = File(context.filesDir, "saved_puzzles")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun saveFileFor(saveId: String): File {
        val safeName = saveId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(savedPuzzlesDir(), "$safeName.psave")
    }

    suspend fun savePuzzleSession(
        saveId: String,
        artwork: PuzzleArtwork,
        state: JigsawPuzzleState,
        savedAtMillis: Long = System.currentTimeMillis()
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

    suspend fun loadSavedPuzzleSummaries(): List<SavedPuzzleSummary> = withContext(Dispatchers.IO) {
        val files = savedPuzzlesDir()
            .listFiles { f -> f.isFile && f.extension.equals("psave", ignoreCase = true) }
            .orEmpty()
        files.mapNotNull { file ->
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@mapNotNull null
            val summary = JigsawSaveCodec.decodeSummary(raw) ?: return@mapNotNull null
            // Skip broken saves whose custom image file no longer exists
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

    suspend fun loadSavedPuzzle(saveId: String): SavedPuzzleSnapshot? = withContext(Dispatchers.IO) {
        val file = saveFileFor(saveId)
        if (!file.exists()) return@withContext null
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@withContext null
        JigsawSaveCodec.decodeSnapshot(raw)
    }

    suspend fun deleteSavedPuzzle(saveId: String) = withContext(Dispatchers.IO) {
        runCatching { saveFileFor(saveId).delete() }
    }

    suspend fun deleteSavedPuzzlesForArtwork(artworkId: String) = withContext(Dispatchers.IO) {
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
