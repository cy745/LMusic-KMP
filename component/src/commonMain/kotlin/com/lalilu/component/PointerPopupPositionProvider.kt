package com.lalilu.component

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider

/** Reads parent-relative pixels during placement so a moving pointer only repositions the popup. */
class PointerPopupPositionProvider(
    private val gap: IntOffset = IntOffset.Zero,
    private val margin: Int = 0,
    private val pointer: () -> IntOffset,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val cursor = anchorBounds.topLeft + pointer()
        return IntOffset(
            position(cursor.x, gap.x, windowSize.width, popupContentSize.width),
            position(cursor.y, gap.y, windowSize.height, popupContentSize.height),
        )
    }

    private fun position(cursor: Int, gap: Int, window: Int, size: Int): Int {
        val space = (window - size).coerceAtLeast(0)
        val inset = margin.coerceIn(0, space / 2)
        val after = cursor + gap
        val before = cursor - gap - size
        return when {
            after <= space - inset -> after.coerceAtLeast(inset)
            before >= inset -> before.coerceAtMost(space - inset)
            cursor < window / 2 -> space - inset
            else -> inset
        }
    }
}
