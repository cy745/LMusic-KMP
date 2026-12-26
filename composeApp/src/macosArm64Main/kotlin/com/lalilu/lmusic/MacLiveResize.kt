@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.lalilu.lmusic

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asComposeCanvas
import com.compose.sdl.ApplicationScope
import com.compose.sdl.ApplicationScopeImpl
import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.WindowInstance
import com.compose.sdl.animationClockNanos
import com.compose.sdl.graphics.NativeFinishableCanvas
import kotlinx.cinterop.interpretObjCPointer
import kotlinx.cinterop.objcPtr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import org.jetbrains.skia.impl.use
import platform.AppKit.NSEventTrackingRunLoopMode
import platform.AppKit.NSView
import platform.AppKit.NSViewLayerContentsPlacementTopLeft
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSRunLoop
import platform.Foundation.NSTimer
import platform.Metal.MTLCommandQueueProtocol
import platform.Metal.MTLDeviceProtocol
import platform.QuartzCore.CAMetalLayer
import platform.QuartzCore.CACurrentMediaTime
import platform.QuartzCore.CATransaction

// AppKit tracks the resize inside SDL_PollEvent. The normal render loop resumes on mouse-up.
internal class MacLiveResize(
    private val app: ApplicationScope,
    private val window: ComposeNativeWindow,
    private val resizing: MutableState<Boolean>,
) {
    private val view = window.rawSdlHandles().metalView?.let { interpretObjCPointer<NSView>(it.rawValue) }
    private val placement = view?.layerContentsPlacement
    private var drawing = false
    private var presenter: ResizePresenter? = null
    private var animationTimer: NSTimer? = null
    private var lastFrame = 0.0

    fun begin() {
        if (resizing.value) return
        resizing.value = true
        view?.layerContentsPlacement = NSViewLayerContentsPlacementTopLeft
        // AppKit stops sending resize notifications when the pointer holds still.
        // Supply pending animation frames until SDL takes over again on mouse-up.
        animationTimer = NSTimer.timerWithTimeInterval(1.0 / 60, repeats = true) {
            if (CACurrentMediaTime() - lastFrame >= 1.0 / 120) draw(animationOnly = true)
        }.also { NSRunLoop.mainRunLoop.addTimer(it, forMode = NSEventTrackingRunLoopMode) }
    }

    fun end() {
        animationTimer?.invalidate()
        animationTimer = null
        resizing.value = false
        if (placement != null) view?.layerContentsPlacement = placement
        presenter?.close()
        presenter = null
    }

    fun draw() = draw(animationOnly = false)

    private fun draw(animationOnly: Boolean) {
        if (!resizing.value || drawing) return
        val renderer = (app as? ApplicationScopeImpl)?.runtime?.windows
            ?.firstOrNull { it.facade === window } ?: return
        if (animationOnly && !renderer.frameClock.hasAwaiters && !renderer.host.hasAnimationAwaiters()) return
        lastFrame = CACurrentMediaTime()
        drawing = true
        try {
            renderer.installGlobals()
            renderer.backend.updateWindowSize()
            if (renderer.backend.pixelWidth <= 0 || renderer.backend.pixelHeight <= 0) return
            renderer.host.setConstraints(renderer.backend.pixelWidth, renderer.backend.pixelHeight)
            // WindowWrapper publishes pane width during layout. Recompose in the same tick.
            renderer.host.measureAndLayout()
            renderer.host.sendAnimationFrame(animationClockNanos())
            Snapshot.sendApplyNotifications()
            runBlocking {
                yield()
                renderer.frameClock.sendFrame()
                yield()
            }
            val layer = view?.layer as? CAMetalLayer
            if (layer != null) {
                // Retry missing Metal resources on the next tick, never twice on the same layer.
                val active = presenter ?: ResizePresenter.create(layer)?.also { presenter = it } ?: return
                active.draw(renderer)
            } else {
                CATransaction.flush()
                renderer.renderFrame()
            }
        } finally {
            drawing = false
        }
    }
}

// ComposeOwner captures Main when Window is created. Let its layout animations
// resume inline on the SDL thread even while AppKit is inside the resize loop.
internal inline fun <T> withWindowDispatcher(create: () -> T): T {
    val main = Dispatchers.Main
    Dispatchers.injectMain(main.immediate)
    return try {
        create()
    } finally {
        Dispatchers.injectMain(main)
    }
}

// Skia factories can throw or return null. Keep this boundary outside Compose drawing.
internal inline fun <T : Any> acquireResizeResource(create: () -> T?): T? = try {
    create()
} catch (_: Exception) {
    null
}

// During live resize present the drawable on the AppKit thread in the same transaction
// as the window bounds. SDL's normal command-buffer presentation is asynchronous.
private class ResizePresenter(
    private val layer: CAMetalLayer,
    private val queue: MTLCommandQueueProtocol,
    private val context: DirectContext,
) {
    companion object {
        fun create(layer: CAMetalLayer): ResizePresenter? {
            val device = layer.device?.let { interpretObjCPointer<MTLDeviceProtocol>(it.objcPtr()) } ?: return null
            val queue = device.newCommandQueue() ?: return null
            val context = acquireResizeResource {
                DirectContext.makeMetal(device.objcPtr(), queue.objcPtr())
            } ?: return null
            return ResizePresenter(layer, queue, context)
        }
    }

    fun draw(renderer: WindowInstance) {
        val width = renderer.backend.pixelWidth
        val height = renderer.backend.pixelHeight
        Snapshot.sendApplyNotifications()
        renderer.host.measureAndLayout()
        val previous = layer.presentsWithTransaction
        layer.presentsWithTransaction = true
        try {
            layer.drawableSize = CGSizeMake(width.toDouble(), height.toDouble())
            layer.contentsScale = renderer.backend.pixelDensity.toDouble()
            val drawable = layer.nextDrawable() ?: return
            val target = acquireResizeResource {
                BackendRenderTarget.makeMetal(width, height, drawable.texture.objcPtr())
            } ?: return
            target.use {
                val surface = acquireResizeResource {
                    Surface.makeFromBackendRenderTarget(
                        context, target, SurfaceOrigin.TOP_LEFT, SurfaceColorFormat.BGRA_8888, null
                    )
                } ?: return
                surface.use {
                    it.canvas.clear(0xff121212.toInt())
                    val canvas = it.canvas.asComposeCanvas()
                    renderer.host.drawRoot(canvas)
                    (canvas as? NativeFinishableCanvas)?.finish()
                    it.flushAndSubmit()
                }
            }
            // Skia has already submitted the draw. A marker on its queue lets us
            // wait for scheduling without blocking on GPU completion.
            val marker = queue.commandBuffer() ?: return
            marker.commit()
            marker.waitUntilScheduled()
            drawable.present()
            CATransaction.flush()
        } finally {
            layer.presentsWithTransaction = previous
        }
    }

    fun close() = context.close()
}
