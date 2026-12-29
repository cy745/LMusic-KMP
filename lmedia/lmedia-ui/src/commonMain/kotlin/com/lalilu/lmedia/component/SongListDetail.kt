package com.lalilu.lmedia.component

import com.lalilu.animateThemeColor
import com.lalilu.lmedia.sortable.SortManager
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.lalilu.component.LibraryEmptyState
import com.lalilu.extensions.ItemSelector
import com.lalilu.extensions.SharedContextScope
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.duration
import com.lalilu.lmedia.sortable.GroupId
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.navigation.AppRouter
import com.lalilu.packed.CoverTitleHeader
import com.lalilu.packed.CoverTitleHeaderVisibility
import com.lalilu.packed.rememberCoverLayoutTransition
import kotlinx.coroutines.flow.Flow
import nl.jacobras.humanreadable.HumanReadable
import kotlin.time.DurationUnit
import kotlin.time.toDuration

@Composable
fun SharedContextScope.SongListDetail(
    page: SongListPage,
    coverData: Any?,
    title: String,
    subtitle: AnnotatedString?,
    sharedMapPrefix: String,
    songs: SortResult<LAudio>,
    sorter: SortManager? = null,
    selector: ItemSelector<LAudio>,
    scrollRequests: Flow<Any>,
    emptyTitle: String,
    searchKeyword: String,
    onClearSearch: () -> Unit,
    onClickGroup: (GroupId) -> Unit,
    onClickAddToPlaylist: () -> Unit,
    onClickPlayAll: () -> Unit,
    onPlay: (LAudio) -> Unit,
    playingId: String? = null,
    footer: LazyGridScope.(Transition<Boolean>) -> Unit = {},
) {
    val visibility = remember { CoverTitleHeaderVisibility() }
    val coverLayout = rememberCoverLayoutTransition()
    val headerSpacing by coverLayout.animateDp(label = "Header spacing") { if (it) 20.dp else 0.dp }

    SongGrid(
        page = page,
        playingId = playingId,
        modifier = Modifier.then(visibility.viewportModifier),
        scrollbarVisible = !visibility.compactCoverVisible,
        coverLayout = coverLayout,
        songs = songs,
        sorter = sorter,
        selector = selector,
        sharedMapPrefix = sharedMapPrefix,
        scrollRequests = scrollRequests,
        onClickGroup = onClickGroup,
        onPlay = onPlay,
        header = {
            CoverTitleHeader(
                modifier = Modifier.padding(bottom = headerSpacing),
                wideHorizontalPadding = 16.dp,
                visibility = visibility,
                layoutTransition = coverLayout,
                coverData = coverData,
                title = title,
                subtitleContent = { modifier ->
                    if (subtitle != null) {
                        Text(
                            modifier = modifier,
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        )
                    }
                },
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
                            border = BorderStroke(1.dp, animateThemeColor(MaterialTheme.colorScheme.primary).value.copy(0.08f)),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(text = "添加到播放列表")
                        }
                        TextButton(
                            onClick = onClickPlayAll,
                            enabled = songs.itemList.isNotEmpty(),
                            colors = ButtonDefaults.elevatedButtonColors(),
                            border = BorderStroke(1.dp, animateThemeColor(MaterialTheme.colorScheme.primary).value.copy(0.08f)),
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
                            modifier = Modifier.padding(bottom = 16.dp),
                            text = tips,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(0.6f),
                        )
                    }
                }
            )
        },
        emptyContent = {
            val searching = searchKeyword.isNotBlank()
            LibraryEmptyState(
                title = if (searching) "没有找到相关歌曲" else emptyTitle,
                description = if (searching) "试试其他歌名或清除搜索条件" else "可前往媒体源检查歌曲是否已导入",
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp),
                actionLabel = if (searching) "清除搜索" else "查看媒体源",
                onAction = { if (searching) onClearSearch() else AppRouter.route("/media_source").jump() },
            )
        },
        footer = { footer(coverLayout) },
    )
}
