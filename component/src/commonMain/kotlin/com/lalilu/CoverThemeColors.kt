package com.lalilu

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

data class CoverThemeColors(val paper: Color, val title: Color, val accent: Color)
data class PlaybackColors(val progress: Color, val time: Color)

internal fun Color.isNeutralCover() = maxOf(red, green, blue) - minOf(red, green, blue) < 12f / 255f

// 固定封面的色相，按目标相对亮度选色，避免明亮封面在浅色底上失去对比。
private fun Color.tone(chroma: Float, target: Float, iterations: Int = 12): Color {
    val low = minOf(red, green, blue)
    val range = maxOf(red, green, blue) - low
    val neutral = isNeutralCover()
    var lower = -1f
    var upper = 1f
    var result = Color.Gray
    repeat(iterations) {
        val mid = (lower + upper) / 2f
        fun channel(v: Float): Float {
            val hue = if (neutral) .5f else (v - low) / range
            return (mid + hue * chroma).coerceIn(0f, 1f)
        }
        result = Color(channel(red), channel(green), channel(blue))
        if (result.luminance() < target) lower = mid else upper = mid
    }
    return result
}

fun playbackColors(feature: Color, dark: Boolean): PlaybackColors {
    // 低饱和封面按原色差减弱着色，避免灰色封面被放大成鲜艳的色调。
    val range = maxOf(feature.red, feature.green, feature.blue) - minOf(feature.red, feature.green, feature.blue)
    val scale = if (feature.isNeutralCover()) 0f else minOf(1f / 255f, range / 68f)
    return if (dark) PlaybackColors(
        progress = feature.tone(63f * scale, .073f, 16),
        time = feature.tone(70f * scale, .695f, 16),
    ) else PlaybackColors(
        progress = feature.tone(84f * scale, .535f, 16),
        time = feature.tone(76f * scale, .068f, 16),
    )
}

fun coverThemeColors(feature: Color, dark: Boolean): CoverThemeColors {
    val range = maxOf(feature.red, feature.green, feature.blue) - minOf(feature.red, feature.green, feature.blue)
    val saturation = minOf(1f, range * 3.4f)
    return if (dark) CoverThemeColors(
        paper = feature.tone(.06f + .105f * saturation, .039f).copy(alpha = .38f).compositeOver(Color(0xFF2B2B31)),
        title = Color(0xFFF6F6F8),
        accent = feature.coverHighlight(),
    ) else CoverThemeColors(
        paper = feature.tone(.075f + .135f * saturation, .86f).copy(alpha = .25f).compositeOver(Color(0xFFFDFCFF)),
        title = feature.tone(.048f + .045f * saturation, .021f),
        accent = feature.tone(.12f + .36f * saturation, .133f),
    )
}

// 前景色直接按色相拉亮，避免与白色插值把暖色和低饱和度封面冲成灰色。
fun Color.coverHighlight(): Color {
    val peak = maxOf(red, green, blue)
    val range = peak - minOf(red, green, blue)
    if (isNeutralCover()) return Color(0xFFE8E8E8)
    val chroma = minOf(.34f, .16f + .4f * range, 3f * range)
    fun channel(v: Float) = 1f - (peak - v) * chroma / range
    return Color(channel(red), channel(green), channel(blue))
}
