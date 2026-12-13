package com.lalilu.lhome.extensions

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import com.lalilu.component.LazyGridContent
import com.lalilu.extensions.SharedMap
import com.lalilu.lhome.component.DailyCardWidth
import com.lalilu.lhome.component.RecommendCard
import com.lalilu.lhome.component.RecommendRow
import com.lalilu.lhome.component.RecommendTitle
import com.lalilu.lhome.component.RowPaging
import com.lalilu.lhome.viewmodel.HomeScreenModel
import com.lalilu.lmedia.domain.usecase.RecommendItem
import com.lalilu.lmedia.isAudioPlayable
import com.lalilu.navigation.AppRouter
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import org.koin.compose.viewmodel.koinViewModel

private val RecommendItem.cardId: String
    get() = if (this is RecommendItem.Audio) audio.playbackId else id

object DailyRecommend : LazyGridContent {

    @Composable
    override fun register(): LazyGridScope.() -> Unit {
        val homeVM = koinViewModel<HomeScreenModel>()
        val dailyRecommends = homeVM.dailyRecommends

        val state = rememberLazyListState()

        // 在区块外观察刷新，避免滚回可见范围或窗口缩放时重置横向位置。
        LaunchedEffect(homeVM, state) {
            snapshotFlow { dailyRecommends.value.map { it.cardId } }
                .drop(1)
                .collectLatest { state.scrollToItem(0) }
        }

        return fun LazyGridScope.() {
            item(
                key = "daily_recommend_header",
                contentType = "daily_recommend_header",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                RecommendTitle(title = "每日推荐") {
                    FilterChip(
                        selected = true,
                        shape = RoundedCornerShape(50),
                        onClick = { homeVM.requireUpdateDailyRecommends() },
                        label = {
                            Text(
                                text = "换一换",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    )
                    RowPaging(state, dailyRecommends.value.size, "每日推荐")
                }
            }

            dailyRecommendForSideCompat(
                state = state,
                items = { dailyRecommends.value },
                queryState = dailyRecommends,
                onClick = { item, sharedMap ->
                    when (item) {
                        is RecommendItem.Audio -> AppRouter.route("/song/detail")
                            .with("mediaId", item.audio.playbackId).with("song", item.audio)
                        is RecommendItem.Album -> AppRouter.route("/pages/albums/detail")
                            .with("albumId", item.album.id).with("album", item.album)
                        is RecommendItem.Artist -> AppRouter.route("/pages/artists/detail")
                            .with("artistId", item.artist.id).with("artist", item.artist)
                    }.with("sharedMap", sharedMap).jump()
                }
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun LazyGridScope.dailyRecommendForSideCompat(
    state: LazyListState,
    items: () -> List<RecommendItem>,
    queryState: com.lalilu.extensions.LibraryQueryState<*>? = null,
    onClick: (RecommendItem, SharedMap) -> Unit = { _, _ -> }
) {
    item(
        key = "daily_recommend",
        contentType = "daily_recommend",
        span = { GridItemSpan(maxLineSpan) }
    ) {
        val list = items()
        if (list.isEmpty()) {
            val empty: @Composable () -> Unit = {
                com.lalilu.component.LibraryEmptyState("等待发现你的音乐", "曲库准备好后，来这里发现想听的歌曲")
            }
            if (queryState != null) com.lalilu.component.LibraryQueryContent(queryState, content = empty)
            else empty()
            return@item
        }

        RecommendRow(
            state = state,
            cardWidth = DailyCardWidth,
            items = list,
            getId = { it.cardId },
            onClick = onClick
        ) { item, modifier, open ->
            val imageData = when (item) {
                is RecommendItem.Audio -> item.audio
                is RecommendItem.Album -> item.album
                is RecommendItem.Artist -> item.artist
            }
            RecommendCard(
                modifier = modifier,
                id = item.cardId,
                title = item.title,
                subTitle = item.subtitle,
                imageData = imageData,
                enabled = if (item is RecommendItem.Audio) isAudioPlayable(item.audio) else true,
                onClick = open
            )
        }
    }
}
