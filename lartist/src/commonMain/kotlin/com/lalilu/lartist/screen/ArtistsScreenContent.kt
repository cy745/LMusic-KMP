package com.lalilu.lartist.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.lalilu.component.LibraryEmptyState
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.component.centeredPagePadding
import com.lalilu.component.rememberGridPlacementEnabled
import com.lalilu.component.scrollbar.ScrollbarLazyVerticalGrid
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.extensions.SharedMap
import com.lalilu.lartist.component.ArtistCard
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.navigation.AppRouter
import com.lalilu.navigation.smartbar.NavigatorHeader

@Composable
internal fun ArtistsScreenContent(
    modifier: Modifier = Modifier,
    artists: SortResult<LArtist> = SortResult.empty(),
    searchKeyword: String = "",
    onClearSearch: () -> Unit = {},
    state: LazyGridState = rememberLazyGridState(),
    onClickArtist: (LArtist, SharedMap) -> Unit
) {
    val statusBarPadding = WindowInsets.statusBars.asPaddingValues()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )

    val artistList = artists.itemList
    val searching = searchKeyword.isNotBlank()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = when {
            maxWidth < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp -> 1
            maxWidth < 1000.dp -> 2
            else -> 3
        }
        val compact = columns == 1
        // 两张卡片各占列间距的一半，悬停底色和点击范围一起延伸到间距中线。
        val inset = if (compact) 20.dp else 12.dp
        val animate = rememberGridPlacementEnabled(constraints.maxWidth)

        // 保持同一个网格和歌手 key，换列时复用可见卡片，末行仍按完整列宽排布。
        ScrollbarLazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = centeredPagePadding(
                top = statusBarPadding.calculateTopPadding() + 16.dp,
                bottom = smartBarHeight() + 16.dp,
                horizontal = if (compact) 0.dp else adaptiveGridPadding() - inset,
            ),
            verticalArrangement = if (compact) Arrangement.Top else Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = if (compact) "compactHeader" else "header") {
                NavigatorHeader(
                    modifier = Modifier.fillMaxWidth(),
                    title = "歌手",
                    subTitle = if (searching) "搜索：$searchKeyword" else "共 ${artistList.size} 位歌手",
                    paddingValues = PaddingValues(horizontal = inset, vertical = 16.dp),
                )
            }

            if (artistList.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = if (compact) "compactEmpty" else "empty") {
                    LibraryEmptyState(
                        title = if (searching) "没有找到相关歌手" else "还没有歌手",
                        description = if (searching) "试试其他歌手名称或清除搜索" else "添加媒体源后，会根据歌曲信息整理歌手",
                        contentPadding = PaddingValues(start = inset, end = inset, top = 56.dp, bottom = 32.dp),
                        actionLabel = if (searching) "清除搜索" else "添加媒体源",
                        onAction = { if (searching) onClearSearch() else AppRouter.route("/media_source").jump() },
                    )
                }
            }

            // 紧凑布局的内边距不同，换列时在同一帧更新内容测量，避免沿用上一帧的留白。
            items(artistList, key = { it.id }, contentType = { if (compact) "compactArtist" else "artist" }) { artist ->
                val placement = if (animate) Modifier.animateItem() else Modifier
                ArtistCard(
                    artist = artist,
                    modifier = if (compact) placement.padding(vertical = 0.5.dp) else placement,
                    contentPadding = PaddingValues(start = inset, end = if (compact) 10.dp else inset),
                    sharedMapPrefix = "list",
                    onClick = { onClickArtist(artist, it) },
                )
            }
        }
    }
}
