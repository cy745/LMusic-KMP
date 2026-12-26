@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import kotlinx.cinterop.useContents
import platform.AppKit.*
import platform.CoreGraphics.CGRectMake
import kotlin.test.Test
import kotlin.test.assertEquals

class MacWindowBoundsTest {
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
