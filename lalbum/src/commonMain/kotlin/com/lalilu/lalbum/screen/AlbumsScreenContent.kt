package com.lalilu.lalbum.screen

import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.lalilu.component.LibraryEmptyState
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.component.centeredPagePadding
import com.lalilu.component.rememberGridPlacementEnabled
import com.lalilu.component.scrollbar.ScrollbarBox
import com.lalilu.component.scrollbar.ScrollbarLazyVerticalStaggeredGrid
import com.lalilu.component.waterfall.LazyVerticalWaterfall
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.extensions.SharedMap
import com.lalilu.lalbum.component.AlbumGridCard
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.navigation.AppRouter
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
    val statusBarPadding = WindowInsets.statusBars.asPaddingValues()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )
    val albumList = albums.itemList
    val searching = searchKeyword.isNotBlank()
    val labels = updateTransition(showText(), label = "Album labels")

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = when {
            maxWidth < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp -> 2
            maxWidth < WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND.dp -> 3
            maxWidth < 1000.dp -> 4
            maxWidth < WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND.dp -> 5
            else -> 6
        }
        val compact = columns == 2
        val inset = if (compact) 20.dp else 0.dp
        val spacing = if (compact) 8.dp else 16.dp
        val animate = rememberGridPlacementEnabled(constraints.maxWidth) &&
            labels.currentState == labels.targetState && !labels.isRunning
        val padding = centeredPagePadding(
            top = statusBarPadding.calculateTopPadding() + 16.dp,
            bottom = smartBarHeight() + 16.dp,
            horizontal = if (compact) 10.dp else adaptiveGridPadding(),
        )
        val header: @Composable () -> Unit = {
            NavigatorHeader(
                modifier = Modifier.fillMaxWidth(),
                title = "专辑",
                subTitle = if (searching) "搜索：$searchKeyword" else "共 ${albumList.size} 张专辑",
                paddingValues = PaddingValues(horizontal = inset, vertical = 16.dp),
            )
        }
        val emptyState: @Composable () -> Unit = {
            LibraryEmptyState(
                title = if (searching) "没有找到相关专辑" else "还没有专辑",
                description = if (searching) "试试其他专辑名称或清除搜索" else "添加媒体源后，会根据歌曲信息整理专辑",
                contentPadding = PaddingValues(start = inset, end = inset, top = 56.dp, bottom = 32.dp),
                actionLabel = if (searching) "清除搜索" else "添加媒体源",
                onAction = { if (searching) onClearSearch() else AppRouter.route("/media_source").jump() },
            )
        }
        val card: @Composable (LAlbum, Modifier) -> Unit = { album, placement ->
            AlbumGridCard(
                modifier = placement,
                album = album,
                compact = compact,
                labels = labels,
                onClick = { onClickAlbum(album, it) },
            )
        }

        if (LocalResizableAlbumWaterfall.current) {
            val state = rememberScrollState()
            val estimatedLabelHeight = when {
                !labels.targetState -> 0.dp
                compact -> 42.dp
                else -> 57.dp
            }
            ScrollbarBox(state, Modifier.fillMaxSize(), padding) { viewport ->
                LazyVerticalWaterfall(
                    items = albumList,
                    key = { it.id },
                    columns = { columns },
                    state = state,
                    contentPadding = padding,
                    spacing = spacing,
                    estimateItemHeight = { it + estimatedLabelHeight },
                    animatePlacement = animate,
                    modifier = viewport.fillMaxSize(),
                    header = header,
                    emptyContent = emptyState,
                ) { album -> card(album, Modifier) }
            }
        } else {
            ScrollbarLazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = padding,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalItemSpacing = spacing,
            ) {
                item(span = StaggeredGridItemSpan.FullLine) { header() }
                if (albumList.isEmpty()) {
                    item(span = StaggeredGridItemSpan.FullLine) { emptyState() }
                }
                items(albumList, key = { it.id }) { album ->
                    card(album, if (animate) Modifier.animateItem() else Modifier)
                }
            }
        }
    }
}
