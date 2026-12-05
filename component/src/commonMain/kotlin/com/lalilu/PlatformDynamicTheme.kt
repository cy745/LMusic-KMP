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

/**
 * 由种子色生成主题的宿主。
 *
 * Android / JVM / iOS / Web 走 material-kolor 的 `DynamicMaterialTheme`（Material You 配色）；
 * mingwX64 没有 material-kolor 的制品，退化为由种子色直接推导的静态配色。
 *
 * 抽出这一层的原因见 `docs/desktop-native-migration.md` 第十四节。
 */
@Composable
internal expect fun PlatformDynamicTheme(
    seedColor: Color,
    typography: Typography,
    isDark: Boolean,
    content: @Composable () -> Unit,
)
