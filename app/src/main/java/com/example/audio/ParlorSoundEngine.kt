package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import androidx.annotation.RawRes
import com.example.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*

enum class ParlorSfx {
    WOOD_PLACE,
    DISC_FLIP,
    DISC_DROP,
    STONE_SOW,
    DICE_ROLL,
    CAPTURE,
    CROWN_OR_BONUS,
    HINT_CHIME,
    UNDO_TAP,
    VICTORY_FANFARE,
    DEFEAT_CADENCE,
    DRAW_CADENCE,
    PIECE_PICKUP,
    PIECE_TAP,
    PIECE_SNAP,
    PIECE_BRUSH
}

enum class ParlorMusicScene {
    MAIN_MENU,
    GAMEPLAY
}

enum class ParlorMusicTrack(
    val id: String,
    val displayName: String,
    val subtitle: String,
    @RawRes val rawResId: Int,
    val isMenuOnly: Boolean = false
) {
    GRAND_OVERTURE(
        id = "overture",
        displayName = "Grand Parlour Overture",
        subtitle = "Welcoming chamber theme for the Parlour Hall",
        rawResId = R.raw.music_menu_grand_overture,
        isMenuOnly = true
    ),
    EVENING_WALTZ(
        id = "waltz",
        displayName = "Evening Waltz",
        subtitle = "Warm felt-piano chamber 3/4",
        rawResId = R.raw.music_game_01_evening_waltz
    ),
    FIRESIDE_PARLOR(
        id = "parlor",
        displayName = "Fireside Ragtime",
        subtitle = "Breezy vintage Hoyle parlour stride",
        rawResId = R.raw.music_game_02_fireside_ragtime
    ),
    VELVET_NOCTURNE(
        id = "nocturne",
        displayName = "Velvet Nocturne",
        subtitle = "Mellow late-night Rhodes jazz lounge",
        rawResId = R.raw.music_game_03_velvet_nocturne
    ),
    EMERALD_BOSSA(
        id = "bossa",
        displayName = "Emerald Bossa",
        subtitle = "Sunlit nylon-guitar & vibraphone groove",
        rawResId = R.raw.music_game_04_emerald_bossa
    ),
    CANDLELIGHT_MINUET(
        id = "minuet",
        displayName = "Candlelight Minuet",
        subtitle = "Delicate 3/4 baroque parlour minuet",
        rawResId = R.raw.music_game_05_candlelight_minuet
    ),
    BRASS_LAMP_SWING(
        id = "swing",
        displayName = "Brass Lamp Swing",
        subtitle = "Upbeat vintage club vibraphone swing",
        rawResId = R.raw.music_game_06_brass_lamp_swing
    );

    companion object {
        val gameplayTracks: List<ParlorMusicTrack> = entries.filterNot { it.isMenuOnly }

        fun fromId(id: String): ParlorMusicTrack =
            gameplayTracks.find { it.id == id } ?: EVENING_WALTZ
    }
}

/**
 * Audio engine for Parlour - Jigsaw:
 * - Plays the dedicated non-randomized Grand Parlour Overture on the Main Menu.
 * - Plays a 6-track randomized shuffle-bag soundtrack (or a user-pinned track) during gameplay
 *   from bundled stereo OGG Vorbis assets in res/raw/.
 * - Synthesizes tabletop SFX (piece pickups, snaps, chimes, fanfares) via AudioTrack.
 */
class ParlorSoundEngine(context: Context) {
    private val appContext = context.applicationContext
    private val sampleRate = 22050
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Sound effects sleep while they play, so they run on the IO pool instead of the small
    // Default pool that hint calculations use. At most a few play at once so rapid taps can't
    // exhaust the system's AudioTrack slots.
    private val sfxSlots = kotlinx.coroutines.sync.Semaphore(6)

    // MediaPlayer.prepare() reads from disk; keep it off the main thread, one job at a time and in order.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val musicDispatcher = Dispatchers.IO.limitedParallelism(1)

    private fun music(block: () -> Unit) {
        engineScope.launch(musicDispatcher) { block() }
    }

    @Volatile
    private var sfxEnabled: Boolean = true
    @Volatile
    private var musicEnabled: Boolean = true
    @Volatile
    private var musicVolume: Float = 0.45f
    @Volatile
    private var shuffleEnabled: Boolean = true
    @Volatile
    private var pinnedGameplayTrack: ParlorMusicTrack = ParlorMusicTrack.EVENING_WALTZ
    @Volatile
    private var currentScene: ParlorMusicScene = ParlorMusicScene.MAIN_MENU
    @Volatile
    private var appInForeground: Boolean = true

    private val _nowPlayingTrack = MutableStateFlow(ParlorMusicTrack.GRAND_OVERTURE)
    val nowPlayingTrack: StateFlow<ParlorMusicTrack> = _nowPlayingTrack.asStateFlow()

    private val shuffleQueue = ArrayDeque<ParlorMusicTrack>()
    private var lastGameplayTrack: ParlorMusicTrack? = null
    private var activeTrack: ParlorMusicTrack? = null
    private var mediaPlayer: MediaPlayer? = null
    private val sfxCache = HashMap<ParlorSfx, ShortArray>()
    private val lock = Any()

    init {
        engineScope.launch {
            ParlorSfx.entries.forEach { sfx ->
                synchronized(sfxCache) {
                    if (!sfxCache.containsKey(sfx)) {
                        sfxCache[sfx] = synthesizeSfx(sfx)
                    }
                }
            }
        }
    }

    fun updateSettings(
        sfxEnabled: Boolean,
        musicEnabled: Boolean,
        shuffleEnabled: Boolean,
        pinnedTrack: ParlorMusicTrack,
        volume: Float
    ) {
        val safePinned = if (pinnedTrack.isMenuOnly) ParlorMusicTrack.EVENING_WALTZ else pinnedTrack
        val musicToggled = this.musicEnabled != musicEnabled
        val shuffleChanged = this.shuffleEnabled != shuffleEnabled
        val pinnedChanged = this.pinnedGameplayTrack != safePinned

        this.sfxEnabled = sfxEnabled
        this.musicEnabled = musicEnabled
        this.shuffleEnabled = shuffleEnabled
        this.pinnedGameplayTrack = safePinned
        this.musicVolume = volume.coerceIn(0f, 1f)

        music { applySettingsChange(musicToggled, shuffleChanged, pinnedChanged) }
    }

    private fun applySettingsChange(musicToggled: Boolean, shuffleChanged: Boolean, pinnedChanged: Boolean) {
        synchronized(lock) {
            runCatching { mediaPlayer?.setVolume(this.musicVolume, this.musicVolume) }
        }

        if (!musicEnabled || !appInForeground) {
            stopMusicInternal()
            return
        }

        val needsTrackSwitch = when (currentScene) {
            ParlorMusicScene.MAIN_MENU -> musicToggled || mediaPlayer == null || activeTrack != ParlorMusicTrack.GRAND_OVERTURE
            ParlorMusicScene.GAMEPLAY -> {
                musicToggled ||
                    mediaPlayer == null ||
                    (shuffleChanged && !shuffleEnabled) ||
                    (!shuffleEnabled && pinnedChanged) ||
                    (shuffleChanged && shuffleEnabled && activeTrack == null)
            }
        }

        if (needsTrackSwitch) {
            startMusicForCurrentScene(forceNextShuffle = false)
        } else if (currentScene == ParlorMusicScene.GAMEPLAY && shuffleChanged) {
            // Toggling shuffle back on while already playing a gameplay song: keep playing smoothly
            // and let completion advance into the randomized queue instead of cutting off mid-phrase.
            synchronized(lock) {
                runCatching { mediaPlayer?.isLooping = !shuffleEnabled }
            }
        }
    }

    fun setScene(scene: ParlorMusicScene, pickFreshGameplayTrack: Boolean = false) {
        val sceneChanged = currentScene != scene
        currentScene = scene
        if (!musicEnabled || !appInForeground) return

        if (sceneChanged || (scene == ParlorMusicScene.GAMEPLAY && pickFreshGameplayTrack && shuffleEnabled)) {
            music { startMusicForCurrentScene(forceNextShuffle = true) }
        }
    }

    fun skipToNextGameplayTrack() {
        if (currentScene != ParlorMusicScene.GAMEPLAY || !musicEnabled || !appInForeground) return
        music { startMusicForCurrentScene(forceNextShuffle = true) }
    }

    fun onForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
        music {
            // Read the latest state: a later pause/resume may already have arrived
            val foreground = appInForeground
            if (foreground && musicEnabled) {
                // Pick up where the song left off if it's still the right one for this screen
                val resumed = synchronized(lock) {
                    val mp = mediaPlayer
                    val wanted = when (currentScene) {
                        ParlorMusicScene.MAIN_MENU -> activeTrack == ParlorMusicTrack.GRAND_OVERTURE
                        ParlorMusicScene.GAMEPLAY -> activeTrack != null && activeTrack != ParlorMusicTrack.GRAND_OVERTURE &&
                            (shuffleEnabled || activeTrack == pinnedGameplayTrack)
                    }
                    if (mp != null && wanted) {
                        runCatching { mp.setVolume(musicVolume, musicVolume); mp.start() }.isSuccess
                    } else false
                }
                if (!resumed) startMusicForCurrentScene(forceNextShuffle = false)
            } else if (!foreground) {
                synchronized(lock) {
                    runCatching { mediaPlayer?.takeIf { it.isPlaying }?.pause() }
                }
            } else {
                stopMusicInternal()
            }
        }
    }

    fun playSfx(sfx: ParlorSfx) {
        if (!sfxEnabled) return
        engineScope.launch(Dispatchers.IO) {
            // Drop the sound rather than queue it late if too many are already playing
            if (!sfxSlots.tryAcquire()) return@launch
            try {
                val pcm = synchronized(sfxCache) {
                    sfxCache.getOrPut(sfx) { synthesizeSfx(sfx) }
                }
                playOneShotPcm(pcm, volume = 0.82f)
            } finally {
                sfxSlots.release()
            }
        }
    }

    fun release() {
        engineScope.cancel()
        stopMusicInternal()
    }

    private fun nextShuffledGameplayTrack(): ParlorMusicTrack {
        synchronized(lock) {
            if (shuffleQueue.isEmpty()) {
                val bag = ParlorMusicTrack.gameplayTracks.shuffled().toMutableList()
                // Never repeat the immediately preceding track across bag boundaries
                if (bag.size > 1 && bag.first() == lastGameplayTrack) {
                    val first = bag.removeAt(0)
                    bag.add(first)
                }
                shuffleQueue.addAll(bag)
            }
            val next = shuffleQueue.removeFirst()
            lastGameplayTrack = next
            return next
        }
    }

    private fun startMusicForCurrentScene(forceNextShuffle: Boolean) {
        val targetTrack: ParlorMusicTrack
        val shouldLoop: Boolean

        when (currentScene) {
            ParlorMusicScene.MAIN_MENU -> {
                targetTrack = ParlorMusicTrack.GRAND_OVERTURE
                shouldLoop = true
            }
            ParlorMusicScene.GAMEPLAY -> {
                if (shuffleEnabled) {
                    val current = activeTrack
                    targetTrack = if (!forceNextShuffle && current != null && !current.isMenuOnly) {
                        current
                    } else {
                        nextShuffledGameplayTrack()
                    }
                    shouldLoop = false
                } else {
                    targetTrack = pinnedGameplayTrack
                    shouldLoop = true
                }
            }
        }

        playTrackInternal(targetTrack, loop = shouldLoop)
    }

    private fun playTrackInternal(track: ParlorMusicTrack, loop: Boolean) {
        synchronized(lock) {
            releasePlayerLocked()
            if (!musicEnabled || !appInForeground) return

            val player = MediaPlayer()
            val prepared = runCatching {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                appContext.resources.openRawResourceFd(track.rawResId).use { afd ->
                    player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                player.isLooping = loop
                player.setVolume(musicVolume, musicVolume)
                player.setOnCompletionListener { completed ->
                    val shouldAdvance = synchronized(lock) {
                        mediaPlayer === completed &&
                            musicEnabled &&
                            appInForeground &&
                            currentScene == ParlorMusicScene.GAMEPLAY &&
                            shuffleEnabled
                    }
                    if (shouldAdvance) {
                        music { startMusicForCurrentScene(forceNextShuffle = true) }
                    }
                }
                player.prepare()
                player.start()
                true
            }.getOrDefault(false)

            if (prepared) {
                mediaPlayer = player
                activeTrack = track
                _nowPlayingTrack.value = track
            } else {
                runCatching { player.release() }
            }
        }
    }

    private fun stopMusicInternal() {
        synchronized(lock) {
            releasePlayerLocked()
        }
    }

    private fun releasePlayerLocked() {
        mediaPlayer?.let { mp ->
            runCatching { mp.setOnCompletionListener(null) }
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }

    private fun playOneShotPcm(pcm: ShortArray, volume: Float) {
        val byteSize = (pcm.size * 2).coerceAtLeast(
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        )
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (_: Throwable) {
            return
        }

        try {
            track.write(pcm, 0, pcm.size)
            track.setVolume(volume)
            track.play()
            val durationMs = ((pcm.size.toLong() * 1000L) / sampleRate) + 45L
            Thread.sleep(durationMs)
        } catch (_: Throwable) {
        } finally {
            try {
                track.stop()
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    // --- PROCEDURAL CARD-TABLE SOUND EFFECTS ---

    private fun synthesizeSfx(sfx: ParlorSfx): ShortArray = when (sfx) {
        ParlorSfx.WOOD_PLACE -> renderBuffer(0.095f) { buf ->
            addWoodKnock(buf, startSec = 0f, baseFreq = 250f, amp = 0.72f, decay = 38f)
            addWoodKnock(buf, startSec = 0.004f, baseFreq = 610f, amp = 0.34f, decay = 68f)
        }
        ParlorSfx.DISC_FLIP -> renderBuffer(0.14f) { buf ->
            addWoodKnock(buf, startSec = 0f, baseFreq = 390f, amp = 0.45f, decay = 55f)
            addFeltNote(buf, startSec = 0.025f, freq = 523.25f, duration = 0.09f, amp = 0.28f)
            addFeltNote(buf, startSec = 0.055f, freq = 659.25f, duration = 0.08f, amp = 0.24f)
        }
        ParlorSfx.DISC_DROP -> renderBuffer(0.24f) { buf ->
            // Weighted disc bouncing twice inside wooden slot
            addWoodKnock(buf, startSec = 0f, baseFreq = 210f, amp = 0.75f, decay = 36f)
            addWoodKnock(buf, startSec = 0.075f, baseFreq = 265f, amp = 0.46f, decay = 48f)
            addWoodKnock(buf, startSec = 0.135f, baseFreq = 320f, amp = 0.22f, decay = 62f)
        }
        ParlorSfx.STONE_SOW -> renderBuffer(0.22f) { buf ->
            // Three rapid polished glass/stone clinks
            addGlassClink(buf, startSec = 0f, freq = 1480f, amp = 0.38f)
            addGlassClink(buf, startSec = 0.055f, freq = 1660f, amp = 0.32f)
            addGlassClink(buf, startSec = 0.11f, freq = 1880f, amp = 0.28f)
        }
        ParlorSfx.DICE_ROLL -> renderBuffer(0.36f) { buf ->
            // Five ivory dice tumbling & settling on baize-lined mahogany tray
            addWoodKnock(buf, startSec = 0.00f, baseFreq = 420f, amp = 0.48f, decay = 55f)
            addWoodKnock(buf, startSec = 0.038f, baseFreq = 560f, amp = 0.42f, decay = 62f)
            addWoodKnock(buf, startSec = 0.082f, baseFreq = 350f, amp = 0.52f, decay = 48f)
            addWoodKnock(buf, startSec = 0.130f, baseFreq = 490f, amp = 0.40f, decay = 56f)
            addWoodKnock(buf, startSec = 0.185f, baseFreq = 390f, amp = 0.32f, decay = 60f)
            addWoodKnock(buf, startSec = 0.245f, baseFreq = 460f, amp = 0.22f, decay = 70f)
        }
        ParlorSfx.CAPTURE -> renderBuffer(0.18f) { buf ->
            addWoodKnock(buf, startSec = 0f, baseFreq = 190f, amp = 0.75f, decay = 34f)
            addWoodKnock(buf, startSec = 0.045f, baseFreq = 330f, amp = 0.55f, decay = 42f)
            addFeltNote(buf, startSec = 0.05f, freq = 440f, duration = 0.11f, amp = 0.22f)
        }
        ParlorSfx.CROWN_OR_BONUS -> renderBuffer(0.46f) { buf ->
            addFeltNote(buf, 0.00f, 523.25f, 0.22f, 0.34f) // C5
            addFeltNote(buf, 0.08f, 659.25f, 0.24f, 0.36f) // E5
            addFeltNote(buf, 0.16f, 783.99f, 0.28f, 0.38f) // G5
            addFeltNote(buf, 0.24f, 1046.50f, 0.22f, 0.34f) // C6
        }
        ParlorSfx.HINT_CHIME -> renderBuffer(0.32f) { buf ->
            addGlassClink(buf, 0.00f, 987.77f, 0.28f) // B5
            addFeltNote(buf, 0.06f, 1318.51f, 0.24f, 0.26f) // E6
        }
        ParlorSfx.UNDO_TAP -> renderBuffer(0.14f) { buf ->
            addWoodKnock(buf, 0.00f, 340f, 0.42f, 50f)
            addWoodKnock(buf, 0.05f, 220f, 0.36f, 45f)
        }
        ParlorSfx.VICTORY_FANFARE -> renderBuffer(1.05f) { buf ->
            // Warm triumphant parlor brass/harp cadence: F4 -> A4 -> C5 -> F5 chord
            addFeltNote(buf, 0.00f, 349.23f, 0.24f, 0.34f)
            addFeltNote(buf, 0.12f, 440.00f, 0.24f, 0.36f)
            addFeltNote(buf, 0.24f, 523.25f, 0.28f, 0.38f)
            addFeltNote(buf, 0.36f, 698.46f, 0.64f, 0.42f)
            addFeltNote(buf, 0.36f, 523.25f, 0.64f, 0.26f)
            addFeltNote(buf, 0.36f, 440.00f, 0.64f, 0.22f)
            addFeltNote(buf, 0.36f, 174.61f, 0.64f, 0.26f)
        }
        ParlorSfx.DEFEAT_CADENCE -> renderBuffer(0.85f) { buf ->
            // Gentle descending parlor minor cadence
            addFeltNote(buf, 0.00f, 440.00f, 0.26f, 0.30f)
            addFeltNote(buf, 0.18f, 392.00f, 0.26f, 0.28f)
            addFeltNote(buf, 0.36f, 349.23f, 0.46f, 0.32f)
            addFeltNote(buf, 0.36f, 293.66f, 0.46f, 0.24f)
            addFeltNote(buf, 0.36f, 220.00f, 0.46f, 0.22f)
        }
        ParlorSfx.DRAW_CADENCE -> renderBuffer(0.55f) { buf ->
            addFeltNote(buf, 0.00f, 392.00f, 0.26f, 0.30f)
            addFeltNote(buf, 0.16f, 440.00f, 0.36f, 0.30f)
            addFeltNote(buf, 0.16f, 329.63f, 0.36f, 0.22f)
        }
        ParlorSfx.PIECE_PICKUP -> renderBufferNormalized(0.06f, peak = 0.30f) { buf ->
            // Cardboard lift: a dry little scuff as the piece comes off the table
            addFilteredNoise(buf, startSec = 0f, dur = 0.03f, amp = 1f, type = FilterType.BAND_PASS,
                freq = 2300f, q = 1.1f, attack = 0.002f, decay = 110f, seed = 11)
        }
        ParlorSfx.PIECE_TAP -> renderBuffer(0.055f) { buf ->
            // Delicate, clean tabletop tap for rotating or setting a loose piece on baize felt
            addCrispTap(buf, startSec = 0.0f, freq = 940f, amp = 0.34f, decay = 115f)
            addCrispTap(buf, startSec = 0.004f, freq = 1860f, amp = 0.18f, decay = 160f)
        }
        ParlorSfx.PIECE_SNAP -> renderBufferNormalized(0.12f, peak = 0.55f) { buf ->
            // Cardboard snap: two quick clicks and a small thud as the piece presses into place
            addFilteredNoise(buf, startSec = 0f, dur = 0.006f, amp = 1f, type = FilterType.BAND_PASS,
                freq = 2600f, q = 1.6f, attack = 0.0005f, decay = 300f, seed = 51)
            addFilteredNoise(buf, startSec = 0.018f, dur = 0.008f, amp = 1.3f, type = FilterType.BAND_PASS,
                freq = 1700f, q = 1.4f, attack = 0.0005f, decay = 260f, seed = 52)
            addThump(buf, startSec = 0.018f, freq = 150f, amp = 0.5f, decay = 60f)
        }
        ParlorSfx.PIECE_BRUSH -> renderBuffer(0.075f) { buf ->
            // Soft feathery double-tick when sliding a piece back into the velvet tray
            addCrispTap(buf, startSec = 0.0f, freq = 1080f, amp = 0.22f, decay = 130f)
            addCrispTap(buf, startSec = 0.026f, freq = 860f, amp = 0.18f, decay = 130f)
        }
    }

    // --- PROCEDURAL PARLOR BACKGROUND MUSIC LOOPS ---

    private fun renderBuffer(durationSec: Float, block: (FloatArray) -> Unit): ShortArray {
        val buf = FloatArray((durationSec * sampleRate).toInt().coerceAtLeast(1))
        block(buf)
        return floatToPcm16(buf)
    }

    private fun addWoodKnock(buf: FloatArray, startSec: Float, baseFreq: Float, amp: Float, decay: Float) {
        val start = (startSec * sampleRate).toInt()
        val len = (0.11f * sampleRate).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / sampleRate
            val env = exp(-t * decay) * minOf(1f, t * 900f)
            // Pitch drops slightly like a struck wooden piece
            val freq = baseFreq * (1f + 0.35f * exp(-t * 95f))
            val body = sin(2.0 * PI * freq * t) + 0.38 * sin(2.0 * PI * freq * 2.42 * t)
            buf[idx] += (body * env * amp).toFloat()
        }
    }

    /** Like [renderBuffer], but scales the mix to [peak] first so effects sit at a consistent level. */
    private fun renderBufferNormalized(durationSec: Float, peak: Float, block: (FloatArray) -> Unit): ShortArray {
        val buf = FloatArray((durationSec * sampleRate).roundToInt().coerceAtLeast(1))
        block(buf)
        var max = 1e-6f
        for (v in buf) max = maxOf(max, abs(v))
        val gain = peak / max
        for (i in buf.indices) buf[i] *= gain
        return floatToPcm16(buf)
    }

    private enum class FilterType { BAND_PASS, LOW_PASS, HIGH_PASS }

    /** Enveloped white noise through an RBJ biquad; the filter rings for [tail] seconds after the burst. */
    private fun addFilteredNoise(
        buf: FloatArray, startSec: Float, dur: Float, amp: Float, type: FilterType,
        freq: Float, q: Float, attack: Float, decay: Float, seed: Int, tail: Float = 0.03f
    ) {
        val w = 2.0 * PI * freq / sampleRate
        val c = cos(w)
        val alpha = sin(w) / (2.0 * q)
        val (b0, b1, b2) = when (type) {
            FilterType.BAND_PASS -> Triple(alpha, 0.0, -alpha)
            FilterType.LOW_PASS -> Triple((1 - c) / 2, 1 - c, (1 - c) / 2)
            FilterType.HIGH_PASS -> Triple((1 + c) / 2, -(1 + c), (1 + c) / 2)
        }
        val a0 = 1 + alpha
        val nb0 = b0 / a0; val nb1 = b1 / a0; val nb2 = b2 / a0
        val a1 = -2 * c / a0; val a2 = (1 - alpha) / a0
        var state = if (seed == 0) 1 else seed
        val start = (startSec * sampleRate).roundToInt()
        val len = ((dur + tail) * sampleRate).roundToInt()
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            // xorshift32 white noise in [-1, 1]
            state = state xor (state shl 13)
            state = state xor (state ushr 17)
            state = state xor (state shl 5)
            val noise = (state.toUInt().toDouble() / 4294967295.0) * 2.0 - 1.0
            val x = if (t < dur) noise * minOf(1.0, t / attack) * exp(-t * decay) else 0.0
            val y = nb0 * x + nb1 * x1 + nb2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            val idx = start + i
            if (idx in buf.indices) buf[idx] += (y * amp).toFloat()
        }
    }

    /** Low body thud with a quick downward pitch bend. */
    private fun addThump(buf: FloatArray, startSec: Float, freq: Float, amp: Float, decay: Float) {
        val start = (startSec * sampleRate).roundToInt()
        val len = (0.09f * sampleRate).roundToInt()
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            phase += 2.0 * PI * freq * (1 + 0.6 * exp(-t * 140)) / sampleRate
            val idx = start + i
            if (idx in buf.indices) buf[idx] += (sin(phase) * minOf(1.0, t / 0.001) * exp(-t * decay) * amp).toFloat()
        }
    }

    private fun addCrispTap(buf: FloatArray, startSec: Float, freq: Float, amp: Float, decay: Float) {
        val start = (startSec * sampleRate).toInt()
        val len = (0.045f * sampleRate).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / sampleRate
            // Very fast crisp transient attack and tight exponential decay (light tap, zero low-end thud)
            val env = exp(-t * decay) * minOf(1f, t * 2400f)
            val tone = sin(2.0 * PI * freq * t) + 0.30 * sin(2.0 * PI * freq * 1.93 * t)
            buf[idx] += (tone * env * amp).toFloat()
        }
    }

    private fun addGlassClink(buf: FloatArray, startSec: Float, freq: Float, amp: Float) {
        val start = (startSec * sampleRate).toInt()
        val len = (0.10f * sampleRate).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / sampleRate
            val env = exp(-t * 42f) * minOf(1f, t * 1400f)
            val tone = sin(2.0 * PI * freq * t) + 0.45 * sin(2.0 * PI * freq * 2.71 * t)
            buf[idx] += (tone * env * amp).toFloat()
        }
    }

    private fun addFeltNote(buf: FloatArray, startSec: Float, freq: Float, duration: Float, amp: Float) {
        val start = (startSec * sampleRate).toInt()
        val len = ((duration + 0.08f) * sampleRate).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / sampleRate
            val attack = minOf(1f, t / 0.014f)
            val release = if (t > duration) maxOf(0f, 1f - (t - duration) / 0.08f) else 1f
            val decay = exp(-t * 2.8f)
            val env = attack * release * decay
            // Warm felt-piano harmonic blend (strong fundamental, gentle 2nd & 3rd partials)
            val wave = sin(2.0 * PI * freq * t) +
                0.24 * sin(2.0 * PI * freq * 2.0 * t) * exp(-t * 4.5) +
                0.08 * sin(2.0 * PI * freq * 3.0 * t) * exp(-t * 8.0)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

    private fun floatToPcm16(buf: FloatArray): ShortArray {
        val out = ShortArray(buf.size)
        for (i in buf.indices) {
            // Soft tanh limiter to guarantee zero harsh digital clipping
            val shaped = tanh(buf[i].toDouble()).toFloat()
            out[i] = (shaped * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

}
