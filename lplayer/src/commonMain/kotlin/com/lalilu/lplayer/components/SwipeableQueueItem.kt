package com.lalilu.lplayer.components

import com.lalilu.themeBackground
import com.lalilu.animateThemeColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import com.lalilu.extensions.fadeEdge
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import org.jetbrains.compose.resources.vectorResource

internal val PadQueueSlop = 6.dp

/** Physical left/right gestures; queue policy remains owned by Playback. */
@Composable
internal fun SwipeableQueueItem(
    modifier: Modifier = Modifier,
    random: Boolean,
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
    pad: PadQueueStyle? = null,
    canPlayNext: Boolean = true,
    actionWidthPx: Int = 0,
    content: @Composable BoxWithConstraintsScope.(swiping: Boolean) -> Unit,
) {
    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val protectedWidth by rememberUpdatedState(actionWidthPx)
    val playNext by rememberUpdatedState(onPlayNext)
    val remove by rememberUpdatedState(onRemove)
    val offset by animateFloatAsState(drag, if (dragging) snap() else tween(180), label = "QueueSwipe")
    val density = LocalDensity.current
    BoxWithConstraints(modifier.clipToBounds().semantics {
        customActions = listOfNotNull(
            if (canPlayNext) CustomAccessibilityAction("下一首播放") { playNext(); true } else null,
            CustomAccessibilityAction("移出播放列表") { remove(); true },
        )
    }) {
        val compact = pad != null
        val threshold = with(density) { minOf(96.dp, maxWidth * .3f).toPx() }
        val limit = if (compact) threshold * 1.22f else with(density) { maxWidth.toPx() }
        val fade = with(density) {
            if (compact) minOf(64.dp, maxWidth * .18f, (abs(offset) * 1.55f).toDp()) else 0.dp
        }
        if (offset != 0f) {
            val removing = offset > 0
            val icon = if (removing) RemixIcon.System.deleteBinLine
                else if (random) RemixIcon.Editor.insertRowTop else RemixIcon.Editor.insertRowBottom
            if (pad != null) {
                val color = if (removing) Color(0xFFFFB6AE) else pad.accent
                val background = if (removing) Color(0x2DE66455) else color.copy(alpha = .18f)
                val width = (with(density) { abs(offset).toDp() } - pad.rowGap).coerceAtLeast(0.dp)
                val label = (pad.unit.value * .8f).coerceIn(12f, 14f)
                val scale by animateFloatAsState(if (abs(offset) >= threshold) 1.04f else .94f, tween(140))
                Box(Modifier.matchParentSize(),
                    contentAlignment = if (removing) Alignment.CenterStart else Alignment.CenterEnd) {
                    Column(
                        Modifier.width(width).fillMaxHeight()
                            .alpha((abs(offset) / (threshold * .78f)).coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(pad.unit)).background(background),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        Icon(vectorResource(icon), null, Modifier.size((label * 1.55f).dp).scale(scale), color)
                        if (width >= 62.dp) Text(
                            if (removing) "移出队列" else "下一首", Modifier.scale(scale),
                            color = color, fontSize = label.sp, lineHeight = (label * 1.3f).sp,
                            fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                    }
                }
            } else {
                val color = if (removing) MaterialTheme.colorScheme.error else animateThemeColor(MaterialTheme.colorScheme.primary).value
                Row(Modifier.matchParentSize().background(color.copy(alpha = .10f)).padding(horizontal = 20.dp),
                    horizontalArrangement = if (removing) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(vectorResource(icon), null, Modifier.size(22.dp), color)
                    Spacer(Modifier.width(8.dp))
                    Text(if (removing) "移出列表" else "下一首播放", color = color,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        // Keep the detector stationary while the visual card moves underneath it.
        Box(Modifier.fadeEdge(
            start = if (offset < 0f) fade else 0.dp,
            end = if (offset > 0f) fade else 0.dp,
        ).pointerInput(threshold, limit, canPlayNext) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // 从操作按钮起手的拖动不能触发行移除或下一首。
                if (protectedWidth > 0 && down.position.x >= size.width - protectedWidth) return@awaitEachGesture
                val slop = if (compact) PadQueueSlop.toPx() else viewConfiguration.touchSlop
                var total = Offset.Zero
                var horizontal = false
                var cancelled = false
                try {
                    while (true) {
                        // Once owned, consume every movement before the list sees it, including
                        // vertical-only drift. Main-pass callbacks for horizontal deltas alone
                        // cannot define the ownership of a diagonal gesture.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (horizontal && event.changes.count { it.pressed } > 1) cancelled = true
                        if (cancelled) {
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed || (!horizontal && event.changes.count { it.pressed } > 1)) break
                        val delta = change.positionChange()
                        val continuePhoneDrag = horizontal && !compact
                        total += delta
                        if (!horizontal) {
                            val distance = maxOf(abs(total.x), abs(total.y))
                            if (distance < slop || (!compact && distance == slop)) {
                                if (!change.pressed) break
                                continue
                            }
                            // Do not try to claim this gesture again after yielding vertically.
                            if (abs(total.y) >= abs(total.x)) break
                            horizontal = true
                            dragging = true
                        }
                        val dx = if (continuePhoneDrag) drag + delta.x
                            else sign(total.x) * (abs(total.x) - slop).coerceAtLeast(0f)
                        drag = dx.coerceIn(if (canPlayNext) -limit else 0f, limit)
                        event.changes.forEach { it.consume() }
                        if (!change.pressed) {
                            if (drag <= -threshold) playNext()
                            else if (drag >= threshold) remove()
                            break
                        }
                    }
                } finally {
                    dragging = false
                    drag = 0f
                }
            }
        }) {
            Box(Modifier.offset { IntOffset(offset.roundToInt(), 0) }
                .then(if (compact) Modifier else Modifier.themeBackground())) { content(this@BoxWithConstraints, dragging || offset != 0f) }
        }
    }
}
