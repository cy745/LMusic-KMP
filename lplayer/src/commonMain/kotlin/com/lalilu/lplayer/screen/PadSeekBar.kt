package com.lalilu.lplayer.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.lalilu.RemixIcon
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.components.durationToTime
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun PadSeekBar(
    modifier: Modifier,
    unit: Dp,
    timeline: PlaybackTimelineState,
    accent: State<Color>,
    onSeek: (Long) -> Unit = { PlayerAction.SeekTo(it).action() },
) {
    val playbackKey = timeline.playbackKey
    val commit by rememberUpdatedState(onSeek)
    var hover by remember(playbackKey) { mutableStateOf(false) }
    var held by remember(playbackKey) { mutableStateOf(false) }
    var cancel by remember(playbackKey) { mutableStateOf(false) }
    var at by remember(playbackKey) { mutableFloatStateOf(0f) }
    val visible = held || (hover && timeline.canSeek)
    val thickness by animateFloatAsState(
        if (held && !cancel) .98f else if (hover && !cancel) .84f else .72f, tween(160),
    )
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(140))
    val centering by animateFloatAsState(if (cancel) 1f else 0f, tween(200))
    val elapsed by remember(timeline) { derivedStateOf { timeline.positionMs / 1000 * 1000 } }
    val duration = timeline.durationMs
    Box(
        modifier.semantics {
            contentDescription = "播放进度"
            progressBarRangeInfo = ProgressBarRangeInfo(timeline.progress.coerceIn(0f, 1f), 0f..1f)
            if (timeline.canSeek) setProgress { value ->
                val target = (value.coerceIn(0f, 1f) * timeline.durationMs).roundToLong()
                timeline.onDragStart(target)
                timeline.onSeek(target)
                commit(target)
                true
            }
        }.pointerInput(playbackKey) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    // 松手在 Initial 阶段结束拖动，同一事件到达 Main 时不能重新点亮预览。
                    val position = change.position
                    hover = change.type == PointerType.Mouse && !change.pressed && !held &&
                        (event.type == PointerEventType.Enter || event.type == PointerEventType.Move) &&
                        position.x >= 0f && position.x < size.width && position.y >= 0f && position.y < size.height
                    if (hover) at = position.x / size.width
                }
            }
        }.pointerInput(timeline, playbackKey) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (!timeline.canSeek || size.width <= 0) return@awaitEachGesture
                val length = timeline.durationMs
                val threshold = 64.dp.toPx()
                fun update(change: PointerInputChange): Long {
                    change.consume()
                    at = (change.position.x / size.width).coerceIn(0f, 1f)
                    cancel = down.position.y - change.position.y >= threshold
                    val target = (at * length).roundToLong()
                    // 上滑时立即交回播放器采样，滑回进度带再接管。
                    if (cancel) timeline.onDragCancel()
                    else if (timeline.isDragging) timeline.onDrag(target)
                    else timeline.onDragStart(target)
                    return target
                }
                held = true
                try {
                    update(down)
                    while (timeline.playbackKey == playbackKey) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || timeline.playbackKey != playbackKey) break
                        val target = update(change)
                        if (!change.pressed) {
                            if (!cancel && timeline.isDragging) {
                                timeline.onSeek(target)
                                commit(target)
                            }
                            break
                        }
                    }
                } finally {
                    if (timeline.playbackKey == playbackKey) timeline.onDragCancel()
                    held = false
                    hover = false
                    cancel = false
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        // 同一组时间分别绘在未播、已播两层。进度边界只在绘制阶段读取。
        repeat(2) { layer ->
            val fill = layer == 1
            val clip = if (!fill) Modifier else Modifier.drawWithContent {
                clipRect(right = timeline.progress * size.width) { this@drawWithContent.drawContent() }
            }
            Row(
                Modifier.fillMaxWidth().fillMaxHeight(thickness).then(clip)
                    .background(if (fill) accent.value else Color.White.copy(alpha = .11f), CircleShape)
                    .padding(horizontal = maxOf(12.dp, unit * .84f)).clearAndSetSemantics {},
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (time in listOf(elapsed, duration)) {
                    Text(time.durationToTime(), color = if (fill) Color(0xFF24242A) else Color.White,
                        fontWeight = FontWeight.SemiBold, fontSize = maxOf(12f, unit.value * .84f).sp, maxLines = 1)
                }
            }
        }
        if (visible || opacity > 0f) {
            Spacer(Modifier.fillMaxWidth().fillMaxHeight(.96f).drawBehind {
                val width = 3.dp.toPx()
                val x = (if (cancel) timeline.progress else at) * (size.width - width)
                drawRect(Color.White.copy(alpha = opacity), Offset(x, 0f), Size(width, size.height))
            })
            Box(
                Modifier.layout { measurable, constraints ->
                    val hint = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val w = constraints.maxWidth
                    layout(w, constraints.maxHeight) {
                        val center = at + (.5f - at) * centering
                        hint.place((w * center - hint.width / 2).roundToInt().coerceIn(0, w - hint.width),
                            -hint.height - 4.dp.roundToPx())
                    }
                }.graphicsLayer { alpha = opacity }.background(Color(0xEE28282D), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                AnimatedContent(cancel, transitionSpec = {
                    (fadeIn(tween(160)) + slideInVertically { it / 3 }) togetherWith
                        (fadeOut(tween(150)) + slideOutVertically { -it / 3 })
                }) { cancelled ->
                    if (cancelled) Text("松手取消进度调节", color = accent.value, fontSize = 13.sp)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        Text((at * duration).roundToLong().durationToTime(), color = Color.White, fontSize = 13.sp)
                        if (held) {
                            Spacer(Modifier.width(8.dp))
                            Icon(vectorResource(RemixIcon.Arrows.arrowUpLine), null, Modifier.size(14.dp), Color.White)
                            Text("上滑取消", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
