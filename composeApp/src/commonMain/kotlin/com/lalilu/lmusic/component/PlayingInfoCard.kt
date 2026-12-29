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

package com.lalilu.lmusic.component

import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import com.lalilu.RemixIcon
import com.lalilu.animateThemeColor
import com.lalilu.coverThemeColors
import com.lalilu.extensions.fadeEdge
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.rememberMediaCoverRequest
import com.lalilu.lmusic.getPlatform
import org.jetbrains.compose.resources.vectorResource

private val TextEdge = 9.dp
private fun cardButtonWidth(touch: Boolean) = if (touch) 48.dp else 44.dp

@Composable
fun PlayingInfoCard(
    modifier: Modifier = Modifier,
    feature: Color = Color.Gray,
    currentPlaying: () -> LAudio? = { null },
    currentProgress: () -> Float = { 0f },
    durationMs: Long = 0L,
    onSeek: (Long) -> Unit = {},
    isPlaying: () -> Boolean = { false },
    hasNext: () -> Boolean = { false },
    onClickPlayPause: () -> Unit = {},
    onClickNext: () -> Unit = {},
    touch: Boolean = getPlatform().prefersTouch,
    onClick: () -> Unit = {}
) {
    val item = currentPlaying()
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val colors = remember(feature, dark) { coverThemeColors(feature, dark) }
    val paper by animateThemeColor(colors.paper)
    val accent by animateThemeColor(colors.accent)
    val title by animateThemeColor(colors.title)

    Box(modifier.fillMaxHeight().widthIn(max = 240.dp).background(paper)) {
        CardSeekArea(
            playbackId = item?.playbackId,
            durationMs = durationMs,
            progress = currentProgress,
            accent = accent,
            paper = paper,
            onSeek = onSeek,
            onClick = onClick,
        ) {
            AnimatedContent(
                targetState = item,
                transitionSpec = { slideInVertically { -it } togetherWith slideOutVertically { it } },
                label = "PlayingInfo",
            ) { playing ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    if (playing != null) CardArtwork(playing, paper)
                    Column(
                        Modifier.fillMaxWidth().padding(start = 60.dp - TextEdge, end = cardButtonWidth(touch) * 2),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        CardMarquee(playing?.title ?: "Unknown", title, title = true)
                        CardMarquee(playing?.subtitle ?: "Unknown", title.copy(alpha = .77f))
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.CenterEnd)) {
            CardButton(touch, accent, enabled = item != null, playing = isPlaying(), onClick = onClickPlayPause)
            CardButton(touch, accent, enabled = hasNext(), playing = null, onClick = onClickNext)
        }
    }
}

@Composable
private fun CardArtwork(playing: LAudio, paper: Color) {
    // 按整张卡片的尺寸请求一次封面，背景和左侧原图共享同一个 painter。
    val context = LocalPlatformContext.current
    val cover = rememberMediaCoverRequest(playing)
    val size = rememberConstraintsSizeResolver()
    val request = remember(context, cover, size) {
        ImageRequest.Builder(context).data(cover).size(size).build()
    }
    val painter = rememberAsyncImagePainter(request, contentScale = ContentScale.Crop)
    Image(
        painter = painter,
        contentDescription = null,
        modifier = Modifier.fillMaxSize().then(size),
        contentScale = ContentScale.Crop,
        colorFilter = remember(paper) { cardTextureFilter(paper) },
    )
    Image(
        painter = painter,
        contentDescription = null,
        modifier = Modifier.fillMaxHeight().aspectRatio(1f).cardCoverFade(),
        contentScale = ContentScale.Crop,
    )
}

private fun cardTextureFilter(paper: Color): ColorFilter {
    // 只取封面明度与底色相乘。浅底压暗阴影，深底给高光留出空间，随底色连续过渡。
    val peak = maxOf(paper.red, paper.green, paper.blue)
    val range = .12f
    val depth = range / peak.coerceAtLeast(range)
    val base = 1f - depth * (.25f + .75f * peak)
    val matrix = ColorMatrix().apply {
        setToSaturation(0f)
        floatArrayOf(paper.red, paper.green, paper.blue).forEachIndexed { row, channel ->
            for (col in 0..2) this[row, col] *= channel * depth
            this[row, 4] = 255f * channel * base
        }
    }
    return ColorFilter.colorMatrix(matrix)
}

internal fun Modifier.cardCoverFade() = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    // 只擦除左侧原图，透出下层纹理，避免封面右缘出现纯色接缝。
    val veil = Brush.horizontalGradient(
        colors = List(13) { i ->
            val t = i / 12f
            Color.Black.copy(alpha = t * t * (3f - 2f * t))
        },
        startX = size.width * .25f,
        endX = size.width,
    )
    onDrawWithContent {
        drawContent()
        drawRect(veil, blendMode = BlendMode.DstOut)
    }
}

@Composable
internal fun CardMarquee(text: String, color: Color, title: Boolean = false) {
    var viewport by remember { mutableIntStateOf(0) }
    var content by remember(text) { mutableIntStateOf(0) }
    val edge = if (viewport > 0 && content > viewport) TextEdge else 0.dp
    // 蒙版固定在视口上。左侧留白随文字滚动，静止时首字完整，滚动后才进入渐隐区。
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth()
            .onSizeChanged { viewport = it.width }
            .fadeEdge(start = edge, end = edge, easing = LinearEasing)
            .basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1200,
                repeatDelayMillis = 1200,
                velocity = 30.dp,
                spacing = MarqueeSpacing(30.dp - TextEdge),
            )
            .onSizeChanged { content = it.width }
            .padding(start = TextEdge),
        color = color,
        fontSize = if (title) 14.sp else 11.sp,
        lineHeight = if (title) 20.sp else 16.sp,
        letterSpacing = if (title) (-.18).sp else 0.sp,
        fontWeight = if (title) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun CardButton(touch: Boolean, accent: Color, enabled: Boolean, playing: Boolean?, onClick: () -> Unit) {
    val toggle = playing != null
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(when {
        pressed -> .9f
        hovered && toggle -> 1.07f
        else -> 1f
    }, tween(160))
    val fill by animateFloatAsState(when {
        toggle -> 1f
        pressed -> .18f
        hovered -> .12f
        else -> 0f
    }, tween(160))
    val shift = if (touch) { if (toggle) 7.dp else 4.dp } else { if (toggle) 5.dp else 3.dp }
    Box(
        Modifier.size(cardButtonWidth(touch), 48.dp)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.offset(x = shift).size(34.dp).scale(scale)
                .background(accent.copy(alpha = if (enabled) fill else fill * .4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = vectorResource(when (playing) {
                    true -> RemixIcon.Media.pauseFill
                    false -> RemixIcon.Media.playFill
                    null -> RemixIcon.Media.skipForwardLine
                }),
                contentDescription = when (playing) { true -> "暂停"; false -> "播放"; null -> "下一首" },
                modifier = Modifier.size(if (toggle) 18.dp else 22.dp),
                tint = if (!toggle) accent.copy(alpha = if (enabled) 1f else .4f)
                    else if (accent.luminance() > .2f) Color(0xFF1A1721) else Color.White,
            )
        }
    }
}
