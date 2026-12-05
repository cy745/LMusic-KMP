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

package com.lalilu.preview

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.ColorImage
import coil3.Image

/**
 * Kotlin/Native 桌面端（mingwX64）的占位实现，与 Web 一致：
 * 错误态用纯色图代替（把堆栈画进位图在 native 上不划算），网络兜底加载直接返回 null。
 */
actual fun createErrorBitmap(message: String): Image = ColorImage(Color.Red.toArgb())

actual fun loadNetBitmap(url: String): Image? = null
