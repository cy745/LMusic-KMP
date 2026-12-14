package com.lalilu.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.window.core.layout.WindowSizeClass

val PageMaxWidth = 1200.dp

/** 只收窄内容，保留两侧的滚动区域以及贴边的滚动条。 */
@Composable
fun BoxWithConstraintsScope.centeredPagePadding(
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
    horizontal: Dp = 0.dp,
): PaddingValues = with(LocalDensity.current) {
    // 按像素分配两侧留白，避免奇数余量分别取整后内容宽度反复变化 1px。
    val extra = (constraints.maxWidth - PageMaxWidth.roundToPx()).coerceAtLeast(0)
    val start = extra / 2
    PaddingValues(
        start = start.toDp() + horizontal,
        top = top,
        end = (extra - start).toDp() + horizontal,
        bottom = bottom,
    )
}

/** 从中等宽度到内容上限连续增加留白，避免跨断点时整行平移。 */
@Composable
fun adaptiveGridPadding(): Dp {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    return remember(window, density) {
        derivedStateOf {
            with(density) {
                val start = WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp
                val end = WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND.dp
                val progress = ((window.containerSize.width.toDp() - start) / (end - start)).coerceIn(0f, 1f)
                lerp(16.dp, 32.dp, progress).roundToPx().toDp().coerceIn(16.dp, 32.dp)
            }
        }
    }.value
}

interface LazyGridContent {

    @Composable
    fun register(): LazyGridScope.() -> Unit


    fun <T> LazyGridScope.gridItems(
        items: () -> List<T>,
        key: (T) -> Any,
        contentType: (List<T>) -> Any? = { null },
        span: () -> Int = { 1 },
        itemContent: @Composable BoxScope.(T) -> Unit = {}
    ) {
        items(
            items = items().chunked(span()),
            key = { list -> list.joinToString { key(it).toString() } },
            contentType = contentType,
            span = { GridItemSpan(maxLineSpan) }
        ) { list ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .wrapContentHeight()
                    .animateContentSize()
            ) {
                list.forEach {
                    Box(
                        modifier = Modifier.weight(1f)
                    ) {
                        itemContent(it)
                    }
                }
            }
        }
    }
}

@Composable
fun rememberGridItemPadding(
    count: Int,
    gapHorizontal: Dp,
    gapVertical: Dp = 0.dp,
    paddingValues: PaddingValues,
): (Int) -> PaddingValues {
    val layoutDirection = LocalLayoutDirection.current

    return remember(count, paddingValues, gapHorizontal, gapVertical, layoutDirection) {
        val paddingStart = paddingValues.calculateStartPadding(layoutDirection)
        val paddingEnd = paddingValues.calculateEndPadding(layoutDirection)

        val averageGap =
            (paddingStart + paddingEnd + (gapHorizontal * (count - 1))) / count.toFloat()
        val resultList = mutableListOf<PaddingValues>()

        var tempPaddingStart = paddingStart
        var tempPaddingEnd = averageGap - tempPaddingStart

        for (i in 0 until count) {
            resultList.add(
                PaddingValues(
                    start = tempPaddingStart.coerceAtLeast(0.dp),
                    end = tempPaddingEnd.coerceAtLeast(0.dp)
                )
            )

            tempPaddingStart = gapHorizontal - tempPaddingEnd
            tempPaddingEnd = if (i != count - 1) averageGap - tempPaddingStart else paddingEnd
        }

        { index ->
            resultList.getOrNull(index % count)
                ?.let {
                    if (index < count) it else PaddingValues(
                        top = gapVertical,
                        start = it.calculateStartPadding(layoutDirection),
                        end = it.calculateEndPadding(layoutDirection)
                    )
                }
                ?: PaddingValues()
        }
    }
}


fun LazyGridScope.divider(block: (Modifier) -> Modifier = { it }) {
    item(
        contentType = "divider",
        span = { GridItemSpan(maxLineSpan) }
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .let(block)
        )
    }
}
