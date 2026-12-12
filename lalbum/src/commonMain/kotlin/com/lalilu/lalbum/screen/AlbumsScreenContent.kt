package com.lalilu.lalbum.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.lalilu.component.scrollbar.ScrollbarBox
import com.lalilu.component.scrollbar.ScrollbarLazyVerticalStaggeredGrid
import com.lalilu.component.waterfall.LazyVerticalWaterfall
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.extensions.SharedMap
import com.lalilu.lalbum.component.AlbumCard
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.navigation.smartbar.NavigatorHeader

val LocalResizableAlbumWaterfall = staticCompositionLocalOf { false }

@Composable
internal fun AlbumsScreenContent(
    modifier: Modifier = Modifier,
    albums: SortResult<LAlbum> = SortResult.empty(),
    showText: () -> Boolean = { true },
    searchKeyword: String = "",
    onClearSearch: () -> Unit = {},
    onClickAlbum: (LAlbum, SharedMap) -> Unit
) {
    val statusBar = WindowInsets.statusBars
    val statusBarPadding = statusBar.asPaddingValues()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )

    val padding = PaddingValues(
        start = 10.dp,
        end = 10.dp,
        top = statusBarPadding.calculateTopPadding() + 16.dp,
        bottom = smartBarHeight() + 16.dp
    )
    val spacing = Arrangement.spacedBy(8.dp)
    val header: @Composable () -> Unit = {
        NavigatorHeader(
            modifier = Modifier.fillMaxWidth(),
            title = "专辑",
            subTitle = if (searchKeyword.isBlank()) "共 ${albums.itemList.size} 张专辑" else "搜索：$searchKeyword"
        )
    }
    val emptyState: @Composable () -> Unit = {
        com.lalilu.component.LibraryEmptyState(
            title = if (searchKeyword.isBlank()) "还没有专辑" else "没有找到相关专辑",
            description = if (searchKeyword.isBlank()) "添加媒体源后，会根据歌曲信息整理专辑" else "试试其他专辑名称或清除搜索",
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
            actionLabel = if (searchKeyword.isBlank()) "添加媒体源" else "清除搜索",
            onAction = { if (searchKeyword.isBlank()) com.lalilu.navigation.AppRouter.route("/media_source").jump() else onClearSearch() },
        )
    }
    val card: @Composable (LAlbum, Modifier) -> Unit = { album, placement ->
        AlbumCard(
            album = { album },
            modifier = placement,
            showTitle = { showText() },
            onClick = { onClickAlbum(album, it) },
        )
    }

    if (LocalResizableAlbumWaterfall.current) {
        val state = rememberScrollState()
        ScrollbarBox(state, modifier.fillMaxSize(), padding) { viewport ->
            LazyVerticalWaterfall(
                items = albums.itemList,
                key = { it.id },
                columns = { width ->
                    when {
                        width >= WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND.dp -> 4
                        width >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp -> 3
                        else -> 2
                    }
                },
                state = state,
                contentPadding = padding,
                spacing = 8.dp,
                estimateItemHeight = { width -> width + 42.dp },
                modifier = viewport.fillMaxSize(),
                header = header,
                emptyContent = emptyState,
            ) { album -> card(album, Modifier.fillMaxWidth()) }
        }
    } else {
        val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
        val columns = when {
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) -> 4
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) -> 3
            else -> 2
        }
        ScrollbarLazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(columns),
            modifier = modifier.fillMaxSize(),
            contentPadding = padding,
            horizontalArrangement = spacing,
            verticalItemSpacing = 8.dp,
        ) {
            item(span = StaggeredGridItemSpan.FullLine) { header() }
            if (albums.itemList.isEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) { emptyState() }
            }
            items(albums.itemList, key = { it.id }) { album ->
                card(album, Modifier.fillMaxWidth().animateItem())
            }
        }
    }
}
