package com.lalilu.lalbum.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lalilu.component.scrollbar.ScrollbarLazyColumn
import com.lalilu.component.animateDetailItem
import com.lalilu.common.ext.md5
import com.lalilu.extensions.*
import com.lalilu.lalbum.viewmodel.AlbumDetailEvent
import com.lalilu.lmedia.component.AudioItemCard
import com.lalilu.lmedia.isAudioPlayable
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.duration
import com.lalilu.lmedia.sortable.GroupId
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.navigation.AppRouter
import com.lalilu.packed.CoverTitleHeader
import com.lalilu.packed.CoverTitleHeaderVisibility
import com.lalilu.packed.rememberCoverLayoutTransition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import nl.jacobras.humanreadable.HumanReadable
import kotlin.time.DurationUnit
import kotlin.time.toDuration

@Composable
internal fun AlbumDetailScreenContent(
    album: LAlbum? = null,
    songs: SortResult<LAudio> = SortResult.empty(),
    searchKeyword: String = "",
    onClearSearch: () -> Unit = {},
    sharedMap: SharedMap = emptyMap(),
    eventFlow: Flow<AlbumDetailEvent> = emptyFlow(),
    keys: () -> Collection<Any> = { emptyList() },
    recorder: () -> ItemRecorder,
    selector: () -> ItemSelector<LAudio>,
    onClickGroup: (GroupId) -> Unit = {},
    onClickAddToPlaylist: () -> Unit = {},
    onClickPlayAll: () -> Unit = {},
) = SharedContext(sharedMap) {
    val sharedMapPrefix = remember { "${album?.id?.md5()}:" }
    val density = LocalDensity.current
    val listState: LazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val stickyHeaderContentType = remember { "group" }
    val scroller = rememberLazyListAnimateScroller(
        listState = listState,
        keys = keys
    )

    val statusBar = WindowInsets.statusBars
    val statusBarPadding = statusBar.asPaddingValues()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val smartBarHeight = PassThroughHelper.getValue(
        key = "SmartBarHeight",
        default = { navigationBar.calculateBottomPadding() }
    )


    LaunchedEffect(Unit) {
        eventFlow.collectLatest { event ->
            when (event) {
                is AlbumDetailEvent.ScrollToItem -> {
                    scroller.animateTo(
                        key = event.key,
                        isStickyHeader = { it.contentType == stickyHeaderContentType },
                        offset = { item ->
                            if (item.contentType == stickyHeaderContentType) {
                                return@animateTo -statusBar.getTop(density)
                            }

                            val closestStickyHeaderSize = listState.layoutInfo.visibleItemsInfo
                                .lastOrNull {
                                    it.index < item.index && it.contentType == stickyHeaderContentType
                                }
                                ?.size ?: 0

                            -(statusBar.getTop(density) + closestStickyHeaderSize)
                        }
                    )
                }

                else -> {}
            }
        }
    }

    val coverData = album

    val headerVisibility = remember { CoverTitleHeaderVisibility() }
    val coverLayout = rememberCoverLayoutTransition()
    ScrollbarLazyColumn(
        modifier = Modifier.fillMaxSize().then(headerVisibility.viewportModifier),
        state = listState,
        scrollbarVisible = !headerVisibility.compactCoverVisible,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.Start,
        contentPadding = PaddingValues(bottom = smartBarHeight() + 16.dp),
    ) {
        startRecord(recorder()) {
            item {
                CoverTitleHeader(
                    visibility = headerVisibility,
                    layoutTransition = coverLayout,
                    coverData = coverData,
                    title = album?.title ?: "Unknown Album",
                    subtitle = album?.subtitle?.takeIf { it.isNotBlank() },
                    extraContent = {
                        FlowRow(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = onClickAddToPlaylist,
                                enabled = songs.itemList.isNotEmpty(),
                                colors = ButtonDefaults.elevatedButtonColors(),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(0.08f)),
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(text = "添加到播放列表")
                            }
                            TextButton(
                                onClick = onClickPlayAll,
                                enabled = songs.itemList.isNotEmpty(),
                                colors = ButtonDefaults.elevatedButtonColors(),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(0.08f)),
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text(text = "播放全部")
                            }
                        }

                        if (songs.itemList.isNotEmpty()) {
                            val tips = remember(songs) {
                                val sumDuration = songs.itemList.sumOf(LAudio::duration)
                                    .toDuration(DurationUnit.MILLISECONDS)
                                val sumDurationStr = HumanReadable.duration(sumDuration)
                                "共 ${songs.itemList.size} 首歌曲 · 总时长 $sumDurationStr"
                            }
                            Text(
                                modifier = Modifier.padding(bottom = 16.dp)
                                    .alpha(0.6f),
                                text = tips,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(0.6f),
                            )
                        }
                    }
                )
            }

            if (songs.itemList.isEmpty()) {
                item(key = "empty") {
                    com.lalilu.component.LibraryEmptyState(
                        title = if (searchKeyword.isBlank()) "这张专辑还没有歌曲" else "没有找到相关歌曲",
                        description = if (searchKeyword.isBlank()) "可前往媒体源检查歌曲是否已导入" else "试试其他歌名或清除搜索条件",
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
                        actionLabel = if (searchKeyword.isBlank()) "查看媒体源" else "清除搜索",
                        onAction = { if (searchKeyword.isBlank()) com.lalilu.navigation.AppRouter.route("/media_source").jump() else onClearSearch() },
                    )
                }
            }

            songs.draw {
                groupId?.let { groupId ->
                    stickyHeader(
                        key = groupId,
                        contentType = stickyHeaderContentType
                    ) {
                        Text(
                            modifier = animateDetailItem(coverLayout),
                            text = groupId.text
                        )
                    }
                }

                itemsIndexed(
                    items = items,
                    key = { index, item -> item.playbackId },
                    contentType = { index, item -> item::class }
                ) { index, item ->
                    AudioItemCard(
                        modifier = animateDetailItem(coverLayout)
                            .fillMaxWidth(),
                        sharedMapPrefix = sharedMapPrefix,
                        id = item.playbackId,
                        title = item.title,
                        subtitle = item.subtitle,
                        imageData = item,
                        enabled = isAudioPlayable(item),
                        isSelecting = { selector().isSelecting.value },
                        isSelected = { selector().isSelected(item) },
                        onEnterSelect = { selector().onSelect(item) },
                        onSelect = { selector().onSelect(item) },
                        onPlay = {
                            scope.launch {
                                PlayerAction.UpdateList(
                                    ids = songs.itemList.map { it.playbackId },
                                    id = item.playbackId,
                                    start = true
                                ).action()
                            }
                        },
                        onNavigateToDetail = { sharedMap ->

                            AppRouter.route("/song/detail")
                                .with("mediaId", item.playbackId)
                                .with("song", item)
                                .with("sharedMap", sharedMap)
                                .jump()
                        }
                    )
                }
            }
        }
    }
}
