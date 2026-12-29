package com.lalilu.lplayer.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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

/** 只移动封面下方的色场。复用低分辨率位图，窗口大小只影响最后一次插值放大。 */
@Composable
internal fun PadAmbientBackground(palette: CoverPalette, moving: Boolean) {
    val sky = animateColorAsState(palette.sky, tween(500), label = "PadSky")
    val bloom = animateColorAsState(palette.bloom, tween(500), label = "PadBloom")
    val shade = animateColorAsState(palette.shade, tween(500), label = "PadShade")
    val glow = animateColorAsState(palette.glow, tween(500), label = "PadGlow")
    val field = remember { LightField() }
    var phase by remember { mutableFloatStateOf(0f) }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val animate = LocalWindowActive.current && moving && motionScale?.scaleFactor != 0f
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
internal fun PadCover(
    layout: PadPlayerLayout,
    mix: State<Float>,
    sink: State<Float>,
    coverData: () -> Any?,
    onPalette: (CoverPalette) -> Unit,
) {
    DefaultBlurBackground(
        modifier = Modifier.fillMaxSize(),
        imageData = coverData,
        imageModifier = { cover -> immersiveArtwork(layout, cover, mix, sink) },
        onColorPairFetched = { _, _ -> },
        blurProgress = { 0f },
        onWidePalette = onPalette,
    )
}

@Composable
private fun BoxWithConstraintsScope.immersiveArtwork(
    layout: PadPlayerLayout,
    cover: ImageBitmap?,
    mix: State<Float>,
    sink: State<Float>,
): Modifier {
    val ratio = if (cover == null) 1f else cover.width.toFloat() / cover.height
    val pageHeight = maxHeight.coerceAtLeast(1.dp)
    val compactHeight = layout.compactCoverHeight.coerceIn(1.dp, pageHeight)
    // 和歌曲信息下移共用同一个进度。顶边和水平中心固定，唤醒时可从当前尺寸收回。
    fun artworkHeight() = lerp(compactHeight, pageHeight, sink.value)
    // 超宽原图只测量视口及两侧余量，其余由 Image 的 Crop 居中处理。
    fun artworkWidth(height: Dp) = minOf(height * ratio, maxWidth * 2).coerceAtLeast(1.dp)
    val center = layout.leftInset + layout.wideCenter
    val lyrics = layout.leftInset + layout.width / 2 + 42.dp
    val space = (lyrics - center) / pageHeight
    // 用最靠内的左边缘和最靠近歌词的右边缘确定遮罩，缩放时复用同一张纹理。
    val mask = remember(center, compactHeight, pageHeight, maxWidth, ratio, space) {
        val left = (center - artworkWidth(compactHeight) / 2) / compactHeight
        coverEdgeMask(left, artworkWidth(pageHeight) / pageHeight, space)
    }
    val lights = remember(cover) { cover?.let { sampleCoverLights(it) } }
    val glow = remember(lights, space, compactHeight, pageHeight) {
        lights?.let { coverLightField(it, space, compactHeight / pageHeight) }
    }

    // 图片和按钮共用一条移动轴。布局始终占满播放页，只改变图片自身的尺寸和位置。
    return Modifier.drawBehind {
        if (glow != null && mix.value > 0f) {
            drawImage(
                glow,
                dstOffset = IntOffset((center - pageHeight * 1.5f).roundToPx(), 0),
                dstSize = IntSize((pageHeight * 3).roundToPx(), artworkHeight().roundToPx()),
                alpha = mix.value,
                filterQuality = FilterQuality.Low,
            )
        }
    }.layout { measurable, constraints ->
        val t = mix.value
        val targetHeight = artworkHeight()
        val width = lerp(layout.side, artworkWidth(targetHeight), t).roundToPx().coerceAtLeast(1)
        val height = lerp(layout.side, targetHeight, t).roundToPx().coerceAtLeast(1)
        val x = (layout.leftInset + lerp(layout.center, layout.wideCenter, t)).roundToPx() - width / 2
        val y = lerp(layout.artTop, 0.dp, t).roundToPx()
        val art = measurable.measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) { art.place(x, y) }
    }.graphicsLayer {
        shape = RoundedCornerShape(layout.side * (.05f * (1f - mix.value)))
        clip = true
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithCache {
        val t = mix.value
        if (t == 0f) return@drawWithCache onDrawWithContent { drawContent() }

        // 遮罩跟随原图缩放。外缘先柔化，收回时等方形基本归位再恢复清晰的圆角。
        val remaining = 1f - t
        val strength = 1f - remaining * remaining * remaining
        val progress = sink.value
        // 展开后白色歌名落在原图上，局部压暗亮部，保留底部图案。
        val shade = if (progress > 0f) Brush.verticalGradient(
            .54f to Color.Transparent,
            .83f to Color.Black.copy(alpha = .40f * progress),
            1f to Color.Black.copy(alpha = .24f * progress),
        ) else null
        val bottom = Brush.verticalGradient(
            .53f to Color.Transparent,
            .89f to Color.Black.copy(alpha = .86f - .32f * progress),
            1f to Color.Black.copy(alpha = .86f - .50f * progress),
        )
        // 图片下沿尚在视口内时保留软边，抵达页底时刚好展开，露出封面底部。
        val edgeStart = size.height * (.89f + .11f * progress)
        val lowerEdge = if (edgeStart < size.height) Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black), startY = edgeStart,
        ) else null
        val feather = minOf(.14f, t * .46f, remaining * .72f)
        val edge = Color.Black.copy(alpha = minOf(1f, t * 5f))
        // 过渡中主遮罩尚未完全生效，四边同时柔化，避免右侧和底部露出移动的矩形边界。
        val stops = if (feather > 0f) arrayOf(
            0f to edge, feather to Color.Transparent,
            1f - feather to Color.Transparent, 1f to edge,
        ) else null
        val vertical = stops?.let { Brush.verticalGradient(*it) }
        val horizontal = stops?.let { Brush.horizontalGradient(*it) }
        onDrawWithContent {
            drawContent()
            if (shade != null) drawRect(shade, alpha = strength, blendMode = BlendMode.SrcAtop)
            drawImage(
                mask, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                alpha = strength, blendMode = BlendMode.DstOut, filterQuality = FilterQuality.Low,
            )
            drawRect(bottom, alpha = strength, blendMode = BlendMode.DstOut)
            if (lowerEdge != null) drawRect(lowerEdge, alpha = strength, blendMode = BlendMode.DstOut)
            if (vertical != null) drawRect(vertical, blendMode = BlendMode.DstOut)
            if (horizontal != null) drawRect(horizontal, blendMode = BlendMode.DstOut)
        }
    }
}
