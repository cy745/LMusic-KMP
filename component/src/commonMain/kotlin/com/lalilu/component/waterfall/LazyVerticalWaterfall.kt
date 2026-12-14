package com.lalilu.component.waterfall

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.layout.LazyLayout
import androidx.compose.foundation.lazy.layout.LazyLayoutItemProvider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private data class ItemPosition<T>(val item: T, val key: Any, val x: Int, val y: Int, val width: Int)

private class ItemMotion<T> {
    val placement = WaterfallPlacement()
    var last: ItemPosition<T>? = null
}

private data class ScrollAnchor(val key: Any, val viewportY: Int)

private class WaterfallViewport {
    var anchor: ScrollAnchor? = null
    var scroll = 0
    var width = -1
    var lanes: WaterfallLanes? = null
    var pendingScroll: Int? = null
}

private class WaterfallItems<T> {
    var keys: Set<Any>? = null
    val visible = mutableMapOf<Any, ItemMotion<T>>()
    val leaving = mutableStateMapOf<Any, ItemPosition<T>>()
}

private enum class FullWidthItem { Header, Empty }

private class WaterfallItemProvider<T>(
    private val data: List<T>,
    private val keys: List<Any>,
    private val indices: Map<Any, Int>,
    val exiting: List<ItemPosition<T>>,
    private val contentType: (T) -> Any?,
    private val header: (@Composable () -> Unit)?,
    private val emptyContent: @Composable () -> Unit,
    private val content: @Composable (T, Any, Boolean) -> Unit,
) : LazyLayoutItemProvider {
    val exitStart = 1 + maxOf(1, data.size)
    override val itemCount = exitStart + exiting.size

    override fun getKey(index: Int): Any = when {
        index == 0 -> FullWidthItem.Header
        index >= exitStart -> exiting[index - exitStart].key
        data.isEmpty() -> FullWidthItem.Empty
        else -> keys[index - 1]
    }

    override fun getIndex(key: Any): Int = when (key) {
        FullWidthItem.Header -> 0
        FullWidthItem.Empty -> if (data.isEmpty()) 1 else -1
        else -> indices[key]?.plus(1) ?: exiting.indexOfFirst { it.key == key }.let {
            if (it < 0) -1 else exitStart + it
        }
    }

    private fun itemAt(index: Int): T =
        if (index >= exitStart) exiting[index - exitStart].item else data[index - 1]

    override fun getContentType(index: Int): Any? = when (val key = getKey(index)) {
        is FullWidthItem -> key
        else -> contentType(itemAt(index))
    }

    @Composable
    override fun Item(index: Int, key: Any) {
        when (key) {
            FullWidthItem.Header -> Box { header?.invoke() }
            FullWidthItem.Empty -> Box { emptyContent() }
            else -> content(itemAt(index), key, index < exitStart)
        }
    }
}

/**
 * A lazy vertical waterfall with stable reading order. Item i belongs to column i % columns.
 * [columns] receives the available width before [contentPadding]. Supply a bounded viewport.
 * [key] must be unique, stable and saveable on the host platform. [contentType] groups
 * interchangeable content for reuse. [items] may be an immutable list or a snapshot state list.
 *
 * [estimateItemHeight] maps a column width to the expected height of an unmeasured item.
 * Visible items are always measured at their actual width. Nearby items are kept composed
 * so that column changes, reorders, insertions and removals can animate across the viewport.
 */
@Composable
fun <T> LazyVerticalWaterfall(
    items: List<T>,
    key: (T) -> Any,
    columns: (Dp) -> Int,
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    spacing: Dp = 0.dp,
    estimateItemHeight: (Dp) -> Dp = { it },
    contentType: (T) -> Any? = { null },
    animatePlacement: Boolean = true,
    header: (@Composable () -> Unit)? = null,
    emptyContent: @Composable () -> Unit = {},
    itemContent: @Composable (T) -> Unit,
) {
    require(spacing >= 0.dp) { "spacing must be non-negative" }
    val data = if (items is SnapshotStateList<T>) items.toList() else items
    val keys = remember(data, key) { data.map(key) }
    val indices = remember(keys) {
        buildMap(keys.size) {
            keys.forEachIndexed { index, id ->
                require(put(id, index) == null) { "Duplicate waterfall key: $id" }
            }
        }
    }
    val scope = rememberCoroutineScope()
    val layoutItems = remember { WaterfallItems<T>() }
    val viewportState = remember(state) { WaterfallViewport() }
    val entering = remember(indices.keys) {
        val added = layoutItems.keys?.let { indices.keys - it }.orEmpty()
        layoutItems.leaving.keys.removeAll(indices.keys)
        for ((id, motion) in layoutItems.visible) {
            if (id !in indices) motion.last?.let { layoutItems.leaving[id] = it }
        }
        layoutItems.keys = indices.keys
        added.toMutableSet()
    }
    LaunchedEffect(indices.keys) {
        delay(220)
        entering.clear()
    }
    val provider = WaterfallItemProvider(
        data = data,
        keys = keys,
        indices = indices,
        exiting = layoutItems.leaving.values.toList(),
        contentType = contentType,
        header = header,
        emptyContent = emptyContent,
    ) { item, id, present ->
        WaterfallItem(item, id, present, id in entering, layoutItems, itemContent)
    }
    BoxWithConstraints(modifier) {
        require(constraints.hasBoundedHeight && constraints.hasBoundedWidth) {
            "LazyVerticalWaterfall requires a bounded viewport"
        }
        val columnCount = columns(maxWidth)
        require(columnCount > 0) { "columns must be positive" }
        val viewport = constraints.maxHeight
        // verticalScroll translates the content every frame. Refill the measured range only
        // after crossing half a viewport; the extra screen of cards covers movement in between.
        val scrollBand = remember(state, viewport) {
            val step = (viewport / 2).coerceAtLeast(1)
            derivedStateOf(structuralEqualityPolicy()) { state.value / step * step }
        }
        val corrections = remember(keys) { IntArray(data.size) }
        val lanes = remember(corrections, columnCount) { WaterfallLanes(corrections, columnCount) }
        LazyLayout(
            itemProvider = { provider },
            modifier = Modifier.fillMaxWidth().layout { measurable, bounds ->
                val child = measurable.measure(bounds)
                // verticalScroll publishes its new maxValue during measure. Applying a deep
                // anchor before this point would clamp it to the previous column count's range.
                if (!isLookingAhead) {
                    viewportState.pendingScroll?.let { target ->
                        viewportState.pendingScroll = null
                        state.dispatchRawDelta((target - state.value).toFloat())
                    }
                }
                layout(child.width, child.height) { child.place(0, 0) }
            }.verticalScroll(state),
        ) { constraints ->
            val width = constraints.maxWidth
            val start = contentPadding.calculateStartPadding(layoutDirection).roundToPx()
            val end = contentPadding.calculateEndPadding(layoutDirection).roundToPx()
            val gap = spacing.roundToPx()
            val top = contentPadding.calculateTopPadding().roundToPx()
            val bottom = contentPadding.calculateBottomPadding().roundToPx()
            val inner = (width - start - end).coerceAtLeast(0)
            val contentConstraints = Constraints.fixedWidth(inner)
            val heading = if (header != null) compose(0).single().measure(contentConstraints) else null
            val emptyPlaceable = if (data.isEmpty()) {
                compose(1).single().measure(contentConstraints)
            } else null
            val firstTop = top + (heading?.let { it.height + gap } ?: 0)
            val available = (inner - (columnCount - 1) * gap).coerceAtLeast(0)
            // A one-pixel wider cover in just one lane becomes a whole row of vertical drift
            // hundreds of albums down. Distribute spare pixels between columns instead.
            val cellWidth = available / columnCount
            val remainder = available % columnCount
            val estimate = estimateItemHeight(cellWidth.toDp()).roundToPx().coerceAtLeast(1)
            val bandStart = scrollBand.value
            val oldScroll = Snapshot.withoutReadObservation { state.value }
            // A resize (including lookahead clamping the old scroll range) is not user input.
            // Keep the same key and screen coordinate across all passes and breakpoint reversals.
            val reflow = viewportState.width != width || viewportState.lanes !== lanes
            val anchor = viewportState.anchor?.takeIf { reflow || oldScroll == viewportState.scroll }
            val anchorIndex = anchor?.let { indices[it.key] }
            fun anchoredScroll(): Int {
                if (anchor == null || anchorIndex == null) return oldScroll
                return (firstTop + lanes.topOf(anchorIndex, estimate, gap) - anchor.viewportY).coerceAtLeast(0)
            }
            // When a shorter data set removes the anchor, the old scroll can be past every item.
            val beforeMeasure = (0 until columnCount).maxOf { lanes.height(it, estimate, gap) }
            val estimatedBottom = firstTop + (beforeMeasure - gap).coerceAtLeast(0) + bottom
            val rangeStart = if (reflow || anchorIndex != null) anchoredScroll() else bandStart
            val viewportTop = rangeStart.coerceAtMost((estimatedBottom - viewport).coerceAtLeast(0))
            // Include neighbours so a moving card can enter or leave the viewport mid-animation.
            val from = viewportTop - firstTop - viewport
            val until = viewportTop - firstTop + 2 * viewport
            val placed = ArrayList<Pair<ItemPosition<T>, Placeable>>()
            val removed = ArrayList<Pair<ItemPosition<T>, Placeable>>()
            val measuredIds = mutableSetOf<Any>()
            var tallest = 0
            for (lane in 0 until columnCount) {
                val x = start + lane * (cellWidth + gap) + lane * remainder / maxOf(1, columnCount - 1)
                val (firstRow, firstY) = lanes.seek(lane, from, estimate, gap)
                var y = firstY
                var row = firstRow
                while (row < lanes.rows(lane) && y <= until) {
                    val index = row * columnCount + lane
                    val item = data[index]
                    val itemKey = keys[index]
                    val child = compose(index + 1).single().measure(Constraints.fixedWidth(cellWidth))
                    measuredIds += itemKey
                    lanes.record(index, child.height, estimate)
                    placed += ItemPosition(item, itemKey, x, firstTop + y, cellWidth) to child
                    y += child.height + gap
                    row++
                }
                tallest = maxOf(tallest, lanes.height(lane, estimate, gap) - gap)
            }
            provider.exiting.forEachIndexed { index, position ->
                val child = compose(provider.exitStart + index).single().measure(Constraints.fixedWidth(position.width))
                removed += position to child
            }
            val height = firstTop + (emptyPlaceable?.height ?: tallest) + bottom
            fun anchorAt(scroll: Int): ScrollAnchor? {
                if (scroll <= 0) return null
                return placed.firstOrNull { (p, child) ->
                    p.y <= scroll && scroll < p.y + child.height + gap
                }?.first?.let { ScrollAnchor(it.key, it.y - scroll) }
            }
            if (!isLookingAhead) {
                val target = anchoredScroll().coerceAtMost((height - viewport).coerceAtLeast(0))
                viewportState.pendingScroll = target.takeIf { it != oldScroll }
                viewportState.scroll = target
                viewportState.width = width
                viewportState.lanes = lanes
                viewportState.anchor = if (anchorIndex != null) anchor else anchorAt(target)
            }
            layout(width, maxOf(height, viewport)) {
                for ((position, child) in removed) {
                    child.placeRelative(position.x, position.y, zIndex = -1f)
                }
                heading?.placeRelative(start, top)
                emptyPlaceable?.placeRelative(start, firstTop)
                if (!isLookingAhead) {
                    layoutItems.visible.keys.retainAll(measuredIds)
                    // A resize may start between two refills. Capture the album actually at
                    // the edge on this placement, including the user's latest scroll offset.
                    val scroll = state.value
                    if (scroll != viewportState.scroll) {
                        viewportState.anchor = anchorAt(scroll)
                        viewportState.scroll = scroll
                    }
                }
                for ((position, child) in placed) {
                    if (isLookingAhead) {
                        child.placeRelative(position.x, position.y)
                    } else {
                        val motion = layoutItems.visible.getOrPut(position.key) { ItemMotion() }
                        val viewportY = position.y - state.value
                        val target = Offset(position.x.toFloat(), viewportY.toFloat())
                        val offset = motion.placement.offsetFor(lanes, target, scope, animatePlacement)
                        val x = position.x + offset.x.roundToInt()
                        val y = position.y + offset.y.roundToInt()
                        motion.last = position.copy(x = x, y = y)
                        child.placeRelative(x, y)
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> WaterfallItem(
    item: T,
    key: Any,
    present: Boolean,
    inserted: Boolean,
    items: WaterfallItems<T>,
    content: @Composable (T) -> Unit,
) {
    val opacity = remember { Animatable(if (inserted) 0f else 1f) }
    LaunchedEffect(present) {
        val target = if (present) 1f else 0f
        if (opacity.value != target) opacity.animateTo(target, tween(180))
        if (!present) items.leaving.remove(key)
    }
    val interaction = if (present) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
        // Exit is visual only. Discard presses on the outgoing content.
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach {
                    if (it.pressed || it.previousPressed) it.consume()
                }
            }
        }
    }
    Box(interaction.fillMaxWidth().graphicsLayer { alpha = opacity.value }) {
        content(item)
    }
}
