package com.lalilu.lmusic.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.lplayer.components.timeToString
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val TrackHitHeight = 12.dp

@Composable
internal fun CardSeekArea(
    playbackId: String?,
    durationMs: Long,
    progress: () -> Float,
    accent: Color,
    paper: Color,
    onSeek: (Long) -> Unit,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val canSeek = playbackId != null && durationMs > 0
    val commit by rememberUpdatedState(onSeek)
    var hover by remember(playbackId, canSeek) { mutableStateOf<Float?>(null) }
    var drag by remember(playbackId, canSeek) { mutableStateOf<Float?>(null) }
    val preview = drag ?: hover
    val emphasis by animateFloatAsState(if (preview != null) 1f else 0f, tween(160))

    Box(Modifier.fillMaxSize().clickable(onClickLabel = "展开播放页", onClick = onClick)
        .pointerInput(playbackId, canSeek) {
            if (!canSeek) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    val p = change.position
                    hover = if (change.type == PointerType.Mouse && !change.pressed &&
                        (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) &&
                        p.y >= size.height - TrackHitHeight.toPx() && p.y < size.height &&
                        p.x >= 0 && p.x < size.width
                    ) p.x / size.width else null
                }
            }
        }
        .pointerInput(playbackId, durationMs) {
            if (!canSeek) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                val width = size.width.toFloat()
                if (width <= 0) return@awaitEachGesture
                if (currentEvent.changes.size != 1) {
                    currentEvent.changes.forEach { it.consume() }
                    return@awaitEachGesture
                }
                // 底边按下只预览，确定是横拖或点按后才接管手势。
                val onTrack = down.position.y >= size.height - TrackHitHeight.toPx()
                var horizontal = false
                fun fraction(change: PointerInputChange) = (change.position.x / width).coerceIn(0f, 1f)
                try {
                    if (onTrack) drag = fraction(down)
                    while (true) {
                        val changes = awaitPointerEvent().changes
                        if (changes.size != 1) {
                            changes.forEach { it.consume() }
                            break
                        }
                        val change = changes.single()
                        if (change.id != down.id || change.isConsumed) break
                        if (!horizontal) {
                            val delta = change.position - down.position
                            if (maxOf(abs(delta.x), abs(delta.y)) >= viewConfiguration.touchSlop) {
                                if (abs(delta.y) >= abs(delta.x)) break
                                horizontal = true
                            } else if (change.pressed) {
                                continue
                            } else if (!onTrack) break
                        }
                        change.consume()
                        val position = fraction(change)
                        if (!change.pressed) {
                            commit((position * durationMs).roundToLong().coerceIn(0L, durationMs))
                            break
                        }
                        drag = position
                    }
                } finally {
                    drag = null
                }
            }
        }
        .drawWithContent {
            drawContent()
            val h = (3 + 2 * emphasis).dp.toPx()
            val y = size.height - h
            val x = size.width * (drag ?: progress()).coerceIn(0f, 1f)
            drawRect(accent.copy(alpha = .21f).compositeOver(paper), Offset(0f, y), Size(size.width, h))
            drawRect(accent, Offset(0f, y), Size(x, h))
            if (emphasis > 0) {
                val inset = minOf(5.dp.toPx(), size.width / 2)
                val center = Offset(x.coerceIn(inset, size.width - inset), size.height - 4.5.dp.toPx())
                drawCircle(paper, 5.5.dp.toPx() * emphasis, center)
                drawCircle(accent, 4.5.dp.toPx() * emphasis, center)
            }
        }
    ) {
        content()
        if (preview != null) {
            val seconds = (durationMs * preview).roundToLong() / 1000
            Text(
                text = timeToString(seconds / 3600, seconds / 60 % 60, seconds % 60),
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier.align(Alignment.TopStart)
                    .layout { measurable, constraints ->
                        val bubble = measurable.measure(constraints.copy(minWidth = 0))
                        val width = constraints.maxWidth
                        layout(width, bubble.height) {
                            val x = (width * preview - bubble.width / 2f).roundToInt()
                            bubble.place(x.coerceIn(0, width - bubble.width), -bubble.height - 8.dp.roundToPx())
                        }
                    }
                    .background(Color(0xFF292A31), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }
    }
}
