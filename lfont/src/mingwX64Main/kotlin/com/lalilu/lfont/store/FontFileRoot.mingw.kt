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

package com.lalilu.lfont.store

import kotlinx.io.files.Path

/**
 * Kotlin/Native 桌面端（mingwX64）的字体文件存储。
 *
 * 与 Web 一致走内存兜底：native 端的字体加载路径暂未接入（见
 * `docs/desktop-native-migration.md` 第十九节，`loadFontFamily` 在 mingw 上返回 null），
 * 所以持久化在这里没有意义。
 */
actual fun createFontFileStore(): FontFileStore = InMemoryFontFileStore()

internal actual fun fontFileRoot(): Path = Path("lfont")
