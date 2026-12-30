@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.example.data

import com.example.engine.JigsawPuzzleState
import com.example.engine.PuzzleSize
import com.example.model.CustomPuzzle
import com.example.model.MentorId
import com.example.model.PuzzleArtwork
import com.example.platform.PickedPhoto
import com.example.platform.currentTimeMillis
import kotlinx.browser.window
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.io.encoding.Base64

internal object WebCustomPhotoStore {
    private const val PHOTO_PREFIX = "parlour_jigsaw_photo_"
    private val memory = HashMap<String, ByteArray>()

    fun put(id: String, jpegBytes: ByteArray): String {
        val ref = "webphoto:$id"
        memory[ref] = jpegBytes
        runCatching {
            window.localStorage.setItem(PHOTO_PREFIX + id, Base64.encode(jpegBytes))
        }
        return ref
    }

    fun getBytes(storageRef: String): ByteArray? {
        memory[storageRef]?.let { return it }
        if (!storageRef.startsWith("webphoto:")) return null
        val id = storageRef.removePrefix("webphoto:")
        val raw = runCatching { window.localStorage.getItem(PHOTO_PREFIX + id) }.getOrNull() ?: return null
        val decoded = runCatching { Base64.decode(raw) }.getOrNull() ?: return null
        memory[storageRef] = decoded
        return decoded
    }

    fun exists(storageRef: String): Boolean = getBytes(storageRef) != null

    fun delete(storageRef: String) {
        memory.remove(storageRef)
        if (storageRef.startsWith("webphoto:")) {
            val id = storageRef.removePrefix("webphoto:")
            runCatching { window.localStorage.removeItem(PHOTO_PREFIX + id) }
        }
    }
}

class BrowserParlorStorage : ParlorStorage {
    private object Keys {
        const val TABLE_FINISH = "parlour_jigsaw_table_finish"
        const val SELECTED_MENTOR = "parlour_jigsaw_selected_mentor"
        const val DEFAULT_PUZZLE_SIZE = "parlour_jigsaw_default_size"
        const val ROTATION_ENABLED = "parlour_jigsaw_rotation_enabled"
        const val HAPTICS = "parlour_jigsaw_haptics_enabled"
        const val SFX_ENABLED = "parlour_jigsaw_sfx_enabled"
        const val MUSIC_ENABLED = "parlour_jigsaw_music_enabled"
        const val MUSIC_VOLUME = "parlour_jigsaw_music_volume"
        const val SHOW_MENTOR_BANNER = "parlour_jigsaw_show_mentor_banner"
        const val EXPERT_MODE = "parlour_jigsaw_expert_mode_enabled"
        const val COMPLETED_PUZZLES_COUNT = "parlour_jigsaw_completed_count"
        const val TOTAL_PIECES_PLACED = "parlour_jigsaw_total_pieces"
        const val FASTEST_SOLVE_SECONDS = "parlour_jigsaw_fastest_seconds"
        const val COMPLETED_ARTWORK_IDS = "parlour_jigsaw_completed_ids"
        const val SAVE_INDEX = "parlour_jigsaw_save_index"
        const val SAVE_PREFIX = "parlour_jigsaw_save_"
        const val CUSTOM_INDEX = "parlour_jigsaw_custom_index"
    }

    private val _settings = MutableStateFlow(loadInitial())
    override val settingsFlow: Flow<ParlorSettings> = _settings.asStateFlow()

    private val customListMemory = mutableListOf<CustomPuzzle>()

    init {
        customListMemory.addAll(readCustomIndexFromStorage())
    }

    private fun readString(key: String): String? =
        runCatching { window.localStorage.getItem(key) }.getOrNull()

    private fun writeString(key: String, value: String) {
        runCatching { window.localStorage.setItem(key, value) }
    }

    private fun removeKey(key: String) {
        runCatching { window.localStorage.removeItem(key) }
    }

    private fun loadInitial(): ParlorSettings {
        val completedIds = readString(Keys.COMPLETED_ARTWORK_IDS)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

        return ParlorSettings(
            tableFinishId = readString(Keys.TABLE_FINISH) ?: "emerald",
            selectedMentorId = MentorId.fromId(readString(Keys.SELECTED_MENTOR) ?: MentorId.DUCHESS.id),
            defaultPuzzleSize = PuzzleSize.fromId(readString(Keys.DEFAULT_PUZZLE_SIZE) ?: PuzzleSize.PIECES_25.id),
            rotationEnabled = readString(Keys.ROTATION_ENABLED)?.toBooleanStrictOrNull() ?: true,
            hapticsEnabled = readString(Keys.HAPTICS)?.toBooleanStrictOrNull() ?: true,
            sfxEnabled = readString(Keys.SFX_ENABLED)?.toBooleanStrictOrNull() ?: true,
            musicEnabled = readString(Keys.MUSIC_ENABLED)?.toBooleanStrictOrNull() ?: true,
            musicVolume = readString(Keys.MUSIC_VOLUME)?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.45f,
            showMentorBanner = readString(Keys.SHOW_MENTOR_BANNER)?.toBooleanStrictOrNull() ?: true,
            expertModeEnabled = readString(Keys.EXPERT_MODE)?.toBooleanStrictOrNull() ?: false,
            completedPuzzlesCount = readString(Keys.COMPLETED_PUZZLES_COUNT)?.toIntOrNull() ?: 0,
            totalPiecesPlaced = readString(Keys.TOTAL_PIECES_PLACED)?.toIntOrNull() ?: 0,
            fastestSolveSeconds = readString(Keys.FASTEST_SOLVE_SECONDS)?.toIntOrNull() ?: 0,
            completedArtworkIds = completedIds
        )
    }

    override suspend fun setTableFinish(finishId: String) {
        writeString(Keys.TABLE_FINISH, finishId)
        _settings.update { it.copy(tableFinishId = finishId) }
    }

    override suspend fun setSelectedMentor(mentor: MentorId) {
        writeString(Keys.SELECTED_MENTOR, mentor.id)
        _settings.update { it.copy(selectedMentorId = mentor) }
    }

    override suspend fun setDefaultPuzzleSize(size: PuzzleSize) {
        writeString(Keys.DEFAULT_PUZZLE_SIZE, size.id)
        _settings.update { it.copy(defaultPuzzleSize = size) }
    }

    override suspend fun setRotationEnabled(enabled: Boolean) {
        writeString(Keys.ROTATION_ENABLED, enabled.toString())
        _settings.update { it.copy(rotationEnabled = enabled) }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        writeString(Keys.HAPTICS, enabled.toString())
        _settings.update { it.copy(hapticsEnabled = enabled) }
    }

    override suspend fun setSfxEnabled(enabled: Boolean) {
        writeString(Keys.SFX_ENABLED, enabled.toString())
        _settings.update { it.copy(sfxEnabled = enabled) }
    }

    override suspend fun setMusicEnabled(enabled: Boolean) {
        writeString(Keys.MUSIC_ENABLED, enabled.toString())
        _settings.update { it.copy(musicEnabled = enabled) }
    }

    override suspend fun setMusicVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        writeString(Keys.MUSIC_VOLUME, clamped.toString())
        _settings.update { it.copy(musicVolume = clamped) }
    }

    override suspend fun setShowMentorBanner(enabled: Boolean) {
        writeString(Keys.SHOW_MENTOR_BANNER, enabled.toString())
        _settings.update { it.copy(showMentorBanner = enabled) }
    }

    override suspend fun setExpertModeEnabled(enabled: Boolean) {
        writeString(Keys.EXPERT_MODE, enabled.toString())
        _settings.update { it.copy(expertModeEnabled = enabled) }
    }

    override suspend fun recordPiecePlaced(count: Int) {
        _settings.update { cur ->
            val next = cur.totalPiecesPlaced + count
            writeString(Keys.TOTAL_PIECES_PLACED, next.toString())
            cur.copy(totalPiecesPlaced = next)
        }
    }

    override suspend fun recordPuzzleCompleted(artworkId: String, elapsedSeconds: Int) {
        _settings.update { cur ->
            val nextCount = cur.completedPuzzlesCount + 1
            val nextFastest = if (elapsedSeconds > 0 && (cur.fastestSolveSeconds == 0 || elapsedSeconds < cur.fastestSolveSeconds)) {
                elapsedSeconds
            } else {
                cur.fastestSolveSeconds
            }
            val nextIds = cur.completedArtworkIds + artworkId
            writeString(Keys.COMPLETED_PUZZLES_COUNT, nextCount.toString())
            writeString(Keys.FASTEST_SOLVE_SECONDS, nextFastest.toString())
            writeString(Keys.COMPLETED_ARTWORK_IDS, nextIds.joinToString(","))
            cur.copy(
                completedPuzzlesCount = nextCount,
                fastestSolveSeconds = nextFastest,
                completedArtworkIds = nextIds
            )
        }
    }

    private fun readCustomIndexFromStorage(): List<CustomPuzzle> {
        val raw = readString(Keys.CUSTOM_INDEX).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size < 4) return@mapNotNull null
            val id = parts[0]
            val ref = parts[1]
            val added = parts[2].toLongOrNull() ?: 0L
            val title = parts.drop(3).joinToString("|")
            if (!WebCustomPhotoStore.exists(ref)) return@mapNotNull null
            CustomPuzzle(id = id, title = title, filePath = ref, addedAtMillis = added)
        }.sortedByDescending { it.addedAtMillis }
    }

    private fun persistCustomIndex() {
        val encoded = customListMemory.joinToString("\n") { p ->
            val safeTitle = p.title.replace("\n", " ").replace("\r", "")
            "${p.id}|${p.filePath}|${p.addedAtMillis}|$safeTitle"
        }
        writeString(Keys.CUSTOM_INDEX, encoded)
    }

    override suspend fun loadCustomPuzzles(): List<CustomPuzzle> =
        customListMemory.filter { WebCustomPhotoStore.exists(it.filePath) }.sortedByDescending { it.addedAtMillis }

    override suspend fun importCustomPhoto(picked: PickedPhoto): CustomPuzzle? {
        val bytes = picked.jpegBytes ?: return null
        if (bytes.isEmpty()) return null
        val now = currentTimeMillis()
        val id = "custom_$now"
        val ref = WebCustomPhotoStore.put(id, bytes)
        val num = customListMemory.size + 1
        val title = picked.suggestedTitle?.take(36)?.ifBlank { null } ?: "Custom Photo #$num"
        val puzzle = CustomPuzzle(
            id = id,
            title = title,
            filePath = ref,
            addedAtMillis = now
        )
        customListMemory.add(0, puzzle)
        persistCustomIndex()
        return puzzle
    }

    override suspend fun deleteCustomPhoto(puzzle: CustomPuzzle) {
        customListMemory.removeAll { it.id == puzzle.id }
        WebCustomPhotoStore.delete(puzzle.filePath)
        persistCustomIndex()
        deleteSavedPuzzlesForArtwork(puzzle.id)
    }

    override suspend fun customArtworkExists(storageRef: String): Boolean =
        WebCustomPhotoStore.exists(storageRef)

    private fun readSaveIds(): MutableList<String> {
        val raw = readString(Keys.SAVE_INDEX).orEmpty()
        if (raw.isBlank()) return mutableListOf()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
    }

    private fun writeSaveIds(ids: List<String>) {
        writeString(Keys.SAVE_INDEX, ids.distinct().joinToString(","))
    }

    override suspend fun savePuzzleSession(
        saveId: String,
        artwork: PuzzleArtwork,
        state: JigsawPuzzleState,
        savedAtMillis: Long
    ): SavedPuzzleSummary {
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
        writeString(Keys.SAVE_PREFIX + saveId, encoded)
        val ids = readSaveIds()
        if (!ids.contains(saveId)) {
            ids.add(saveId)
            writeSaveIds(ids)
        }
        return SavedPuzzleSummary(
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

    override suspend fun loadSavedPuzzleSummaries(): List<SavedPuzzleSummary> {
        val ids = readSaveIds()
        val keptIds = mutableListOf<String>()
        val summaries = mutableListOf<SavedPuzzleSummary>()
        for (id in ids) {
            val raw = readString(Keys.SAVE_PREFIX + id) ?: continue
            val summary = JigsawSaveCodec.decodeSummary(raw) ?: continue
            if (summary.isCustomArtwork) {
                val ref = summary.customFilePath
                if (ref.isNullOrBlank() || !WebCustomPhotoStore.exists(ref)) {
                    removeKey(Keys.SAVE_PREFIX + id)
                    continue
                }
            }
            if (summary.lockedCount >= summary.totalPieces && summary.totalPieces > 0) {
                removeKey(Keys.SAVE_PREFIX + id)
                continue
            }
            keptIds.add(id)
            summaries.add(summary)
        }
        if (keptIds.size != ids.size) {
            writeSaveIds(keptIds)
        }
        return summaries.sortedByDescending { it.savedAtMillis }
    }

    override suspend fun loadSavedPuzzle(saveId: String): SavedPuzzleSnapshot? {
        val raw = readString(Keys.SAVE_PREFIX + saveId) ?: return null
        return JigsawSaveCodec.decodeSnapshot(raw)
    }

    override suspend fun deleteSavedPuzzle(saveId: String) {
        removeKey(Keys.SAVE_PREFIX + saveId)
        val ids = readSaveIds()
        if (ids.remove(saveId)) {
            writeSaveIds(ids)
        }
    }

    override suspend fun deleteSavedPuzzlesForArtwork(artworkId: String) {
        val ids = readSaveIds()
        val remaining = mutableListOf<String>()
        for (id in ids) {
            val raw = readString(Keys.SAVE_PREFIX + id)
            val summary = raw?.let { JigsawSaveCodec.decodeSummary(it) }
            if (summary?.artworkId == artworkId) {
                removeKey(Keys.SAVE_PREFIX + id)
            } else if (raw != null) {
                remaining.add(id)
            }
        }
        writeSaveIds(remaining)
    }
}
