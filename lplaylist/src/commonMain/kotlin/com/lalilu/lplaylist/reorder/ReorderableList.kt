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
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

typealias ReorderableListState = ReorderableLazyListState

@Composable
fun rememberReorderableListState(
    lazyListState: LazyListState,
    onMove: (fromKey: Any, toKey: Any) -> Unit,
): ReorderableListState = rememberReorderableLazyListState(lazyListState = lazyListState) { from, to ->
    onMove(from.key, to.key)
}

interface ReorderableRowScope {
    fun Modifier.dragHandle(
        onDragStopped: () -> Unit,
    ): Modifier
}

@Composable
fun LazyItemScope.ReorderableRow(
    state: ReorderableListState,
    key: Any,
    content: @Composable ReorderableRowScope.(isDragging: Boolean) -> Unit,
) {
    ReorderableItem(state = state, key = key) { isDragging ->
        val itemScope: ReorderableCollectionItemScope = this
        val rowScope = object : ReorderableRowScope {
            override fun Modifier.dragHandle(
                onDragStopped: () -> Unit,
            ): Modifier = with(itemScope) { this@dragHandle.draggableHandle(onDragStopped = onDragStopped) }
        }
        rowScope.content(isDragging)
    }
}
