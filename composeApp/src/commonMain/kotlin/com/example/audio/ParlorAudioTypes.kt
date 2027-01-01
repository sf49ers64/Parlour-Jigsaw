package com.example.audio

import kotlinx.coroutines.flow.StateFlow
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
    val fileBaseName: String,
    val isMenuOnly: Boolean = false
) {
    GRAND_OVERTURE(
        id = "overture",
        displayName = "Grand Parlour Overture",
        subtitle = "Welcoming chamber theme for the Parlour Hall",
        fileBaseName = "music_menu_grand_overture",
        isMenuOnly = true
    ),
    BACH_GOLDBERG_ARIA(
        id = "bach_goldberg_aria",
        displayName = "Goldberg Variations: Aria",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_01_goldberg_aria"
    ),
    BACH_GOLDBERG_VAR13(
        id = "bach_goldberg_var13",
        displayName = "Goldberg Variations: Variation 13",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_02_goldberg_var13"
    ),
    BACH_PRELUDE_C(
        id = "bach_prelude_c",
        displayName = "Prelude in C Major, BWV 846",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_03_bach_prelude_c"
    ),
    BACH_PRELUDE_E_FLAT_MINOR(
        id = "bach_prelude_eflat_minor",
        displayName = "Prelude in E-flat Minor, BWV 853",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_04_bach_prelude_eflat_minor"
    ),
    BACH_PRELUDE_B_FLAT_MINOR(
        id = "bach_prelude_bflat_minor",
        displayName = "Prelude in B-flat Minor, BWV 867",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_05_bach_prelude_bflat_minor"
    ),
    BACH_PRELUDE_B_MINOR(
        id = "bach_prelude_b_minor",
        displayName = "Prelude in B Minor, BWV 869",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_06_bach_prelude_b_minor"
    ),
    BACH_PRELUDE_C_SHARP_MINOR(
        id = "bach_prelude_csharp_minor",
        displayName = "Prelude in C-sharp Minor, BWV 849",
        subtitle = "J. S. Bach — Kimiko Ishizaka, piano",
        fileBaseName = "music_piano_07_bach_prelude_csharp_minor"
    ),
    SCHUBERT_SONATA_D664_ANDANTE(
        id = "schubert_d664_andante",
        displayName = "Sonata in A Major, D. 664: Andante",
        subtitle = "Franz Schubert — solo piano",
        fileBaseName = "music_piano_08_schubert_d664"
    ),
    SCHUBERT_SONATA_D568_ANDANTE(
        id = "schubert_d568_andante",
        displayName = "Sonata in E-flat, D. 568: Andante molto",
        subtitle = "Franz Schubert — solo piano",
        fileBaseName = "music_piano_09_schubert_d568"
    ),
    LISZT_CONSOLATION_3(
        id = "liszt_consolation_3",
        displayName = "Consolation No. 3",
        subtitle = "Franz Liszt — solo piano",
        fileBaseName = "music_piano_10_liszt_consolation3"
    ),
    CHOPIN_NOCTURNE_C_MINOR(
        id = "chopin_nocturne_c_minor",
        displayName = "Nocturne in C Minor, B. 108",
        subtitle = "Frédéric Chopin — solo piano",
        fileBaseName = "music_piano_11_chopin_nocturne_c_minor"
    ),
    CHOPIN_NOCTURNE_G_MAJOR(
        id = "chopin_nocturne_g_major",
        displayName = "Nocturne in G Major, Op. 37 No. 2",
        subtitle = "Frédéric Chopin — Olga Gurevich, piano",
        fileBaseName = "music_piano_12_chopin_nocturne_g"
    );

    companion object {
        val gameplayTracks: List<ParlorMusicTrack> = entries.filterNot { it.isMenuOnly }
    }
}

/**
 * Equal-power gain curves for smooth musical fades without abrupt volume jumps.
 */
object MusicFadeCurves {
    private const val HALF_PI = (PI / 2.0)

    fun fadeOutGain(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f).toDouble()
        return cos(t * HALF_PI).toFloat().coerceIn(0f, 1f)
    }

    fun fadeInGain(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f).toDouble()
        return sin(t * HALF_PI).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * Shuffle-bag queue that plays every gameplay track in random order before repeating
 * and avoids back-to-back repeats across shuffle cycles.
 */
class GameplayShuffleBag(
    private val tracks: List<ParlorMusicTrack> = ParlorMusicTrack.gameplayTracks,
    private val shuffler: (List<ParlorMusicTrack>) -> List<ParlorMusicTrack> = { it.shuffled() }
) {
    private val queue = ArrayDeque<ParlorMusicTrack>()
    var lastTrack: ParlorMusicTrack? = null
        private set

    fun next(): ParlorMusicTrack {
        require(tracks.isNotEmpty()) { "Gameplay music list must not be empty" }
        if (queue.isEmpty()) {
            queue.addAll(shuffler(tracks))
        }
        if (queue.size > 1 && queue.first() == lastTrack) {
            queue.addLast(queue.removeFirst())
        }
        val next = queue.removeFirst()
        lastTrack = next
        return next
    }
}

interface ParlorAudioEngine {
    val nowPlayingTrack: StateFlow<ParlorMusicTrack>
    fun updateSettings(sfxEnabled: Boolean, musicEnabled: Boolean, volume: Float)
    fun setScene(scene: ParlorMusicScene, pickFreshGameplayTrack: Boolean = false)
    fun onForegroundChanged(inForeground: Boolean)
    fun playSfx(sfx: ParlorSfx)
    fun release()
}

/**
 * Pure-Kotlin procedural synthesizer for Parlour tabletop sound effects, shared between
 * Android (AudioTrack PCM16) and Web (Web Audio API Float32).
 */
object ParlorSfxSynthesizer {
    const val SAMPLE_RATE: Int = 22050

    fun synthesizeFloat(sfx: ParlorSfx): FloatArray {
        val buf = when (sfx) {
            ParlorSfx.WOOD_PLACE -> renderBuffer(0.095f) { b ->
                addWoodKnock(b, startSec = 0f, baseFreq = 250f, amp = 0.72f, decay = 38f)
                addWoodKnock(b, startSec = 0.004f, baseFreq = 610f, amp = 0.34f, decay = 68f)
            }
            ParlorSfx.DISC_FLIP -> renderBuffer(0.14f) { b ->
                addWoodKnock(b, startSec = 0f, baseFreq = 390f, amp = 0.45f, decay = 55f)
                addFeltNote(b, startSec = 0.025f, freq = 523.25f, duration = 0.09f, amp = 0.28f)
                addFeltNote(b, startSec = 0.055f, freq = 659.25f, duration = 0.08f, amp = 0.24f)
            }
            ParlorSfx.DISC_DROP -> renderBuffer(0.24f) { b ->
                addWoodKnock(b, startSec = 0f, baseFreq = 210f, amp = 0.75f, decay = 36f)
                addWoodKnock(b, startSec = 0.075f, baseFreq = 265f, amp = 0.46f, decay = 48f)
                addWoodKnock(b, startSec = 0.135f, baseFreq = 320f, amp = 0.22f, decay = 62f)
            }
            ParlorSfx.STONE_SOW -> renderBuffer(0.22f) { b ->
                addGlassClink(b, startSec = 0f, freq = 1480f, amp = 0.38f)
                addGlassClink(b, startSec = 0.055f, freq = 1660f, amp = 0.32f)
                addGlassClink(b, startSec = 0.11f, freq = 1880f, amp = 0.28f)
            }
            ParlorSfx.DICE_ROLL -> renderBuffer(0.36f) { b ->
                addWoodKnock(b, startSec = 0.00f, baseFreq = 420f, amp = 0.48f, decay = 55f)
                addWoodKnock(b, startSec = 0.038f, baseFreq = 560f, amp = 0.42f, decay = 62f)
                addWoodKnock(b, startSec = 0.082f, baseFreq = 350f, amp = 0.52f, decay = 48f)
                addWoodKnock(b, startSec = 0.130f, baseFreq = 490f, amp = 0.40f, decay = 56f)
                addWoodKnock(b, startSec = 0.185f, baseFreq = 390f, amp = 0.32f, decay = 60f)
                addWoodKnock(b, startSec = 0.245f, baseFreq = 460f, amp = 0.22f, decay = 70f)
            }
            ParlorSfx.CAPTURE -> renderBuffer(0.18f) { b ->
                addWoodKnock(b, startSec = 0f, baseFreq = 190f, amp = 0.75f, decay = 34f)
                addWoodKnock(b, startSec = 0.045f, baseFreq = 330f, amp = 0.55f, decay = 42f)
                addFeltNote(b, startSec = 0.05f, freq = 440f, duration = 0.11f, amp = 0.22f)
            }
            ParlorSfx.CROWN_OR_BONUS -> renderBuffer(0.46f) { b ->
                addFeltNote(b, 0.00f, 523.25f, 0.22f, 0.34f)
                addFeltNote(b, 0.08f, 659.25f, 0.24f, 0.36f)
                addFeltNote(b, 0.16f, 783.99f, 0.28f, 0.38f)
                addFeltNote(b, 0.24f, 1046.50f, 0.22f, 0.34f)
            }
            ParlorSfx.HINT_CHIME -> renderBuffer(0.32f) { b ->
                addGlassClink(b, 0.00f, 987.77f, 0.28f)
                addFeltNote(b, 0.06f, 1318.51f, 0.24f, 0.26f)
            }
            ParlorSfx.UNDO_TAP -> renderBuffer(0.14f) { b ->
                addWoodKnock(b, 0.00f, 340f, 0.42f, 50f)
                addWoodKnock(b, 0.05f, 220f, 0.36f, 45f)
            }
            ParlorSfx.VICTORY_FANFARE -> renderBuffer(1.05f) { b ->
                addFeltNote(b, 0.00f, 349.23f, 0.24f, 0.34f)
                addFeltNote(b, 0.12f, 440.00f, 0.24f, 0.36f)
                addFeltNote(b, 0.24f, 523.25f, 0.28f, 0.38f)
                addFeltNote(b, 0.36f, 698.46f, 0.64f, 0.42f)
                addFeltNote(b, 0.36f, 523.25f, 0.64f, 0.26f)
                addFeltNote(b, 0.36f, 440.00f, 0.64f, 0.22f)
                addFeltNote(b, 0.36f, 174.61f, 0.64f, 0.26f)
            }
            ParlorSfx.DEFEAT_CADENCE -> renderBuffer(0.85f) { b ->
                addFeltNote(b, 0.00f, 440.00f, 0.26f, 0.30f)
                addFeltNote(b, 0.18f, 392.00f, 0.26f, 0.28f)
                addFeltNote(b, 0.36f, 349.23f, 0.46f, 0.32f)
                addFeltNote(b, 0.36f, 293.66f, 0.46f, 0.24f)
                addFeltNote(b, 0.36f, 220.00f, 0.46f, 0.22f)
            }
            ParlorSfx.DRAW_CADENCE -> renderBuffer(0.55f) { b ->
                addFeltNote(b, 0.00f, 392.00f, 0.26f, 0.30f)
                addFeltNote(b, 0.16f, 440.00f, 0.36f, 0.30f)
                addFeltNote(b, 0.16f, 329.63f, 0.36f, 0.22f)
            }
            ParlorSfx.PIECE_PICKUP -> renderBufferNormalized(0.06f, peak = 0.11f) { b ->
                addFilteredNoise(
                    b, startSec = 0f, dur = 0.03f, amp = 1f, type = FilterType.BAND_PASS,
                    freq = 2050f, q = 1.1f, attack = 0.003f, decay = 110f, seed = 11
                )
            }
            ParlorSfx.PIECE_TAP -> renderBufferNormalized(0.055f, peak = 0.11f) { b ->
                addCrispTap(b, startSec = 0.0f, freq = 940f, amp = 0.34f, decay = 115f)
                addCrispTap(b, startSec = 0.004f, freq = 1860f, amp = 0.18f, decay = 160f)
            }
            ParlorSfx.PIECE_SNAP -> renderBufferNormalized(0.12f, peak = 0.20f) { b ->
                addFilteredNoise(
                    b, startSec = 0f, dur = 0.006f, amp = 1f, type = FilterType.BAND_PASS,
                    freq = 2600f, q = 1.6f, attack = 0.0005f, decay = 300f, seed = 51
                )
                addFilteredNoise(
                    b, startSec = 0.018f, dur = 0.008f, amp = 1.3f, type = FilterType.BAND_PASS,
                    freq = 1700f, q = 1.4f, attack = 0.0005f, decay = 260f, seed = 52
                )
                addThump(b, startSec = 0.018f, freq = 150f, amp = 0.5f, decay = 60f)
            }
            ParlorSfx.PIECE_BRUSH -> renderBufferNormalized(0.075f, peak = 0.11f) { b ->
                addCrispTap(b, startSec = 0.0f, freq = 1080f, amp = 0.22f, decay = 130f)
                addCrispTap(b, startSec = 0.026f, freq = 860f, amp = 0.18f, decay = 130f)
            }
        }
        for (i in buf.indices) {
            buf[i] = tanh(buf[i].toDouble()).toFloat()
        }
        return buf
    }

    fun synthesizePcm16(sfx: ParlorSfx): ShortArray {
        val shaped = synthesizeFloat(sfx)
        val out = ShortArray(shaped.size)
        for (i in shaped.indices) {
            out[i] = (shaped[i] * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    private fun renderBuffer(durationSec: Float, block: (FloatArray) -> Unit): FloatArray {
        val buf = FloatArray((durationSec * SAMPLE_RATE).toInt().coerceAtLeast(1))
        block(buf)
        return buf
    }

    private fun renderBufferNormalized(durationSec: Float, peak: Float, block: (FloatArray) -> Unit): FloatArray {
        val buf = FloatArray((durationSec * SAMPLE_RATE).roundToInt().coerceAtLeast(1))
        block(buf)
        var max = 1e-6f
        for (v in buf) max = maxOf(max, abs(v))
        val gain = peak / max
        for (i in buf.indices) buf[i] *= gain
        return buf
    }

    private enum class FilterType { BAND_PASS, LOW_PASS, HIGH_PASS }

    private fun addWoodKnock(buf: FloatArray, startSec: Float, baseFreq: Float, amp: Float, decay: Float) {
        val start = (startSec * SAMPLE_RATE).toInt()
        val len = (0.11f * SAMPLE_RATE).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / SAMPLE_RATE
            val env = exp(-t * decay) * minOf(1f, t * 900f)
            val freq = baseFreq * (1f + 0.35f * exp(-t * 95f))
            val body = sin(2.0 * PI * freq * t) + 0.38 * sin(2.0 * PI * freq * 2.42 * t)
            buf[idx] += (body * env * amp).toFloat()
        }
    }

    private fun addFilteredNoise(
        buf: FloatArray, startSec: Float, dur: Float, amp: Float, type: FilterType,
        freq: Float, q: Float, attack: Float, decay: Float, seed: Int, tail: Float = 0.03f
    ) {
        val w = 2.0 * PI * freq / SAMPLE_RATE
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
        val start = (startSec * SAMPLE_RATE).roundToInt()
        val len = ((dur + tail) * SAMPLE_RATE).roundToInt()
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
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

    private fun addThump(buf: FloatArray, startSec: Float, freq: Float, amp: Float, decay: Float) {
        val start = (startSec * SAMPLE_RATE).roundToInt()
        val len = (0.09f * SAMPLE_RATE).roundToInt()
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toDouble() / SAMPLE_RATE
            phase += 2.0 * PI * freq * (1 + 0.6 * exp(-t * 140)) / SAMPLE_RATE
            val idx = start + i
            if (idx in buf.indices) buf[idx] += (sin(phase) * minOf(1.0, t / 0.001) * exp(-t * decay) * amp).toFloat()
        }
    }

    private fun addCrispTap(buf: FloatArray, startSec: Float, freq: Float, amp: Float, decay: Float) {
        val start = (startSec * SAMPLE_RATE).toInt()
        val len = (0.045f * SAMPLE_RATE).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / SAMPLE_RATE
            val env = exp(-t * decay) * minOf(1f, t * 2400f)
            val tone = sin(2.0 * PI * freq * t) + 0.30 * sin(2.0 * PI * freq * 1.93 * t)
            buf[idx] += (tone * env * amp).toFloat()
        }
    }

    private fun addGlassClink(buf: FloatArray, startSec: Float, freq: Float, amp: Float) {
        val start = (startSec * SAMPLE_RATE).toInt()
        val len = (0.10f * SAMPLE_RATE).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / SAMPLE_RATE
            val env = exp(-t * 42f) * minOf(1f, t * 1400f)
            val tone = sin(2.0 * PI * freq * t) + 0.45 * sin(2.0 * PI * freq * 2.71 * t)
            buf[idx] += (tone * env * amp).toFloat()
        }
    }

    private fun addFeltNote(buf: FloatArray, startSec: Float, freq: Float, duration: Float, amp: Float) {
        val start = (startSec * SAMPLE_RATE).toInt()
        val len = ((duration + 0.08f) * SAMPLE_RATE).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx !in buf.indices) continue
            val t = i.toFloat() / SAMPLE_RATE
            val attack = minOf(1f, t / 0.014f)
            val release = if (t > duration) maxOf(0f, 1f - (t - duration) / 0.08f) else 1f
            val decay = exp(-t * 2.8f)
            val env = attack * release * decay
            val wave = sin(2.0 * PI * freq * t) +
                0.24 * sin(2.0 * PI * freq * 2.0 * t) * exp(-t * 4.5) +
                0.08 * sin(2.0 * PI * freq * 3.0 * t) * exp(-t * 8.0)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }
}
