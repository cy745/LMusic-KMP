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
package com.lalilu.lmusic

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import coil3.disk.DiskCache
import coil3.network.NetworkFetcher
import coil3.network.ktor3.asNetworkClient
import com.lalilu.component.scrollbar.ProvideDesktopScrollbars
import com.lalilu.lhome.component.LocalDesktopRowPaging
import com.lalilu.lmusic.impl.CoverNetworkClient
import com.lalilu.lmusic.win32.lm_initial_extent
import kotlinx.cinterop.ExperimentalForeignApi
import com.compose.sdl.Window
import com.compose.sdl.nativeComposeApp
import com.lalilu.lalbum.screen.LocalResizableAlbumWaterfall
import com.lalilu.component.LocalWindowResizeInProgress
import com.lalilu.lmusic.impl.installMingwImageLoader
import com.lalilu.lmusic.window.NativeWindowFrame
import com.lalilu.lmusic.window.withWindowPresentation
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.winhttp.WinHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import okio.Path.Companion.toPath
import org.koin.core.context.startKoin

/**
 * Windows 原生桌面端（mingwX64）的入口。
 *
 * 与 JVM 版 `main.kt` 的差别：
 * - 窗口由端口的 `nativeComposeWindow` 创建（SDL3 + Skia），不是 AWT/Swing
 * - 没有窗口状态记忆、崩溃报告、离线 Sentry —— 这些依赖 JVM 侧的实现
 *
 * Win32 保留系统窗框，标题栏覆盖在 Compose 内容上。
 */
@OptIn(coil3.annotation.ExperimentalCoilApi::class)
fun main() {
    val cacheRoot = windowsAppData(local = true).toPath() / "LMusic" / "Cache"
    FileKit.init(appId = "LMusic", cacheDir = PlatformFile(cacheRoot.toString()))
    startKoin { koinSetup() }
    val draggingScrollbar = MutableStateFlow(false)
    platformSetupCoil(components = {
        add(NetworkFetcher.Factory(networkClient = {
            val client = HttpClient(WinHttp) {
                install(HttpTimeout) { requestTimeoutMillis = 30_000 }
            }
            CoverNetworkClient(client.asNetworkClient(), draggingScrollbar)
        }))
    }) {
        diskCache { DiskCache.Builder().directory(cacheRoot / "covers").build() }
    }
    // Coil 的 mingw 移植版会为 null 数据的请求抛异常，先套一层兜底，避免组合阶段直接炸掉进程
    installMingwImageLoader()

    withWindowPresentation { gpu -> startDesktop(gpu, draggingScrollbar) }
}

@OptIn(ExperimentalForeignApi::class)
private fun startDesktop(gpu: com.compose.sdl.GpuMode, draggingScrollbar: MutableStateFlow<Boolean>) {
    nativeComposeApp {
        // This SDL port takes WindowState dimensions in window coordinates (physical pixels on Windows).
        val windowState = rememberWindowState(
            width = lm_initial_extent(1280, true).dp,
            height = lm_initial_extent(800, false).dp,
        )
        val onClose: () -> Unit = remember { { exitApplication() } }

        Window(
            onCloseRequest = onClose,
            title = "LMusic",
            state = windowState,
            undecorated = false,
            gpu = gpu,
            showFpsInTitle = true,
        ) {
            val resizing = remember { mutableStateOf(false) }
            CompositionLocalProvider(
                LocalWindowResizeInProgress provides resizing,
                LocalResizableAlbumWaterfall provides true,
                LocalDesktopRowPaging provides true,
            ) {
                NativeWindowFrame(
                    state = windowState,
                    onCloseRequest = onClose,
                ) {
                    ProvideDesktopScrollbars(onDragChanged = { draggingScrollbar.value = it }) { App() }
                }
            }
        }
    }
}
