package com.lalilu.llyricview

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.touchlab.kermit.Logger
import com.lalilu.common.kv.KVItem
import com.lalilu.extensions.ClassicBackHandler
import com.lalilu.extensions.fadeEdge
import com.lalilu.extensions.rememberLazyListAnimateScroller
import com.lalilu.llyric.LyricItem
import com.lalilu.llyric.findPlayingIndex
import com.lalilu.llyricview.impl.LyricContentNormal
import kotlin.math.PI
import kotlin.math.cos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import org.koin.compose.koinInject
import org.koin.core.qualifier.named

private data class LyricPageKey(
    val mediaKey: String?,
    val generation: Long,
    val isReady: Boolean,
    /**
     * 这一页是否真的有歌词行。
     *
     * 同一首歌的歌词常常先到"暂无歌词"，之后再补上真歌词（边车下载完、内嵌歌词读出来）。
     * 不带这一位的话两次内容共用一个 pageKey，页面不会切换：既没有过渡动画，空列表时期
     * 建立的滚动状态（keys 为空、位置在第 0 行）还会被沿用，于是列表永远不跟着高亮走。
     */
    val hasItems: Boolean,
)

private const val ReducedLyricFadeOutDurationMillis = 120

/** 手动浏览停手多久后自动恢复跟随。 */
private const val ManualScrollIdleResetMillis = 5_000L

/** 跟随看门狗的检查间隔：够快跟上换行，又不至于每帧都去查一次可视范围。 */
private const val FollowWatchdogIntervalMillis = 400L

/** 看门狗心跳：每这么多拍打一行状态，用来判断"到底卡在哪一步"。 */
private const val FollowWatchdogHeartbeatTicks = 12

private val lyricLogger = Logger.withTag("LyricFollow")
private const val ReducedLyricFadeInDurationMillis = 220
private val LyricTransitionMaxBlur = 25.dp
private val LyricFadeEdgeEasing = Easing { fraction ->
    (cos((fraction + 1f) * PI) / 2.0 + 0.5).toFloat()
}

private val LyricContent.pageKey: LyricPageKey
    get() = LyricPageKey(
        mediaKey = key,
        generation = generation,
        isReady = this is LyricContent.Ready,
        hasItems = (this as? LyricContent.Ready)?.items?.isNotEmpty() == true,
    )

private class LyricPageHistory {
    var lastReadyMediaKey: String? = null
}

/**
 * 以完整歌词文档为单位切换内容。
 *
 * 新旧页面在淡入淡出的同时从模糊状态过渡，以整份歌词作为视觉切换单位。每份歌词都拥有
 * 独立的列表、位置缓存和滚动任务；旧页面退出时被冻结，因此它的跟随动画不会继续作用到新歌词上。
 * 用户启用轻量过渡后，只执行顺序淡出、淡入，不再创建整页模糊效果。
 */
@Composable
fun LyricLayout(
    modifier: Modifier = Modifier,
    currentTime: () -> Long = { 0L },
    lyricContent: State<LyricContent> = remember {
        mutableStateOf(LyricContent.Ready(key = null, items = emptyList()))
    },
    sampledPlaybackKey: () -> Any? = { lyricContent.value.key },
    screenConstraints: Constraints,
    isUserClickEnable: () -> Boolean = { false },
    isUserScrollEnable: () -> Boolean = { false },
    onPositionReset: () -> Unit = {},
    padResetButtonBottom: Dp? = null,
    onItemClick: (LyricItem) -> Unit = {},
    onItemLongClick: (LyricItem) -> Unit = {},
) {
    val settings: KVItem<LyricSettings> = koinInject(named("LyricSettings"))
    val content = lyricContent.value
    val reducedTransitionEnabled = settings.value.reducedTransitionEnabled
    val transition = updateTransition(
        targetState = content,
        label = "LyricContentTransition",
    )
    val pageHistory = remember { LyricPageHistory() }
    val startsFromBeginning = content is LyricContent.Ready &&
            content.key != null &&
            pageHistory.lastReadyMediaKey != null &&
            pageHistory.lastReadyMediaKey != content.key

    SideEffect {
        if (content is LyricContent.Ready && content.key != null) {
            pageHistory.lastReadyMediaKey = content.key
        }
    }

    LaunchedEffect(content) {
        // 文档换了（包括"暂无歌词 → 有歌词"）：手动浏览模式一并交还给跟随
        if (isUserScrollEnable()) onPositionReset()
    }

    transition.AnimatedContent(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
        contentKey = LyricContent::pageKey,
        transitionSpec = {
            if (reducedTransitionEnabled) {
                // 轻量方案让旧页面先完整淡出，再显示新页面，避免同时绘制两份歌词。
                val enterDelay = if (initialState is LyricContent.Loading) {
                    0
                } else {
                    ReducedLyricFadeOutDurationMillis
                }
                fadeIn(
                    animationSpec = tween(
                        durationMillis = ReducedLyricFadeInDurationMillis,
                        delayMillis = enterDelay,
                        easing = LinearOutSlowInEasing,
                    )
                ) togetherWith fadeOut(
                    animationSpec = tween(
                        durationMillis = ReducedLyricFadeOutDurationMillis,
                        easing = FastOutLinearInEasing,
                    )
                )
            } else {
                (fadeIn(spring(stiffness = Spring.StiffnessLow)) togetherWith
                        fadeOut(spring(stiffness = Spring.StiffnessLow))) using
                        SizeTransform(clip = false) { _, _ -> snap() }
            }
        },
    ) { pageContent ->
        val isTargetPage = pageContent.pageKey == transition.targetState.pageKey
        val positionSynchronized = pageContent.key == sampledPlaybackKey()
        val transitionEffectModifier = if (reducedTransitionEnabled) {
            Modifier
        } else {
            val blurRadius = this.transition.animateDp(
                transitionSpec = { spring(stiffness = Spring.StiffnessLow) },
                label = "LyricContentBlur",
            ) { state ->
                when (state) {
                    EnterExitState.Visible -> 0.dp
                    EnterExitState.PreEnter -> LyricTransitionMaxBlur
                    EnterExitState.PostExit -> LyricTransitionMaxBlur
                }
            }.value
            Modifier.blur(
                radius = blurRadius,
                edgeTreatment = BlurredEdgeTreatment.Unbounded,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(transitionEffectModifier),
        ) {
            when (pageContent) {
                is LyricContent.Loading -> Spacer(modifier = Modifier.fillMaxSize())
                is LyricContent.Ready -> LyricPage(
                    modifier = Modifier.fillMaxSize(),
                    content = pageContent,
                    active = isTargetPage,
                    startFromBeginning = startsFromBeginning,
                    positionSynchronized = positionSynchronized,
                    pageIsCurrent = isTargetPage && positionSynchronized,
                    interactive = isTargetPage && positionSynchronized && !transition.isRunning,
                    currentTime = currentTime,
                    sampledPlaybackKey = sampledPlaybackKey,
                    screenConstraints = screenConstraints,
                    isUserClickEnable = isUserClickEnable,
                    isUserScrollEnable = isUserScrollEnable,
                    onPositionReset = onPositionReset,
                    padResetButtonBottom = padResetButtonBottom,
                    onItemClick = onItemClick,
                    onItemLongClick = onItemLongClick,
                )
            }
        }
    }
}

@Composable
private fun LyricPage(
    content: LyricContent.Ready,
    active: Boolean,
    startFromBeginning: Boolean,
    positionSynchronized: Boolean,
    pageIsCurrent: Boolean,
    interactive: Boolean,
    currentTime: () -> Long,
    sampledPlaybackKey: () -> Any?,
    screenConstraints: Constraints,
    isUserClickEnable: () -> Boolean,
    isUserScrollEnable: () -> Boolean,
    onPositionReset: () -> Unit,
    padResetButtonBottom: Dp?,
    onItemClick: (LyricItem) -> Unit,
    onItemLongClick: (LyricItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val settings: KVItem<LyricSettings> = koinInject(named("LyricSettings"))
    val textMeasurer = rememberTextMeasurer()
    val currentActive by rememberUpdatedState(active)
    val latestCurrentTime by rememberUpdatedState(currentTime)
    val latestSampledPlaybackKey by rememberUpdatedState(sampledPlaybackKey)
    val startsFromBeginning = remember(content) {
        startFromBeginning
    }
    var preparedForFollowing by remember(content) {
        mutableStateOf(false)
    }
    var frozenTime by remember(content) {
        mutableLongStateOf(if (startsFromBeginning) 0L else latestCurrentTime())
    }
    val displayTime = remember {
        {
            if (
                currentActive &&
                latestSampledPlaybackKey() == content.key &&
                preparedForFollowing
            ) {
                latestCurrentTime()
            } else {
                frozenTime
            }
        }
    }
    val initialItemIndex = remember(content) {
        if (startsFromBeginning || !positionSynchronized) {
            0
        } else {
            content.items
                .findPlayingIndex(latestCurrentTime() + settings.value.timeOffset)
                .takeUnless { it == Int.MAX_VALUE }
                ?.coerceIn(content.items.indices)
                ?: 0
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialItemIndex,
    )
    val itemKeys = remember(content) {
        content.items.map(LyricItem::key)
    }
    val scroller = rememberLazyListAnimateScroller(
        listState = listState,
        // 只看"这份歌词已经就绪"和"用户没有接管"两件事。过渡是否结束、下一帧是否正好在
        // 切换，都属于瞬时状态：拿它们决定能不能滚，一旦某个标志卡住不动，就会出现
        // "高亮还在走、列表再也不滚"的僵局。
        enableScrollAnimation = {
            active && preparedForFollowing && !isUserScrollEnable()
        },
        keys = { itemKeys },
    )
    val currentItemIndex = remember(content) {
        derivedStateOf {
            val time = displayTime() + settings.value.timeOffset
            content.items.findPlayingIndex(time)
        }
    }
    val currentItem: State<LyricItem?> = remember(content) {
        derivedStateOf {
            currentItemIndex.value
                .takeIf { it != Int.MAX_VALUE }
                ?.let(content.items::getOrNull)
        }
    }
    val canInteract = interactive && preparedForFollowing

    LaunchedEffect(active, positionSynchronized, preparedForFollowing) {
        if (!active || !positionSynchronized || !preparedForFollowing) {
            return@LaunchedEffect
        }
        snapshotFlow {
            if (latestSampledPlaybackKey() == content.key) latestCurrentTime() else null
        }
            .filterNotNull()
            .collect { frozenTime = it }
    }

    LaunchedEffect(content, pageIsCurrent, startsFromBeginning) {
        if (!pageIsCurrent) return@LaunchedEffect

        val targetIndex = if (startsFromBeginning) {
            0
        } else {
            content.items
                .findPlayingIndex(latestCurrentTime() + settings.value.timeOffset)
                .takeUnless { it == Int.MAX_VALUE }
                ?.coerceIn(content.items.indices)
                ?: 0
        }
        // 等首帧布局完成再定位：LazyListState.scrollToItem 会 forceRemeasure，
        // 若在首帧的 measure 期间被调度执行，会触发 "performMeasureAndLayout called during measure layout"。
        withFrameNanos { }
        listState.scrollToItem(targetIndex)
        withFrameNanos { }
        preparedForFollowing = true
    }

    LaunchedEffect(content.key, content.generation, active, positionSynchronized, pageIsCurrent, preparedForFollowing) {
        lyricLogger.i {
            "歌词页状态 key=${content.key} gen=${content.generation} active=$active " +
                "sync=$positionSynchronized current=$pageIsCurrent prepared=$preparedForFollowing " +
                "items=${content.items.size} 起点=${if (startsFromBeginning) "开头" else "当前行"}"
        }
    }

    val followAnimationSpec: () -> AnimationSpec<Float> = {
        spring(
            dampingRatio = settings.value.scrollSpringDampingRatio,
            stiffness = settings.value.scrollSpringStiffness,
            visibilityThreshold = 0.001f,
        )
    }

    LaunchedEffect(active, preparedForFollowing) {
        if (!active || !preparedForFollowing) return@LaunchedEffect
        snapshotFlow { currentItem.value }
            .collectLatest { item ->
                item ?: return@collectLatest
                lyricLogger.i { "跟随到当前行：${item.key}" }
                scroller.animateTo(key = item.key, animationSpec = followAnimationSpec())
            }
    }

    // 看门狗：当前行不在可视范围里就重新发起滚动。
    // 跟随链路上有一串状态标志（就绪、过渡、用户接管），任何一个卡住都会表现成
    // "高亮还在走、列表再也不动"，而且从界面上完全看不出是哪个标志的问题。这里换个依据：
    // 只问"正在唱的那一行现在看得见吗"，看不见就再滚一次，于是任何一次状态失效都能在下一拍自愈。
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var tick = 0
        while (true) {
            delay(FollowWatchdogIntervalMillis)
            tick += 1

            val manual = isUserScrollEnable()
            val scrolling = listState.isScrollInProgress
            val item = currentItem.value
            val visible = item != null && listState.layoutInfo.visibleItemsInfo.any { it.key == item.key }

            if (tick % FollowWatchdogHeartbeatTicks == 0) {
                lyricLogger.i {
                    "看门狗：key=${content.key} 当前行=${item?.key} 可视=$visible " +
                        "firstVisible=${listState.firstVisibleItemIndex} 手动=$manual 滚动中=$scrolling " +
                        "prepared=$preparedForFollowing"
                }
            }

            if (manual || scrolling) continue
            if (item == null || visible) continue
            lyricLogger.i {
                "看门狗触发滚动：${item.key} 不在可视范围（firstVisible=${listState.firstVisibleItemIndex}，" +
                    "可见=${listState.layoutInfo.visibleItemsInfo.size} 项）"
            }
            scroller.animateTo(key = item.key, animationSpec = followAnimationSpec())
        }
    }

    LaunchedEffect(active, preparedForFollowing) {
        if (!active || !preparedForFollowing) return@LaunchedEffect
        snapshotFlow { isUserScrollEnable() to listState.isScrollInProgress }
            .collectLatest { (manual, scrolling) ->
                // 状态一变就重算：用户还在拖或在滚，就继续等；停手 5 秒仍未退出，才自动回到跟随
                if (!manual || scrolling) return@collectLatest
                delay(ManualScrollIdleResetMillis)
                currentItem.value?.key?.let(scroller::animateTo)
                onPositionReset()
            }
    }

    ClassicBackHandler(
        enabled = active && preparedForFollowing && isUserScrollEnable(),
        onBack = {
            currentItem.value?.key?.let(scroller::animateTo)
            onPositionReset()
        },
    )

    val context = remember(
        content.key,
        content.generation,
        screenConstraints,
        textMeasurer,
    ) {
        LyricContext(
            currentTime = { displayTime() + settings.value.timeOffset },
            currentIndex = { currentItemIndex.value },
            isUserScrolling = isUserScrollEnable,
            screenConstraints = screenConstraints,
            textMeasurer = textMeasurer,
        )
    }

    Box(modifier = modifier) {
        val heightSplit = remember(screenConstraints) {
            density.run { screenConstraints.maxHeight.toDp() / 3f }
        }

        val visible = active && preparedForFollowing && isUserScrollEnable()
        val pad = padResetButtonBottom != null
        val start = settings.value.containerPadding.calculateStartPadding(LocalLayoutDirection.current)
        val bottom = padResetButtonBottom ?: 120.dp
        val buttonSize = remember { mutableStateOf(IntSize.Zero) }
        val progress = if (pad) animateFloatAsState(if (visible) 1f else 0f, label = "ResetVisibility") else null
        val mask = if (progress == null) Modifier else Modifier.fadeBehindButton(start, bottom, buttonSize, progress)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .fadeEdge(
                    top = heightSplit,
                    bottom = heightSplit,
                    easing = LyricFadeEdgeEasing,
                ).then(mask),
            userScrollEnabled = canInteract,
            contentPadding = PaddingValues(
                top = heightSplit,
                bottom = heightSplit * 2f,
            ),
        ) {
            if (content.items.isEmpty()) {
                item(key = "EMPTY_TIPS") {
                    val item = remember(content.emptyMessage) {
                        LyricItem.NormalLyric(
                            key = "0",
                            content = content.emptyMessage,
                            time = 0L,
                        )
                    }

                    LyricContentNormal(
                        lyric = item,
                        index = context.currentIndex(),
                        modifier = Modifier,
                        settings = settings.value,
                        context = context,
                        onLongClick = {
                            if (canInteract && isUserClickEnable()) onItemLongClick(item)
                        },
                        onClick = {},
                    )
                }
            } else {
                itemsIndexed(
                    items = content.items,
                    key = { _, item -> item.key },
                    // 不同歌词类型的组合结构不同，只在同类型之间复用 slot。
                    contentType = { _, item -> item::class },
                ) { index, item ->
                    LyricItemLayout.get(item)?.content(
                        item = item,
                        index = index,
                        modifier = Modifier,
                        settings = settings.value,
                        context = context,
                        onLongClick = {
                            if (canInteract && isUserClickEnable()) onItemLongClick(item)
                        },
                        onClick = {
                            if (canInteract && isUserClickEnable()) onItemClick(item)
                        },
                    )
                }
            }
        }

        val contentColor = remember { Color.White }
        val colors = ButtonDefaults.textButtonColors(
            containerColor = contentColor.copy(alpha = 0.15f),
            contentColor = contentColor,
        )

        val resetButton: @Composable (Modifier) -> Unit = { buttonModifier ->
            TextButton(
                modifier = buttonModifier,
                shape = RoundedCornerShape(8.dp),
                colors = colors,
                onClick = {
                    currentItem.value?.key?.let(scroller::animateTo)
                    onPositionReset()
                },
            ) {
                Text(
                    text = "退出歌词滚动模式",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (progress == null) {
            AnimatedVisibility(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottom).fillMaxWidth(),
                enter = fadeIn() + slideIn { IntOffset(0, 100) },
                exit = fadeOut() + slideOut { IntOffset(0, 100) },
                visible = visible,
            ) {
                resetButton(Modifier.wrapContentWidth())
            }
        } else if (visible || progress.value > 0f) {
            // 退场时直到蒙版完全消失才移除按钮，二者只用同一个动画进度。
            resetButton(
                Modifier.align(Alignment.BottomStart).padding(start = start, bottom = bottom)
                    .onSizeChanged { buttonSize.value = it }
                    .graphicsLayer {
                        alpha = progress.value.coerceIn(0f, 1f)
                        translationY = (1f - alpha) * 100f
                    }
            )
        }
    }
}

/** 复用外侧 fadeEdge 的离屏层，仅减弱按钮下面的歌词，不改变列表尺寸或背景。 */
fun Modifier.fadeBehindButton(
    start: Dp,
    bottom: Dp,
    buttonSize: State<IntSize>,
    progress: State<Float>,
) = drawWithContent {
    drawContent()
    val button = buttonSize.value
    val alpha = progress.value.coerceIn(0f, 1f)
    if (alpha == 0f || button == IntSize.Zero) return@drawWithContent
    val x = if (layoutDirection == LayoutDirection.Ltr) start.toPx() else size.width - start.toPx() - button.width
    val y = size.height - bottom.toPx() - button.height + (1f - alpha) * 100f
    // 由外向内渐隐，逐层扣除剩余不透明度的一部分，中心累计保留 12%。
    var remaining = 1f
    for (step in 1..12) {
        val t = step / 12f
        val spread = 16.dp.toPx() * (1f - t)
        val keep = 1f - .88f * alpha * (t * t * (3f - 2f * t))
        drawRoundRect(
            Color.Black.copy(alpha = 1f - keep / remaining),
            topLeft = Offset(x - spread, y - spread),
            size = Size(button.width + 2 * spread, button.height + 2 * spread),
            cornerRadius = CornerRadius(8.dp.toPx() + spread),
            blendMode = BlendMode.DstOut,
        )
        remaining = keep
    }
}
