package com.lalilu.lmusic.screen

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import com.lalilu.navigation.Screen
import kotlinx.coroutines.flow.Flow

internal data class SidebarRowInfo(
    val title: String, val icon: ImageVector?, val subtitle: String? = null, val cover: Flow<Any?>? = null,
)

internal sealed class SidebarItem(val key: String) {
    data object Divider : SidebarItem("divider")
    class Gap(val previous: SidebarEntry?, val next: SidebarEntry?) : SidebarItem("gap:${previous?.key ?: "empty"}")
    class Group(val group: SidebarGroup) : SidebarItem(group.key)
    class Pin(val pin: SidebarPin, val groupId: String?, val info: SidebarRowInfo) : SidebarItem(pin.key)
    class Visit(key: String, val index: Int, val screen: Screen, val info: SidebarRowInfo) : SidebarItem(key)

    val nested get() = this is Pin && groupId != null

    fun asPin() = when (this) {
        is Pin -> pin
        is Visit -> screen.sidebarRoute()?.let {
            SidebarPin(com.lalilu.navigation.uniqueScreenKey(), it, screen.sidebarTitle(), screen.sidebarArtist())
        }
        else -> null
    }
}

internal sealed interface SidebarDrop {
    data class Inside(val group: SidebarGroup, val before: String?) : SidebarDrop
    data class Outside(val beforeKey: String?) : SidebarDrop
    data class Combine(val target: SidebarItem.Pin) : SidebarDrop
}

internal data class SidebarMarker(val drop: SidebarDrop, val key: String, val fraction: Float)

internal data class SidebarDrag(
    val item: SidebarItem, val pin: SidebarPin?, val grab: Offset, val position: Offset,
    val marker: SidebarMarker? = null,
) {
    val offset get() = position - grab

    fun applyTo(layout: SidebarLayout): SidebarLayout = when (val drop = marker?.drop) {
        is SidebarDrop.Combine -> if (pin == null) layout else layout.combine(pin, drop.target.pin.id)
        is SidebarDrop.Inside -> if (pin == null) layout else layout.insert(pin, drop.group.id, drop.before)
        is SidebarDrop.Outside -> when {
            item is SidebarItem.Group -> layout.moveGroup(item.group.id, drop.beforeKey)
            pin != null -> layout.insertOutside(pin, drop.beforeKey)
            else -> layout
        }
        null -> layout
    }
}

internal class SidebarLanding(val drag: SidebarDrag, val targetKey: String, val originY: Int?)

internal class SidebarDragState(val list: LazyListState) {
    var drag by mutableStateOf<SidebarDrag?>(null)
    var landing by mutableStateOf<SidebarLanding?>(null)
    var width = 0
    var height = 0

    fun hit(position: Offset, rows: List<SidebarItem>): Pair<SidebarItem, Float>? {
        val row = rowAt(position) ?: return null
        val item = rows.getOrNull(row.index)?.takeIf { it.key == row.key } ?: return null
        return item to (position.y - row.offset)
    }

    private fun rowAt(position: Offset) = list.layoutInfo.visibleItemsInfo.firstOrNull {
        position.x >= 0 && position.x < width && position.y >= 0 && position.y < height &&
            position.y >= it.offset && position.y < it.offset + it.size
    }

    fun move(position: Offset, rows: List<SidebarItem>, layout: SidebarLayout) {
        val current = drag ?: return
        val row = rowAt(position)
        val item = row?.let { rows.getOrNull(it.index) }?.takeIf { it.key == row.key }
        val marker = if (item == null) null else {
            val fraction = (position.y - row.offset) / row.size
            markerFor(current.item, item, position.x, fraction, layout, rows)
        }
        drag = current.copy(position = position, marker = marker)
    }

    private fun markerFor(
        source: SidebarItem, item: SidebarItem, x: Float, fraction: Float,
        layout: SidebarLayout, rows: List<SidebarItem>,
    ): SidebarMarker? {
        if (item.key == source.key || item == SidebarItem.Divider || item is SidebarItem.Visit) return null
        val after = fraction >= 0.5f
        fun outside(before: String?): SidebarMarker? {
            if (source is SidebarItem.Group || source is SidebarItem.Pin && !source.nested) {
                if (before == source.key || before == layout.nextKey(source.key)) return null
            }
            // Both row edges and the gap between them lead to the same insertion boundary.
            val drop = SidebarDrop.Outside(before)
            val nextKey = before ?: SidebarItem.Divider.key
            val previous = rows.getOrNull(rows.indexOfFirst { it.key == nextKey } - 1)
            return if (previous is SidebarItem.Gap) SidebarMarker(drop, previous.key, 0.5f)
            else SidebarMarker(drop, nextKey, 0f)
        }
        fun inside(group: SidebarGroup, before: String?, line: Float): SidebarMarker? {
            if (source is SidebarItem.Pin && source.groupId == group.id) {
                val index = group.pins.indexOfFirst { it.id == source.pin.id }
                if (before == source.pin.id || before == group.pins.getOrNull(index + 1)?.id) return null
            }
            return SidebarMarker(SidebarDrop.Inside(group, before), item.key, line)
        }
        if (item is SidebarItem.Gap) return outside(item.next?.key)
        if (item is SidebarItem.Pin && item.groupId == null) {
            // Keep the outer quarters for sorting, including adjacent standalone pins.
            if (source !is SidebarItem.Group && fraction in 0.25f..0.75f) {
                return SidebarMarker(SidebarDrop.Combine(item), item.key, 0.5f)
            }
            return outside(if (after) layout.nextKey(item.key) else item.key)
        }
        val group = when (item) {
            is SidebarItem.Group -> item.group
            is SidebarItem.Pin -> layout.groups.find { it.id == item.groupId } ?: return null
            else -> return null
        }
        if (source is SidebarItem.Group) {
            if (source.group.id == group.id) return null
            if (item is SidebarItem.Group && !after) return outside(group.key)
            return outside(layout.nextKey(group.key))
        }
        if (item is SidebarItem.Group) {
            // The upper part extends the standalone slot into the label, even if the group is closed.
            if (fraction < 0.35f && (layout.topLevel.firstOrNull() != group || x < width / 4f)) {
                return outside(group.key)
            }
            return inside(group, group.pins.firstOrNull()?.id, 1f)
        }
        if (item !is SidebarItem.Pin) return null
        val next = group.pins.getOrNull(group.pins.indexOf(item.pin) + 1)
        return inside(group, if (after) next?.id else item.pin.id, if (after) 1f else 0f)
    }
}

/** Keep the gesture on the viewport so the source row can scroll off screen. */
internal fun Modifier.sidebarGestures(
    state: SidebarDragState,
    rows: () -> List<SidebarItem>,
    move: (Offset) -> Unit,
    menu: (SidebarItem, Offset, PointerType) -> Unit,
    finish: (SidebarDrag) -> Unit,
) = pointerInput(state) {
    try {
        awaitEachGesture {
            var event: PointerEvent
            do { event = awaitPointerEvent(PointerEventPass.Main) }
            while (event.changes.none { it.changedToDownIgnoreConsumed() })
            val down = event.changes.first { it.changedToDownIgnoreConsumed() }
            val (row, grabY) = state.hit(down.position, rows()) ?: return@awaitEachGesture
            if (row == SidebarItem.Divider || row is SidebarItem.Gap) return@awaitEachGesture
            state.landing = null
            if (down.type == PointerType.Mouse && event.buttons.isSecondaryPressed) {
                down.consume()
                menu(row, down.position, down.type)
                return@awaitEachGesture
            }
            if (down.type == PointerType.Mouse && !event.buttons.isPrimaryPressed) return@awaitEachGesture
            val touch = down.type != PointerType.Mouse
            if (touch) {
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                held.consume()
            }
            var pointer = down
            val threshold = if (touch) viewConfiguration.touchSlop else 2f * density
            while ((pointer.position - down.position).getDistance() < threshold) {
                val next = awaitPointerEvent(PointerEventPass.Initial)
                pointer = next.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (pointer.isConsumed || next.changes.any { it.id != down.id && it.pressed }) return@awaitEachGesture
                if (!pointer.pressed) {
                    if (touch) { pointer.consume(); menu(row, down.position, down.type) }
                    return@awaitEachGesture
                }
                if (touch) pointer.consume()
            }
            val pin = row.asPin()
            if (row !is SidebarItem.Group && pin == null) return@awaitEachGesture
            pointer.consume()
            state.drag = SidebarDrag(row, pin, Offset(down.position.x, grabY), pointer.position)
            move(pointer.position)
            try {
                while (true) {
                    val next = awaitPointerEvent(PointerEventPass.Initial)
                    pointer = next.changes.firstOrNull { it.id == down.id } ?: break
                    if (pointer.isConsumed || next.changes.any { it.id != down.id && it.pressed }) break
                    move(pointer.position)
                    pointer.consume()
                    if (!pointer.pressed) {
                        state.drag?.let(finish)
                        break
                    }
                }
            } finally {
                state.drag = null
            }
        }
    } finally {
        state.drag = null
    }
}
