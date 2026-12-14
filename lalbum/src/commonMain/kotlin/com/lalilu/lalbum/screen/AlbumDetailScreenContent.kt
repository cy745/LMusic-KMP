package com.lalilu.lalbum.screen

import com.lalilu.lmedia.sortable.SortManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.AnnotatedString
import com.lalilu.common.ext.md5
import com.lalilu.extensions.ItemSelector
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import com.lalilu.lalbum.viewmodel.AlbumDetailEvent
import com.lalilu.lmedia.component.SongListDetail
import com.lalilu.lmedia.component.SongListPage
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.sortable.GroupId
import com.lalilu.lmedia.sortable.SortResult
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.component.currentPlaybackId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun AlbumDetailScreenContent(
    album: LAlbum? = null,
    songs: SortResult<LAudio> = SortResult.empty(),
    sorter: SortManager? = null,
    searchKeyword: String = "",
    onClearSearch: () -> Unit = {},
    sharedMap: SharedMap = emptyMap(),
    eventFlow: Flow<AlbumDetailEvent> = emptyFlow(),
    selector: ItemSelector<LAudio>,
    onClickGroup: (GroupId) -> Unit = {},
    onClickAddToPlaylist: () -> Unit = {},
    onClickPlayAll: () -> Unit = {},
) = SharedContext(sharedMap) {
    val scope = rememberCoroutineScope()
    SongListDetail(
        playingId = currentPlaybackId(),
        page = SongListPage.Album,
        coverData = album,
        title = album?.title ?: "Unknown Album",
        subtitle = album?.subtitle?.takeIf { it.isNotBlank() }?.let { AnnotatedString(it) },
        sharedMapPrefix = remember(album?.id) { "${album?.id?.md5()}:" },
        songs = songs,
        sorter = sorter,
        selector = selector,
        scrollRequests = remember(eventFlow) {
            eventFlow.filterIsInstance<AlbumDetailEvent.ScrollToItem>().map { it.key }
        },
        emptyTitle = "这张专辑还没有歌曲",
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
    )
}
