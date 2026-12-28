@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.GpuMode
import com.lalilu.lmusic.win32.*
import kotlinx.cinterop.*
import sdl3.*

internal fun ComposeNativeWindow.hwnd(): COpaquePointer? {
    val props = SDL_GetWindowProperties(rawSdlHandles().window?.reinterpret())
    return SDL_GetPointerProperty(props, "SDL.window.win32.hwnd", null)
}

internal fun panelScale(display: UInt) = SDL_GetDisplayContentScale(display)
internal fun panelGpu() = GpuMode.CpuRaster
internal fun configurePanel(window: ComposeNativeWindow) = lm_panel_style(window.hwnd())

internal fun createTrayIcon(window: ComposeNativeWindow, tray: DesktopTray): TrayIcon = object : TrayIcon {
    private val ref = StableRef.create(tray)
    private val handle = window.hwnd()?.let { hwnd ->
        lm_tray_open(hwnd, ref.asCPointer(), staticCFunction { context: COpaquePointer?, event: Int ->
            val host = context!!.asStableRef<DesktopTray>().get()
            when (event.toUInt()) {
                LM_TRAY_SHOW -> host.restore()
                LM_TRAY_MENU -> host.openPanel()
                LM_TRAY_TOGGLE -> host.togglePlayback()
                LM_TRAY_CLOSE -> host.closeWindow()
                LM_TRAY_EXIT -> host.exit()
                LM_TRAY_MINIMIZED -> host.minimized = true
                LM_TRAY_RESTORED -> host.minimized = false
                LM_TRAY_LOST -> if (host.hidden) host.restore()
            }
        })
    }
    private val available get() = handle?.pointed?.registered == true

    override suspend fun isAvailable() = available
    override suspend fun prepareHide() = available && (!WindowsSession.managed || lm_tray_relay(handle))
    override fun restored() { handle?.let { lm_tray_restored(it) } }

    override fun tooltip(text: String) {
        handle?.let { lm_tray_tip(it, text.take(127).trimEnd { c -> c.isHighSurrogate() }.wcstr) }
        if (!available && tray.hidden) tray.restore()
    }

    override fun close() {
        handle?.let { lm_tray_close(it) }
        ref.dispose()
    }
}

internal fun ComposeNativeWindow.mediaHandle(): COpaquePointer? = hwnd()
