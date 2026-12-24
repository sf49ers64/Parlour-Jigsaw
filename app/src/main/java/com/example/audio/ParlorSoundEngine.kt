package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import androidx.annotation.RawRes
import com.example.R
import kotlinx.coroutines.*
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
    SATIE_GYMNOPEDIE_1(
        id = "satie_gymnopedie_1",
        displayName = "Gymnopédie No. 1",
        subtitle = "Erik Satie — gentle solo parlour piano",
        rawResId = R.raw.music_classic_01_satie_gymnopedie_1
    ),
    DEBUSSY_CLAIR_DE_LUNE(
        id = "debussy_clair_de_lune",
        displayName = "Clair de Lune",
        subtitle = "Claude Debussy — Suite bergamasque",
        rawResId = R.raw.music_classic_02_debussy_clair_de_lune
    ),
    DEBUSSY_ARABESQUE_1(
        id = "debussy_arabesque_1",
        displayName = "Première Arabesque",
        subtitle = "Claude Debussy — flowing impressionist piano",
        rawResId = R.raw.music_classic_03_debussy_arabesque_1
    ),
    CHOPIN_RAINDROP_PRELUDE(
        id = "chopin_raindrop_prelude",
        displayName = "Raindrop Prelude, Op. 28 No. 15",
        subtitle = "Frédéric Chopin — lyrical solo piano",
        rawResId = R.raw.music_classic_04_chopin_raindrop_prelude
    ),
    BACH_PRELUDE_C_GUITAR(
        id = "bach_prelude_c_guitar",
        displayName = "Prelude in C Major, BWV 846",
        subtitle = "J. S. Bach — classical nylon guitar duo",
        rawResId = R.raw.music_classic_05_bach_prelude_c_guitar
    ),
    SCHUBERT_IMPROMPTU_GB(
        id = "schubert_impromptu_gb",
        displayName = "Impromptu in G-flat Major, D. 899 No. 3",
        subtitle = "Franz Schubert — serene rippling piano",
        rawResId = R.raw.music_classic_06_schubert_impromptu_gb
    ),
    BEETHOVEN_PATHETIQUE_ADAGIO(
        id = "beethoven_pathetique_adagio",
        displayName = "Pathétique Sonata: Adagio cantabile",
        subtitle = "Ludwig van Beethoven — Sonata No. 8, Mvt. II",
        rawResId = R.raw.music_classic_07_beethoven_pathetique_adagio
    ),
    BEETHOVEN_MOONLIGHT_ADAGIO(
        id = "beethoven_moonlight_adagio",
        displayName = "Moonlight Sonata: Adagio sostenuto",
        subtitle = "Ludwig van Beethoven — Sonata No. 14, Mvt. I",
        rawResId = R.raw.music_classic_08_beethoven_moonlight_adagio
    ),
    SCHUMANN_TRAUMEREI(
        id = "schumann_traumerei",
        displayName = "Träumerei, Op. 15 No. 7",
        subtitle = "Robert Schumann — Kinderszenen",
        rawResId = R.raw.music_classic_09_schumann_traumerei
    ),
    MENDELSSOHN_VENETIAN_BOAT(
        id = "mendelssohn_venetian_boat",
        displayName = "Venetian Boat Song, Op. 30 No. 6",
        subtitle = "Felix Mendelssohn — Songs Without Words",
        rawResId = R.raw.music_classic_10_mendelssohn_venetian_boat
    ),
    SATIE_GYMNOPEDIE_3(
        id = "satie_gymnopedie_3",
        displayName = "Gymnopédie No. 3",
        subtitle = "Erik Satie — meditative solo piano",
        rawResId = R.raw.music_classic_11_satie_gymnopedie_3
    ),
    BRAHMS_INTERMEZZO_118_2(
        id = "brahms_intermezzo_118_2",
        displayName = "Intermezzo in A Major, Op. 118 No. 2",
        subtitle = "Johannes Brahms — warm late-romantic piano",
        rawResId = R.raw.music_classic_12_brahms_intermezzo_118_2
    );

    companion object {
        val gameplayTracks: List<ParlorMusicTrack> = entries.filterNot { it.isMenuOnly }
    }
}

/**
 * Equal-power gain curves for smooth musical fades without abrupt volume jumps.
 */
internal object MusicFadeCurves {
    fun fadeOutGain(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        return cos(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
    }

    fun fadeInGain(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        return sin(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * Shuffle-bag queue for the gameplay soundtrack that plays every track once per cycle
 * and never repeats the immediately preceding track across bag boundaries.
 */
internal class GameplayShuffleBag(
    private val tracks: List<ParlorMusicTrack> = ParlorMusicTrack.gameplayTracks,
    private val shuffler: (List<ParlorMusicTrack>) -> List<ParlorMusicTrack> = { it.shuffled() }
) {
    private val queue = ArrayDeque<ParlorMusicTrack>()
    var lastTrack: ParlorMusicTrack? = null
        private set

    fun next(): ParlorMusicTrack {
        if (queue.isEmpty() || (queue.size == 1 && queue.first() == lastTrack)) {
            queue.clear()
            val bag = shuffler(tracks).toMutableList()
            // Never repeat the immediately preceding track across bag boundaries
            if (bag.size > 1 && bag.first() == lastTrack) {
                val first = bag.removeAt(0)
                bag.add(first)
            }
            queue.addAll(bag)
        }
        if (queue.size > 1 && queue.first() == lastTrack) {
            queue.addLast(queue.removeFirst())
        }
        val next = queue.removeFirst()
        lastTrack = next
        return next
    }
}

/**
 * Audio engine for Parlour - Jigsaw:
 * - Plays the dedicated Grand Parlour Overture on the Main Menu.
 * - Continuously randomizes across all 12 public-domain classical gameplay tracks from bundled
 *   stereo OGG Vorbis assets in res/raw/, smoothly fading out near the end of each piece and
 *   fading in the next.
 * - Synthesizes tabletop SFX (piece pickups, snaps, chimes, fanfares) via AudioTrack.
 */
class ParlorSoundEngine(context: Context) {
    companion object {
        private const val FADE_STEP_MS = 40L
        private const val TRACK_END_LEAD_MS = 2400L
        private const val TRACK_END_FADE_OUT_MS = 2100L
        private const val TRACK_BREATH_MS = 350L
        private const val TRACK_FADE_IN_MS = 1200L
        private const val SCENE_FADE_OUT_MS = 550L
        private const val SCENE_BREATH_MS = 120L
        private const val SCENE_FADE_IN_MS = 850L
        private const val RESUME_FADE_IN_MS = 450L
        private const val STOP_FADE_OUT_MS = 220L
    }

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

    @Volatile
    private var sfxEnabled: Boolean = true
    @Volatile
    private var musicEnabled: Boolean = true
    @Volatile
    private var musicVolume: Float = 0.45f
    @Volatile
    private var activeFadeGain: Float = 1f
    @Volatile
    private var currentScene: ParlorMusicScene = ParlorMusicScene.MAIN_MENU
    @Volatile
    private var appInForeground: Boolean = true

    private val shuffleBag = GameplayShuffleBag()
    private var activeTrack: ParlorMusicTrack? = null
    private var mediaPlayer: MediaPlayer? = null
    private var transitionJob: Job? = null
    private var endWatcherJob: Job? = null
    private var playbackGeneration: Long = 0L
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
        volume: Float
    ) {
        val musicToggled = this.musicEnabled != musicEnabled

        this.sfxEnabled = sfxEnabled
        this.musicEnabled = musicEnabled
        this.musicVolume = volume.coerceIn(0f, 1f)

        // Apply live volume immediately without interrupting any ongoing fade
        synchronized(lock) {
            val effective = this.musicVolume * activeFadeGain
            runCatching { mediaPlayer?.setVolume(effective, effective) }
        }

        if (!musicEnabled || !appInForeground) {
            val hasPlayer = synchronized(lock) { mediaPlayer != null }
            if (musicToggled || hasPlayer) {
                launchMusicControl { generation -> fadeOutAndStop(generation, STOP_FADE_OUT_MS) }
            }
            return
        }

        val needsTrackSwitch = synchronized(lock) {
            when (currentScene) {
                ParlorMusicScene.MAIN_MENU -> musicToggled || mediaPlayer == null || activeTrack != ParlorMusicTrack.GRAND_OVERTURE
                ParlorMusicScene.GAMEPLAY -> musicToggled || mediaPlayer == null
            }
        }

        if (needsTrackSwitch) {
            launchMusicControl { generation ->
                transitionToCurrentScene(
                    generation = generation,
                    forceNextShuffle = false,
                    fadeOutMs = if (musicToggled) 0L else SCENE_FADE_OUT_MS,
                    breathMs = 0L,
                    fadeInMs = RESUME_FADE_IN_MS
                )
            }
        }
    }

    fun setScene(scene: ParlorMusicScene, pickFreshGameplayTrack: Boolean = false) {
        val sceneChanged = currentScene != scene
        currentScene = scene
        if (!musicEnabled || !appInForeground) return

        if (sceneChanged || (scene == ParlorMusicScene.GAMEPLAY && pickFreshGameplayTrack)) {
            launchMusicControl { generation ->
                transitionToCurrentScene(
                    generation = generation,
                    forceNextShuffle = true,
                    fadeOutMs = SCENE_FADE_OUT_MS,
                    breathMs = SCENE_BREATH_MS,
                    fadeInMs = SCENE_FADE_IN_MS
                )
            }
        }
    }

    fun onForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
        launchMusicControl { generation ->
            // Read the latest state: a later pause/resume may already have arrived
            val foreground = appInForeground
            if (foreground && musicEnabled) {
                // Pick up where the song left off if it's still the right one for this screen
                val resumedPlayer = synchronized(lock) {
                    val mp = mediaPlayer
                    val wanted = when (currentScene) {
                        ParlorMusicScene.MAIN_MENU -> activeTrack == ParlorMusicTrack.GRAND_OVERTURE
                        ParlorMusicScene.GAMEPLAY -> activeTrack?.let { !it.isMenuOnly } == true
                    }
                    if (mp != null && wanted) {
                        activeFadeGain = 0f
                        if (runCatching { mp.setVolume(0f, 0f); mp.start() }.isSuccess) mp else null
                    } else null
                }
                if (resumedPlayer != null) {
                    if (currentScene == ParlorMusicScene.GAMEPLAY) {
                        startTrackEndWatcher(resumedPlayer, generation)
                    }
                    fadeInActivePlayer(resumedPlayer, generation, RESUME_FADE_IN_MS)
                } else {
                    transitionToCurrentScene(
                        generation = generation,
                        forceNextShuffle = false,
                        fadeOutMs = 0L,
                        breathMs = 0L,
                        fadeInMs = RESUME_FADE_IN_MS
                    )
                }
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
        synchronized(lock) {
            playbackGeneration++
            transitionJob?.cancel()
            endWatcherJob?.cancel()
        }
        engineScope.cancel()
        stopMusicInternal()
    }

    private fun launchMusicControl(block: suspend (generation: Long) -> Unit) {
        val generation: Long
        synchronized(lock) {
            playbackGeneration++
            generation = playbackGeneration
            transitionJob?.cancel()
            endWatcherJob?.cancel()
            transitionJob = engineScope.launch(musicDispatcher) {
                block(generation)
            }
        }
    }

    private fun isCurrentGeneration(generation: Long): Boolean = synchronized(lock) {
        generation == playbackGeneration
    }

    private fun nextShuffledGameplayTrack(): ParlorMusicTrack {
        synchronized(lock) {
            return shuffleBag.next()
        }
    }

    private suspend fun fadeOutAndStop(generation: Long, fadeOutMs: Long) {
        val outgoing = synchronized(lock) { mediaPlayer }
        if (outgoing != null && fadeOutMs > 0L) {
            fadeOutPlayer(outgoing, fadeOutMs, generation)
        }
        if (isCurrentGeneration(generation)) {
            stopMusicInternal()
        }
    }

    private suspend fun fadeOutPlayer(player: MediaPlayer, durationMs: Long, generation: Long? = null) {
        val isPlaying = runCatching { player.isPlaying }.getOrDefault(false)
        if (!isPlaying || durationMs <= 0L) return

        val startGain = activeFadeGain.coerceIn(0f, 1f)
        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            if (generation != null && !isCurrentGeneration(generation)) return
            val gain = startGain * MusicFadeCurves.fadeOutGain(step.toFloat() / steps.toFloat())
            val effective = musicVolume * gain
            val ok = synchronized(lock) {
                if (mediaPlayer !== player) return@synchronized false
                activeFadeGain = gain
                runCatching { player.setVolume(effective, effective) }.isSuccess
            }
            if (!ok) return
            delay(FADE_STEP_MS)
        }
    }

    private suspend fun fadeInActivePlayer(player: MediaPlayer, generation: Long, durationMs: Long) {
        if (durationMs <= 0L) {
            synchronized(lock) {
                if (mediaPlayer === player && generation == playbackGeneration) {
                    activeFadeGain = 1f
                    runCatching { player.setVolume(musicVolume, musicVolume) }
                }
            }
            return
        }

        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            if (!isCurrentGeneration(generation) || !musicEnabled || !appInForeground) return
            val gain = MusicFadeCurves.fadeInGain(step.toFloat() / steps.toFloat())
            val effective = musicVolume * gain
            val ok = synchronized(lock) {
                if (mediaPlayer !== player || generation != playbackGeneration) return@synchronized false
                activeFadeGain = gain
                runCatching { player.setVolume(effective, effective) }.isSuccess
            }
            if (!ok) return
            delay(FADE_STEP_MS)
        }
    }

    private fun startTrackEndWatcher(player: MediaPlayer, generation: Long) {
        synchronized(lock) {
            if (generation != playbackGeneration) return
            endWatcherJob?.cancel()
            endWatcherJob = engineScope.launch(Dispatchers.Default) {
                while (isActive && isCurrentGeneration(generation)) {
                    val remainingMs = synchronized(lock) {
                        if (mediaPlayer !== player ||
                            !musicEnabled ||
                            !appInForeground ||
                            currentScene != ParlorMusicScene.GAMEPLAY
                        ) {
                            return@launch
                        }
                        runCatching {
                            if (!player.isPlaying) Long.MAX_VALUE
                            else {
                                val duration = player.duration
                                if (duration <= TRACK_END_LEAD_MS + 1000L) Long.MAX_VALUE
                                else (duration - player.currentPosition).toLong()
                            }
                        }.getOrDefault(Long.MAX_VALUE)
                    }

                    if (remainingMs <= TRACK_END_LEAD_MS) {
                        val fadeOutMs = (remainingMs - 150L).coerceIn(300L, TRACK_END_FADE_OUT_MS)
                        launchMusicControl { nextGen ->
                            transitionToCurrentScene(
                                generation = nextGen,
                                forceNextShuffle = true,
                                fadeOutMs = fadeOutMs,
                                breathMs = TRACK_BREATH_MS,
                                fadeInMs = TRACK_FADE_IN_MS
                            )
                        }
                        return@launch
                    }

                    val sleepMs = if (remainingMs == Long.MAX_VALUE) {
                        500L
                    } else {
                        ((remainingMs - TRACK_END_LEAD_MS) / 2L).coerceIn(200L, 1800L)
                    }
                    delay(sleepMs)
                }
            }
        }
    }

    private suspend fun transitionToCurrentScene(
        generation: Long,
        forceNextShuffle: Boolean,
        fadeOutMs: Long,
        breathMs: Long,
        fadeInMs: Long
    ) {
        if (!isCurrentGeneration(generation)) return

        val outgoing = synchronized(lock) { mediaPlayer }
        if (outgoing != null && fadeOutMs > 0L) {
            fadeOutPlayer(outgoing, fadeOutMs, generation)
            if (!isCurrentGeneration(generation)) return
        }

        synchronized(lock) {
            if (generation != playbackGeneration) return
            releasePlayerLocked()
        }

        if (!musicEnabled || !appInForeground) return

        if (breathMs > 0L) {
            delay(breathMs)
            if (!isCurrentGeneration(generation) || !musicEnabled || !appInForeground) return
        }

        val targetTrack: ParlorMusicTrack
        val shouldLoop: Boolean

        when (currentScene) {
            ParlorMusicScene.MAIN_MENU -> {
                targetTrack = ParlorMusicTrack.GRAND_OVERTURE
                shouldLoop = true
            }
            ParlorMusicScene.GAMEPLAY -> {
                val current = synchronized(lock) { activeTrack }
                targetTrack = if (!forceNextShuffle && current != null && !current.isMenuOnly) {
                    current
                } else {
                    nextShuffledGameplayTrack()
                }
                shouldLoop = false
            }
        }

        val startedPlayer = playTrackInternal(
            track = targetTrack,
            loop = shouldLoop,
            startMuted = fadeInMs > 0L,
            generation = generation
        ) ?: return

        if (!shouldLoop && currentScene == ParlorMusicScene.GAMEPLAY) {
            startTrackEndWatcher(startedPlayer, generation)
        }

        if (fadeInMs > 0L) {
            fadeInActivePlayer(startedPlayer, generation, fadeInMs)
        }
    }

    private fun playTrackInternal(
        track: ParlorMusicTrack,
        loop: Boolean,
        startMuted: Boolean,
        generation: Long
    ): MediaPlayer? {
        synchronized(lock) {
            releasePlayerLocked()
            if (!musicEnabled || !appInForeground || generation != playbackGeneration) return null

            val player = MediaPlayer()
            val initialGain = if (startMuted) 0f else 1f
            val initialVol = musicVolume * initialGain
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
                player.setVolume(initialVol, initialVol)
                player.setOnCompletionListener { completed ->
                    val shouldAdvance = synchronized(lock) {
                        mediaPlayer === completed &&
                            musicEnabled &&
                            appInForeground &&
                            currentScene == ParlorMusicScene.GAMEPLAY
                    }
                    if (shouldAdvance) {
                        launchMusicControl { nextGen ->
                            transitionToCurrentScene(
                                generation = nextGen,
                                forceNextShuffle = true,
                                fadeOutMs = 0L,
                                breathMs = TRACK_BREATH_MS,
                                fadeInMs = TRACK_FADE_IN_MS
                            )
                        }
                    }
                }
                player.prepare()
                player.start()
                true
            }.getOrDefault(false)

            return if (prepared) {
                activeFadeGain = initialGain
                mediaPlayer = player
                activeTrack = track
                player
            } else {
                runCatching { player.release() }
                null
            }
        }
    }

    private fun stopMusicInternal() {
        synchronized(lock) {
            releasePlayerLocked()
            activeFadeGain = 1f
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
