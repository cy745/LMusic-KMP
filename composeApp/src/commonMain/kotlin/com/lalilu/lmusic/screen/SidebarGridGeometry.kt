package com.lalilu.lmusic.screen

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** All grid hit tests, previews and landings use the same pixel coordinates. */
internal class SidebarGridGeometry(width: Int, density: Density) {
    private val columns = 4
    private val gap = with(density) { 4.dp.roundToPx() }
    private val inset = with(density) { 16.dp.roundToPx() }
    val side = ((width - inset * 2 - gap * (columns - 1)) / columns).coerceAtLeast(1)
    private val stride = side + gap
    private val start = (width - columns * stride + gap) / 2

    fun height(count: Int) = (count + columns - 1) / columns * stride
    fun offset(index: Int) = IntOffset(start + index % columns * stride, index / columns * stride)
    fun rect(index: Int, top: Int = 0): IntRect {
        val (x, y) = offset(index)
        return IntRect(x, top + y, x + side, top + y + side)
    }

    /** Clicks in the gutters are inert. Dragging snaps to the nearest cell, including a new row. */
    fun hit(point: Offset, count: Int): Int? {
        val index = slot(point, count)
        return index.takeIf { it < count && rect(it).contains(IntOffset(point.x.toInt(), point.y.toInt())) }
    }

    fun slot(point: Offset, last: Int, previous: Int? = null): Int {
        if (previous != null && previous in 0..last) {
            val rect = rect(previous)
            val margin = gap * 1.25f
            if (point.x in rect.left - margin..rect.right + margin &&
                point.y in rect.top - margin..rect.bottom + margin) return previous
        }
        val col = ((point.x - start - side / 2f) / stride).roundToInt().coerceIn(0, columns - 1)
        val row = ((point.y - side / 2f) / stride).roundToInt().coerceAtLeast(0)
        return (row * columns + col).coerceAtMost(last)
    }
}

/** Index refers to the list after lifting the original tile. Null represents the open slot. */
internal fun SidebarGroup.gridPreview(sourceId: String?, index: Int): List<SidebarPin?> {
    val others = pins.filterNot { it.id == sourceId }
    return buildList {
        addAll(others)
        add(index.coerceIn(0, others.size), null)
    }
}

internal fun SidebarItem.Grid.previewCount(target: SidebarDrop.Inside?, sourceKey: String?): Int =
    if (target?.group?.id == group.id && tiles.none { it.key == sourceKey }) tiles.size + 1 else tiles.size
