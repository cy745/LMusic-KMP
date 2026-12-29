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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

@Composable
internal fun PlatformDynamicTheme(
    seedColor: Color,
    typography: Typography,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    val scheme = remember(seedColor, isDark) { coverColorScheme(seedColor, isDark) }
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

internal fun coverColorScheme(seedColor: Color, isDark: Boolean): ColorScheme {
    val base = dynamicColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        style = if (seedColor.isNeutralCover()) PaletteStyle.Monochrome else PaletteStyle.TonalSpot,
    )
    val accent = coverThemeColors(seedColor, isDark).accent
    val ink = if (isDark) Color(0xFF1A1721) else Color.White
    // 保留 Material 的表面明暗层次，所有层使用相同比例的封面色。
    val tint = accent.copy(alpha = if (isDark) .04f else .035f)
    val surface = tint.compositeOver(base.surface)
    val secondary = base.onSurface.copy(alpha = .32f).compositeOver(accent)
    fun container(color: Color) = color.copy(alpha = if (isDark) .22f else .16f).compositeOver(surface)
    fun label(color: Color) = if (isDark) Color.White.copy(alpha = .24f).compositeOver(color)
        else Color.Black.copy(alpha = .22f).compositeOver(color)

    return base.copy(
        primary = accent,
        onPrimary = ink,
        primaryContainer = container(accent),
        onPrimaryContainer = label(accent),
        secondary = secondary,
        onSecondary = ink,
        secondaryContainer = container(secondary),
        onSecondaryContainer = label(secondary),
        surfaceTint = accent,
        background = tint.compositeOver(base.background),
        surface = surface,
        surfaceVariant = tint.compositeOver(base.surfaceVariant),
        surfaceDim = tint.compositeOver(base.surfaceDim),
        surfaceBright = tint.compositeOver(base.surfaceBright),
        surfaceContainerLowest = tint.compositeOver(base.surfaceContainerLowest),
        surfaceContainerLow = tint.compositeOver(base.surfaceContainerLow),
        surfaceContainer = tint.compositeOver(base.surfaceContainer),
        surfaceContainerHigh = tint.compositeOver(base.surfaceContainerHigh),
        surfaceContainerHighest = tint.compositeOver(base.surfaceContainerHighest),
    )
}

@Composable
fun rememberPlaybackColors(feature: Color): PlaybackColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    return remember(feature, dark) { playbackColors(feature, dark) }
}

// 与宽屏播放页的强调色同步。只发布一次 ColorScheme，避免在切歌时逐帧重组整棵页面树。
@Composable
fun animateThemeColor(target: Color) = key(MaterialTheme.colorScheme.surface.luminance() < .5f) {
    // 深浅模式切换时重置动画，避免文字和背景在中途变成相同的灰色。
    animateColorAsState(target, tween(500), label = "CoverThemeColor")
}

@Composable
fun Modifier.themeBackground(color: Color = MaterialTheme.colorScheme.background): Modifier {
    val fill = animateThemeColor(color)
    return drawBehind { drawRect(fill.value) }
}
