package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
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

enum class ParlorMusicTrack(val id: String, val displayName: String, val subtitle: String) {
    EVENING_WALTZ(
        id = "waltz",
        displayName = "Evening Waltz",
        subtitle = "Warm felt-piano chamber 3/4"
    ),
    FIRESIDE_PARLOR(
        id = "parlor",
        displayName = "Fireside Ragtime",
        subtitle = "Breezy vintage Hoyle parlour swing"
    );

    companion object {
        fun fromId(id: String): ParlorMusicTrack = entries.find { it.id == id } ?: EVENING_WALTZ
    }
}

/**
 * Pure-Kotlin procedural audio engine for Parlor Classics.
 * Synthesizes warm wooden tabletop sound effects and looping cozy parlor music
 * using Android AudioTrack with zero external audio assets or permissions.
 */
class ParlorSoundEngine {
    private val sampleRate = 22050
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var sfxEnabled: Boolean = true
    @Volatile
    private var musicEnabled: Boolean = true
    @Volatile
    private var musicVolume: Float = 0.45f
    @Volatile
    private var currentTrack: ParlorMusicTrack = ParlorMusicTrack.EVENING_WALTZ
    @Volatile
    private var appInForeground: Boolean = true

    private var musicJob: Job? = null
    private var activeMusicTrack: AudioTrack? = null
    private val sfxCache = HashMap<ParlorSfx, ShortArray>()
    private val trackCache = HashMap<ParlorMusicTrack, ShortArray>()
    private val lock = Any()

    init {
        // Pre-warm common tabletop SFX off the main thread for instant response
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
        track: ParlorMusicTrack,
        volume: Float
    ) {
        val trackChanged = this.currentTrack != track
        val musicToggled = this.musicEnabled != musicEnabled
        this.sfxEnabled = sfxEnabled
        this.musicEnabled = musicEnabled
        this.currentTrack = track
        this.musicVolume = volume.coerceIn(0f, 1f)

        synchronized(lock) {
            activeMusicTrack?.setVolume(this.musicVolume)
        }

        if (!musicEnabled || !appInForeground) {
            stopMusicInternal()
        } else if (trackChanged || musicToggled || musicJob?.isActive != true) {
            startMusicInternal()
        }
    }

    fun onForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
        if (inForeground && musicEnabled) {
            startMusicInternal()
        } else {
            stopMusicInternal()
        }
    }

    fun playSfx(sfx: ParlorSfx) {
        if (!sfxEnabled) return
        engineScope.launch {
            val pcm = synchronized(sfxCache) {
                sfxCache.getOrPut(sfx) { synthesizeSfx(sfx) }
            }
            playOneShotPcm(pcm, volume = 0.82f)
        }
    }

    fun release() {
        stopMusicInternal()
        engineScope.cancel()
    }

    private fun startMusicInternal() {
        stopMusicInternal()
        val trackToPlay = currentTrack
        musicJob = engineScope.launch {
            val loopPcm = synchronized(trackCache) {
                trackCache.getOrPut(trackToPlay) { synthesizeMusicLoop(trackToPlay) }
            }
            if (!isActive || !musicEnabled || !appInForeground) return@launch

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val audioTrack = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                return@launch
            }

            synchronized(lock) {
                activeMusicTrack = audioTrack
            }

            try {
                audioTrack.setVolume(musicVolume)
                audioTrack.play()
                val chunkSize = 2048
                var offset = 0
                while (isActive && musicEnabled && appInForeground) {
                    val count = minOf(chunkSize, loopPcm.size - offset)
                    val written = audioTrack.write(loopPcm, offset, count)
                    if (written <= 0) break
                    offset += count
                    if (offset >= loopPcm.size) offset = 0
                }
            } catch (_: Throwable) {
                // Gracefully ignore audio teardown exceptions on background/emulator
            } finally {
                try {
                    audioTrack.pause()
                    audioTrack.flush()
                    audioTrack.stop()
                    audioTrack.release()
                } catch (_: Throwable) {
                }
                synchronized(lock) {
                    if (activeMusicTrack === audioTrack) activeMusicTrack = null
                }
            }
        }
    }

    private fun stopMusicInternal() {
        musicJob?.cancel()
        musicJob = null
        synchronized(lock) {
            activeMusicTrack?.let { track ->
                try {
                    track.pause()
                    track.flush()
                } catch (_: Throwable) {
                }
            }
        }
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

    // --- PROCEDURAL TABLETOP SOUND EFFECTS ---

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

    private fun synthesizeMusicLoop(track: ParlorMusicTrack): ShortArray = when (track) {
        ParlorMusicTrack.EVENING_WALTZ -> synthesizeEveningWaltz()
        ParlorMusicTrack.FIRESIDE_PARLOR -> synthesizeFiresideParlor()
    }

    /**
     * Cozy 16-bar 3/4 chamber felt-piano waltz in F major / D minor (seamless loop ~23.2s).
     */
    private fun synthesizeEveningWaltz(): ShortArray {
        val beatSec = 0.485f // ~124 BPM gentle parlor waltz
        val bars = 16
        val totalSec = bars * 3 * beatSec
        val buf = FloatArray((totalSec * sampleRate).toInt())

        // Chord progression (bass MIDI, chord MIDI triple) for 16 bars
        val chords = listOf(
            53 to listOf(60, 65, 69), // Fmaj
            53 to listOf(60, 65, 69), // Fmaj
            50 to listOf(57, 62, 65), // Dm
            50 to listOf(57, 62, 65), // Dm
            46 to listOf(58, 62, 65), // Bb
            48 to listOf(60, 64, 67), // C
            53 to listOf(60, 65, 69), // Fmaj
            48 to listOf(60, 64, 70), // C7
            50 to listOf(57, 62, 65), // Dm
            45 to listOf(57, 60, 64), // Am
            46 to listOf(58, 62, 65), // Bb
            53 to listOf(60, 65, 69), // Fmaj
            55 to listOf(62, 67, 70), // Gm
            48 to listOf(60, 64, 67), // C
            53 to listOf(60, 65, 69), // Fmaj
            48 to listOf(60, 64, 67)  // C (turnaround to F)
        )

        // Waltz accompaniment: Warm bass on beat 1, soft piano triad on beats 2 and 3
        chords.forEachIndexed { barIdx, (bassMidi, triad) ->
            val barStart = barIdx * 3 * beatSec
            addWarmBass(buf, barStart, midiToFreq(bassMidi - 12), beatSec * 1.4f, 0.20f)
            triad.forEach { note ->
                addFeltNote(buf, barStart + beatSec, midiToFreq(note), beatSec * 0.85f, 0.095f)
                addFeltNote(buf, barStart + beatSec * 2f, midiToFreq(note), beatSec * 0.80f, 0.080f)
            }
        }

        // Lyrical parlor melody (bar, beatOffset, midiNote, beatsDuration)
        val melody = listOf(
            Quad(0, 0f, 72, 2f), Quad(0, 2f, 74, 1f),
            Quad(1, 0f, 77, 2f), Quad(1, 2f, 76, 1f),
            Quad(2, 0f, 74, 2f), Quad(2, 2f, 72, 1f),
            Quad(3, 0f, 69, 3f),
            Quad(4, 0f, 70, 2f), Quad(4, 2f, 74, 1f),
            Quad(5, 0f, 72, 2f), Quad(5, 2f, 67, 1f),
            Quad(6, 0f, 69, 3f),
            Quad(7, 0f, 67, 2f), Quad(7, 2f, 70, 1f),
            Quad(8, 0f, 74, 2f), Quad(8, 2f, 77, 1f),
            Quad(9, 0f, 76, 2f), Quad(9, 2f, 72, 1f),
            Quad(10, 0f, 74, 2f), Quad(10, 2f, 70, 1f),
            Quad(11, 0f, 69, 2f), Quad(11, 2f, 72, 1f),
            Quad(12, 0f, 70, 1.5f), Quad(12, 1.5f, 74, 1.5f),
            Quad(13, 0f, 72, 2f), Quad(13, 2f, 67, 1f),
            Quad(14, 0f, 65, 2.5f), Quad(14, 2.5f, 69, 0.5f),
            Quad(15, 0f, 72, 2f), Quad(15, 2f, 70, 1f)
        )

        melody.forEach { (bar, beat, midi, durBeats) ->
            val start = (bar * 3f + beat) * beatSec
            addFeltNote(buf, start, midiToFreq(midi), durBeats * beatSec * 0.95f, 0.16f)
        }

        return normalizeAndCrossfadeLoop(buf)
    }

    /**
     * Playful, breezy 16-bar vintage Hoyle parlor ragtime/stride groove in C major (~21s loop).
     */
    private fun synthesizeFiresideParlor(): ShortArray {
        val beatSec = 0.34f // jaunty parlor bounce
        val bars = 16
        val totalSec = bars * 4 * beatSec
        val buf = FloatArray((totalSec * sampleRate).toInt())

        val progression = listOf(
            48 to listOf(60, 64, 67), // C
            48 to listOf(60, 64, 67), // C
            53 to listOf(60, 65, 69), // F
            53 to listOf(60, 65, 69), // F
            55 to listOf(59, 62, 67), // G
            55 to listOf(59, 62, 65), // G7
            48 to listOf(60, 64, 67), // C
            45 to listOf(57, 60, 64), // Am
            50 to listOf(57, 62, 65), // Dm
            55 to listOf(59, 62, 67), // G
            48 to listOf(60, 64, 67), // C
            45 to listOf(57, 60, 64), // Am
            53 to listOf(60, 65, 69), // F
            55 to listOf(59, 62, 67), // G7
            48 to listOf(60, 64, 67), // C
            55 to listOf(59, 62, 67)  // G turnaround
        )

        // Classic stride "boom-chick boom-chick" pattern
        progression.forEachIndexed { barIdx, (bassMidi, triad) ->
            val barStart = barIdx * 4 * beatSec
            addWarmBass(buf, barStart, midiToFreq(bassMidi - 12), beatSec * 0.9f, 0.20f)
            addWarmBass(buf, barStart + beatSec * 2f, midiToFreq(bassMidi - 5), beatSec * 0.9f, 0.17f)
            triad.forEach { n ->
                addFeltNote(buf, barStart + beatSec, midiToFreq(n), beatSec * 0.65f, 0.085f)
                addFeltNote(buf, barStart + beatSec * 3f, midiToFreq(n), beatSec * 0.65f, 0.085f)
            }
        }

        // Syncopated jaunty melody
        val melody = listOf(
            Quad(0, 0f, 72, 1f), Quad(0, 1f, 76, 0.5f), Quad(0, 1.5f, 79, 1.5f), Quad(0, 3f, 76, 1f),
            Quad(1, 0f, 74, 1f), Quad(1, 1f, 72, 2f), Quad(1, 3f, 67, 1f),
            Quad(2, 0f, 69, 1f), Quad(2, 1f, 72, 0.5f), Quad(2, 1.5f, 77, 1.5f), Quad(2, 3f, 76, 1f),
            Quad(3, 0f, 74, 1f), Quad(3, 1f, 72, 2.5f),
            Quad(4, 0f, 71, 1f), Quad(4, 1f, 74, 0.5f), Quad(4, 1.5f, 79, 1.5f), Quad(4, 3f, 77, 1f),
            Quad(5, 0f, 74, 1f), Quad(5, 1f, 71, 2f), Quad(5, 3f, 74, 1f),
            Quad(6, 0f, 76, 1.5f), Quad(6, 1.5f, 72, 1.5f), Quad(6, 3f, 76, 1f),
            Quad(7, 0f, 72, 2.5f), Quad(7, 3f, 69, 1f),
            Quad(8, 0f, 74, 1f), Quad(8, 1f, 77, 1f), Quad(8, 2f, 76, 1f), Quad(8, 3f, 74, 1f),
            Quad(9, 0f, 71, 1.5f), Quad(9, 1.5f, 74, 1.5f), Quad(9, 3f, 79, 1f),
            Quad(10, 0f, 76, 1f), Quad(10, 1f, 72, 1f), Quad(10, 2f, 74, 1f), Quad(10, 3f, 76, 1f),
            Quad(11, 0f, 72, 2f), Quad(11, 2f, 69, 2f),
            Quad(12, 0f, 77, 1.5f), Quad(12, 1.5f, 76, 1f), Quad(12, 2.5f, 74, 1.5f),
            Quad(13, 0f, 71, 1f), Quad(13, 1f, 74, 1f), Quad(13, 2f, 77, 1f), Quad(13, 3f, 74, 1f),
            Quad(14, 0f, 72, 3f), Quad(14, 3f, 76, 1f),
            Quad(15, 0f, 74, 1.5f), Quad(15, 1.5f, 71, 1.5f), Quad(15, 3f, 67, 1f)
        )

        melody.forEach { (bar, beat, midi, durBeats) ->
            val start = (bar * 4f + beat) * beatSec
            addFeltNote(buf, start, midiToFreq(midi), durBeats * beatSec * 0.88f, 0.15f)
        }

        return normalizeAndCrossfadeLoop(buf)
    }

    // --- DSP BUILDING BLOCKS ---

    private data class Quad(val bar: Int, val beat: Float, val midi: Int, val dur: Float)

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

    private fun addWarmBass(buf: FloatArray, startSec: Float, freq: Float, duration: Float, amp: Float) {
        val start = (startSec * sampleRate).toInt()
        val len = ((duration + 0.08f) * sampleRate).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / sampleRate
            val attack = minOf(1f, t / 0.018f)
            val release = if (t > duration) maxOf(0f, 1f - (t - duration) / 0.08f) else 1f
            val env = attack * release * exp(-t * 2.1f)
            val wave = sin(2.0 * PI * freq * t) + 0.28 * sin(2.0 * PI * freq * 2.0 * t)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

    private fun normalizeAndCrossfadeLoop(buf: FloatArray): ShortArray {
        val fadeSamples = (0.04f * sampleRate).toInt().coerceAtMost(buf.size / 10)
        for (i in 0 until fadeSamples) {
            val g = i.toFloat() / fadeSamples
            buf[i] *= g
            buf[buf.size - 1 - i] *= g
        }
        var peak = 0.001f
        for (v in buf) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        val gain = (0.78f / peak).coerceAtMost(1.2f)
        for (i in buf.indices) {
            buf[i] *= gain
        }
        return floatToPcm16(buf)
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

    private fun midiToFreq(midi: Int): Float = (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat()
}
