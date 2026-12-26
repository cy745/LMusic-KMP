package com.lalilu.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** 用网格宽度的比例和行号表示位置。窗口改变尺寸时，像素坐标始终按本帧计算。 */
@Composable
fun <T> AnimatedColumnGrid(
    items: List<T>,
    itemKey: (T) -> Any,
    columns: Int,
    modifier: Modifier = Modifier,
    gap: Dp = 0.dp,
    content: @Composable (T) -> Unit,
) {
    require(columns > 0)
    if (items.isEmpty()) return
    val spec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Offset(0.001f, 0.001f))
    val grid by animateOffsetAsState(
        Offset(1f / columns, (items.lastIndex / columns).toFloat()), spec, label = "grid-size"
    )
    // 换列和换位共用同一个动画，途中改变目标时从卡片当前位置继续。
    val positions = items.mapIndexed { index, item ->
        key(itemKey(item)) {
            animateOffsetAsState(
                Offset((index % columns).toFloat() / columns, (index / columns).toFloat()),
                spec, label = "grid-position"
            )
        }
    }
    Layout(
        content = {
            items.forEach { item ->
                key(itemKey(item)) { Box(propagateMinConstraints = true) { content(item) } }
            }
        },
        modifier = modifier.fillMaxWidth(),
    ) { children, constraints ->
        val space = gap.roundToPx()
        val width = constraints.maxWidth
        fun edge(fraction: Float) = ((width + space) * fraction).roundToInt()
        val cells = children.mapIndexed { i, child ->
            val x = positions[i].value.x
            val size = edge(x + grid.x) - edge(x) - space
            child.measure(Constraints.fixedWidth(size.coerceAtLeast(0)))
        }
        val stride = cells.maxOf { it.height } + space
        val height = (grid.y * stride).roundToInt() + stride - space
        layout(width, constraints.constrainHeight(height)) {
            cells.forEachIndexed { i, cell ->
                val (x, y) = positions[i].value
                cell.placeRelative(edge(x), (y * stride).roundToInt())
            }
        }
    }
}
