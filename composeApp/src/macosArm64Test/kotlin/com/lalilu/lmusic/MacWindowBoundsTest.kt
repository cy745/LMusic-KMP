@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package com.lalilu.lmusic

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.cinterop.useContents
import platform.AppKit.*
import platform.CoreGraphics.CGRectMake
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MacWindowBoundsTest {
    @Test
    fun trayClipsTheNativeSurfaceInPointsAtFullAndReducedSize() {
        NSApplication.sharedApplication
        for (scale in listOf(1.0, 0.5)) {
            val panel = NSWindow(
                contentRect = CGRectMake(0.0, 0.0, 310.0 * scale, 366.0 * scale),
                styleMask = NSWindowStyleMaskBorderless,
                backing = NSBackingStoreBuffered,
                defer = false,
            )
            panel.setReleasedWhenClosed(false)
            try {
                panel.configureTrayCorners()
                assertFalse(panel.isOpaque())
                assertEquals(0.0, panel.backgroundColor?.alphaComponent)
                val layer = assertNotNull(panel.contentView?.layer)
                assertTrue(layer.masksToBounds)
                assertEquals(17.0 * scale, layer.cornerRadius)
            } finally {
                panel.close()
            }
        }
    }

    @Test
    fun attachedSidebarReadsTheCurrentTitleInsetAcrossScaleAndFullscreenChanges() {
        val parent = object : PlatformWindowInsets {
            override val statusBars = PlatformInsets(1, 0, 2, 3)
        }
        val title = mutableIntStateOf(64)
        val insets = MacWindowInsets(parent, title)
        for (pixels in listOf(64, 32, 0, 32, 64)) {
            title.intValue = pixels
            assertEquals(PlatformInsets(1, pixels, 2, 3), insets.statusBars)
        }
    }

    @Test
    fun switchingRetinaKeepsLogicalSizeEvenWhenTheHostKeepsItsStartupDensity() {
        val host = object : WindowInfo {
            override val isWindowFocused = true
            override var containerSize = IntSize(2560, 1600)
            override val containerDpSize get() = DpSize((containerSize.width / 2).dp, (containerSize.height / 2).dp)
        }
        for (scale in listOf(2, 1, 2)) {
            val info = MacWindowInfo(host, Density(scale.toFloat(), 1.2f))
            host.containerSize = IntSize(1280 * scale, 800 * scale)
            assertEquals(DpSize(1280.dp, 800.dp), info.containerDpSize)
            host.containerSize = IntSize(720 * scale, 540 * scale)
            assertEquals(DpSize(720.dp, 540.dp), info.containerDpSize)
        }
    }

    @Test
    fun fitsVisibleAreaInPointsAndLeavesSmallerWindowsAlone() {
        NSApplication.sharedApplication
        val window = NSWindow(
            contentRect = CGRectMake(0.0, 0.0, 1280.0, 800.0),
            styleMask = NSWindowStyleMaskTitled or NSWindowStyleMaskResizable or NSWindowStyleMaskFullSizeContentView,
            backing = NSBackingStoreBuffered,
            defer = true,
        )
        window.setReleasedWhenClosed(false)
        try {
            val workArea = CGRectMake(0.0, 60.0, 1024.0, 660.0)
            window.configureInitialBounds(workArea)
            window.frame.useContents {
                assertEquals(60.0, origin.y)
                assertEquals(1024.0, size.width)
                assertEquals(660.0, size.height)
            }
            window.minSize.useContents {
                assertEquals(640.0, width)
                assertEquals(480.0, height)
            }
            window.setFrame(CGRectMake(50.0, 100.0, 800.0, 550.0), display = false)
            window.configureInitialBounds(workArea)
            window.frame.useContents {
                assertEquals(50.0, origin.x)
                assertEquals(100.0, origin.y)
                assertEquals(800.0, size.width)
                assertEquals(550.0, size.height)
            }
        } finally {
            window.close()
        }
    }
}
