package com.example.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.DrawableResource

@Composable
expect fun PlatformBackHandler(onBack: () -> Unit)

expect fun currentTimeMillis(): Long

expect val supportsExpansionPacks: Boolean

data class PickedPhoto(
    val androidUriString: String? = null,
    val jpegBytes: ByteArray? = null,
    val suggestedTitle: String? = null
)

data class PickedExpansionZip(
    val androidUriString: String
)

@Composable
expect fun rememberPlatformPhotoPicker(onPicked: (PickedPhoto) -> Unit): () -> Unit

@Composable
expect fun rememberExpansionPackPicker(onPicked: (PickedExpansionZip) -> Unit): () -> Unit

@Composable
expect fun CuratedThumbnailImage(
    drawableRes: DrawableResource,
    contentDescription: String,
    modifier: Modifier = Modifier
)

@Composable
expect fun FileThumbnailImage(
    filePath: String,
    contentDescription: String,
    modifier: Modifier = Modifier
)
