package com.lalilu.lplayer.screen

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.exp

private fun square(x: Float) = x * x

private fun smooth(start: Float, end: Float, x: Float): Float {
    val t = ((x - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// 缓存低分辨率的连续色场，切换模式时只做双线性采样。
private inline fun texture(width: Int, height: Int, pixel: (Float, Float) -> Color): ImageBitmap {
    val bitmap = ImageBitmap(width, height)
    val canvas = Canvas(bitmap)
    val paint = Paint().apply { isAntiAlias = false }
    for (y in 0 until height) {
        for (x in 0 until width) {
            paint.color = pixel((x + .5f) / width, (y + .5f) / height)
            canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
        }
    }
    return bitmap
}

/** 各距离以播放页高度为单位。淡出位置随纵坐标弯曲，左边缘接近视口时才逐步显露。 */
internal fun coverEdgeMask(left: Float, width: Float, space: Float): ImageBitmap {
    val showLeft = smooth(-.2f, .08f, left)
    val rightLimit = minOf(1f, .5f + (space + .14f) / width)
    return texture(96, 64) { x, y ->
        // 下半幅也会完整展开，避免两侧的弧形渐隐在页底提前合拢。
        val arc = square((y - .31f) / .62f)
        val leftEnd = (.30f + .108f * arc) * showLeft
        val l = if (leftEnd <= .001f) 1f else smooth(0f, leftEnd, x)
        // 横向封面遇到窄窗口时，弧线的内收距离也要随右侧可用宽度缩小。
        val end = rightLimit - (rightLimit - .5f) * .288f * arc
        val start = minOf(.565f - .13f * arc, end - .18f)
        val r = 1f - smooth(start, end, x)
        Color.Black.copy(alpha = 1f - l * r)
    }
}

internal class CoverLight(val x: Float, val y: Float, val rx: Float, val ry: Float, val color: Color)

/** 只读取缩小后的封面。取邻域均值，边缘的线条或文字不会被延伸到背景。 */
internal fun sampleCoverLights(cover: ImageBitmap): List<CoverLight> {
    val n = 16
    val tile = ImageBitmap(n, n)
    Canvas(tile).drawImageRect(
        cover, srcSize = IntSize(cover.width, cover.height), dstSize = IntSize(n, n), paint = Paint(),
    )
    val pixels = tile.toPixelMap()
    fun sample(x: Float, y: Float): Color {
        var sum = 0f
        var red = 0f
        var green = 0f
        var blue = 0f
        for (j in 0 until n) for (i in 0 until n) {
            val pixel = pixels[i, j]
            val w = pixel.alpha * exp(-(square(i.toFloat() / n - x) + square(j.toFloat() / n - y)) / .025f)
            red += pixel.red * w
            green += pixel.green * w
            blue += pixel.blue * w
            sum += w
        }
        return if (sum > 0f) Color(red / sum, green / sum, blue / sum) else Color.Transparent
    }
    return listOf(
        CoverLight(-.43f, .04f, .41f, .29f, sample(.12f, .08f)),
        CoverLight(-.34f, .34f, .40f, .24f, sample(.19f, .31f)),
        CoverLight(.35f, .01f, .48f, .22f, sample(.81f, .08f)),
        CoverLight(.32f, .32f, .38f, .22f, sample(.80f, .32f)),
        CoverLight(.15f, .56f, .48f, .21f, sample(.68f, .56f)),
    )
}

/** 以封面中心为原点向两侧铺光，右上方展开，靠近歌词和控制区时收暗。 */
internal fun coverLightField(lights: List<CoverLight>, space: Float, heightFraction: Float): ImageBitmap =
    texture(112, 32) { u, v ->
        val x = (u - .5f) * 3f
        val y = v * heightFraction
        var sum = 0f
        var red = 0f
        var green = 0f
        var blue = 0f
        for (light in lights) {
            val w = light.color.alpha * exp(-.5f * (square((x - light.x) / light.rx) + square((y - light.y) / light.ry)))
            sum += w
            red += light.color.red * w
            green += light.color.green * w
            blue += light.color.blue * w
        }
        if (sum == 0f) return@texture Color.Transparent
        val reach = if (x < 0f) .48f else .42f + .57f * exp(-9f * square(y + .045f))
        val halo = exp(-1.35f * square(maxOf(0f, abs(x) - .16f) / reach))
        val dim = 1f - .98f * smooth(space - .25f, space + .43f, x + .31f * y - .32f * exp(-15f * y * y))
        val bottom = when {
            v < .53f -> 1f
            v < .89f -> 1f - .86f * (v - .53f) / .36f
            else -> .14f * (1f - v) / .11f
        }
        val alpha = bottom * dim * halo * if (x < 0f) .79f else .72f
        Color(red / sum, green / sum, blue / sum, alpha)
    }
