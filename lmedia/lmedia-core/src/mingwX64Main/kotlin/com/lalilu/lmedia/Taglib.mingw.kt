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

package com.lalilu.lmedia

import com.lalilu.lmedia.domain.model.Metadata

/**
 * Kotlin/Native 桌面端（mingwX64）的 Taglib 退化实现。
 *
 * iOS 走的是 cinterop（`src/nativeInterop/taglib` 下有头文件和 `.def`），
 * Windows 上要做同样的事需要先把 libtag 交叉编译成 mingw 静态库并写一份新的 `.def`。
 * 在补齐之前这里全部返回空值：
 *
 * - `version()` 返回空串，调用方据此判断「当前平台没有 Taglib」
 * - `readMetadata` / `getLyric` / `getPicture` 返回 null
 *
 * **这意味着 native 桌面端目前无法从本地音频文件读元数据、歌词和内嵌封面。**
 * 在线数据源（WebDAV 等自带元数据的来源）不受影响。
 */
@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual object Taglib {
    actual fun version(): String = ""

    actual suspend fun readMetadata(fd: Int): Metadata? = null
    actual suspend fun readMetadata(path: String): Metadata? = null

    actual suspend fun getLyric(fd: Int): String? = null
    actual suspend fun getLyric(path: String): String? = null

    actual suspend fun getPicture(fd: Int): ByteArray? = null
    actual suspend fun getPicture(path: String): ByteArray? = null
}
