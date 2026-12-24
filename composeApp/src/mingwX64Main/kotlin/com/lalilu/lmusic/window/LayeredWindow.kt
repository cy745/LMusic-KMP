@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.lalilu.lmusic.window

import com.compose.sdl.GpuMode
import com.lalilu.lmusic.WindowsSession
import com.compose.sdl.RasterWindowTarget
import com.lalilu.lmusic.win32.*
import kotlinx.cinterop.*
import platform.posix.getenv
import sdl3.SDL_GetPointerProperty
import sdl3.SDL_GetWindowProperties

/** SDL owns input. The child swaps hardware frames and the parent can present a complete DIB. */
private class LayeredWindow(
    private val layer: CPointer<LmLayer>,
    override val rasterizeDuringResize: Boolean,
    private val trace: Boolean,
) : RasterWindowTarget() {
    private var lastError = 0u
    private var shareResizeTexture = false

    override val resizeBufferAlignment = 128
    override val glWindowVisible: Boolean get() = layer.pointed.glShown
    override fun makeGlCurrent() = lm_gl_current(layer)
    override fun prepareGlWindow(width: Int, height: Int) = lm_gl_size(layer, width, height)

    override fun swapGlWindow(): Boolean {
        val wasVisible = layer.pointed.glShown
        val swapped = lm_gl_swap(layer)
        frameSwappedWithVsync = swapped && layer.pointed.swapVsync
        if (swapped && !wasVisible && trace) println("LMusic present: GPU swap (vsync=$frameSwappedWithVsync)")
        com.lalilu.lmusic.UpdateProbe.presented(swapped, layer.pointed.hwnd)
        WindowsSession.presented(swapped)
        return swapped
    }

    override fun currentBounds(): Bounds? = memScoped {
        val rect = allocArray<IntVar>(4)
        if (lm_layer_bounds(layer, rect)) Bounds(rect[0], rect[1], rect[2], rect[3]) else null
    }

    override fun pixels(width: Int, height: Int) = lm_layer_pixels(layer, width, height)

    private var tracedSharedFrame = false

    override fun acquireResizeFramebuffer(storageWidth: Int, storageHeight: Int) =
        if (shareResizeTexture) lm_dx_acquire(layer, storageWidth, storageHeight) else 0

    override fun releaseResizeFramebuffer(bounds: Bounds, drawn: Boolean): Boolean {
        val presented = lm_dx_present(layer, bounds.width, bounds.height, bounds.x, bounds.y, drawn)
        if (trace && presented && !tracedSharedFrame) {
            println("LMusic present: shared GPU resize frame")
            tracedSharedFrame = true
        }
        com.lalilu.lmusic.UpdateProbe.presented(drawn && presented, layer.pointed.hwnd)
        WindowsSession.presented(drawn && presented)
        return presented
    }

    override fun present(width: Int, height: Int, bounds: Bounds?) {
        val wasVisible = layer.pointed.glShown
        if (wasVisible && resizing) {
            // Choose once at the handoff. On small surfaces a direct GPU readback costs less
            // than locking a second device and acquiring its GDI surface.
            shareResizeTexture = width.toLong() * height >= 1920L * 1080
        }
        val error = lm_layer_present(layer, width, height, bounds != null, bounds?.x ?: 0, bounds?.y ?: 0)
        if (error == 0u && layer.pointed.gl == null && !resizing) lm_caption_style(layer.pointed.hwnd, true)
        if (error != 0u && error != lastError) println("UpdateLayeredWindow failed (Win32 error $error)")
        if (trace && wasVisible && !layer.pointed.glShown) println("LMusic present: layered frame")
        com.lalilu.lmusic.UpdateProbe.presented(error == 0u, layer.pointed.hwnd)
        WindowsSession.presented(error == 0u)
        lastError = error
    }

    override fun close() = lm_layer_close(layer)
}

internal fun withWindowPresentation(runApp: (GpuMode) -> Unit) {
    if (!lm_register_class()) {
        runApp(GpuMode.Auto)
        return
    }
    val mode = getenv("LMUSIC_NATIVE_RENDERER")?.toKString() ?: "gpu"
    val trace = getenv("LMUSIC_TRACE_PRESENT")?.toKString() == "1"
    RasterWindowTarget.supportsDecoratedWindows = true
    RasterWindowTarget.create = { window, requested ->
        val props = SDL_GetWindowProperties(window.reinterpret())
        val hwnd = SDL_GetPointerProperty(props, "SDL.window.win32.hwnd", null)
        lm_layer_create(hwnd)?.let { layer ->
            if (requested is GpuMode.OpenGL && !lm_gl_open(layer)) {
                lm_layer_close(layer)
                null
            } else {
                if (trace && requested is GpuMode.OpenGL) println("LMusic GPU: ${lm_gl_renderer()?.toKString()} ($mode)")
                LayeredWindow(layer, mode == "hybrid", trace)
            }
        }
    }
    try {
        runApp(if (mode == "cpu") GpuMode.CpuRaster else GpuMode.OpenGL)
    } finally {
        RasterWindowTarget.create = null
        RasterWindowTarget.supportsDecoratedWindows = false
        lm_unregister_class()
    }
}
