package com.lalilu.lplayer.components

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

data class CoverPalette(
    val base: Color,
    val side: Color = base,
    val shadow: Color = base,
    val reflected: Color = base,
    val sideShare: Float = 1f,
    val accent: Color = base.highlight(),
) {
    internal val sky = base.tint(1f, 103f / 255f)
    internal val bloom = side.tint(1f, minOf(108f / 255f, lightness(base) + (16f + 60f * sideShare) / 255f))
    internal val shade = shadow.mix(base, .16f).tint(.58f, 36f / 255f)
    internal val glow = reflected.tint(.73f, 59f / 255f)
}

// 与预览的 RGB 色场一致，压缩亮度时保留色相。
private fun Color.mix(other: Color, f: Float) = Color(
    red + (other.red - red) * f, green + (other.green - green) * f, blue + (other.blue - blue) * f,
)

private fun Color.tint(gain: Float, limit: Float): Color {
    val y = lightness(this)
    val target = minOf(y * gain, limit)
    val chroma = minOf(
        gain, (gain + target / maxOf(1f / 255f, y)) * .5f,
        target / maxOf(1f / 255f, y - minOf(red, green, blue)),
    )
    fun channel(v: Float) = (target + (v - y) * chroma).coerceIn(0f, 1f)
    return Color(channel(red), channel(green), channel(blue))
}

// 前景色直接按色相拉亮，避免与白色插值把暖色和低饱和度封面冲成灰色。
private fun Color.highlight(): Color {
    val peak = maxOf(red, green, blue)
    val range = peak - minOf(red, green, blue)
    if (range < 12f / 255f) return Color(0xFFE8E8E8)
    val chroma = minOf(.34f, .16f + .4f * range, 3f * range)
    fun channel(v: Float) = 1f - (peak - v) * chroma / range
    return Color(channel(red), channel(green), channel(blue))
}

private class Swatch(val index: Int = -1) {
    var count = 0
    var r = 0f
    var g = 0f
    var b = 0f
    fun add(color: Color) {
        count++
        r += color.red
        g += color.green
        b += color.blue
    }

    fun color() = if (count == 0) Color.Black else Color(r / count, g / count, b / count)
    fun weight() = if (index == 12 && lightness(color()) > 200f / 255f) .24f * count else count.toFloat()
    fun prominence() = (maxOf(r, g, b) - minOf(r, g, b)) * (.5f + lightness(color()))
}

private fun lightness(color: Color) = .23f * color.red + .68f * color.green + .09f * color.blue

/** 取色只读取一次 64 × 64 缩略图。保留暗部面积，降低接近纯白的边框对主色的影响。 */
internal fun ImageBitmap.coverPalette(): CoverPalette {
    val tile = ImageBitmap(64, 64)
    Canvas(tile).drawImageRect(this, srcSize = IntSize(width, height), dstSize = IntSize(64, 64), paint = Paint())
    val pixels = IntArray(64 * 64)
    tile.readPixels(pixels)
    val hues = Array(13) { Swatch(it) }
    val tones = Array(64) { Swatch() }
    for (argb in pixels) {
        val color = Color(argb)
        if (color.alpha < .5f) continue
        val r = color.red
        val g = color.green
        val b = color.blue
        val high = maxOf(r, g, b)
        val delta = high - minOf(r, g, b)
        val hue = if (delta < .047f) 12 else {
            val sector = when (high) {
                r -> (g - b) / delta
                g -> 2f + (b - r) / delta
                else -> 4f + (r - g) / delta
            }
            ((sector * 2).roundToInt() + 12) % 12
        }
        hues[hue].add(color)
        tones[(lightness(color) * 63).roundToInt()].add(color)
    }
    // RGB 累计差已经包含面积权重。忽略极小噪点，向相邻色段过渡以减小分箱边界跳色。
    val dominant = hues.filter { it.index != 12 && it.count >= pixels.size / 100 }.maxByOrNull { it.prominence() }
    var feature = dominant?.color() ?: Color.Gray
    if (dominant != null) {
        for (step in listOf(-1, 1)) {
            val neighbor = hues[(dominant.index + step + 12) % 12]
            feature = feature.mix(neighbor.color(), minOf(.2f, .2f * neighbor.count / dominant.count))
        }
    }
    hues.sortByDescending { it.weight() }
    val main = hues[0]
    if (main.count == 0) return CoverPalette(Color.DarkGray)
    val base = main.color()
    val share = (2f * hues[1].weight() / main.weight()).coerceAtMost(1f)
    val side = base.mix(hues[1].color(), share)
    val reflected = base.mix(hues[2].color(), minOf(.7f, 1.6f * hues[2].weight() / main.weight()))
    var remaining = (tones.sumOf { it.count } / 5).coerceAtLeast(1)
    var shadow = Color.Black
    var count = 0
    for (tone in tones) {
        if (tone.count == 0) continue
        val n = minOf(remaining, tone.count)
        count += n
        shadow = shadow.mix(tone.color(), n.toFloat() / count)
        remaining -= n
        if (remaining == 0) break
    }
    return CoverPalette(base, side, shadow, reflected, share, feature.highlight())
}
