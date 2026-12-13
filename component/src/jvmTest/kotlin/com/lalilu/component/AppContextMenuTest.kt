package com.lalilu.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppContextMenuTest {
    @Test
    fun pointerPopupUsesWindowCoordinatesAndStaysInsideSmallWindows() {
        val anchor = IntRect(100, 100, 150, 150)
        val position = PointerPopupPositionProvider(IntOffset(8, 16), margin = 4) { IntOffset(25, 30) }
        fun place(window: IntSize, popup: IntSize) =
            position.calculatePosition(anchor, window, LayoutDirection.Rtl, popup)
        assertEquals(IntOffset(133, 146), place(IntSize(400, 400), IntSize(100, 60)))
        assertEquals(IntOffset(17, 54), place(IntSize(160, 160), IntSize(100, 60)))
        assertEquals(IntOffset(4, 4), place(IntSize(160, 160), IntSize(140, 140)))
        assertEquals(IntOffset.Zero, place(IntSize(160, 160), IntSize(160, 160)))
    }

    @Test
    fun darkMenuHeaderUsesTheMenuForegroundEvenWhenTheHostProvidesBlack() =
        runDesktopComposeUiTest(width = 240, height = 160) {
            val colors = darkColorScheme()
            var foreground = Color.Unspecified
            val request = ContextMenuRequest(IntOffset.Zero, emptyList(), touchTargets = false) {
                val color = LocalContentColor.current
                SideEffect { foreground = color }
                Text("Astronomy")
            }
            setContent {
                MaterialTheme(colorScheme = colors) {
                    CompositionLocalProvider(LocalContentColor provides Color.Black) {
                        AppContextMenu(request) {}
                    }
                }
            }
            runOnIdle { assertEquals(colors.onSurface, foreground) }
        }
}
