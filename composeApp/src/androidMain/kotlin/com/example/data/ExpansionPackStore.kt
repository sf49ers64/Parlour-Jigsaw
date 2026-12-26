package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.engine.AndroidPhotoImporter
import com.example.model.CustomPuzzle
import com.example.model.ExpansionPack
import com.example.platform.PickedExpansionZip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Expansion packs: a zip of pictures the player installs into the Parlour Collection.
 */
class ExpansionPackStore(private val context: Context) : ExpansionPackRepository {

    private fun rootDir(): File = File(context.filesDir, "expansions").apply { if (!exists()) mkdirs() }

    override suspend fun loadPacks(): List<ExpansionPack> = withContext(Dispatchers.IO) {
        rootDir().listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            .orEmpty()
            .mapNotNull { readPack(it) }
            .sortedBy { it.name.lowercase() }
    }

    private fun readPack(dir: File): ExpansionPack? {
        val name = File(dir, NAME_FILE).takeIf { it.exists() }?.readText()?.trim()?.ifBlank { null } ?: dir.name
        val pictures = dir.listFiles { f -> f.isFile && f.extension.equals("jpg", ignoreCase = true) }
            .orEmpty()
            .sortedWith(compareBy<File>({ leadingNumber(it.nameWithoutExtension) ?: Int.MAX_VALUE }, { it.name.lowercase() }))
            .let { files ->
                val seen = HashSet<String>()
                files.map { file ->
                    var key = slug(file.nameWithoutExtension).ifBlank { "picture" }
                    var n = 2
                    val base = key
                    while (!seen.add(key)) key = "$base-${n++}"
                    file to key
                }
            }
            .map { (file, key) ->
                CustomPuzzle(
                    id = "exp_${dir.name}_$key",
                    title = titleFromFileName(file.nameWithoutExtension),
                    filePath = file.absolutePath,
                    addedAtMillis = file.lastModified(),
                    packName = name
                )
            }
        if (pictures.isEmpty()) return null
        return ExpansionPack(id = dir.name, name = name, pictures = pictures)
    }

    override suspend fun install(picked: PickedExpansionZip): ExpansionPackInstallResult {
        val uri = runCatching { Uri.parse(picked.androidUriString) }.getOrNull()
            ?: return ExpansionPackInstallResult.Failed("Couldn't open that file.")
        return install(uri)
    }

    suspend fun install(uri: Uri): ExpansionPackInstallResult = withContext(Dispatchers.IO) {
        val packName = displayName(uri)
            ?.substringBeforeLast('.')
            ?.replace('_', ' ')
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.ifBlank { null }
            ?: "Expansion Pack"
        val packId = slug(packName).ifBlank { "pack" }
        val root = rootDir()
        val staging = File(root, ".installing-$packId")
        staging.deleteRecursively()
        staging.mkdirs()

        var saved = 0
        var skipped = 0
        var totalBytes = 0L
        val usedNames = HashSet<String>()
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext ExpansionPackInstallResult.Failed("Couldn't open that file.")
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var sawEntry = false
                while (true) {
                    val entry = zip.nextEntry ?: break
                    sawEntry = true
                    if (entry.isDirectory) continue
                    val baseName = entry.name.substringAfterLast('/').substringAfterLast('\\')
                    val ext = baseName.substringAfterLast('.', "").lowercase()
                    if (baseName.startsWith(".") || entry.name.startsWith("__MACOSX")) continue
                    if (ext !in PICTURE_EXTENSIONS) { skipped++; continue }
                    if (saved >= MAX_PICTURES) { skipped++; continue }

                    val bytes = readLimited(zip, MAX_PICTURE_BYTES)
                    if (bytes == null) { skipped++; continue }
                    totalBytes += bytes.size
                    if (totalBytes > MAX_PACK_BYTES) {
                        return@withContext ExpansionPackInstallResult.Failed("That pack is too large (over 1 GB of pictures).")
                    }

                    var stem = safeFileStem(baseName.substringBeforeLast('.'))
                    if (stem.isBlank()) stem = "Picture ${saved + 1}"
                    var candidate = stem
                    var n = 2
                    while (!usedNames.add(candidate.lowercase())) candidate = "$stem ${n++}"
                    val dest = File(staging, "$candidate.jpg")
                    if (AndroidPhotoImporter.decodeAndSaveImageBytes(bytes, dest.absolutePath)) saved++
                    else { dest.delete(); skipped++ }
                }
                if (!sawEntry) return@withContext ExpansionPackInstallResult.Failed("That file isn't a zip file.")
            }
            if (saved == 0) {
                return@withContext ExpansionPackInstallResult.Failed("No pictures were found in that zip.")
            }
            File(staging, NAME_FILE).writeText(packName)

            val finalDir = File(root, packId)
            val replaced = finalDir.exists()
            finalDir.deleteRecursively()
            if (!staging.renameTo(finalDir)) {
                return@withContext ExpansionPackInstallResult.Failed("Couldn't save the pack. Please try again.")
            }
            val pack = readPack(finalDir)
                ?: return@withContext ExpansionPackInstallResult.Failed("No pictures were found in that zip.")
            ExpansionPackInstallResult.Installed(pack, skipped, replaced)
        } catch (_: java.util.zip.ZipException) {
            ExpansionPackInstallResult.Failed("That file isn't a zip file, or it's damaged.")
        } catch (_: OutOfMemoryError) {
            ExpansionPackInstallResult.Failed("A picture in that pack is too large to load.")
        } catch (_: Exception) {
            ExpansionPackInstallResult.Failed("Couldn't install that pack. Please try another file.")
        } finally {
            staging.deleteRecursively()
        }
    }

    override suspend fun remove(pack: ExpansionPack) = withContext(Dispatchers.IO) {
        File(rootDir(), pack.id).deleteRecursively()
        Unit
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) {
                while (input.read(buf) >= 0) { }
                return null
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        private const val NAME_FILE = "pack-name.txt"
        private const val MAX_PICTURES = 500
        private const val MAX_PICTURE_BYTES = 40 * 1024 * 1024
        private const val MAX_PACK_BYTES = 1024L * 1024 * 1024
        private val PICTURE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif")

        fun titleFromFileName(stem: String): String {
            val cleaned = stem.replace('_', ' ')
                .replace(Regex("^\\s*\\d+\\s*[-._)]?\\s+"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned.ifBlank { stem.trim().ifBlank { "Picture" } }
        }

        fun leadingNumber(stem: String): Int? = Regex("^\\s*(\\d{1,6})").find(stem)?.groupValues?.get(1)?.toIntOrNull()

        fun slug(text: String): String = text.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)

        fun safeFileStem(text: String): String = text
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(80)
    }
}
