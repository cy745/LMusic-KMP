package com.lalilu.lplayer.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import com.lalilu.component.AppContextMenu
import com.lalilu.component.ContextMenuAction
import com.lalilu.component.ContextMenuRequest
import com.lalilu.component.scrollbar.ScrollbarLazyColumn
import com.lalilu.extensions.Item
import com.lalilu.extensions.SharedMap
import com.lalilu.extensions.rotationalDiff
import com.lalilu.lmedia.audioPlaybackStatus
import com.lalilu.lmedia.domain.model.AudioPlaybackPresentation
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.mediaKey
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.action.QueueAction
import com.lalilu.lplayer.playback.PlaybackMode
import com.lalilu.lplayer.screen.PadButton
import com.lalilu.navigation.AppRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * 播放列表的输入：列表数据 + 这次变化的成因。
 *
 * [pickedByUser] 来自队列自身（`QueueState.currentPickedByUser`），不是 UI 猜的：
 * 队列左旋 `n-1` 位时，「点击列表最后一行」与「按上一首」得到的新旧列表完全一样，
 * 只有成因能区分两者——前者要把被点中的那首带回视野，后者要原地不动。
 */
data class PlaylistItems(
    val items: List<LAudio>,
    val pickedByUser: Boolean = false,
)

data class PadQueueStyle(val unit: Dp, val accent: Color) {
    val rowGap = (unit * .38f).coerceIn(5.dp, 8.dp)
    val horizontalPadding = unit * .64f
    val cover = unit * 3.55f
    val gap = unit * .88f
}

@Composable
fun PlaylistLayout(
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = 200.dp),
    items: Flow<PlaylistItems>,
    pad: PadQueueStyle? = null,
    isPlaying: State<Boolean> = LPlayer.instance.isPlaying.collectAsState(false),
    pending: State<LAudio?> = LPlayer.instance.pendingNext.collectAsState(),
    playbackMode: State<PlaybackMode> = LPlayer.instance.playbackMode.collectAsState(),
) {
    var actualItems by remember { mutableStateOf(emptyList<Item<LAudio>>()) }
    val pendingNext by pending
    val mode by playbackMode
    var mouse by remember { mutableStateOf(true) }
    val trackInput = if (pad == null) Modifier else Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                mouse = awaitPointerEvent().changes.firstOrNull()?.type == PointerType.Mouse
            }
        }
    }

    LaunchedEffect(Unit) {
        items.flowOn(Dispatchers.Default)
            .collect { snapshot ->
                val oldList = actualItems
                // 「正在播放的排在队首」的循环队列：新列表是旧列表的一次左旋，
                // 这里固定采用「切点之前的整块搬到末尾」的语义，避免大幅跳跃时动画方向反转
                val newList = oldList.rotationalDiff(
                    items = snapshot.items,
                    preferForwardRotation = snapshot.pickedByUser,
                    getId = { it.mediaKey.stableKey },
                    isSameItem = { a, b -> a.mediaKey == b.mediaKey },
                    isSameContent = { a, b ->
                        a.id == b.id
                                && a.title == b.title
                                && a.subtitle == b.subtitle
                                && a.mediaSourceName == b.mediaSourceName
                                && a.available == b.available
                                && a.extra == b.extra
                    }
                )
                val newHead = newList.firstOrNull()

                // 若无法获取新列表的首元素，则说明新列表为空，及时返回
                if (newHead == null) {
                    withContext(Dispatchers.Main) { actualItems = emptyList() }
                    return@collect
                }

                withContext(Dispatchers.Main) {
                    val plan = planPlaylistScroll(
                        oldList = oldList,
                        newHead = newHead,
                        visibleKeys = listState.layoutInfo.visibleItemsInfo.map { it.key }.toSet(),
                        pickedByUser = snapshot.pickedByUser,
                    )

                    when (plan) {
                        // 新旧队首都不在屏幕上：不需要滚动
                        PlaylistScrollPlan.KeepScroll -> actualItems = newList

                        // 不插入空列表帧：保留差分留下的行及其已加载封面。
                        PlaylistScrollPlan.JumpToTop -> {
                            updatePlaylistAtTop(
                                oldList, newList, listState,
                                leadingItemCount = { if (pendingNext != null) 1 else 0 },
                            ) { actualItems = it }
                        }
                    }
                }
            }
    }

    ScrollbarLazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().then(trackInput)
            .clipToBounds(),
        contentPadding = contentPadding,
        verticalArrangement = if (pad == null) Arrangement.Top else Arrangement.spacedBy(pad.rowGap),
        overscrollEffect = null
    ) {
        pendingNext?.let { pending ->
            item(key = "pending-next-intent:${pending.playbackId}") {
                QueueSong(
                    modifier = Modifier.animateItem(), data = pending, pending = true,
                    random = mode == PlaybackMode.SHUFFLE, pad = pad, mouse = mouse,
                )
            }
        }
        itemsIndexed(
            items = actualItems,
            key = { _, item -> item.key },
        ) { index, item ->
            QueueSong(
                modifier = Modifier.animateItem(), data = item.data, current = index == 0,
                playing = isPlaying.value, random = mode == PlaybackMode.SHUFFLE,
                pad = pad, mouse = mouse,
            )
        }
    }
}

@Composable
private fun QueueSong(
    modifier: Modifier,
    data: LAudio,
    random: Boolean,
    pad: PadQueueStyle?,
    mouse: Boolean,
    current: Boolean = false,
    playing: Boolean = false,
    pending: Boolean = false,
) {
    val status = if (pending) null else audioPlaybackStatus(data)
    val next = { QueueAction.AddToNext(data).action() }
    val remove = { QueueAction.Remove(data).action() }
    val details: (SharedMap) -> Unit = { sharedMap ->
        // AppRouter 的 SheetExpandInterceptor 统一处理页面展开。
        AppRouter.route("/song/detail")
            .with("mediaId", data.playbackId)
            .with("song", data)
            .with("sharedMap", sharedMap)
            .jump()
    }
    val compact = pad != null
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    // 只改变透明度，避免从透明黑插值到白色时出现暗帧。
    val highlight = if (compact) Color.White else MaterialTheme.colorScheme.onBackground
    val highlighted = if (compact) hovered else current && playing
    val highlightProgress by animateFloatAsState(if (highlighted) 1f else 0f)
    val row = if (pad != null) Modifier.hoverable(source).clip(RoundedCornerShape(pad.unit)) else Modifier
    var actionWidthPx by remember { mutableIntStateOf(0) }
    SwipeableQueueItem(
        modifier = modifier, pad = pad, canPlayNext = !compact || !current,
        random = random, actionWidthPx = actionWidthPx,
        onPlayNext = next, onRemove = remove,
    ) { swiping ->
        val rowWidth = maxWidth
        SongCard(
            modifier = row.drawBehind {
                val alpha = when {
                    compact && swiping -> .11f
                    compact -> .13f * highlightProgress
                    else -> .01f * highlightProgress
                }
                drawRect(highlight.copy(alpha = alpha))
            },
            id = if (pending) "pending:${data.playbackId}" else data.playbackId,
            imageData = data,
            showNowPlaying = compact && current,
            pad = pad,
            titleColor = if (pad == null) MaterialTheme.colorScheme.onBackground
                else if (current) pad.accent else Color.White,
            enabled = status != AudioPlaybackPresentation.SourceNotReady,
            failureReason = (status as? AudioPlaybackPresentation.Failed)?.reason?.displayMessage,
            title = data.title,
            subtitle = if (pending) "待播放 · ${data.subtitle}" else data.subtitle,
            onClick = {
                if (pending) PlayerAction.PlayById(data.playbackId).action()
                else PlayerAction.PlayByKey(data.mediaKey).action()
            },
            onLongClick = if (pending && !compact) ({}) else details,
            actions = if (pad == null) null else { _ ->
                val endPadding = with(LocalDensity.current) { pad.horizontalPadding.roundToPx() }
                Row(
                    modifier = Modifier.onSizeChanged {
                        actionWidthPx = if (it.width == 0) 0 else it.width + endPadding
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PadQueueActions(pad, rowWidth, mouse, hovered, swiping, current, random, next, remove)
                }
            },
        )
    }
}

@Composable
internal fun PadQueueActions(
    pad: PadQueueStyle,
    rowWidth: Dp,
    mouse: Boolean,
    hovered: Boolean,
    swiping: Boolean,
    current: Boolean,
    random: Boolean,
    next: () -> Unit,
    remove: () -> Unit,
) {
    val side = maxOf(if (mouse) 36.dp else 44.dp, pad.unit * 2.3f)
    val icon = pad.unit * 1.24f
    // 保留至少七个字的标题空间。
    val available = rowWidth - pad.horizontalPadding * 2 - pad.cover - pad.gap * 2 - pad.unit * 7
    val overflow = !current && available < side * 2
    var menu by remember(overflow, random) { mutableStateOf<ContextMenuRequest?>(null) }
    val nextIcon = if (random) RemixIcon.Editor.insertRowTop else RemixIcon.Editor.insertRowBottom
    val removeIcon = RemixIcon.System.deleteBinLine
    AnimatedVisibility(!swiping && (hovered || !mouse || menu != null), enter = fadeIn(), exit = fadeOut()) {
        if (overflow) {
            Box {
                PadButton(RemixIcon.System.moreFill, "更多", Modifier.size(side), icon) {
                    menu = ContextMenuRequest(IntOffset.Zero, listOf(
                        ContextMenuAction("下一首播放", nextIcon, perform = next),
                        ContextMenuAction("移出播放列表", removeIcon, destructive = true, perform = remove),
                    ), touchTargets = !mouse)
                }
                AppContextMenu(menu) { menu = null }
            }
        } else {
            Row {
                if (!current) PadButton(nextIcon, "下一首播放", Modifier.size(side), icon, onClick = next)
                PadButton(removeIcon, "移出播放列表", Modifier.size(side), icon, onClick = remove)
            }
        }
    }
}
