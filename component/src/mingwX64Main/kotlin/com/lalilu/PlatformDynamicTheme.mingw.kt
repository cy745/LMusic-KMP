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
package com.lalilu

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/**
 * Kotlin/Native 桌面端（mingwX64）的主题实现。
 *
 * `material-kolor` 没有 Windows 制品（它有 macOS / iOS 原生），
 * 这里退化为：以种子色作为主色，直接构造 M3 配色，不做 Material You 的 HCT 量化。
 *
 * **视觉差异**：其他平台的配色调和与层级色是 material-kolor 按 Material You 算法算出来的，
 * 这里只是单色推导，观感会更「平」。功能不受影响。
 */
@Composable
internal actual fun PlatformDynamicTheme(
    seedColor: Color,
    typography: Typography,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    val colorScheme = remember(seedColor, isDark) {
        if (isDark) {
            darkColorScheme(
                primary = seedColor,
                secondary = seedColor.copy(alpha = 0.8f),
                tertiary = seedColor,
            )
        } else {
            lightColorScheme(
                primary = seedColor,
                secondary = seedColor.copy(alpha = 0.8f),
                tertiary = seedColor,
            )
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content,
    )
}
