package com.lalilu.lplayer.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.Bitmap
import coil3.request.ImageRequest

internal actual fun ImageRequest.Builder.readableCover() = Unit

actual fun Bitmap.toImageBitmap(): ImageBitmap = asComposeImageBitmap()

@Composable
actual fun BlurBackground(
    modifier: Modifier,
    imageData: () -> Any?,
    onColorPairFetched: (bgColor: Color, contentColor: Color) -> Unit,
    blurProgress: () -> Float
) {
    DefaultBlurBackground(modifier, imageData, onColorPairFetched, blurProgress)
}
