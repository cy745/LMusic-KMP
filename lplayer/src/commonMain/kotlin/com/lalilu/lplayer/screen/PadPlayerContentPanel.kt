package com.lalilu.lplayer.screen

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.extensions.fadeEdge
import com.lalilu.llyricview.LyricContent
import com.lalilu.llyricview.fadeBehindButton
import com.lalilu.llyricview.LyricLayout
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.components.PadQueueSlop
import com.lalilu.lplayer.components.PadQueueStyle
import com.lalilu.lplayer.components.PlaylistItems
import com.lalilu.lplayer.components.PlaylistLayout
import com.lalilu.lplayer.playback.PlaybackMode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow

internal val PadEase = CubicBezierEasing(.24f, .78f, .24f, 1f)
internal val PadToolEase = CubicBezierEasing(.25f, .1f, .25f, 1f)

// 开合比例不依赖面板宽度，调整窗口和中途接手动画时都从当前画面继续。
internal class PadDrawer(private val scope: CoroutineScope) {
    var progress by mutableFloatStateOf(0f)
        private set
    var open by mutableStateOf(false)
        private set
    var moving by mutableStateOf(false)
        private set
    private var snap: Job? = null

    fun drag(fraction: Float) {
        snap?.cancel()
        moving = true
        progress = fraction.coerceIn(0f, 1f)
    }

    fun settle(show: Boolean) {
        snap?.cancel()
        open = show
        moving = true
        snap = scope.launch {
            animate(progress, if (show) 1f else 0f, animationSpec = tween(380, easing = PadEase)) { value, _ ->
                progress = value
            }
            moving = false
        }
    }
}

// 行内横滑在 Initial 阶段优先认领。这里只接手未被消费的水平手势，保留纵向列表和下拉收起。
private fun Modifier.drawerGestures(drawer: PadDrawer, travel: Float) = pointerInput(drawer, travel) {
    val slop = PadQueueSlop.toPx()
    val threshold = .55f * density // px/ms
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var last = down
        var speed = 0f
        var start: Float? = null
        var target = drawer.open
        try {
            while (true) {
                val changes = awaitPointerEvent().changes
                val change = changes.singleOrNull()?.takeIf { it.id == down.id && !it.isConsumed } ?: break
                if (!change.pressed) {
                    if (start != null) {
                        val fast = change.uptimeMillis - last.uptimeMillis < 90 && abs(speed) > threshold
                        target = if (fast) speed > 0f else drawer.progress >= .5f
                        change.consume()
                    }
                    break
                }
                val delta = change.position - down.position
                if (start == null) {
                    if (maxOf(abs(delta.x), abs(delta.y)) < slop) continue
                    if (abs(delta.y) >= abs(delta.x)) break
                    start = drawer.progress
                }
                val dt = change.uptimeMillis - last.uptimeMillis
                if (dt > 0) speed = (last.position.x - change.position.x) / dt
                last = change
                drawer.drag(start - delta.x / travel)
                change.consume()
            }
        } finally {
            if (start != null) drawer.settle(target)
        }
    }
}

@Composable
internal fun PadContentPanel(
    modifier: Modifier,
    layout: PadPlayerLayout,
    drawer: PadDrawer,
    quiet: Boolean,
    browsing: MutableState<Boolean>,
    accent: State<Color>,
    onToggleQueue: () -> Unit,
    currentTime: () -> Long,
    sampledPlaybackKey: () -> Any?,
    lyricContent: State<LyricContent>,
    visible: Boolean,
    playlist: @Composable (Modifier) -> Unit,
) {
    // 滚轮到顶后没有抬手事件让外层播放页回弹。只拦截滚轮余量，保留触摸下拉收起。
    val boundary = remember { PanelScrollBoundary() }
    BoxWithConstraints(modifier.clipToBounds().nestedScroll(boundary).pointerInput(boundary) {
        awaitPointerEventScope {
            while (true) {
                when (awaitPointerEvent(PointerEventPass.Initial).type) {
                    PointerEventType.Scroll -> boundary.wheel = true
                    PointerEventType.Press -> boundary.wheel = false
                }
            }
        }
    }) {
        val pane = constraints
        val handle = 44.dp
        val travel = with(LocalDensity.current) { (maxWidth - handle).toPx().coerceAtLeast(1f) }
        val open by remember(drawer) { derivedStateOf { drawer.progress >= 1f } }
        Box(Modifier.fillMaxSize().drawerGestures(drawer, travel)) {
            if (!open && visible) {
                LyricPanel(
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = (1f - 1.5f * drawer.progress).coerceIn(0f, 1f)
                    },
                    constraints = pane,
                    browsing = browsing,
                    currentTime = currentTime,
                    sampledPlaybackKey = sampledPlaybackKey,
                    lyricContent = lyricContent,
                )
            }
            // 把手和列表共用同一个位移；行内滑动在 Initial 阶段认领手势。
            Row(
                Modifier.fillMaxSize().offset {
                    IntOffset((travel * (1f - drawer.progress)).roundToInt(), 0)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val handleFocus = remember { FocusRequester() }
                var queueFocused by remember { mutableStateOf(false) }
                LaunchedEffect(drawer.open, queueFocused) {
                    if (!drawer.open && queueFocused && !quiet) handleFocus.requestFocus()
                }
                val source = remember { MutableInteractionSource() }
                val hovered by source.collectIsHoveredAsState()
                val highlight = animateFloatAsState(
                    if (hovered || drawer.moving) 1f else 0f, tween(200, easing = PadToolEase), label = "QueueHandle",
                )
                Box(Modifier.size(handle, 104.dp)) {
                    PadControls(quiet) {
                        Box(
                            Modifier.size(handle, 104.dp)
                                .focusRequester(handleFocus)
                                .semantics { contentDescription = if (open) "收起队列" else "打开队列" }
                                .clickable(source, null, role = Role.Button, onClick = onToggleQueue),
                            contentAlignment = Alignment.Center,
                        ) {
                            Spacer(Modifier.size(4.dp, 56.dp)
                                .graphicsLayer {
                                    scaleX = 1f + .28f * highlight.value
                                    scaleY = 1f + .14f * highlight.value
                                }
                                .background(lerp(Color.White.copy(alpha = .47f), accent.value, highlight.value), RoundedCornerShape(50)))
                        }
                    }
                }
                // 保留测量和封面缓存，完全收起后不放置列表，避免 Tab 进入屏幕外的行。
                if (visible) playlist(
                    Modifier.layout { measurable, constraints ->
                        val child = measurable.measure(constraints)
                        layout(child.width, child.height) {
                            if (drawer.progress > 0f) child.place(0, 0)
                        }
                    }.onFocusChanged { queueFocused = it.hasFocus }.focusGroup()
                        .then(if (drawer.open) Modifier else Modifier.clearAndSetSemantics {})
                        .padding(
                            start = (minOf(layout.width * .044f, layout.queueUnit * 3) - handle).coerceAtLeast(0.dp),
                            end = layout.width * .044f,
                            top = layout.paneTop, bottom = layout.paneTop,
                        ).widthIn(max = layout.queueUnit * 38).fillMaxSize()
                )
            }
        }
    }
}

private class PanelScrollBoundary : NestedScrollConnection {
    var wheel = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (wheel && source == NestedScrollSource.UserInput) Offset(0f, available.y) else Offset.Zero
}

@Composable
internal fun LyricPanel(
    modifier: Modifier = Modifier,
    currentTime: () -> Long,
    sampledPlaybackKey: () -> Any?,
    constraints: Constraints,
    lyricContent: State<LyricContent>,
    browsing: MutableState<Boolean> = remember { mutableStateOf(false) },
) {
    var manualScrolling by browsing
    val hasLyrics = (lyricContent.value as? LyricContent.Ready)?.items?.isNotEmpty() == true
    DisposableEffect(browsing, hasLyrics) {
        onDispose { browsing.value = false }
    }
    val lyricScroll = remember(hasLyrics, browsing) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 只观察用户的纵向滚动，列表和空闲计时仍由 LyricLayout 负责。
                if (hasLyrics && source == NestedScrollSource.UserInput && available.y != 0f) {
                    manualScrolling = true
                }
                return Offset.Zero
            }
        }
    }

    val density = LocalDensity.current
    val paneWidth = with(density) { constraints.maxWidth.toDp() }
    val paneHeight = with(density) { constraints.maxHeight.toDp() }
    LyricLayout(
        modifier = modifier.fillMaxSize()
            .padding(start = (paneWidth * .05f - 40.dp).coerceAtLeast(0.dp))
            .nestedScroll(lyricScroll),
        padResetButtonBottom = (paneHeight * .115f).coerceIn(56.dp, 120.dp),
        currentTime = currentTime,
        sampledPlaybackKey = sampledPlaybackKey,
        screenConstraints = constraints,
        lyricContent = lyricContent,
        isUserClickEnable = { true },
        isUserScrollEnable = { manualScrolling },
        onPositionReset = { manualScrolling = false },
        onItemClick = { PlayerAction.SeekTo(it.time).action() },
        onItemLongClick = { if (hasLyrics) manualScrolling = true },
    )
}

@Composable
internal fun PlaylistPanel(
    modifier: Modifier,
    queue: Flow<PlaylistItems>,
    playlistState: LazyListState,
    unit: Dp,
    accent: Color,
    isPlaying: State<Boolean>,
    pending: State<LAudio?>,
    mode: State<PlaybackMode>,
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = unit * 1.275f),
            verticalAlignment = Alignment.CenterVertically) {
            Text("播放队列", fontSize = (unit.value * 1.5f).sp, fontWeight = FontWeight.Bold, color = Color.White)
            val total by remember(playlistState) { derivedStateOf { playlistState.layoutInfo.totalItemsCount } }
            val count = total - if (pending.value == null) 0 else 1
            Text("${count.coerceAtLeast(0)} 首", Modifier.padding(start = unit),
                fontSize = (unit.value * .84f).sp, color = Color.White.copy(alpha = .65f))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val showTop by remember(playlistState) {
                derivedStateOf {
                    val info = playlistState.layoutInfo
                    val first = info.visibleItemsInfo.firstOrNull()
                    first != null && (first.index > 0 || first.offset + first.size <= info.viewportStartOffset)
                }
            }
            val reveal = animateFloatAsState(if (showTop) 1f else 0f, tween(240, easing = PadEase), label = "BackToTop")
            val button = remember { mutableStateOf(IntSize.Zero) }
            // 用实际行尾判断是否溢出，不把预留的空白算作内容，避免短队列也能滚动。
            val overflow by remember(playlistState) {
                derivedStateOf {
                    val info = playlistState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()
                    last != null && (playlistState.firstVisibleItemIndex > 0 ||
                        last.index < info.totalItemsCount - 1 ||
                        last.offset + last.size + playlistState.firstVisibleItemScrollOffset > info.viewportEndOffset)
                }
            }
            val bottom = 76.dp
            val height = with(LocalDensity.current) { button.value.height.toDp() }
            val tail = if (overflow) bottom + maxOf(48.dp, height) + 16.dp else 0.dp
            val start = (maxWidth - with(LocalDensity.current) { button.value.width.toDp() }) / 2
            val fadeTop = playlistState.canScrollBackward
            val fadeBottom = playlistState.canScrollForward
            // 按钮退出时队列可能已缩短。只在 fadeEdge 创建的离屏图层上擦除内容。
            val listModifier = if (fadeTop || fadeBottom) {
                Modifier.fillMaxSize().fadeEdge(
                    top = if (fadeTop) 34.dp else 0.dp,
                    bottom = if (fadeBottom) 42.dp else 0.dp,
                ).fadeBehindButton(start, bottom, button, reveal)
            } else Modifier.fillMaxSize()
            PlaylistLayout(
                modifier = listModifier,
                listState = playlistState,
                contentPadding = PaddingValues(end = 22.dp, bottom = tail),
                items = queue,
                pad = PadQueueStyle(unit, accent),
                isPlaying = isPlaying,
                pending = pending,
                playbackMode = mode,
            )
            val scope = rememberCoroutineScope()
            if (showTop || reveal.value > 0f) {
                TextButton(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottom)
                        .onSizeChanged { button.value = it }
                        .graphicsLayer {
                            alpha = reveal.value
                            translationY = (1f - alpha) * 100f
                        },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = Color.White.copy(alpha = .15f), contentColor = Color.White,
                    ),
                    onClick = { scope.launch { playlistState.animateScrollToItem(0) } },
                ) {
                    Text("回到顶部", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
