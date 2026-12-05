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
 * Kotlin/Native 桌面端（mingwX64）：`sh.calvin.reorderable` 没有 Windows 制品，
 * 这里退化为**不支持拖拽排序**。
 *
 * 行照常渲染、点击与长按都正常，只是拖不动——歌单顺序在 Windows 上暂时无法调整。
 */
actual class ReorderableListState

@Composable
actual fun rememberReorderableListState(
    lazyListState: LazyListState,
    onMove: (fromKey: Any, toKey: Any) -> Unit,
): ReorderableListState = ReorderableListState()

@Composable
actual fun LazyItemScope.ReorderableRow(
    state: ReorderableListState,
    key: Any,
    content: @Composable ReorderableRowScope.(isDragging: Boolean) -> Unit,
) {
    val rowScope = object : ReorderableRowScope {
        override fun Modifier.dragHandle(
            onDragStopped: () -> Unit,
        ): Modifier = this
    }
    rowScope.content(false)
}
