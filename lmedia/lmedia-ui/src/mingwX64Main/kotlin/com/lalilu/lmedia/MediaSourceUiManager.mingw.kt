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

import androidx.compose.ui.Modifier
import com.lalilu.component.LazyStaggeredGridContent
import com.lalilu.lmedia.domain.source.MediaSource

/**
 * Kotlin/Native 桌面端（mingwX64）的媒体源平台界面。
 *
 * 与 Web 一致返回 null：本地文件夹源需要目录选择器，
 * 而 `filekit-dialogs-compose` 没有 mingwX64 变体（见文档第十八节）。
 * 其余数据源（Subsonic / WebDAV / Remote）走 commonMain 的通用实现，不受影响。
 */
actual fun MediaSource.platformMediaSourceContent(modifier: Modifier): LazyStaggeredGridContent? {
    return null
}
