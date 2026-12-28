@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.GpuMode
import com.lalilu.lmusic.status.*
import kotlinx.cinterop.*

internal fun panelScale(display: UInt) = 1f
internal fun panelGpu() = GpuMode.Auto
internal fun configurePanel(window: ComposeNativeWindow) = lm_status_activate()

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
