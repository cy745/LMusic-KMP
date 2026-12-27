@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import androidx.compose.ui.graphics.asSkiaBitmap
import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.GpuMode
import com.lalilu.lmusic.win32.*
import kotlinx.cinterop.*
import org.jetbrains.compose.resources.decodeToImageBitmap
import sdl3.*
import kotlin.io.encoding.Base64

internal fun ComposeNativeWindow.hwnd(): COpaquePointer? {
    val props = SDL_GetWindowProperties(rawSdlHandles().window?.reinterpret())
    return SDL_GetPointerProperty(props, "SDL.window.win32.hwnd", null)
}

internal fun panelScale(display: UInt) = SDL_GetDisplayContentScale(display)
internal fun panelGpu() = GpuMode.CpuRaster
internal fun configurePanel(window: ComposeNativeWindow) = lm_panel_style(window.hwnd())

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
internal fun createTrayIcon(window: ComposeNativeWindow, tray: DesktopTray): TrayIcon = object : TrayIcon {
    private val ref = StableRef.create(tray)
    private val handle = window.hwnd()?.let { hwnd ->
        val bitmap = Base64.decode(ANDROID_ICON).decodeToImageBitmap().asSkiaBitmap()
        bitmap.readPixels()?.usePinned { pixels ->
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
            }, pixels.addressOf(0), bitmap.width)
        }
    }
    override val available get() = handle?.pointed?.registered == true

    override fun prepareHide() = available && (!WindowsSession.managed || lm_tray_relay(handle))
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
