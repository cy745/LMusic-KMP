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
package com.lalilu.lmusic.util

import androidx.compose.ui.Modifier

/**
 * Kotlin/Native 桌面端（mingwX64）：空实现。
 *
 * JVM 那份靠 `Modifier.onPointerEvent(PointerEventType.Press)` 读鼠标侧键，
 * 这个 API 在端口的 native ui 里没有对应实现。
 * **代价：Windows 上鼠标侧键不能当返回键用**，界面里的返回按钮照常工作。
 */
actual fun Modifier.handleMouseBackPress(): Modifier = this
