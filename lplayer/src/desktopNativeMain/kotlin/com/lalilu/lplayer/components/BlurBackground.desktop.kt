/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lalilu.lplayer.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.Bitmap
import coil3.request.ImageRequest

/**
 * Kotlin/Native 桌面端：端口自带 Skia（`ui-skiko`），
 * 与 JVM 一样走 `asComposeImageBitmap`，模糊背景复用 [DefaultBlurBackground]。
 */
internal actual fun ImageRequest.Builder.readableCover() = Unit

actual fun Bitmap.toImageBitmap() = asComposeImageBitmap()

@Composable
actual fun BlurBackground(
    modifier: Modifier,
    imageData: () -> Any?,
    onColorPairFetched: (bgColor: Color, contentColor: Color) -> Unit,
    blurProgress: () -> Float
) {
    DefaultBlurBackground(modifier, imageData, onColorPairFetched, blurProgress)
}
