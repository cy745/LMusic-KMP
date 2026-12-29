package com.lalilu.lhome.component

import com.lalilu.animateThemeColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.vectorResource

/** 仅由桌面窗口开启，平板接入鼠标或切换宽屏布局时仍保留触控布局。 */
val LocalDesktopRowPaging = staticCompositionLocalOf { false }

internal val RowVerticalPadding = 10.dp
private val PagingTarget = 40.dp
private val PagingInset = 4.dp

@Composable
internal fun RowPagingBox(
    state: LazyListState,
    title: String,
    cardWidth: Dp,
    content: @Composable () -> Unit,
) {
    if (!LocalDesktopRowPaging.current) {
        content()
        return
    }

    var hovered by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                // 同时观察卡片和浮层，不消费列表的点击或拖动事件。
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull()
                when {
                    event.type == PointerEventType.Exit || pointer?.type != PointerType.Mouse -> hovered = false
                    event.type == PointerEventType.Enter || event.type == PointerEventType.Move -> {
                        val p = pointer.position
                        hovered = p.x >= 0 && p.x < size.width && p.y >= 0 && p.y < size.height
                    }
                }
            }
        }
    }) {
        content()

        // 与封面中心对齐。按钮独立于 LazyRow 的渐隐层，显隐不参与卡片排布。
        val top = RowVerticalPadding + (cardWidth - PagingTarget) / 2
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        PagingButton(
            modifier = Modifier.align(Alignment.TopStart).offset(x = PagingInset, y = top),
            visible = hovered && state.canScrollBackward,
            label = "$title，上一页",
            pointsRight = rtl,
            onClick = { scope.launch { state.page(forward = false) } },
        )
        PagingButton(
            modifier = Modifier.align(Alignment.TopEnd).offset(x = -PagingInset, y = top),
            visible = hovered && state.canScrollForward,
            label = "$title，下一页",
            pointsRight = !rtl,
            onClick = { scope.launch { state.page(forward = true) } },
        )
    }
}

@Composable
private fun PagingButton(
    modifier: Modifier,
    visible: Boolean,
    label: String,
    pointsRight: Boolean,
    onClick: () -> Unit,
) {
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(145))
    if (!visible && opacity == 0f) return

    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val colors = MaterialTheme.colorScheme
    val contentColor = colors.onSecondaryContainer
    // 与标题栏的选中态 FilterChip 共用配色，只对交互强度做动画，换主题时底色和箭头同步更新。
    val stateAlpha by animateFloatAsState(
        when {
            pressed -> 0.12f
            hovered -> 0.08f
            else -> 0f
        },
        tween(140),
    )
    val fill = contentColor.copy(alpha = stateAlpha).compositeOver(animateThemeColor(colors.secondaryContainer).value.copy(alpha = 0.93f))
    // 淡出开始就把命中区域交还给卡片，阴影单独淡出以免被透明图层裁掉。
    val click = if (visible) {
        Modifier.clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
    } else Modifier
    Box(modifier.size(PagingTarget).then(click), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(34.dp)
                .dropShadow(
                    CircleShape,
                    Shadow(
                        radius = if (pressed) 6.dp else 14.dp,
                        offset = DpOffset(0.dp, if (pressed) 2.dp else 5.dp),
                        color = colors.scrim.copy(alpha = 0.32f * opacity),
                    )
                )
                .background(fill.copy(alpha = fill.alpha * opacity), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = vectorResource(
                    if (pointsRight) RemixIcon.Arrows.arrowRightSLine else RemixIcon.Arrows.arrowLeftSLine
                ),
                contentDescription = if (visible) label else null,
                modifier = Modifier.size(22.dp),
                tint = contentColor.copy(alpha = opacity),
            )
        }
    }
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
    val lastIndex = info.totalItemsCount - 1
    // 窗口比单张卡片还窄时，最后一次向前翻页需要露出卡片尾部。
    val offset = if (target > lastIndex) (card.size - available).coerceAtLeast(0) else 0
    animateScrollToItem(target.coerceIn(0, lastIndex), scrollOffset = offset)
}
