package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Android won't play a music file that also carries a video stream (e.g. album art turned into Theora). */
class MusicFilesTest {
    @Test
    fun musicFilesAreAudioOnlyVorbis() {
        val raw = listOf(
            File("../composeApp/src/androidMain/res/raw"),
            File("composeApp/src/androidMain/res/raw"),
            File("src/main/res/raw"),
            File("app/src/main/res/raw")
        ).first { it.isDirectory }
        val files = raw.listFiles { f -> f.extension == "ogg" }.orEmpty()
        assertTrue(files.size >= 13)
        files.forEach { f ->
            val bytes = f.readBytes()
            val text = String(bytes, Charsets.ISO_8859_1)
            assertTrue("${f.name} has no Vorbis audio", text.contains("\u0001vorbis"))
            assertFalse("${f.name} contains a video stream", text.contains("\u0080theora"))
        }
    }
}
