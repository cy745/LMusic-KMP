package com.lalilu.lmedia.component

import com.lalilu.themeBackground
import com.lalilu.animateThemeColor
import com.lalilu.lmedia.sortable.SortManager
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lalilu.common.kv.KVContext
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.component.animateDetailItem
import com.lalilu.component.centeredPagePadding
import com.lalilu.component.scrollbar.ScrollbarLazyVerticalGrid
import com.lalilu.extensions.ItemSelector
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.isAudioPlayable
import com.lalilu.lmedia.sortable.GroupId
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.navigation.AppRouter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

private const val GroupContentType = "group"

// Compose 1.13 的网格缓存会把吸顶项的未知行号 (-1) 当作缓存起点，回滚时访问负行。
// 仅对歌曲列表使用按行预取，保留预加载和滚动位置恢复。
@OptIn(ExperimentalFoundationApi::class)
@Suppress("DEPRECATION")
@Composable
internal fun rememberSongGridState(): LazyGridState =
    rememberLazyGridState(prefetchStrategy = remember { LazyGridPrefetchStrategy() })

@Composable
fun SongGrid(
    songs: SortResult<LAudio>,
    sorter: SortManager? = null,
    selector: ItemSelector<LAudio>,
    scrollRequests: Flow<Any>,
    onClickGroup: (GroupId) -> Unit,
    onPlay: (LAudio) -> Unit,
    header: @Composable () -> Unit,
    emptyContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberSongGridState(),
    sharedMapPrefix: String = "",
    scrollbarVisible: Boolean = true,
    coverLayout: Transition<Boolean>? = null,
    page: SongListPage = SongListPage.Songs,
    playingId: String? = null,
    footer: LazyGridScope.() -> Unit = {},
) {
    val preview = LocalInspectionMode.current
    val store: MutableState<SongColumnSettings> = remember(page, preview) {
        if (preview || KVContext.kvSaver == null) mutableStateOf(SongColumnSettings())
        else KVContext.obtainStatic("SongColumns_" + page.name, SongColumnSettings())
    }
    val statusBar = WindowInsets.statusBars
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )
    val density = LocalDensity.current
    val currentSongs by rememberUpdatedState(songs)
    var groupHeight by remember(density) { mutableIntStateOf(with(density) { 54.dp.roundToPx() }) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val padding = adaptiveGridPadding()
        var draft by remember(page, maxWidth) { mutableStateOf<SongColumnSettings?>(null) }
        val settings = draft ?: store.value
        val table = remember(page, settings, maxWidth, padding) { settings.resolve(page, maxWidth, padding) }
        val rowLayout = rememberSongRowLayout(table)
        val hasTable by rememberUpdatedState(table != null && songs.itemList.isNotEmpty())
        LaunchedEffect(state, scrollRequests, statusBar, density) {
            scrollRequests.collectLatest { key ->
                val target = currentSongs.scrollTarget(key) ?: return@collectLatest
                val inset = statusBar.getTop(density) + when {
                    hasTable -> with(density) { SongHeaderHeight.roundToPx() }
                    target.belowGroup -> groupHeight
                    else -> 0
                }
                state.animateScrollToItem(target.index, -inset)
            }
        }
        // 单独更新表头，避免把逐帧变化的列宽和拖动状态捕获到整个网格的内容中。
        val columnHeader: @Composable () -> Unit = {
            if (rowLayout != null) {
                val color = animateThemeColor(MaterialTheme.colorScheme.background).value
                SongTableHeader(
                    layout = rowLayout.table.value,
                    motion = rowLayout,
                    sorter = sorter,
                    settings = settings,
                    onPreview = { draft = it },
                    onChange = { store.value = it },
                    // 在网格原生吸顶前，标题栏偏移已让表头与首行重叠。绘制和命中都应优先于歌曲。
                    modifier = Modifier.zIndex(1f).offset {
                        val y = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "columns" }?.offset?.y
                            ?: return@offset IntOffset.Zero
                        IntOffset(0, (statusBar.getTop(this) - y).coerceAtLeast(0))
                    }.then(rowLayout.headerSize()).drawBehind {
                        val top = statusBar.getTop(this).toFloat()
                        val y = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "columns" }?.offset?.y
                        val extra = if (y != null && y <= top) top else 0f
                        drawRect(color, Offset(0f, -extra), Size(size.width, size.height + extra))
                    }
                )
            }
        }
        val spacing = if (coverLayout == null) 1.dp else 4.dp
        val emptyColumns = songs.itemList.isNotEmpty() && rowLayout == null
        ScrollbarLazyVerticalGrid(
            modifier = Modifier.fillMaxSize(),
            columns = GridCells.Fixed(1),
            state = state,
            scrollbarVisible = scrollbarVisible,
            verticalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = centeredPagePadding(
                horizontal = padding - 16.dp,
                bottom = smartBarHeight() + 16.dp,
            ),
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                // 零高度的表头仍会占一份行距，Compact 下从页头末尾扣回，保留原来的视觉间距。
                Box(Modifier.layout { measurable, constraints ->
                    val child = measurable.measure(constraints)
                    val overlap = if (emptyColumns) spacing.roundToPx() else 0
                    layout(child.width, (child.height - overlap).coerceAtLeast(0)) {
                        child.placeRelative(0, 0)
                    }
                }) { header() }
            }
            if (songs.itemList.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { emptyContent() }
            } else {
                // 始终保留同一个吸顶槽位。移除它会改变所有歌曲的索引，导致 Lookahead
                // 在深滚动时把表头与视口之间的歌曲全部重新组合并请求封面。
                stickyHeader(key = "columns") { columnHeader() }
            }
            songs.draw {
                groupId?.let { group ->
                    // 网格同时只能吸顶一项，宽屏时保留列标题，分组随内容滚动。
                    if (rowLayout != null) {
                        item(key = group, contentType = GroupContentType) {
                            SongGroupHeader(group, onClick = { onClickGroup(group) })
                        }
                    } else stickyHeader(key = group, contentType = GroupContentType) {
                        SongGroupHeader(
                            modifier = Modifier.onSizeChanged { groupHeight = it.height }
                                .offset {
                                    // 网格原生吸顶位置为 0，透明标题栏下还需避开系统按钮。
                                    val top = statusBar.getTop(this)
                                    if (top == 0) return@offset IntOffset.Zero
                                    val visible = state.layoutInfo.visibleItemsInfo
                                    val self = visible.firstOrNull { it.key == group } ?: return@offset IntOffset.Zero
                                    val next = visible.firstOrNull { it.index > self.index && it.contentType == GroupContentType }
                                    val limit = next?.let { it.offset.y - self.size.height } ?: top
                                    IntOffset(0, (minOf(top, limit) - self.offset.y).coerceAtLeast(0))
                                },
                            group = group,
                            onClick = { onClickGroup(group) },
                        )
                    }
                }

                items(items, key = { it.playbackId }, contentType = { LAudio::class }) { song ->
                    AudioItemCard(
                        modifier = animateDetailItem(coverLayout).fillMaxWidth(),
                        table = rowLayout,
                        current = playingId == song.playbackId,
                        sharedMapPrefix = sharedMapPrefix,
                        id = song.playbackId,
                        title = song.title,
                        subtitle = song.subtitle,
                        imageData = song,
                        enabled = isAudioPlayable(song),
                        isSelecting = { selector.isSelecting.value },
                        isSelected = { selector.isSelected(song) },
                        onEnterSelect = { selector.onSelect(song) },
                        onSelect = { selector.onSelect(song) },
                        onPlay = { onPlay(song) },
                        onNavigateToDetail = { sharedMap ->
                            AppRouter.route("/song/detail")
                                .with("mediaId", song.playbackId)
                                .with("song", song)
                                .with("sharedMap", sharedMap)
                                .jump()
                        }
                    )
                }
            }
            footer()
        }
    }
}

internal data class SongScrollTarget(val index: Int, val belowGroup: Boolean)

// 页头和列标题各占一个索引，Compact 也保留列标题的位置。
internal fun SortResult<LAudio>.scrollTarget(key: Any): SongScrollTarget? {
    var index = 2
    for (group in groups) {
        if (group.groupId != null) {
            if (group.groupId == key) return SongScrollTarget(index, false)
            index++
        }
        val offset = group.items.indexOfFirst { it.playbackId == key }
        if (offset >= 0) return SongScrollTarget(index + offset, group.groupId != null)
        index += group.items.size
    }
    return null
}

@Composable
private fun SongGroupHeader(
    group: GroupId,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Box(
            Modifier.widthIn(min = 64.dp)
                .height(IntrinsicSize.Max)
                .clip(shape)
                .themeBackground(colors.surfaceContainerLow)
                .border(1.dp, colors.onSurface.copy(alpha = 0.1f), shape)
                .clickable(onClick = onClick)
        ) {
            Text(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                text = if (group is GroupId.DiskNumber) "Disc ${group.number}" else group.text,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                color = colors.onSurface,
            )
            Spacer(
                Modifier.align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp)
                    .padding(start = 6.dp)
                    .width(2.dp)
                    .background(animateThemeColor(colors.primary).value, RoundedCornerShape(50))
            )
        }
    }
}
