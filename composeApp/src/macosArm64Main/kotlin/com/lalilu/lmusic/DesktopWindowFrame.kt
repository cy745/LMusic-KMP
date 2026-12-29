@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package com.lalilu.lmusic

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.ApplicationScope
import com.compose.sdl.ComposeWindowScope
import com.lalilu.component.LocalWindowResizeInProgress
import com.lalilu.lmusic.window.WindowInputRoot
import kotlinx.cinterop.*
import platform.AppKit.*
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSNotificationCenter
import sdl3.SDL_GetPointerProperty
import sdl3.SDL_GetWindowProperties

internal fun ComposeNativeWindow.cocoaWindow(): NSWindow? {
    val handle = rawSdlHandles().window ?: return null
    val properties = SDL_GetWindowProperties(handle.reinterpret())
    val pointer = SDL_GetPointerProperty(properties, "SDL.window.cocoa.window", null) ?: return null
    return interpretObjCPointer<NSWindow>(pointer.rawValue)
}

// Full-size SDL content can receive title-bar drags that AppKit didn't handle.
// Leave clicks, double-clicks, the traffic lights and resize edges to AppKit.
private fun NSWindow.observeTitleDrag(titleHeight: () -> Double): Any? {
    var grab: CValue<CGPoint>? = null
    return NSEvent.addLocalMonitorForEventsMatchingMask(
        NSEventMaskLeftMouseDown or NSEventMaskLeftMouseDragged or NSEventMaskLeftMouseUp
    ) { event ->
        if (event == null || event.window != this) return@addLocalMonitorForEventsMatchingMask event
        when (event.type) {
            NSEventTypeLeftMouseDown -> {
                val width = frame.useContents { size.width }
                val height = frame.useContents { size.height }
                grab = event.locationInWindow.takeIf { point ->
                    event.clickCount == 1L && point.useContents {
                        x in 90.0..(width - 6) && height - y in 6.0..titleHeight()
                    }
                }
            }
            NSEventTypeLeftMouseDragged -> grab?.let { anchor ->
                val cursor = convertPointToScreen(event.locationInWindow)
                val dx = anchor.useContents { x }
                val dy = anchor.useContents { y }
                setFrameOrigin(cursor.useContents { CGPointMake(x - dx, y - dy) })
                return@addLocalMonitorForEventsMatchingMask null
            }
            NSEventTypeLeftMouseUp -> grab = null
        }
        event
    }
}

// AppKit frames are in points, including on Retina displays. Keep the window on
// its own screen, clear of the menu bar and Dock, without re-centering it.
internal fun NSWindow.configureInitialBounds(visible: CValue<CGRect>) {
    if (styleMask and NSWindowStyleMaskFullScreen != 0uL) return
    visible.useContents {
        val left = origin.x
        val bottom = origin.y
        val width = size.width
        val height = size.height
        if (width <= 0 || height <= 0) return
        val minimumWidth = minOf(640.0, width)
        val minimumHeight = minOf(480.0, height)
        setMinSize(CGSizeMake(minimumWidth, minimumHeight))
        frame.useContents {
            val w = size.width.coerceIn(minimumWidth, width)
            val h = size.height.coerceIn(minimumHeight, height)
            val x = origin.x.coerceIn(left, left + (width - w))
            val y = origin.y.coerceIn(bottom, bottom + (height - h))
            if (x != origin.x || y != origin.y || w != size.width || h != size.height) {
                setFrame(CGRectMake(x, y, w, h), display = true)
            }
        }
    }
}

// SDL updates the drawable and pointer scale, but ComposeRootHost keeps its startup density.
internal class MacWindowInfo(host: WindowInfo, val density: Density) : WindowInfo by host {
    override val containerDpSize: DpSize
        get() = with(density) { containerSize.toSize().toDpSize() }
}

// statusBarsPadding observes state read by this getter, not replacement of the static local.
internal class MacWindowInsets(
    private val parent: PlatformWindowInsets,
    private val titlePx: State<Int>,
) : PlatformWindowInsets by parent {
    override val statusBars: PlatformInsets
        get() = with(parent.statusBars) { PlatformInsets(left, maxOf(top, titlePx.value), right, bottom) }
}

@Composable
internal fun ComposeWindowScope.DesktopWindowFrame(app: ApplicationScope, content: @Composable () -> Unit) {
    var titleHeight by remember(window) { mutableStateOf(0.dp) }
    var scale by remember(window) { mutableFloatStateOf(window.pixelDensity) }
    val resizing = remember(window) { mutableStateOf(false) }
    DisposableEffect(app, window) {
        val cocoa = window.cocoaWindow() ?: return@DisposableEffect onDispose {}
        // Extend the scene under AppKit's title bar without replacing its controls.
        fun applyTitleBar() {
            if (cocoa.styleMask and NSWindowStyleMaskFullSizeContentView == 0uL) {
                val frame = cocoa.frame
                cocoa.styleMask = cocoa.styleMask or NSWindowStyleMaskFullSizeContentView
                // AppKit preserves the content size on a style change. Preserve the outer frame instead.
                cocoa.setFrame(frame, display = true)
            }
            cocoa.titleVisibility = NSWindowTitleHidden
            cocoa.titlebarAppearsTransparent = true
            cocoa.titlebarSeparatorStyle = NSTitlebarSeparatorStyle.NSTitlebarSeparatorStyleNone
        }
        applyTitleBar()
        (cocoa.screen ?: NSScreen.mainScreen)?.let { cocoa.configureInitialBounds(it.visibleFrame) }

        fun updateHeight() {
            val height = cocoa.frame.useContents { size.height } - cocoa.contentLayoutRect.useContents { size.height }
            titleHeight = if (cocoa.styleMask and NSWindowStyleMaskFullScreen != 0uL) 0.dp else height.dp
        }
        fun updateDisplay() {
            val current = cocoa.backingScaleFactor.toFloat()
            if (current.isFinite() && current > 0f) scale = current
            updateHeight()
        }
        updateDisplay()
        val dragMonitor = cocoa.observeTitleDrag { titleHeight.value.toDouble() }
        val center = NSNotificationCenter.defaultCenter
        val resize = MacLiveResize(app, window, resizing)
        fun observe(name: String?, action: () -> Unit) =
            center.addObserverForName(checkNotNull(name), cocoa, null) { action() }
        val observers = listOf(
            observe(NSWindowDidChangeBackingPropertiesNotification, ::updateDisplay),
            observe(NSWindowDidChangeScreenNotification, ::updateDisplay),
            observe(NSWindowDidEnterFullScreenNotification, ::updateHeight),
            observe(NSWindowDidExitFullScreenNotification) {
                // SDL restores its original window style when leaving full screen.
                applyTitleBar()
                updateHeight()
            },
            observe(NSWindowWillStartLiveResizeNotification, resize::begin),
            observe(NSWindowDidEndLiveResizeNotification, resize::end),
            observe(NSWindowDidResizeNotification, resize::draw),
        )
        onDispose {
            dragMonitor?.let { NSEvent.removeMonitor(it) }
            observers.forEach { center.removeObserver(it) }
            resize.end()
        }
    }

    val parent = LocalPlatformWindowInsets.current
    val host = LocalWindowInfo.current
    val fontScale = LocalDensity.current.fontScale
    val info = remember(host, scale, fontScale) { MacWindowInfo(host, Density(scale, fontScale)) }
    val titlePx = rememberUpdatedState(with(info.density) { titleHeight.roundToPx() })
    val insets = remember(parent) { MacWindowInsets(parent, titlePx) }
    CompositionLocalProvider(
        LocalDensity provides info.density,
        LocalWindowInfo provides info,
        LocalPlatformWindowInsets provides insets,
        LocalWindowResizeInProgress provides resizing,
    ) {
        WindowInputRoot { content() }
    }
}
