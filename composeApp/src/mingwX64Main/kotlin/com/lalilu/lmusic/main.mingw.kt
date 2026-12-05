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

import com.compose.sdl.nativeComposeWindow
import com.lalilu.lmusic.impl.installMingwImageLoader
import io.github.vinceglb.filekit.FileKit
import org.koin.core.context.startKoin

/**
 * Windows 原生桌面端（mingwX64）的入口。
 *
 * 与 JVM 版 `main.kt` 的差别：
 * - 窗口由端口的 `nativeComposeWindow` 创建（SDL3 + Skia），不是 AWT/Swing
 * - 没有窗口状态记忆、崩溃报告、离线 Sentry —— 这些依赖 JVM 侧的实现
 * - 数据层走 `MingwDatabase`（纯内存，不持久化）
 */
fun main() {
    FileKit.init(appId = "LMusic")
    startKoin { koinSetup() }
    platformSetupCoil()
    // Coil 的 mingw 移植版会为 null 数据的请求抛异常，先套一层兜底，避免组合阶段直接炸掉进程
    installMingwImageLoader()

    nativeComposeWindow(title = "LMusic", width = 1280, height = 800) {
        App()
    }
}
