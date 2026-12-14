package com.lalilu.component.scrollbar

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridDefaults
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun ScrollbarLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    overscrollEffect: OverscrollEffect? = rememberOverscrollEffect(),
    scrollbarVisible: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    ScrollbarBox(state, modifier, contentPadding, visible = scrollbarVisible) { viewport ->
        LazyColumn(
            modifier = viewport, state = state, contentPadding = contentPadding,
            verticalArrangement = verticalArrangement, horizontalAlignment = horizontalAlignment,
            overscrollEffect = overscrollEffect, content = content,
        )
    }
}

@Composable
fun ScrollbarLazyVerticalGrid(
    columns: GridCells,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (reverseLayout) Arrangement.Bottom else Arrangement.Top,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    userScrollEnabled: Boolean = true,
    overscrollEffect: OverscrollEffect? = rememberOverscrollEffect(),
    scrollbarVisible: Boolean = true,
    content: LazyGridScope.() -> Unit,
) {
    ScrollbarBox(state, modifier, contentPadding, visible = scrollbarVisible, enabled = userScrollEnabled, reverseLayout = reverseLayout) { viewport ->
        LazyVerticalGrid(
            columns = columns, modifier = viewport, state = state, contentPadding = contentPadding,
            // 预取窗口按行号缓存。换列时只重置预取范围，避免沿用旧行号加载大量屏外项。
            cacheWindow = key(columns) { LazyGridDefaults.cacheWindow(state) },
            reverseLayout = reverseLayout, verticalArrangement = verticalArrangement,
            horizontalArrangement = horizontalArrangement, userScrollEnabled = userScrollEnabled,
            overscrollEffect = overscrollEffect, content = content,
        )
    }
}

@Composable
fun ScrollbarLazyVerticalStaggeredGrid(
    columns: StaggeredGridCells,
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalItemSpacing: Dp = 0.dp,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    scrollbarVisible: Boolean = true,
    content: LazyStaggeredGridScope.() -> Unit,
) {
    ScrollbarBox(state, modifier, contentPadding, visible = scrollbarVisible) { viewport ->
        LazyVerticalStaggeredGrid(
            columns = columns, modifier = viewport, state = state, contentPadding = contentPadding,
            verticalItemSpacing = verticalItemSpacing, horizontalArrangement = horizontalArrangement,
            content = content,
        )
    }
}
