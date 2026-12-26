package com.example

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.ExpansionPackInstallResult
import com.example.data.ExpansionPackStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpansionPackStoreTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun picture(w: Int, h: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun zipFile(name: String, entries: List<Pair<String, ByteArray>>): Uri {
        val file = File(context.cacheDir, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry()
            }
        }
        return Uri.fromFile(file)
    }

    @Test
    fun titlesComeFromFileNames() {
        assertEquals("Venetian Twilight", ExpansionPackStore.titleFromFileName("07 Venetian Twilight"))
        assertEquals("Harbor Beacon", ExpansionPackStore.titleFromFileName("12 - Harbor Beacon"))
        assertEquals("my cool picture", ExpansionPackStore.titleFromFileName("my_cool_picture"))
        assertEquals("2048", ExpansionPackStore.titleFromFileName("2048"))
    }

    @Test
    fun installsPicturesInOrderAndSkipsEverythingElse() = runBlocking {
        val store = ExpansionPackStore(context)
        val uri = zipFile("Winter_Pack.zip", listOf(
            "Winter Pack/10 Frozen Lake.png" to picture(1600, 900, Color.BLUE),
            "Winter Pack/02 Snowy Cabin.jpg" to picture(300, 500, Color.WHITE),
            "readme.txt" to "hello".toByteArray(),
            "__MACOSX/._02 Snowy Cabin.jpg" to byteArrayOf(0, 1, 2),
            "../../outside.png" to picture(64, 64, Color.RED),
            "broken.jpg" to byteArrayOf(1, 2, 3, 4)
        ))
        val result = store.install(uri)
        assertTrue(result.toString(), result is ExpansionPackInstallResult.Installed)
        result as ExpansionPackInstallResult.Installed
        assertEquals("Winter Pack", result.pack.name)
        assertEquals(listOf("Snowy Cabin", "Frozen Lake", "outside"), result.pack.pictures.map { it.title })
        assertEquals(2, result.skipped) // readme.txt + broken.jpg
        // Everything stays inside the pack's own folder, cropped square
        val packDir = File(context.filesDir, "expansions/${result.pack.id}")
        result.pack.pictures.forEach { assertEquals(packDir.canonicalPath, File(it.filePath).parentFile!!.canonicalPath) }
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(result.pack.pictures[1].filePath, opts)
        assertEquals(opts.outWidth, opts.outHeight)
        assertFalse(File(context.filesDir, "outside.png").exists())

        // Installing a zip with the same name replaces the pack
        val again = store.install(zipFile("Winter_Pack.zip", listOf("01 Icicles.png" to picture(200, 200, Color.CYAN))))
        assertTrue((again as ExpansionPackInstallResult.Installed).replaced)
        val packs = store.loadPacks()
        assertEquals(1, packs.size)
        assertEquals(listOf("Icicles"), packs.single().pictures.map { it.title })

        store.remove(packs.single())
        assertTrue(store.loadPacks().isEmpty())
    }

    @Test
    fun rejectsFilesWithNoPictures() = runBlocking {
        val store = ExpansionPackStore(context)
        val notZip = File(context.cacheDir, "notes.zip").apply { writeText("not a zip at all") }
        assertTrue(store.install(Uri.fromFile(notZip)) is ExpansionPackInstallResult.Failed)
        val empty = store.install(zipFile("Empty.zip", listOf("a.txt" to "x".toByteArray())))
        assertTrue(empty is ExpansionPackInstallResult.Failed)
        assertTrue(store.loadPacks().isEmpty())
    }
}
