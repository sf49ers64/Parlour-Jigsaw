@file:OptIn(ExperimentalWasmJsInterop::class)

package com.example.audio

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny

private fun jsCreateAudioContext(): JsAny? =
    js("typeof AudioContext !== 'undefined' ? new AudioContext() : (typeof webkitAudioContext !== 'undefined' ? new webkitAudioContext() : null)")

private fun jsResumeAudioContext(ctx: JsAny): Unit =
    js("(() => { if (ctx && ctx.state === 'suspended') { try { ctx.resume().catch(function(){}); } catch (e) {} } })()")

private fun jsCreateFloat32Array(length: Int): JsAny =
    js("new Float32Array(length)")

private fun jsSetFloat32(arr: JsAny, index: Int, value: Float): Unit =
    js("arr[index] = value")

private fun jsCreateBufferFromFloat32(ctx: JsAny, samples: JsAny, sampleRate: Int): JsAny = js(
    """
    (() => {
        const buf = ctx.createBuffer(1, samples.length, sampleRate);
        buf.copyToChannel(samples, 0);
        return buf;
    })()
    """
)

private fun jsPlayAudioBuffer(ctx: JsAny, buffer: JsAny, volume: Float): Unit = js(
    """
    (() => {
        if (!ctx || !buffer) return;
        if (ctx.state === 'suspended') {
            try { ctx.resume().catch(function(){}); } catch (e) {}
        }
        const src = ctx.createBufferSource();
        src.buffer = buffer;
        const gain = ctx.createGain();
        gain.gain.value = Math.max(0, Math.min(1, volume));
        src.connect(gain);
        gain.connect(ctx.destination);
        src.start(0);
    })()
    """
)

private fun jsCreateAudio(src: String, loop: Boolean, volume: Float, onEnded: () -> Unit): JsAny = js(
    """
    (() => {
        const a = new Audio(src);
        a.loop = loop;
        a.preload = 'auto';
        a.volume = Math.max(0, Math.min(1, volume));
        a.onended = () => { onEnded(); };
        return a;
    })()
    """
)

private fun jsPlayAudio(audio: JsAny, onBlocked: () -> Unit): Unit = js(
    """
    (() => {
        try {
            const p = audio.play();
            if (p && typeof p.catch === 'function') {
                p.catch(() => { onBlocked(); });
            }
        } catch (e) {
            onBlocked();
        }
    })()
    """
)

private fun jsPauseAudio(audio: JsAny): Unit =
    js("(() => { try { audio.pause(); } catch (e) {} })()")

private fun jsStopAudio(audio: JsAny): Unit =
    js("(() => { try { audio.onended = null; audio.pause(); audio.removeAttribute('src'); audio.load(); } catch (e) {} })()")

private fun jsSetAudioVolume(audio: JsAny, volume: Float): Unit =
    js("(() => { try { audio.volume = Math.max(0, Math.min(1, volume)); } catch (e) {} })()")

private fun jsIsAudioPlaying(audio: JsAny): Boolean =
    js("Boolean(audio && !audio.paused && !audio.ended)")

private fun jsGetAudioRemainingMs(audio: JsAny): Double = js(
    """
    (() => {
        if (!audio || audio.paused || audio.ended) return -1;
        const d = audio.duration;
        const t = audio.currentTime;
        if (!isFinite(d) || isNaN(d) || d <= 0) return -1;
        return Math.max(0, (d - t) * 1000);
    })()
    """
)

private fun jsGetAudioDurationMs(audio: JsAny): Double = js(
    """
    (() => {
        if (!audio) return -1;
        const d = audio.duration;
        if (!isFinite(d) || isNaN(d) || d <= 0) return -1;
        return d * 1000;
    })()
    """
)

/**
 * Browser Web Audio / HTML5 Audio implementation of [ParlorAudioEngine]:
 * - Uses the shared [ParlorSfxSynthesizer] PCM buffers over Web Audio API for tactile jigsaw SFX.
 * - Streams universally compatible MP3 classical tracks with [GameplayShuffleBag] and equal-power fades.
 * - Unlocks cleanly on the first user click/tap/keypress to comply with browser autoplay rules.
 */
class WebParlorSoundEngine : ParlorAudioEngine {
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

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var sfxEnabled: Boolean = true
    private var musicEnabled: Boolean = true
    private var musicVolume: Float = 0.45f
    private var activeFadeGain: Float = 1f
    private var currentScene: ParlorMusicScene = ParlorMusicScene.MAIN_MENU
    private var appInForeground: Boolean = true
    private var autoplayBlocked: Boolean = false

    private val _nowPlayingTrack = MutableStateFlow(ParlorMusicTrack.GRAND_OVERTURE)
    override val nowPlayingTrack: StateFlow<ParlorMusicTrack> = _nowPlayingTrack.asStateFlow()

    private val shuffleBag = GameplayShuffleBag()
    private var activeTrack: ParlorMusicTrack? = null
    private var audioElement: JsAny? = null
    private var transitionJob: Job? = null
    private var endWatcherJob: Job? = null
    private var playbackGeneration: Long = 0L

    private var audioContext: JsAny? = null
    private val sfxBufferCache = HashMap<ParlorSfx, JsAny>()

    fun unlockAudio() {
        ensureAudioContext()?.let { jsResumeAudioContext(it) }
        if (!musicEnabled || !appInForeground) return

        val existing = audioElement
        if (autoplayBlocked || existing == null || !jsIsAudioPlaying(existing)) {
            autoplayBlocked = false
            launchMusicControl { generation ->
                val cur = audioElement
                val wanted = when (currentScene) {
                    ParlorMusicScene.MAIN_MENU -> activeTrack == ParlorMusicTrack.GRAND_OVERTURE
                    ParlorMusicScene.GAMEPLAY -> activeTrack?.let { !it.isMenuOnly } == true
                }
                if (cur != null && wanted) {
                    jsSetAudioVolume(cur, 0f)
                    activeFadeGain = 0f
                    jsPlayAudio(cur) { autoplayBlocked = true }
                    if (currentScene == ParlorMusicScene.GAMEPLAY) {
                        startTrackEndWatcher(cur, generation)
                    }
                    fadeInActivePlayer(cur, generation, RESUME_FADE_IN_MS)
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

    override fun updateSettings(sfxEnabled: Boolean, musicEnabled: Boolean, volume: Float) {
        val prevMusicEnabled = this.musicEnabled
        this.sfxEnabled = sfxEnabled
        this.musicEnabled = musicEnabled
        this.musicVolume = volume.coerceIn(0f, 1f)

        audioElement?.let { jsSetAudioVolume(it, this.musicVolume * activeFadeGain) }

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
        val needsStart = when (currentScene) {
            ParlorMusicScene.MAIN_MENU -> musicToggled || audioElement == null || activeTrack != ParlorMusicTrack.GRAND_OVERTURE
            ParlorMusicScene.GAMEPLAY -> musicToggled || audioElement == null || activeTrack == null || activeTrack?.isMenuOnly == true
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
        val shouldSwitch = sceneChanged || pickFreshGameplayTrack ||
            audioElement == null ||
            (scene == ParlorMusicScene.MAIN_MENU && activeTrack != ParlorMusicTrack.GRAND_OVERTURE) ||
            (scene == ParlorMusicScene.GAMEPLAY && (activeTrack == null || activeTrack?.isMenuOnly == true))

        if (shouldSwitch) {
            val hasActivePlayer = audioElement != null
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
                audioElement?.let { jsPauseAudio(it) }
            }
        } else if (musicEnabled) {
            unlockAudio()
        }
    }

    override fun playSfx(sfx: ParlorSfx) {
        if (!sfxEnabled || !appInForeground) return
        val ctx = ensureAudioContext() ?: return
        val buffer = sfxBufferCache.getOrPut(sfx) {
            val samples = ParlorSfxSynthesizer.synthesizeFloat(sfx)
            val jsArr = jsCreateFloat32Array(samples.size)
            for (i in samples.indices) {
                jsSetFloat32(jsArr, i, samples[i])
            }
            jsCreateBufferFromFloat32(ctx, jsArr, ParlorSfxSynthesizer.SAMPLE_RATE)
        }
        jsPlayAudioBuffer(ctx, buffer, 0.84f)
    }

    override fun release() {
        playbackGeneration++
        transitionJob?.cancel()
        endWatcherJob?.cancel()
        engineScope.cancel()
        stopMusicInternal()
    }

    private fun ensureAudioContext(): JsAny? {
        if (audioContext == null) {
            audioContext = jsCreateAudioContext()
        }
        return audioContext
    }

    private fun launchMusicControl(block: suspend (generation: Long) -> Unit) {
        playbackGeneration++
        val generation = playbackGeneration
        transitionJob?.cancel()
        endWatcherJob?.cancel()
        transitionJob = engineScope.launch {
            block(generation)
        }
    }

    private fun isCurrentGeneration(generation: Long): Boolean = generation == playbackGeneration

    private suspend fun fadeOutAndStop(generation: Long, fadeOutMs: Long) {
        val outgoing = audioElement
        if (outgoing != null && fadeOutMs > 0L) {
            fadeOutPlayer(outgoing, fadeOutMs, generation)
        }
        if (isCurrentGeneration(generation)) {
            stopMusicInternal()
        }
    }

    private suspend fun fadeOutPlayer(player: JsAny, durationMs: Long, generation: Long) {
        if (!jsIsAudioPlaying(player) || durationMs <= 0L) return

        val startGain = activeFadeGain.coerceIn(0f, 1f)
        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            if (!isCurrentGeneration(generation) || audioElement !== player) return
            val gain = startGain * MusicFadeCurves.fadeOutGain(step.toFloat() / steps.toFloat())
            activeFadeGain = gain
            jsSetAudioVolume(player, musicVolume * gain)
            delay(FADE_STEP_MS)
        }
    }

    private suspend fun fadeInActivePlayer(player: JsAny, generation: Long, durationMs: Long) {
        if (durationMs <= 0L) {
            if (audioElement === player && isCurrentGeneration(generation)) {
                activeFadeGain = 1f
                jsSetAudioVolume(player, musicVolume)
            }
            return
        }

        val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            if (!isCurrentGeneration(generation) || !musicEnabled || !appInForeground || audioElement !== player) return
            val gain = MusicFadeCurves.fadeInGain(step.toFloat() / steps.toFloat())
            activeFadeGain = gain
            jsSetAudioVolume(player, musicVolume * gain)
            delay(FADE_STEP_MS)
        }
    }

    private fun startTrackEndWatcher(player: JsAny, generation: Long) {
        if (!isCurrentGeneration(generation)) return
        endWatcherJob?.cancel()
        endWatcherJob = engineScope.launch {
            while (isActive && isCurrentGeneration(generation)) {
                if (audioElement !== player ||
                    !musicEnabled ||
                    !appInForeground ||
                    currentScene != ParlorMusicScene.GAMEPLAY
                ) {
                    return@launch
                }

                val durationMs = jsGetAudioDurationMs(player)
                val remaining = jsGetAudioRemainingMs(player)
                val remainingMs = if (durationMs <= TRACK_END_LEAD_MS + 1000.0 || remaining < 0.0) {
                    Long.MAX_VALUE
                } else {
                    remaining.toLong()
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

    private suspend fun transitionToCurrentScene(
        generation: Long,
        forceNextShuffle: Boolean,
        fadeOutMs: Long,
        breathMs: Long,
        fadeInMs: Long
    ) {
        if (!isCurrentGeneration(generation)) return

        val outgoing = audioElement
        if (outgoing != null && fadeOutMs > 0L) {
            fadeOutPlayer(outgoing, fadeOutMs, generation)
            if (!isCurrentGeneration(generation)) return
        }

        if (!isCurrentGeneration(generation)) return
        releasePlayer()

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
                val current = activeTrack
                targetTrack = if (!forceNextShuffle && current != null && !current.isMenuOnly) {
                    current
                } else {
                    shuffleBag.next()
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
    ): JsAny? {
        releasePlayer()
        if (!musicEnabled || !appInForeground || !isCurrentGeneration(generation)) return null

        val initialGain = if (startMuted) 0f else 1f
        val initialVol = musicVolume * initialGain
        val src = "music/${track.fileBaseName}.mp3"

        var created: JsAny? = null
        created = jsCreateAudio(src, loop, initialVol) {
            if (audioElement === created &&
                musicEnabled &&
                appInForeground &&
                currentScene == ParlorMusicScene.GAMEPLAY
            ) {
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

        activeFadeGain = initialGain
        audioElement = created
        activeTrack = track
        _nowPlayingTrack.value = track
        autoplayBlocked = false

        jsPlayAudio(created) {
            autoplayBlocked = true
        }
        return created
    }

    private fun stopMusicInternal() {
        releasePlayer()
        activeFadeGain = 1f
    }

    private fun releasePlayer() {
        audioElement?.let { jsStopAudio(it) }
        audioElement = null
    }
}
