@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import com.compose.sdl.ComposeNativeWindow
import com.lalilu.lmusic.win32.*
import kotlinx.cinterop.*
import sdl3.SDL_GetPointerProperty
import sdl3.SDL_GetWindowProperties

internal class NativeWindowChrome(initialDpi: Int) {
    val dpi = mutableIntStateOf(initialDpi)
    val maximizeHovered = mutableStateOf(false)
    var handle: CPointer<LmChrome>? = null

    fun refreshResizeCursor() {
        handle?.let { lm_refresh_hover_cursor(it) }
    }

    fun command(minimize: Boolean, fallback: () -> Unit) {
        val chrome = handle
        if (chrome == null) fallback() else lm_chrome_command(chrome, minimize)
    }
}

@Composable
internal fun rememberNativeWindowChrome(window: ComposeNativeWindow): NativeWindowChrome {
    val hwnd = remember(window) {
        val props = SDL_GetWindowProperties(window.rawSdlHandles().window?.reinterpret())
        SDL_GetPointerProperty(props, "SDL.window.win32.hwnd", null)
    }
    val chrome = remember(hwnd) { NativeWindowChrome(lm_window_dpi(hwnd?.reinterpret())) }
    DisposableEffect(window) {
        val ref = StableRef.create(chrome)
        chrome.handle = hwnd?.let {
            lm_chrome_open(it, staticCFunction { context: COpaquePointer?, hovered: Boolean ->
                context!!.asStableRef<NativeWindowChrome>().get().maximizeHovered.value = hovered
            }, staticCFunction { context: COpaquePointer?, dpi: Int ->
                context!!.asStableRef<NativeWindowChrome>().get().dpi.intValue = dpi
            }, ref.asCPointer())
        }
        onDispose {
            chrome.handle?.let { lm_chrome_close(it) }
            chrome.handle = null
            ref.dispose()
        }
    }
    val density = Density(chrome.dpi.intValue / 96f)
    SideEffect {
        chrome.handle?.pointed?.apply {
            button = with(density) { CaptionButtonWidth.roundToPx() }
            height = with(density) { TitleBarHeight.roundToPx() }
            edge = with(density) { ResizeBorderThickness.roundToPx() }
            corner = with(density) { (ResizeBorderThickness * 2).roundToPx() }
        }
    }
    return chrome
}
