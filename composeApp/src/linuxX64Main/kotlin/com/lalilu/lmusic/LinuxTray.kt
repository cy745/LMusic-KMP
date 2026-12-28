@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic

import androidx.compose.ui.graphics.asSkiaBitmap
import cnames.structs.SDL_TrayEntry
import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.GpuMode
import com.lalilu.lmusic.settings.desktopIcon
import com.lalilu.lmusic.status.lm_has_host
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import sdl3.*

internal fun panelScale(display: UInt) =
    if (SDL_GetCurrentVideoDriver()?.toKString() == "wayland") 1f else SDL_GetDisplayContentScale(display)
internal fun panelGpu() = GpuMode.Auto
internal fun configurePanel(window: ComposeNativeWindow) = Unit

internal fun createTrayIcon(window: ComposeNativeWindow, tray: DesktopTray): TrayIcon = object : TrayIcon {
    private val actions = mutableListOf<StableRef<() -> Unit>>()
    private val handle = desktopIcon.asSkiaBitmap().let { bitmap ->
        bitmap.readPixels()?.usePinned { pixels ->
            val icon = SDL_CreateSurfaceFrom(bitmap.width, bitmap.height, SDL_PIXELFORMAT_BGRA32,
                pixels.addressOf(0), bitmap.rowBytes) ?: return@usePinned null
            try {
                window.rawSdlHandles().window?.let { SDL_SetWindowIcon(it.reinterpret(), icon) }
                SDL_CreateTray(icon, "LMusic")
            } finally {
                SDL_DestroySurface(icon)
            }
        }
    }
    private val menu = handle?.let { SDL_CreateTrayMenu(it) }
    private fun add(label: String, action: () -> Unit): Boolean {
        val entry = SDL_InsertTrayEntryAt(menu ?: return false, -1, label, SDL_TRAYENTRY_BUTTON) ?: return false
        val ref = StableRef.create(action)
        actions.add(ref)
        SDL_SetTrayEntryCallback(entry, staticCFunction { context: COpaquePointer?, _: CPointer<SDL_TrayEntry>? ->
            context!!.asStableRef<() -> Unit>().get().invoke()
        }, ref.asCPointer())
        return true
    }

    private val ready = add("显示主窗口", tray::restore) && add("播放控制", tray::openPanel) &&
        add("退出 LMusic", tray.exit)
    override suspend fun isAvailable() = ready && probeTrayHost {
        withContext(Dispatchers.IO) { lm_has_host() }
    }
    override fun tooltip(text: String) { handle?.let { SDL_SetTrayTooltip(it, text) } }
    override fun close() {
        handle?.let { SDL_DestroyTray(it) }
        actions.forEach { it.dispose() }
    }
}

@androidx.compose.runtime.Composable
internal fun BindDesktopMedia(window: ComposeNativeWindow, tray: DesktopTray) {
    if (tray.panel != null) BindArtwork(tray, encode = false)
}
