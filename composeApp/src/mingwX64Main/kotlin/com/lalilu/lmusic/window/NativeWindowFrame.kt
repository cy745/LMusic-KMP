/*
 * Copyright (c) 2026 lalilu. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.lalilu.lmusic.window

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.compose.sdl.ComposeNativeWindow
import com.compose.sdl.ComposeWindowScope
import com.lalilu.lmusic.component.LocalWindowResizeInProgress
import kotlin.math.roundToInt

/** 自绘标题栏的高度（与 Windows 11 默认标题栏一致） */
internal val TitleBarHeight = 36.dp

/** 最小化 / 最大化 / 关闭按钮的宽度（与 Windows 11 一致的 46x32 比例） */
internal val CaptionButtonWidth = 46.dp

/** Windows title controls overlay the scene. Pages opt into the title inset through statusBarsPadding. */
@OptIn(InternalComposeUiApi::class)
@Composable
fun ComposeWindowScope.NativeWindowFrame(
    state: WindowState,
    onCloseRequest: () -> Unit,
    title: String = "LMusic",
    content: @Composable () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val colors = if (isDark) TitleBarColors.Dark else TitleBarColors.Light

    val chrome = rememberNativeWindowChrome(window)
    val parentInsets = LocalPlatformWindowInsets.current
    val density = Density(chrome.dpi.intValue / 96f, LocalDensity.current.fontScale)
    val hostWindowInfo = LocalWindowInfo.current
    val windowInfo = remember(hostWindowInfo, density) {
        object : WindowInfo by hostWindowInfo {
            override val containerDpSize: DpSize
                get() = with(density) { containerSize.toSize().toDpSize() }
        }
    }
    val heightPx = with(density) { TitleBarHeight.roundToPx() }
    val insets = remember(parentInsets, heightPx) {
        object : PlatformWindowInsets by parentInsets {
            override val statusBars = PlatformInsets(
                left = parentInsets.statusBars.left,
                top = maxOf(parentInsets.statusBars.top, heightPx),
                right = parentInsets.statusBars.right,
                bottom = parentInsets.statusBars.bottom,
            )
        }
    }

    CompositionLocalProvider(LocalDensity provides density, LocalWindowInfo provides windowInfo) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalPlatformWindowInsets provides insets) { content() }
            // Windows caption controls stay on the physical right even for RTL app content.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                WindowTitleBar(state, colors, title, chrome, onCloseRequest)
                if (state.placement == WindowPlacement.Floating) {
                    WindowResizeBorders(window, chrome) { rect ->
                        window.applyWindowRectPx(rect.x, rect.y, rect.width, rect.height)
                    }
                }
            }
        }
    }
}

/** 边缘 / 角上的缩放命中区宽度。 */
internal val ResizeBorderThickness = 6.dp

/**
 * 八条缩放条带（四边 + 四角）。
 *
 * 只在边缘几 dp 内挂指针处理，中间的内容区不受影响。
 * 拖动时用桌面绝对坐标算「新矩形」，逐帧写回 SDL，整个过程中渲染循环一直在跑。
 */
@Composable
private fun ComposeWindowScope.WindowResizeBorders(
    nativeWindow: ComposeNativeWindow,
    chrome: NativeWindowChrome,
    onResize: (WindowRectPx) -> Unit,
) {
    val density = LocalDensity.current
    val minWidthPx = with(density) { 640.dp.toPx() }.roundToInt()
    val minHeightPx = with(density) { 480.dp.toPx() }.roundToInt()
    val hover = remember { MutableInteractionSource() }
    val edgeHovered by hover.collectIsHoveredAsState()
    // Compose applies its first SDL cursor after the Win32 mouse message returns.
    LaunchedEffect(chrome, edgeHovered) {
        if (edgeHovered) chrome.refreshResizeCursor()
    }
    val handle = Modifier.hoverable(hover)

    Box(modifier = Modifier.fillMaxSize()) {
        ResizeHandle(
            edge = ResizeEdge.Top,
            modifier = handle
                .fillMaxWidth()
                .height(ResizeBorderThickness)
                .align(Alignment.TopCenter),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        ResizeHandle(
            edge = ResizeEdge.Bottom,
            modifier = handle
                .fillMaxWidth()
                .height(ResizeBorderThickness)
                .align(Alignment.BottomCenter),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        ResizeHandle(
            edge = ResizeEdge.Left,
            modifier = handle
                .fillMaxHeight()
                .width(ResizeBorderThickness)
                .align(Alignment.CenterStart),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        ResizeHandle(
            edge = ResizeEdge.Right,
            modifier = handle
                .fillMaxHeight()
                .width(ResizeBorderThickness)
                .align(Alignment.CenterEnd),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        // 角放在最后，压在边条带之上，保证角优先命中
        ResizeHandle(
            edge = ResizeEdge.TopLeft,
            modifier = handle
                .size(ResizeBorderThickness * 2)
                .align(Alignment.TopStart),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        ResizeHandle(
            edge = ResizeEdge.TopRight,
            modifier = handle
                .size(ResizeBorderThickness * 2)
                .align(Alignment.TopEnd),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        ResizeHandle(
            edge = ResizeEdge.BottomLeft,
            modifier = handle
                .size(ResizeBorderThickness * 2)
                .align(Alignment.BottomStart),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
        ResizeHandle(
            edge = ResizeEdge.BottomRight,
            modifier = handle
                .size(ResizeBorderThickness * 2)
                .align(Alignment.BottomEnd),
            nativeWindow = nativeWindow,
            onResize = onResize,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
        )
    }
}

@Composable
private fun ResizeHandle(
    edge: ResizeEdge,
    modifier: Modifier,
    nativeWindow: ComposeNativeWindow,
    onResize: (WindowRectPx) -> Unit,
    minWidthPx: Int,
    minHeightPx: Int,
) {
    val resizing = LocalWindowResizeInProgress.current
    Box(
        modifier = modifier.pointerInput(edge, nativeWindow, resizing, minWidthPx, minHeightPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startRect = nativeWindow.sdlWindowRectPx() ?: return@awaitEachGesture
                val startMouse = sdlGlobalMousePosition() ?: return@awaitEachGesture

                // 角上按下去也算一次缩放，先吃掉，避免下面内容区同时收到点击
                down.consume()

                nativeWindow.setResizeGesture(true)
                resizing?.value = true
                try {
                    var lastRequested = startRect
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break

                        val mouse = sdlGlobalMousePosition() ?: break
                        val next = edge.applyResize(
                            start = startRect,
                            delta = mouse - startMouse,
                            minWidthPx = minWidthPx,
                            minHeightPx = minHeightPx,
                        )
                        if (next != lastRequested) {
                            onResize(next)
                            lastRequested = next
                        }
                        change.consume()
                        if (!change.pressed) break
                    }
                } finally {
                    resizing?.value = false
                    nativeWindow.setResizeGesture(false)
                }
            }
        }
    )
}

@Composable
private fun ComposeWindowScope.WindowTitleBar(
    state: WindowState,
    colors: TitleBarColors,
    title: String,
    chrome: NativeWindowChrome,
    onCloseRequest: () -> Unit,
) {
    val focused = LocalWindowInfo.current.isWindowFocused
    val isMaximized = state.placement == WindowPlacement.Maximized

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(TitleBarHeight)
            .alpha(if (focused) 1f else 0.65f)
    ) {
        // Win32 hit-tests the area to the left of the caption buttons as HTCAPTION.
        Row(
            modifier = Modifier.matchParentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(12.dp))
            AppLogoBadge()
            Spacer(modifier = Modifier.width(8.dp))
            val fps = window.fps
            BasicText(
                text = if (fps > 0) "$title · $fps FPS" else "$title · — FPS",
                style = TextStyle(
                    color = colors.foreground,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 320.dp),
            )
        }

        // 按钮层：贴在右侧，覆盖在拖动层上面
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
        ) {
            CaptionButton(
                colors = colors,
                onClick = { chrome.command(true) { state.isMinimized = true } },
            ) { drawMinimizeGlyph(colors.glyph) }

            CaptionButton(
                colors = colors,
                nativeHovered = chrome.maximizeHovered.value,
                onClick = { chrome.command(false) { state.toggleMaximize() } },
            ) {
                if (isMaximized) drawRestoreGlyph(colors.glyph) else drawMaximizeGlyph(colors.glyph)
            }

            CaptionButton(
                colors = colors,
                isClose = true,
                onClick = onCloseRequest,
            ) { drawCloseGlyph(it) }
        }
    }
}

/**
 * 标题栏按钮。外观参考 Windows 11：
 * - 悬停显示浅色高亮
 * - 关闭按钮悬停变红
 */
@Composable
private fun CaptionButton(
    colors: TitleBarColors,
    isClose: Boolean = false,
    nativeHovered: Boolean = false,
    onClick: () -> Unit,
    drawGlyph: DrawScope.(Color) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val background = when {
        isClose && hovered -> colors.closeHover
        hovered || nativeHovered -> colors.hover
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .width(CaptionButtonWidth)
            .fillMaxHeight()
            .background(background)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(10.dp)) { drawGlyph(if (isClose && hovered) Color.White else colors.glyph) }
    }
}

/** 应用图标：圆角方块 + 音符，配色取自应用图标里的珊瑚红 */
@Composable
private fun AppLogoBadge() {
    Canvas(modifier = Modifier.size(18.dp)) {
        val side = size.minDimension
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFF7A6B), Color(0xFFE0453F)),
                start = Offset.Zero,
                end = Offset(side, side),
            ),
            cornerRadius = CornerRadius(side * 0.28f),
        )

        // 八分音符：一条符杆 + 一个符头 + 一条符尾
        val stroke = side * 0.09f
        val headRadius = side * 0.13f
        val stemTop = side * 0.26f
        val stemBottom = side * 0.62f
        val stemX = side * 0.60f

        drawLine(
            color = Color.White,
            start = Offset(stemX, stemTop),
            end = Offset(stemX, stemBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color.White,
            start = Offset(stemX, stemTop),
            end = Offset(side * 0.80f, side * 0.30f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = Color.White,
            radius = headRadius,
            center = Offset(stemX - headRadius * 0.91f, stemBottom),
        )
    }
}

private fun DrawScope.drawMinimizeGlyph(color: Color) {
    val y = size.height / 2f
    drawLine(
        color = color,
        start = Offset(size.width * 0.05f, y),
        end = Offset(size.width * 0.95f, y),
        strokeWidth = size.height * 0.1f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawMaximizeGlyph(color: Color) {
    val stroke = size.height * 0.1f
    drawRect(
        color = color,
        topLeft = Offset(size.width * 0.06f, size.height * 0.06f),
        size = Size(size.width * 0.88f, size.height * 0.88f),
        style = Stroke(width = stroke),
    )
}

private fun DrawScope.drawRestoreGlyph(color: Color) {
    val stroke = size.height * 0.1f
    // 后面那张「纸」
    drawRect(
        color = color,
        topLeft = Offset(size.width * 0.06f, size.height * 0.26f),
        size = Size(size.width * 0.68f, size.height * 0.68f),
        style = Stroke(width = stroke),
    )
    // 前面那张「纸」
    drawRect(
        color = color,
        topLeft = Offset(size.width * 0.26f, size.height * 0.06f),
        size = Size(size.width * 0.68f, size.height * 0.68f),
        style = Stroke(width = stroke),
    )
}

private fun DrawScope.drawCloseGlyph(color: Color) {
    val stroke = size.height * 0.1f
    drawLine(
        color = color,
        start = Offset(size.width * 0.08f, size.height * 0.08f),
        end = Offset(size.width * 0.92f, size.height * 0.92f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = Offset(size.width * 0.92f, size.height * 0.08f),
        end = Offset(size.width * 0.08f, size.height * 0.92f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
}

private fun WindowState.toggleMaximize() {
    placement = when (placement) {
        WindowPlacement.Maximized -> WindowPlacement.Floating
        else -> WindowPlacement.Maximized
    }
}

/** 标题栏配色。标题栏在应用主题之外，所以按系统深浅色给一套中性的「窗体装饰」色。 */
private data class TitleBarColors(
    val foreground: Color,
    val glyph: Color,
    val hover: Color,
    val closeHover: Color,
) {
    companion object {
        val Dark = TitleBarColors(
            foreground = Color(0xFFE8E8E8),
            glyph = Color(0xFFE8E8E8),
            hover = Color(0x1AFFFFFF),
            closeHover = Color(0xFFC42B1C),
        )
        val Light = TitleBarColors(
            foreground = Color(0xFF1A1A1A),
            glyph = Color(0xFF1A1A1A),
            hover = Color(0x14000000),
            closeHover = Color(0xFFC42B1C),
        )
    }
}
