@file:OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)

package com.example.platform

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.engine.JigsawPlatformSlicer
import com.example.ui.theme.BrassGold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment

@Composable
actual fun PlatformBackHandler(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
}

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual val supportsExpansionPacks: Boolean = true

@Composable
actual fun rememberPlatformPhotoPicker(onPicked: (PickedPhoto) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onPicked(PickedPhoto(androidUriString = uri.toString()))
            }
        }
    )
    return {
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}

@Composable
actual fun rememberExpansionPackPicker(onPicked: (PickedExpansionZip) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onPicked(PickedExpansionZip(androidUriString = uri.toString()))
            }
        }
    )
    return {
        launcher.launch(
            arrayOf("application/zip", "application/x-zip-compressed", "application/x-zip", "multipart/x-zip", "application/octet-stream")
        )
    }
}

private object AndroidThumbnailCache {
    private val cache = LruCache<DrawableResource, ImageBitmap>(64)

    fun get(res: DrawableResource): ImageBitmap? = cache.get(res)

    fun put(res: DrawableResource, bitmap: ImageBitmap) {
        cache.put(res, bitmap)
    }
}

private object AndroidFileThumbnailCache {
    private val cache = LruCache<String, ImageBitmap>(48)

    fun get(path: String): ImageBitmap? = cache.get(path)

    fun put(path: String, bitmap: ImageBitmap) {
        cache.put(path, bitmap)
    }
}

@Composable
actual fun CuratedThumbnailImage(
    drawableRes: DrawableResource,
    contentDescription: String,
    modifier: Modifier
) {
    var bitmap by remember(drawableRes) { mutableStateOf(AndroidThumbnailCache.get(drawableRes)) }

    LaunchedEffect(drawableRes) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = getDrawableResourceBytes(getSystemResourceEnvironment(), drawableRes)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (maxSide / (sample * 2) >= 320) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AndroidThumbnailCache.put(drawableRes, loaded)
                bitmap = loaded
            }
        }
    }

    val currentBitmap = bitmap
    if (currentBitmap != null) {
        Image(
            bitmap = currentBitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = contentDescription,
                tint = BrassGold.copy(alpha = 0.45f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
actual fun FileThumbnailImage(
    filePath: String,
    contentDescription: String,
    modifier: Modifier
) {
    var bitmap by remember(filePath) { mutableStateOf(AndroidFileThumbnailCache.get(filePath)) }
    LaunchedEffect(filePath) {
        if (bitmap == null) {
            val loaded = JigsawPlatformSlicer.loadCustomThumbnail(filePath, 320)
            if (loaded != null) {
                AndroidFileThumbnailCache.put(filePath, loaded)
                bitmap = loaded
            }
        }
    }
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}
