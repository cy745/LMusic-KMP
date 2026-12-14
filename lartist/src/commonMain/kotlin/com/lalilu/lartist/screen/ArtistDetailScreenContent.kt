package com.lalilu.lartist.screen

import com.lalilu.lmedia.sortable.SortManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.common.ext.md5
import com.lalilu.component.animateDetailItem
import com.lalilu.extensions.ItemSelector
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import com.lalilu.lartist.component.ArtistCard
import com.lalilu.lartist.component.artistSubtitle
import com.lalilu.lartist.viewmodel.ArtistDetailEvent
import com.lalilu.lmedia.component.SongListDetail
import com.lalilu.lmedia.component.SongListPage
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.sortable.GroupId
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.component.currentPlaybackId
import com.lalilu.navigation.AppRouter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun ArtistDetailScreenContent(
    artist: LArtist? = null,
    relatedArtists: List<LArtist> = emptyList(),
    songs: SortResult<LAudio> = SortResult.empty(),
    sorter: SortManager? = null,
    searchKeyword: String = "",
    onClearSearch: () -> Unit = {},
    sharedMap: SharedMap = emptyMap(),
    eventFlow: Flow<ArtistDetailEvent> = emptyFlow(),
    selector: ItemSelector<LAudio>,
    onClickGroup: (GroupId) -> Unit = {},
    onClickAddToPlaylist: () -> Unit = {},
    onClickPlayAll: () -> Unit = {},
) = SharedContext(sharedMap) {
    val scope = rememberCoroutineScope()
    SongListDetail(
        playingId = currentPlaybackId(),
        page = SongListPage.Artist,
        coverData = artist,
        title = artist?.title ?: "Unknown Artist",
        subtitle = artist?.let { artistSubtitle(it) },
        sharedMapPrefix = remember(artist?.id) { "${artist?.id?.md5()}:" },
        songs = songs,
        sorter = sorter,
        selector = selector,
        scrollRequests = remember(eventFlow) {
            eventFlow.filterIsInstance<ArtistDetailEvent.ScrollToItem>().map { it.key }
        },
        emptyTitle = "这位歌手还没有歌曲",
        searchKeyword = searchKeyword,
        onClearSearch = onClearSearch,
        onClickGroup = onClickGroup,
        onClickAddToPlaylist = onClickAddToPlaylist,
        onClickPlayAll = onClickPlayAll,
        onPlay = { item ->
            scope.launch {
                PlayerAction.UpdateList(
                    ids = songs.itemList.map { it.playbackId },
                    id = item.playbackId,
                    start = true
                ).action()
            }
        },
    ) { coverLayout ->
        if (relatedArtists.isNotEmpty()) {
            item(key = "EXTRA_HEADER", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 32.dp, bottom = 12.dp)
                        .padding(horizontal = 16.dp),
                    text = "相关艺术家",
                    fontSize = 18.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            itemsIndexed(
                items = relatedArtists,
                key = { _, item -> "related_${item.id}" },
                contentType = { _, _ -> LArtist::class }
            ) { _, item ->
                ArtistCard(
                    modifier = animateDetailItem(coverLayout),
                    artist = item,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    sharedMapPrefix = "detail",
                    onClick = { sharedMap ->
                        AppRouter.route("/pages/artists/detail")
                            .with("artistId", item.id)
                            .with("artist", item)
                            .with("sharedMap", sharedMap)
                            .push()
                    }
                )
            }
        }
    }
}
