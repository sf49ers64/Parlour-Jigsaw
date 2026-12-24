package com.example

import com.example.audio.GameplayShuffleBag
import com.example.audio.MusicFadeCurves
import com.example.audio.ParlorMusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParlorMusicQueueTest {

    @Test
    fun `includes all twelve classical gameplay tracks and excludes the main menu overture`() {
        assertEquals(12, ParlorMusicTrack.gameplayTracks.size)
        assertFalse(ParlorMusicTrack.gameplayTracks.contains(ParlorMusicTrack.GRAND_OVERTURE))
        assertFalse(ParlorMusicTrack.gameplayTracks.any { it.isMenuOnly })
    }

    @Test
    fun `never repeats the same track back to back across cycles`() {
        val bag = GameplayShuffleBag(
            shuffler = { it } // deterministic order forces worst-case boundary collision if unhandled
        )
        val played = (1..36).map { bag.next() }
        for (i in 1 until played.size) {
            assertNotEquals("Track repeated at index $i", played[i - 1], played[i])
        }
        // First cycle covers every gameplay track once
        assertEquals(ParlorMusicTrack.gameplayTracks.toSet(), played.take(ParlorMusicTrack.gameplayTracks.size).toSet())
    }

    @Test
    fun `equal-power fade curves are monotonic and bounded between zero and one`() {
        assertEquals(1f, MusicFadeCurves.fadeOutGain(0f), 1e-4f)
        assertEquals(0f, MusicFadeCurves.fadeOutGain(1f), 1e-4f)
        assertEquals(0f, MusicFadeCurves.fadeInGain(0f), 1e-4f)
        assertEquals(1f, MusicFadeCurves.fadeInGain(1f), 1e-4f)

        var prevOut = 1.1f
        var prevIn = -0.1f
        for (step in 0..20) {
            val t = step / 20f
            val outGain = MusicFadeCurves.fadeOutGain(t)
            val inGain = MusicFadeCurves.fadeInGain(t)
            assertTrue(outGain <= prevOut)
            assertTrue(inGain >= prevIn)
            // Equal-power property: fadeIn^2 + fadeOut^2 ~= 1
            assertEquals(1f, outGain * outGain + inGain * inGain, 1e-4f)
            prevOut = outGain
            prevIn = inGain
        }
    }
}
