@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.GpuMode
import com.lalilu.lmusic.status.*
import kotlinx.cinterop.*
import platform.AppKit.NSColor
import platform.AppKit.NSWindow

internal fun panelScale(display: UInt) = 1f
internal fun panelGpu() = GpuMode.Auto
internal fun configurePanel(window: ComposeNativeWindow) {
    window.cocoaWindow()?.configureTrayCorners()
    lm_status_activate()
}

internal fun NSWindow.configureTrayCorners() {
    setOpaque(false)
    backgroundColor = NSColor.clearColor
    val view = contentView ?: return
    // Clip the entire SDL surface, including opaque Metal frames. AppKit uses points on Retina too.
    view.wantsLayer = true
    view.layer?.apply {
        cornerRadius = view.bounds.useContents { size.width } * TRAY_CORNER_RADIUS / TRAY_PANEL_WIDTH
        masksToBounds = true
    }
}

internal fun createTrayIcon(window: ComposeNativeWindow, tray: DesktopTray): TrayIcon = object : TrayIcon {
    private val ref = StableRef.create(tray)
    private val handle = lm_status_create(DESKTOP_ICON, ref.asCPointer(), staticCFunction { context: COpaquePointer?, event: Int ->
        val host = context!!.asStableRef<DesktopTray>().get()
        when (event) {
            1 -> host.openPanel()
            2 -> host.restore()
            3 -> host.exit()
        }
    })

    override suspend fun isAvailable() = lm_status_visible(handle) != 0
    override fun restored() = lm_status_activate()
    override fun tooltip(text: String) = lm_status_tip(handle, text)
    override fun close() {
        lm_status_close(handle)
        ref.dispose()
    }
}

internal fun ComposeNativeWindow.mediaHandle(): COpaquePointer? = null
