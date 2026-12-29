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
import androidx.compose.foundation.background
import com.lalilu.themeBackground
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.rememberWindowState
import coil3.disk.DiskCache
import coil3.network.NetworkFetcher
import coil3.network.ktor3.asNetworkClient
import com.lalilu.LMusicTheme
import com.lalilu.ScreenModeHandler
import com.lalilu.component.scrollbar.ProvideDesktopScrollbars
import com.lalilu.lhome.component.LocalDesktopRowPaging
import com.lalilu.lmusic.impl.CoverNetworkClient
import com.lalilu.lmusic.win32.lm_initial_extent
import kotlinx.cinterop.ExperimentalForeignApi
import com.compose.sdl.Window
import com.compose.sdl.nativeComposeApp
import com.lalilu.lalbum.screen.LocalResizableAlbumWaterfall
import com.lalilu.component.LocalWindowResizeInProgress
import com.lalilu.lmusic.impl.installDesktopImageLoader
import com.lalilu.lmusic.window.NativeWindowFrame
import com.lalilu.lmusic.window.withWindowPresentation
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.winhttp.WinHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.core.context.startKoin
import com.lalilu.lmusic.impl.LMusicDatabase
import com.lalilu.lmusic.impl.provideDatabase
import kotlinx.coroutines.runBlocking

/**
 * Windows 原生桌面端（mingwX64）的入口。
 *
 * 与 JVM 版 `main.kt` 的差别：
 * - 窗口由端口的 `nativeComposeWindow` 创建（SDL3 + Skia），不是 AWT/Swing
 * - 没有窗口状态记忆、崩溃报告、离线 Sentry —— 这些依赖 JVM 侧的实现
 *
 * Win32 保留系统窗框，标题栏覆盖在 Compose 内容上。
 */
@OptIn(ExperimentalForeignApi::class)
fun main(args: Array<String>) {
    WindowsSession.start(args)
    if (!WindowsSession.managed && com.lalilu.lmusic.win32.lm_reopen_player()) return
    if (WindowsSession.portableData == null) {
        com.lalilu.lmusic.media.lm_use_launcher_identity(if (WindowsSession.managed) 1 else 0)
    }
    WindowsSession.run()
}

@OptIn(coil3.annotation.ExperimentalCoilApi::class)
internal fun runWindowsApplication() {
    if (UpdateProbe.checking) {
        // The helper has already snapshotted the old database. Only open the candidate here.
        try {
            val probe = provideDatabase()
            try { runBlocking { probe.playlistDao().getAll() } } finally { probe.close() }
        } catch (_: Exception) { UpdateProbe.failed() }
    }
    val draggingScrollbar = MutableStateFlow(false)
    val initializeLive = {
        val cacheRoot = desktopCacheDirectory()
        FileKit.init(appId = "LMusic", cacheDir = PlatformFile(cacheRoot.toString()))
        val app = startKoin { koinSetup() }
        if (WindowsSession.managed) {
            runBlocking { app.koin.get<LMusicDatabase>().playlistDao().getAll() }
            WindowsSession.servicesReady()
        }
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
        installDesktopImageLoader()

    }
    if (!UpdateProbe.checking) initializeLive()
    val promote: (suspend () -> Unit)? = if (!UpdateProbe.checking) null else {
        {
            WindowsSession.release()
            initializeLive()
        }
    }
    withWindowPresentation { gpu -> startDesktop(gpu, draggingScrollbar, promote) }
}

@OptIn(ExperimentalForeignApi::class)
private fun startDesktop(
    gpu: com.compose.sdl.GpuMode,
    draggingScrollbar: MutableStateFlow<Boolean>,
    promote: (suspend () -> Unit)?,
) {
    nativeComposeApp {
        // This SDL port takes WindowState dimensions in window coordinates (physical pixels on Windows).
        val windowState = rememberWindowState(
            width = lm_initial_extent(1280, true).dp,
            height = lm_initial_extent(800, false).dp,
        )
        val tray = remember { DesktopTray { exitApplication() } }

        Window(
            onCloseRequest = tray.exit,
            visible = !tray.hidden,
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
                    onCloseRequest = tray::closeWindow,
                ) {
                    val live = remember { mutableStateOf(promote == null) }
                    if (live.value) {
                        DesktopSession(tray) {
                            ProvideDesktopScrollbars(onDragChanged = { draggingScrollbar.value = it }) {
                                // Keep the page background outside the size gate and its fade, including during resize.
                                AppTheme {
                                    Box(Modifier.fillMaxSize().themeBackground()) {
                                        ScreenModeHandler {
                                            val content = if (WindowsSession.managed) Modifier.drawWithContent {
                                                drawContent()
                                                WindowsSession.drawn()
                                            } else Modifier
                                            AppContent(content)
                                        }
                                        WindowsSession.BindWindow(tray.exit)
                                    }
                                }
                            }
                        }
                    } else if (promote != null) {
                        LMusicTheme {
                            Box(
                                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                                    .drawWithContent { drawContent(); UpdateProbe.draw() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("正在验证 LMusic 更新…", color = MaterialTheme.colorScheme.onBackground)
                            }
                        }
                        LaunchedEffect(promote) {
                            while (UpdateProbe.needsDraw()) {
                                withFrameNanos { }
                                UpdateProbe.invalidate()
                            }
                            promote()
                            live.value = true
                        }
                    }
                }
            }
        }
        TrayPanel(tray)
    }
}
