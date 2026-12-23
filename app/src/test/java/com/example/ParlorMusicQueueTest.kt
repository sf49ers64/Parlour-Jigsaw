package com.example

import com.example.audio.GameplayShuffleBag
import com.example.audio.ParlorMusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ParlorMusicQueueTest {

    @Test
    fun `never repeats the same track back to back across cycles`() {
        val bag = GameplayShuffleBag(
            shuffler = { it } // deterministic order forces worst-case boundary collision if unhandled
        )
        val played = (1..24).map { bag.next() }
        for (i in 1 until played.size) {
            assertNotEquals("Track repeated at index $i", played[i - 1], played[i])
        }
        // First cycle covers every gameplay track once
        assertEquals(ParlorMusicTrack.gameplayTracks.toSet(), played.take(ParlorMusicTrack.gameplayTracks.size).toSet())
    }

    @Test
    fun `gameplay shuffle excludes the main menu overture`() {
        val bag = GameplayShuffleBag()
        val played = (1..30).map { bag.next() }
        assertFalse(played.any { it.isMenuOnly })
        assertFalse(played.contains(ParlorMusicTrack.GRAND_OVERTURE))
    }
}
