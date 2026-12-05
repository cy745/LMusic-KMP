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

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.materialkolor.DynamicMaterialTheme

/**
 * Android / JVM / iOS / Web：保持原有的 Material You 配色行为，与迁移前完全一致。
 */
@Composable
internal actual fun PlatformDynamicTheme(
    seedColor: Color,
    typography: Typography,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    DynamicMaterialTheme(
        seedColor = seedColor,
        typography = typography,
        isDark = isDark,
        // 全局主题只发布最终颜色；需要过渡的视觉元素在局部绘制阶段读取动画 State。
        animate = false,
        content = content,
    )
}
