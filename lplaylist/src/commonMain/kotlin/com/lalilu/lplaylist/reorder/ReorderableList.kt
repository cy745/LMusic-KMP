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
package com.lalilu.lplaylist.reorder

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 列表拖拽排序的薄封装。
 *
 * 存在的理由：`sh.calvin.reorderable` 发布了 android / ios / js / jvm / macos / wasm-js，
 * **没有 mingwX64**。它支持 macOS 原生，说明并非做不了 Kotlin/Native，只是没做 Windows。
 *
 * 策略与其他平台缺失库一致：
 * - `reorderableMain`（android / jvm / ios / web）转发现有实现，**行为一点不变**
 * - `mingwX64Main` 退化为不支持拖拽（行照常渲染、可点击，只是拖不动）
 *
 * 见 `docs/desktop-native-migration.md` 第二十三节。
 */
expect class ReorderableListState

@Composable
expect fun rememberReorderableListState(
    lazyListState: LazyListState,
    onMove: (fromKey: Any, toKey: Any) -> Unit,
): ReorderableListState

/** 行内容的作用域：拖拽把手只能在这里挂。 */
interface ReorderableRowScope {
    fun Modifier.dragHandle(
        onDragStopped: () -> Unit,
    ): Modifier
}

@Composable
expect fun LazyItemScope.ReorderableRow(
    state: ReorderableListState,
    key: Any,
    content: @Composable ReorderableRowScope.(isDragging: Boolean) -> Unit,
)
