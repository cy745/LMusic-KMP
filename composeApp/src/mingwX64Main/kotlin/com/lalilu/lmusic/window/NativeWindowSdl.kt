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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import cnames.structs.SDL_Window
import com.compose.sdl.ComposeNativeWindow
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import sdl3.SDL_GetGlobalMouseState
import sdl3.SDL_GetWindowPosition
import sdl3.SDL_GetWindowSize
import sdl3.SDL_SetWindowPosition
import sdl3.SDL_SetWindowSize

/** 窗口在桌面坐标系里的矩形（物理像素）。 */
internal data class WindowRectPx(val x: Int, val y: Int, val width: Int, val height: Int)

@OptIn(ExperimentalForeignApi::class)
private fun ComposeNativeWindow.sdlWindowHandle(): kotlinx.cinterop.CPointer<SDL_Window>? =
    rawSdlHandles().window?.reinterpret<SDL_Window>()

/**
 * 直接问 SDL 要窗口当前的物理像素位置与尺寸。
 *
 * 端口只把 `WindowState.position` 同步给 SDL，没有「从 SDL 读位置」的公开接口，
 * 而拖动 / 缩放都要一次真实起点（`WindowState.position` 初始是 `PlatformDefault`），
 * 所以这一处走 cinterop。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun ComposeNativeWindow.sdlWindowRectPx(): WindowRectPx? {
    rasterBounds()?.let { return WindowRectPx(it.x, it.y, it.width, it.height) }
    val handle = sdlWindowHandle() ?: return null
    memScoped {
        val x = alloc<IntVar>()
        val y = alloc<IntVar>()
        val w = alloc<IntVar>()
        val h = alloc<IntVar>()
        if (!SDL_GetWindowPosition(handle, x.ptr, y.ptr)) return null
        if (!SDL_GetWindowSize(handle, w.ptr, h.ptr)) return null
        return WindowRectPx(x.value, y.value, w.value, h.value)
    }
}

/** Layered presentation commits all four edges together with the freshly laid out pixels. */
@OptIn(ExperimentalForeignApi::class)
internal fun ComposeNativeWindow.applyWindowRectPx(x: Int, y: Int, width: Int, height: Int) {
    if (requestRasterBounds(x, y, width, height)) return
    val handle = sdlWindowHandle() ?: return
    SDL_SetWindowPosition(handle, x, y)
    SDL_SetWindowSize(handle, width, height)
}

/**
 * 读鼠标在桌面坐标系里的位置（物理像素）。
 *
 * 拖动 / 缩放都必须用它，不能用 Compose 给的本地点位增量：
 * 窗口一动，指针相对窗口的坐标跟着变，「增量 → 移动窗口 → 增量变小」
 * 会形成负反馈，窗口越拖越跟不上鼠标。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun sdlGlobalMousePosition(): Offset? {
    memScoped {
        val x = alloc<FloatVar>()
        val y = alloc<FloatVar>()
        SDL_GetGlobalMouseState(x.ptr, y.ptr)
        return Offset(x.value, y.value)
    }
}

/** 被抓住的是哪条边 / 哪个角。 */
internal enum class ResizeEdge { None, Left, Right, Top, Bottom, TopLeft, TopRight, BottomLeft, BottomRight }

/** 判断按下的点落在哪条边 / 角上。 [borderPx] 是命中区宽度（物理像素）。 */
internal fun resolveResizeEdge(positionPx: Offset, windowSizePx: IntSize, borderPx: Float): ResizeEdge {
    val left = positionPx.x < borderPx
    val right = positionPx.x >= windowSizePx.width - borderPx
    val top = positionPx.y < borderPx
    val bottom = positionPx.y >= windowSizePx.height - borderPx
    return when {
        top && left -> ResizeEdge.TopLeft
        top && right -> ResizeEdge.TopRight
        bottom && left -> ResizeEdge.BottomLeft
        bottom && right -> ResizeEdge.BottomRight
        left -> ResizeEdge.Left
        right -> ResizeEdge.Right
        top -> ResizeEdge.Top
        bottom -> ResizeEdge.Bottom
        else -> ResizeEdge.None
    }
}

/**
 * 按拖动位移算新的窗口矩形。
 *
 * @param start 按下时的窗口矩形
 * @param delta 鼠标在桌面坐标系里的位移（物理像素）
 */
internal fun ResizeEdge.applyResize(
    start: WindowRectPx,
    delta: Offset,
    minWidthPx: Int,
    minHeightPx: Int,
): WindowRectPx {
    val dx = delta.x.toInt()
    val dy = delta.y.toInt()

    var left = start.x
    var top = start.y
    var right = start.x + start.width
    var bottom = start.y + start.height

    when (this) {
        ResizeEdge.None -> return start
        ResizeEdge.Left -> left = (start.x + dx).coerceAtMost(right - minWidthPx)
        ResizeEdge.Right -> right = (start.x + start.width + dx).coerceAtLeast(left + minWidthPx)
        ResizeEdge.Top -> top = (start.y + dy).coerceAtMost(bottom - minHeightPx)
        ResizeEdge.Bottom -> bottom = (start.y + start.height + dy).coerceAtLeast(top + minHeightPx)
        ResizeEdge.TopLeft -> {
            left = (start.x + dx).coerceAtMost(right - minWidthPx)
            top = (start.y + dy).coerceAtMost(bottom - minHeightPx)
        }
        ResizeEdge.TopRight -> {
            right = (start.x + start.width + dx).coerceAtLeast(left + minWidthPx)
            top = (start.y + dy).coerceAtMost(bottom - minHeightPx)
        }
        ResizeEdge.BottomLeft -> {
            left = (start.x + dx).coerceAtMost(right - minWidthPx)
            bottom = (start.y + start.height + dy).coerceAtLeast(top + minHeightPx)
        }
        ResizeEdge.BottomRight -> {
            right = (start.x + start.width + dx).coerceAtLeast(left + minWidthPx)
            bottom = (start.y + start.height + dy).coerceAtLeast(top + minHeightPx)
        }
    }

    return WindowRectPx(x = left, y = top, width = right - left, height = bottom - top)
}
