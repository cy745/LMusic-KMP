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

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 从封面图里取主题色。
 *
 * Android / JVM / iOS / Web 走 material-kolor 的 `themeColorOrNull`；
 * mingwX64 没有它的制品，返回 null（调用方回落到 `Color.DarkGray`）。
 *
 * 见 `docs/desktop-native-migration.md` 第十四节。
 */
internal expect fun ImageBitmap.themeColorOrNullLocal(maxColors: Int = 8): Color?
