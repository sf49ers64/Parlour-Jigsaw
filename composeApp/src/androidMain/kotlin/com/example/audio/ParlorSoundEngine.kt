package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import androidx.annotation.RawRes
import com.example.shared.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore

/**
 * Android implementation of [ParlorAudioEngine]:
 * - Plays the dedicated Grand Parlour Overture on the Main Menu.
 * - Continuously randomizes across all 12 public-domain solo-piano gameplay tracks from bundled
 *   stereo OGG Vorbis assets in res/raw/, smoothly fading out near the end of each piece and
 *   fading in the next.
 * - Synthesizes tabletop SFX (piece pickups, snaps, chimes, fanfares) via AudioTrack.
 */
class ParlorSoundEngine(context: Context) : ParlorAudioEngine {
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
    private val sampleRate = ParlorSfxSynthesizer.SAMPLE_RATE
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sfxSlots = Semaphore(6)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val musicDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile private var sfxEnabled: Boolean = true
    @Volatile private var musicEnabled: Boolean = true
    @Volatile private var musicVolume: Float = 0.45f
    @Volatile private var activeFadeGain: Float = 1f
    @Volatile private var currentScene: ParlorMusicScene = ParlorMusicScene.MAIN_MENU
    @Volatile private var appInForeground: Boolean = true

    private val _nowPlayingTrack = MutableStateFlow(ParlorMusicTrack.GRAND_OVERTURE)
    override val nowPlayingTrack: StateFlow<ParlorMusicTrack> = _nowPlayingTrack.asStateFlow()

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
                        sfxCache[sfx] = ParlorSfxSynthesizer.synthesizePcm16(sfx)
                    }
                }
            }
        }
    }

    @RawRes
    private fun rawResIdFor(track: ParlorMusicTrack): Int = when (track) {
        ParlorMusicTrack.GRAND_OVERTURE -> R.raw.music_menu_grand_overture
        ParlorMusicTrack.BACH_GOLDBERG_ARIA -> R.raw.music_piano_01_goldberg_aria
        ParlorMusicTrack.BACH_GOLDBERG_VAR13 -> R.raw.music_piano_02_goldberg_var13
        ParlorMusicTrack.BACH_PRELUDE_C -> R.raw.music_piano_03_bach_prelude_c
        ParlorMusicTrack.BACH_PRELUDE_E_FLAT_MINOR -> R.raw.music_piano_04_bach_prelude_eflat_minor
        ParlorMusicTrack.BACH_PRELUDE_B_FLAT_MINOR -> R.raw.music_piano_05_bach_prelude_bflat_minor
        ParlorMusicTrack.BACH_PRELUDE_B_MINOR -> R.raw.music_piano_06_bach_prelude_b_minor
        ParlorMusicTrack.BACH_PRELUDE_C_SHARP_MINOR -> R.raw.music_piano_07_bach_prelude_csharp_minor
        ParlorMusicTrack.SCHUBERT_SONATA_D664_ANDANTE -> R.raw.music_piano_08_schubert_d664
        ParlorMusicTrack.SCHUBERT_SONATA_D568_ANDANTE -> R.raw.music_piano_09_schubert_d568
        ParlorMusicTrack.LISZT_CONSOLATION_3 -> R.raw.music_piano_10_liszt_consolation3
        ParlorMusicTrack.CHOPIN_NOCTURNE_C_MINOR -> R.raw.music_piano_11_chopin_nocturne_c_minor
        ParlorMusicTrack.CHOPIN_NOCTURNE_G_MAJOR -> R.raw.music_piano_12_chopin_nocturne_g
    }

    override fun updateSettings(sfxEnabled: Boolean, musicEnabled: Boolean, volume: Float) {
        val prevMusicEnabled = this.musicEnabled
        this.sfxEnabled = sfxEnabled
        this.musicEnabled = musicEnabled
        this.musicVolume = volume.coerceIn(0f, 1f)

        val effectiveVolume = this.musicVolume * activeFadeGain
        synchronized(lock) {
            mediaPlayer?.let { mp ->
                runCatching { mp.setVolume(effectiveVolume, effectiveVolume) }
            }
        }

        if (!musicEnabled || !appInForeground) {
            if (prevMusicEnabled && !musicEnabled) {
                launchMusicControl { generation ->
                    fadeOutAndStop(generation = generation, fadeOutMs = STOP_FADE_OUT_MS)
                }
            } else {
                launchMusicControl { stopMusicInternal() }
            }
            return
        }

        val musicToggled = !prevMusicEnabled
        val needsStart = synchronized(lock) {
            when (currentScene) {
                ParlorMusicScene.MAIN_MENU -> musicToggled || mediaPlayer == null || activeTrack != ParlorMusicTrack.GRAND_OVERTURE
                ParlorMusicScene.GAMEPLAY -> musicToggled || mediaPlayer == null || activeTrack == null || activeTrack?.isMenuOnly == true
            }
        }

        if (needsStart) {
            launchMusicControl { generation ->
                transitionToCurrentScene(
                    generation = generation,
                    forceNextShuffle = false,
                    fadeOutMs = 0L,
                    breathMs = 0L,
                    fadeInMs = RESUME_FADE_IN_MS
                )
            }
        }
    }

    override fun setScene(scene: ParlorMusicScene, pickFreshGameplayTrack: Boolean) {
        val sceneChanged = currentScene != scene
        currentScene = scene
        if (!musicEnabled || !appInForeground) {
            launchMusicControl { stopMusicInternal() }
            return
        }
        val shouldSwitch = sceneChanged || pickFreshGameplayTrack || synchronized(lock) {
            mediaPlayer == null ||
                (scene == ParlorMusicScene.MAIN_MENU && activeTrack != ParlorMusicTrack.GRAND_OVERTURE) ||
                (scene == ParlorMusicScene.GAMEPLAY && (activeTrack == null || activeTrack?.isMenuOnly == true))
        }
        if (shouldSwitch) {
            val hasActivePlayer = synchronized(lock) { mediaPlayer != null }
            launchMusicControl { generation ->
                transitionToCurrentScene(
                    generation = generation,
                    forceNextShuffle = scene == ParlorMusicScene.GAMEPLAY && (pickFreshGameplayTrack || sceneChanged),
                    fadeOutMs = if (hasActivePlayer) SCENE_FADE_OUT_MS else 0L,
                    breathMs = if (hasActivePlayer) SCENE_BREATH_MS else 0L,
                    fadeInMs = SCENE_FADE_IN_MS
                )
            }
        }
    }

    override fun onForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
        if (!inForeground) {
            launchMusicControl {
                synchronized(lock) {
                    mediaPlayer?.let { mp ->
                        runCatching { if (mp.isPlaying) mp.pause() }
                    }
                }
            }
        } else if (musicEnabled) {
            launchMusicControl { generation ->
                val resumedPlayer = synchronized(lock) {
                    val mp = mediaPlayer
                    val wanted = when (currentScene) {
                        ParlorMusicScene.MAIN_MENU -> activeTrack == ParlorMusicTrack.GRAND_OVERTURE
                        ParlorMusicScene.GAMEPLAY -> activeTrack?.let { !it.isMenuOnly } == true
                    }
                    if (mp != null && wanted) {
                        runCatching {
                            mp.setVolume(0f, 0f)
                            if (!mp.isPlaying) mp.start()
                            activeFadeGain = 0f
                            mp
                        }.getOrNull()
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
            }
        }
    }

    override fun playSfx(sfx: ParlorSfx) {
        if (!sfxEnabled || !appInForeground) return
        engineScope.launch(Dispatchers.IO) {
            if (!sfxSlots.tryAcquire()) return@launch
            try {
                val pcm = synchronized(sfxCache) {
                    sfxCache.getOrPut(sfx) { ParlorSfxSynthesizer.synthesizePcm16(sfx) }
                }
                playOneShotPcm(pcm, volume = 0.84f)
            } finally {
                sfxSlots.release()
            }
        }
    }

    override fun release() {
        synchronized(lock) {
            playbackGeneration++
            transitionJob?.cancel()
            endWatcherJob?.cancel()
        }
        stopMusicInternal()
        engineScope.cancel()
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

    private fun isCurrentGeneration(generation: Long): Boolean =
        synchronized(lock) { generation == playbackGeneration }

    private fun nextShuffledGameplayTrack(): ParlorMusicTrack =
        synchronized(lock) { shuffleBag.next() }

    private suspend fun fadeOutAndStop(generation: Long, fadeOutMs: Long) {
        val outgoing = synchronized(lock) { mediaPlayer }
        if (outgoing != null && fadeOutMs > 0L) {
            fadeOutPlayer(outgoing, fadeOutMs, generation)
        }
        if (isCurrentGeneration(generation)) {
            stopMusicInternal()
        }
    }

    private suspend fun fadeOutPlayer(player: MediaPlayer, durationMs: Long, generation: Long) {
        val playing = runCatching { player.isPlaying }.getOrDefault(false)
        if (!playing || durationMs <= 0L) return

        val startGain = activeFadeGain.coerceIn(0f, 1f)
        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            if (!isCurrentGeneration(generation)) return
            val stillSame = synchronized(lock) { mediaPlayer === player }
            if (!stillSame) return
            val gain = startGain * MusicFadeCurves.fadeOutGain(step.toFloat() / steps.toFloat())
            activeFadeGain = gain
            val vol = musicVolume * gain
            runCatching { player.setVolume(vol, vol) }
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
            val stillSame = synchronized(lock) { mediaPlayer === player }
            if (!stillSame) return
            val gain = MusicFadeCurves.fadeInGain(step.toFloat() / steps.toFloat())
            activeFadeGain = gain
            val vol = musicVolume * gain
            runCatching { player.setVolume(vol, vol) }
            delay(FADE_STEP_MS)
        }
    }

    private fun startTrackEndWatcher(player: MediaPlayer, generation: Long) {
        synchronized(lock) {
            if (generation != playbackGeneration) return
            endWatcherJob?.cancel()
            endWatcherJob = engineScope.launch(musicDispatcher) {
                while (isActive && isCurrentGeneration(generation)) {
                    val active = synchronized(lock) {
                        mediaPlayer === player &&
                            musicEnabled &&
                            appInForeground &&
                            currentScene == ParlorMusicScene.GAMEPLAY
                    }
                    if (!active) return@launch

                    val remainingMs = runCatching {
                        val duration = player.duration.toLong()
                        val position = player.currentPosition.toLong()
                        if (duration <= TRACK_END_LEAD_MS + 1000L || !player.isPlaying) {
                            Long.MAX_VALUE
                        } else {
                            (duration - position).coerceAtLeast(0L)
                        }
                    }.getOrDefault(Long.MAX_VALUE)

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
                appContext.resources.openRawResourceFd(rawResIdFor(track)).use { afd ->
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
                _nowPlayingTrack.value = track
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
}
