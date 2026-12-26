@file:OptIn(ExperimentalWasmJsInterop::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.example.platform

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.engine.JigsawPlatformSlicer
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.io.encoding.Base64
import kotlin.js.ExperimentalWasmJsInterop

private fun jsNowMillis(): Double = js("Date.now()")

private fun jsOpenBrowserPhotoPicker(onResult: (String, String) -> Unit): Unit = js(
    """
    (() => {
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = 'image/*';
        input.style.display = 'none';
        input.onchange = () => {
            const file = input.files && input.files[0];
            if (!file) return;
            const reader = new FileReader();
            reader.onload = () => {
                const img = new Image();
                img.onload = () => {
                    try {
                        const target = 1080;
                        const side = Math.min(img.naturalWidth || img.width, img.naturalHeight || img.height);
                        const sx = Math.max(0, Math.floor(((img.naturalWidth || img.width) - side) / 2));
                        const sy = Math.max(0, Math.floor(((img.naturalHeight || img.height) - side) / 2));
                        const canvas = document.createElement('canvas');
                        canvas.width = target;
                        canvas.height = target;
                        const ctx = canvas.getContext('2d');
                        ctx.drawImage(img, sx, sy, side, side, 0, 0, target, target);
                        const dataUrl = canvas.toDataURL('image/jpeg', 0.88);
                        const comma = dataUrl.indexOf(',');
                        const b64 = comma >= 0 ? dataUrl.slice(comma + 1) : '';
                        const cleanName = (file.name || '').replace(/\.[^.]+$/, '');
                        if (b64) onResult(b64, cleanName);
                    } catch (e) {}
                };
                img.src = String(reader.result || '');
            };
            reader.readAsDataURL(file);
        };
        document.body.appendChild(input);
        input.click();
        setTimeout(() => { if (input.parentNode) input.parentNode.removeChild(input); }, 60000);
    })()
    """
)

@Composable
actual fun PlatformBackHandler(onBack: () -> Unit) {
    // Browser navigation uses the top-bar back button.
}

actual fun currentTimeMillis(): Long = jsNowMillis().toLong()

actual val supportsExpansionPacks: Boolean = false

@Composable
actual fun rememberPlatformPhotoPicker(onPicked: (PickedPhoto) -> Unit): () -> Unit {
    val latestOnPicked = rememberUpdatedState(onPicked)
    return {
        jsOpenBrowserPhotoPicker { base64Jpeg, title ->
            val bytes = runCatching { Base64.decode(base64Jpeg) }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                latestOnPicked.value(
                    PickedPhoto(
                        jpegBytes = bytes,
                        suggestedTitle = title.ifBlank { null }
                    )
                )
            }
        }
    }
}

@Composable
actual fun rememberExpansionPackPicker(onPicked: (PickedExpansionZip) -> Unit): () -> Unit = { }

@Composable
actual fun CuratedThumbnailImage(
    drawableRes: DrawableResource,
    contentDescription: String,
    modifier: Modifier
) {
    Image(
        painter = painterResource(drawableRes),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

@Composable
actual fun FileThumbnailImage(
    filePath: String,
    contentDescription: String,
    modifier: Modifier
) {
    var bitmap by remember(filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(filePath) {
        bitmap = JigsawPlatformSlicer.loadCustomThumbnail(filePath, 320)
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
