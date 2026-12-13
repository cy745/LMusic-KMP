package com.lalilu.lhome.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.extensions.LocalOutgoingSharedMap
import com.lalilu.extensions.SharedEdgeFadeEasing
import com.lalilu.extensions.SharedMap
import com.lalilu.extensions.fadeEdge
import com.lalilu.extensions.withEdgeFade
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.vectorResource

private val EdgeWidthAnimation = tween<Dp>(durationMillis = 160, easing = SharedEdgeFadeEasing)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <I> RecommendRow(
    state: LazyListState,
    cardWidth: Dp,
    items: List<I>,
    getId: (I) -> Any,
    onClick: (I, SharedMap) -> Unit,
    itemContent: @Composable (I, Modifier, (SharedMap) -> Unit) -> Unit,
) {
    val edge = homeLayout().fadeWidth
    val density = LocalDensity.current
    val edgePx = with(density) { edge.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val parentSpec = LocalBringIntoViewSpec.current
    val spec = remember(state, edgePx, rtl, parentSpec) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                // 按实测内边距和渐隐的目标宽度停靠，避免焦点滚动追随动画逐帧改变落点。
                val info = state.layoutInfo
                val limit = ((containerSize - size) / 2f).coerceAtLeast(0f)
                val start = maxOf(info.beforeContentPadding.toFloat(), if (state.canScrollBackward) edgePx else 0f)
                    .coerceAtMost(limit)
                val end = maxOf(info.afterContentPadding.toFloat(), if (state.canScrollForward) edgePx else 0f)
                    .coerceAtMost(limit)
                val left = if (rtl) end else start
                return parentSpec.calculateScrollDistance(offset - left, size, containerSize - start - end)
            }
        }
    }

    val startFade by animateDpAsState(
        targetValue = if (state.canScrollBackward) edge else 0.dp,
        animationSpec = EdgeWidthAnimation,
        label = "Row start fade"
    )
    val endFade by animateDpAsState(
        targetValue = if (state.canScrollForward) edge else 0.dp,
        animationSpec = EdgeWidthAnimation,
        label = "Row end fade"
    )
    var rowLeft by remember { mutableFloatStateOf(0f) }
    val fade = if (startFade > 0.dp || endFade > 0.dp) {
        Modifier.onGloballyPositioned { rowLeft = it.positionInRoot().x }
            .fadeEdge(start = startFade, end = endFade, easing = SharedEdgeFadeEasing)
    } else Modifier

    var outgoing by remember(state) { mutableStateOf<SharedMap>(emptyMap()) }
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides spec,
        LocalOutgoingSharedMap provides outgoing,
    ) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().then(fade),
            state = state,
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            contentPadding = PaddingValues(horizontal = adaptiveGridPadding(), vertical = 10.dp)
        ) {
            items(items, key = getId) { item ->
                itemContent(item, Modifier.width(cardWidth)) { sharedMap ->
                    // 共享元素在松手的这一帧接管正在展开或收起的遮罩。
                    val faded = with(density) {
                        sharedMap.withRowFadeOrNull(state, getId(item), startFade.toPx(), endFade.toPx(), rtl, rowLeft)
                    }
                    outgoing = faded.orEmpty()
                    onClick(item, faded ?: sharedMap)
                }
            }
        }
    }
}

// 仅在松手时读取一次实际位置。可见卡片直接打开，不为共享动画等待焦点滚动。
private fun SharedMap.withRowFadeOrNull(
    state: LazyListState,
    key: Any,
    startFade: Float,
    endFade: Float,
    rtl: Boolean,
    rowLeft: Float,
): SharedMap? {
    if (startFade <= 0f && endFade <= 0f) return null
    val info = state.layoutInfo
    val card = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
    val start = card.offset - info.viewportStartOffset
    val end = info.viewportEndOffset - card.offset - card.size
    val atStart = startFade > 0f && start < startFade
    val atEnd = endFade > 0f && end < endFade
    if (!atStart && !atEnd) return null
    val edge = if (atStart) startFade else endFade
    val atLeft = if (rtl) atEnd else atStart
    if (atLeft) return withEdgeFade(rowLeft + edge, rowLeft)
    val right = rowLeft + info.viewportSize.width
    return withEdgeFade(right - edge, right)
}

// 仅在翻页时读取实测像素，部分露出的下一张卡片留到下一页完整显示。
private suspend fun LazyListState.page(forward: Boolean) {
    val info = layoutInfo
    val card = info.visibleItemsInfo.firstOrNull() ?: return
    val gap = info.mainAxisItemSpacing
    val available = info.viewportSize.width - info.beforeContentPadding - info.afterContentPadding
    val step = ((available + gap) / (card.size + gap)).coerceAtLeast(1)
    val target = if (forward) {
        firstVisibleItemIndex + step
    } else {
        // 尾页可能从半张卡片起步，往回翻时把这张也完整显示出来。
        firstVisibleItemIndex - step + if (firstVisibleItemScrollOffset > 0) 1 else 0
    }
    animateScrollToItem(target.coerceIn(0, info.totalItemsCount - 1))
}

@Composable
internal fun RowPaging(
    state: LazyListState,
    itemCount: Int,
    title: String,
) {
    if (!homeLayout().showPaging || itemCount < 2) return
    if (!state.canScrollBackward && !state.canScrollForward) return

    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val arrowColor = MaterialTheme.colorScheme.onSurfaceVariant
    val colors = IconButtonDefaults.iconButtonColors(
        contentColor = arrowColor,
        disabledContentColor = arrowColor.copy(alpha = 0.38f)
    )
    Spacer(Modifier.width(8.dp))
    IconButton(
        modifier = Modifier.size(36.dp),
        colors = colors,
        enabled = state.canScrollBackward,
        onClick = { scope.launch { state.page(forward = false) } }
    ) {
        Icon(
            imageVector = vectorResource(if (rtl) RemixIcon.Arrows.arrowRightSLine else RemixIcon.Arrows.arrowLeftSLine),
            contentDescription = "$title，上一页",
            modifier = Modifier.size(18.dp)
        )
    }
    IconButton(
        modifier = Modifier.size(36.dp),
        colors = colors,
        enabled = state.canScrollForward,
        onClick = { scope.launch { state.page(forward = true) } }
    ) {
        Icon(
            imageVector = vectorResource(if (rtl) RemixIcon.Arrows.arrowLeftSLine else RemixIcon.Arrows.arrowRightSLine),
            contentDescription = "$title，下一页",
            modifier = Modifier.size(18.dp)
        )
    }
}
