package com.lalilu.lplayer.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.lalilu.component.LocalWindowActive
import com.lalilu.lplayer.components.CoverPalette
import com.lalilu.lplayer.components.DefaultBlurBackground
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** 只在可见且播放时移动流光。复用低分辨率色场，窗口大小只影响最后一次插值放大。 */
@Composable
internal fun PadAmbientBackground(palette: CoverPalette, moving: Boolean) {
    val sky = animateColorAsState(palette.sky, tween(500), label = "PadSky")
    val bloom = animateColorAsState(palette.bloom, tween(500), label = "PadBloom")
    val shade = animateColorAsState(palette.shade, tween(500), label = "PadShade")
    val glow = animateColorAsState(palette.glow, tween(500), label = "PadGlow")
    val field = remember { LightField() }
    var phase by remember { mutableFloatStateOf(0f) }
    val animate = LocalWindowActive.current && moving
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (isActive) {
            delay(48)
            withFrameMillis {
                phase += (it - last).coerceAtMost(100) * .0003f
                last = it
            }
        }
    }
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val aspect = (size.width / maxOf(size.height, 1f)).coerceIn(.85f, 2.15f)
        field.render(phase, aspect, sky.value, bloom.value, shade.value, glow.value)
        onDrawBehind {
            drawImage(field.bitmap, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.Low)
        }
    })
}

/** 与网页相同的两组流动坐标分别控制色相和亮度。没有周期平铺或长度可能收缩至零的渐变轴。 */
private class LightField {
    val bitmap = ImageBitmap(32, 20)
    private val canvas = Canvas(bitmap)
    private val paint = Paint().apply { isAntiAlias = false }

    fun render(t: Float, aspect: Float, sky: Color, bloom: Color, shade: Color, glow: Color) {
        // 网页画布向视口外延伸 10%，裁掉边缘后只取中间 1/1.2 的区域。
        val scale = 4.35f / 1.2f
        for (y in 0 until bitmap.height) {
            val v = ((y + .5f) / bitmap.height - .5f) * scale
            val drift = .83f * sin(v * 1.12f + t * .86f) + .29f * sin(v * 1.76f - t * .65f)
            for (x in 0 until bitmap.width) {
                val u = ((x + .5f) / bitmap.width - .5f) * scale * aspect
                val a = u + drift + .48f * sin(.92f * u - .83f * v - t * .61f)
                val b = v + .84f * sin(.84f * a + t * .67f) + .28f * cos(1.47f * u - .78f * v + t * .71f)
                val hue = .5f + .5f * sin(.84f * a + .56f * b + t * .42f + .74f * sin(.81f * b - t * .95f))
                val light = .5f + .5f * cos(1.14f * b - .5f * a - t * .72f + .54f * sin(.65f * a + .93f * t))
                fun channel(dark: Float, reflected: Float, primary: Float, secondary: Float): Float {
                    val low = dark + (reflected - dark) * hue
                    val high = primary + (secondary - primary) * hue
                    return low + (high - low) * (.06f + .91f * light)
                }
                paint.color = Color(
                    channel(shade.red, glow.red, sky.red, bloom.red),
                    channel(shade.green, glow.green, sky.green, bloom.green),
                    channel(shade.blue, glow.blue, sky.blue, bloom.blue),
                )
                canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
            }
        }
    }
}

@Composable
internal fun PadCover(layout: PadPlayerLayout, mix: State<Float>, sink: State<Float>, coverData: () -> Any?, onPalette: (CoverPalette) -> Unit) {
    val fraction = mix.value
    // 先把合成区域限制到视口，再绘制超出窗口的方图。遮罩以视口为坐标系，不跟图片尺寸变化。
    val mask = if (fraction <= 0f) Modifier else Modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val soft = Color.Black.copy(alpha = .86f * fraction)
            val clear = Color.Black.copy(alpha = fraction)
            val right = Brush.horizontalGradient(0.26f to Color.Transparent, .54f to soft, .65f to clear)
            val bottom = Brush.verticalGradient(
                .53f to Color.Transparent, .89f to soft, 1f to clear,
                endY = (layout.controlsTop + layout.sink * sink.value).toPx().coerceAtLeast(1f),
            )
            onDrawWithContent {
                drawContent()
                drawRect(right, blendMode = BlendMode.DstOut)
                drawRect(bottom, blendMode = BlendMode.DstOut)
            }
        }
    DefaultBlurBackground(
        modifier = Modifier.fillMaxSize().then(mask).layout { measurable, constraints ->
            val side = lerp(layout.side, layout.immersiveSize, fraction).roundToPx().coerceAtLeast(1)
            val x = lerp(layout.center - layout.side / 2, layout.immersiveX, fraction).roundToPx()
            val y = lerp(layout.artTop, layout.immersiveY, fraction).roundToPx()
            val art = measurable.measure(Constraints.fixed(side, side))
            layout(constraints.maxWidth, constraints.maxHeight) { art.place(x, y) }
        }.clip(RoundedCornerShape(layout.side * (.05f * (1f - fraction)))),
        imageData = coverData,
        onColorPairFetched = { _, _ -> },
        blurProgress = { 0f },
        onWidePalette = onPalette,
    )
}
